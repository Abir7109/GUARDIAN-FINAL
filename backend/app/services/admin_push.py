from __future__ import annotations

import asyncio
import logging
from datetime import datetime, timedelta, timezone
from typing import Any, Optional

from sqlalchemy import or_
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.database import SessionLocal
from app.core.permissions import is_elevated_role
from app.models.entities import AdminAlert, AdminDevice, AdminPushOutbox, User
from app.services import push as push_service

logger = logging.getLogger(__name__)


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _as_utc(value: Optional[datetime]) -> Optional[datetime]:
    if value is None:
        return None
    return value if value.tzinfo is not None else value.replace(tzinfo=timezone.utc)


def safe_alert_payload(alert: AdminAlert) -> dict[str, Any]:
    """Privacy-safe FCM payload. Detailed PII stays behind authenticated API reads."""
    return {
        "type": "admin_alert",
        "alert_id": alert.id,
        "category": alert.category,
        "severity": alert.severity,
        "resource_type": alert.resource_type or "",
        "resource_id": alert.resource_id or "",
    }


def _notification_text(severity: str) -> tuple[str, str]:
    if severity in {"critical", "error"}:
        return (
            "Guardian Admin emergency alert",
            "A critical alert needs review. Unlock Guardian Admin Control for details.",
        )
    if severity == "warning":
        return (
            "Guardian Admin warning",
            "A warning needs review. Unlock Guardian Admin Control for details.",
        )
    return (
        "Guardian Admin update",
        "New Guardian Admin activity is available. Unlock to review.",
    )


def drain_admin_push_outbox(
    db: Session,
    *,
    now: Optional[datetime] = None,
    force: bool = False,
    limit: int = 50,
) -> dict[str, Any]:
    """Deliver pending admin alert pushes through FCM using generic data-only payloads."""
    settings = get_settings()
    if not force and not push_service.is_configured():
        return {"processed": 0, "pending_config": True, "sent": 0, "failed": 0, "skipped": 0}
    current = _as_utc(now) or _utcnow()
    rows = (
        db.query(AdminPushOutbox)
        .filter(
            AdminPushOutbox.status == "pending",
            or_(
                AdminPushOutbox.next_attempt_at.is_(None),
                AdminPushOutbox.next_attempt_at <= current,
            ),
        )
        .order_by(AdminPushOutbox.created_at.asc())
        .limit(max(1, min(limit, 200)))
        .all()
    )
    stats: dict[str, Any] = {
        "processed": 0,
        "sent": 0,
        "failed": 0,
        "skipped": 0,
        "retried": 0,
    }
    max_attempts = max(1, int(settings.admin_push_max_attempts))
    base_backoff = max(5, int(settings.admin_push_retry_backoff_seconds))

    for row in rows:
        stats["processed"] += 1
        alert = db.get(AdminAlert, row.alert_id)
        if alert is None:
            row.status = "failed"
            row.last_error = "alert_missing"
            row.processed_at = current
            stats["failed"] += 1
            continue
        recipient = db.get(User, row.admin_user_id)
        if (
            recipient is None
            or not recipient.is_active
            or recipient.deleted_at is not None
            or not is_elevated_role(recipient.role)
        ):
            row.status = "skipped"
            row.last_error = "recipient_inactive"
            row.processed_at = current
            stats["skipped"] += 1
            continue

        devices = (
            db.query(AdminDevice)
            .filter(
                AdminDevice.user_id == recipient.id,
                AdminDevice.status == "active",
                AdminDevice.push_enabled.is_(True),
                AdminDevice.fcm_token.isnot(None),
            )
            .all()
        )
        origin_device_id = (alert.details or {}).get("origin_admin_device_id") or (
            row.payload or {}
        ).get("origin_admin_device_id")
        tokens: list[str] = []
        for device in devices:
            token = (device.fcm_token or "").strip()
            if not token or token in tokens:
                continue
            if origin_device_id and device.id == origin_device_id:
                continue
            categories = device.notify_categories or []
            if categories and alert.category not in categories:
                continue
            tokens.append(token)
        if not tokens:
            row.status = "skipped"
            row.last_error = "no_matching_devices"
            row.processed_at = current
            stats["skipped"] += 1
            continue

        title, body = _notification_text(alert.severity)
        try:
            result = push_service.send_to_tokens(
                tokens,
                title=title,
                body=body,
                data=safe_alert_payload(alert),
                high_priority=True,
            )
        except Exception as exc:  # noqa: BLE001 - engine must survive provider errors
            result = push_service.PushResult(
                sent=0,
                failed=len(tokens),
                invalid_tokens=[],
                skipped=0,
                reason=f"send_error:{type(exc).__name__}",
            )

        if result.invalid_tokens:
            now_invalid = _utcnow()
            invalid = set(result.invalid_tokens)
            db.query(AdminDevice).filter(AdminDevice.fcm_token.in_(invalid)).update(
                {
                    AdminDevice.fcm_token: None,
                    AdminDevice.fcm_token_updated_at: now_invalid,
                },
                synchronize_session=False,
            )

        reason = str(result.get("reason") or "")
        if result.sent > 0:
            row.status = "sent"
            row.attempts = int(row.attempts or 0) + 1
            row.processed_at = current
            row.last_error = reason[:255] if reason else None
            stats["sent"] += 1
            continue

        if (
            reason == "fcm_not_configured"
            and not force
            and int(result.get("skipped", 0)) >= len(tokens)
        ):
            continue

        row.attempts = int(row.attempts or 0) + 1
        row.last_error = (reason or f"delivery_failed:{result.failed}")[:255]
        if row.attempts >= max_attempts:
            row.status = "failed"
            row.processed_at = current
            stats["failed"] += 1
        else:
            backoff = min(3600, base_backoff * row.attempts)
            row.next_attempt_at = current + timedelta(seconds=backoff)
            stats["retried"] += 1

    db.commit()
    return stats


class AdminPushEngine:
    """Background loop that drains transactional admin alert push rows."""

    def __init__(self) -> None:
        self._task: Optional[asyncio.Task[None]] = None

    @property
    def running(self) -> bool:
        return self._task is not None and not self._task.done()

    async def start(self) -> None:
        if self.running:
            return
        self._task = asyncio.create_task(self._run(), name="guardian-admin-push")

    async def stop(self) -> None:
        if self._task is None:
            return
        self._task.cancel()
        try:
            await self._task
        except asyncio.CancelledError:
            pass
        finally:
            self._task = None

    async def _run(self) -> None:
        while True:
            try:
                if push_service.is_configured():
                    db = SessionLocal()
                    try:
                        outcome = drain_admin_push_outbox(db)
                        if outcome.get("processed"):
                            logger.info("Admin push tick: %s", outcome)
                    finally:
                        db.close()
            except asyncio.CancelledError:
                raise
            except Exception:  # noqa: BLE001 - loop must survive provider/DB errors
                logger.exception("Admin push tick failed")
            interval = max(1.0, float(get_settings().admin_push_tick_seconds))
            try:
                await asyncio.sleep(interval)
            except asyncio.CancelledError:
                raise


admin_push_engine = AdminPushEngine()

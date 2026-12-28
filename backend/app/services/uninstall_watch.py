from __future__ import annotations

import asyncio
import logging
import time
from datetime import datetime, timedelta, timezone
from typing import Any, Iterable, Optional

from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.database import SessionLocal
from app.models.entities import AdminAlert, AppConfig, GuardDevice, User
from app.services import push as push_service
from app.services.admin_alerts import record_admin_alert

logger = logging.getLogger(__name__)

UNINSTALL_ALERT_CATEGORY = "uninstall"
REASON_FCM_INVALID = "fcm_token_invalid"
REASON_SILENCE = "telemetry_silence"
PRESENCE_MESSAGE_TYPE = "presence_check"
PRESENCE_LAST_RUN_KEY = "internal_uninstall_presence_last_run_at"


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _as_utc(value: Optional[datetime]) -> Optional[datetime]:
    if value is None:
        return None
    return value if value.tzinfo else value.replace(tzinfo=timezone.utc)


def _iso(value: Optional[datetime]) -> Optional[str]:
    aware = _as_utc(value)
    return aware.isoformat() if aware else None


def clear_uninstall_suspicion(device: GuardDevice) -> bool:
    """Reset the suspicion marker once the app reports in again."""
    changed = (
        device.uninstall_suspected_at is not None
        or device.uninstall_suspected_reason is not None
    )
    if changed:
        device.uninstall_suspected_at = None
        device.uninstall_suspected_reason = None
    return changed


def _owner_contact(db: Session, device: GuardDevice) -> dict[str, Optional[str]]:
    owner = db.get(User, device.user_id)
    profile = owner.profile if owner is not None else None
    name = (profile.full_name if profile is not None else None) or (
        owner.email if owner is not None else None
    )
    return {
        "user_name": name,
        "user_email": owner.email if owner is not None else None,
        "user_phone": owner.phone if owner is not None else None,
    }


def mark_uninstall_suspected(
    db: Session,
    device: GuardDevice,
    *,
    reason: str,
    source: str,
    now: Optional[datetime] = None,
    silence_hours: Optional[int] = None,
) -> Optional[AdminAlert]:
    """Flag a device as possibly uninstalled and alert admins once per cycle."""
    now = _as_utc(now) or _utcnow()
    owner = db.get(User, device.user_id)
    if owner is None or owner.deleted_at is not None:
        if reason == REASON_FCM_INVALID and device.fcm_token is not None:
            device.fcm_token = None
            device.push_token_updated_at = now
        return None
    first_detection = device.uninstall_suspected_at is None
    if first_detection:
        device.uninstall_suspected_at = now
    if first_detection or reason == REASON_FCM_INVALID:
        device.uninstall_suspected_reason = reason[:32]
    if reason == REASON_FCM_INVALID and device.fcm_token is not None:
        device.fcm_token = None
        device.push_token_updated_at = now
    if not first_detection:
        return None

    contact = _owner_contact(db, device)
    label = (device.label or "Android device").strip()
    owner_display = contact["user_name"] or contact["user_email"] or "Unknown user"
    email = contact["user_email"] or "no email on file"
    phone = contact["user_phone"] or "no phone on file"
    hours = silence_hours if silence_hours is not None else max(
        1, int(get_settings().uninstall_silence_hours)
    )
    last_seen = _as_utc(device.last_seen_at)
    minutes_since_seen = (
        int(max(0, (now - last_seen).total_seconds()) // 60) if last_seen else None
    )

    if reason == REASON_FCM_INVALID:
        reason_text = (
            "FCM reported the device's push token as invalid or unregistered, "
            "which usually happens after the user uninstalls the app."
        )
    else:
        reason_text = (
            f"No telemetry has been received for more than {hours} hour(s). "
            "The app may have been uninstalled, the user may have logged out, "
            "or the phone may be off or offline."
        )
    message = (
        f"{owner_display} ({email}; {phone}) — device {label} "
        f"(app {device.app_version or 'unknown'}). {reason_text} "
        f"Last telemetry: {_iso(last_seen) or 'never'}. "
        "Android does not send an uninstall callback, so this is a best-effort "
        "notice. Contact the user to ask why the app was removed."
    )
    details = {
        "device_id": device.id,
        "user_id": device.user_id,
        "user_name": contact["user_name"],
        "user_email": contact["user_email"],
        "user_phone": contact["user_phone"],
        "device_label": label,
        "device_fingerprint": device.device_fingerprint,
        "app_version": device.app_version,
        "reason": reason,
        "source": source,
        "detected_at": now.isoformat(),
        "last_seen_at": _iso(last_seen),
        "last_heartbeat_at": _iso(device.last_heartbeat_at),
        "minutes_since_last_seen": minutes_since_seen,
        "silence_hours": hours if reason == REASON_SILENCE else None,
    }
    return record_admin_alert(
        db,
        category=UNINSTALL_ALERT_CATEGORY,
        severity="warning",
        title=f"Possible app uninstall: {owner_display}",
        message=message,
        resource_type="guard_device",
        resource_id=device.id,
        details=details,
    )


def handle_invalid_push_tokens(
    db: Session,
    tokens: Iterable[str],
    *,
    source: str,
    commit: bool = True,
    now: Optional[datetime] = None,
) -> dict[str, Any]:
    """Clear invalid FCM tokens and create uninstall alerts for their devices."""
    cleaned = sorted(
        {str(token).strip() for token in (tokens or []) if token and str(token).strip()}
    )
    result: dict[str, Any] = {
        "invalid_tokens": len(cleaned),
        "devices_flagged": 0,
        "alerts": 0,
    }
    if not cleaned:
        return result
    devices = (
        db.query(GuardDevice)
        .filter(GuardDevice.fcm_token.in_(cleaned))
        .all()
    )
    result["devices_flagged"] = len(devices)
    for device in devices:
        alert = mark_uninstall_suspected(
            db,
            device,
            reason=REASON_FCM_INVALID,
            source=source,
            now=now,
        )
        if alert is not None:
            result["alerts"] += 1
    if commit and devices:
        db.commit()
    return result


def scan_silent_devices(
    db: Session,
    *,
    now: Optional[datetime] = None,
    silence_hours: Optional[int] = None,
    commit: bool = True,
) -> dict[str, Any]:
    """Flag devices whose telemetry has been silent beyond the threshold."""
    settings = get_settings()
    now = _as_utc(now) or _utcnow()
    hours = (
        max(1, int(silence_hours))
        if silence_hours is not None
        else max(1, int(settings.uninstall_silence_hours))
    )
    threshold = now - timedelta(hours=hours)
    devices = (
        db.query(GuardDevice)
        .join(User, User.id == GuardDevice.user_id)
        .filter(
            User.deleted_at.is_(None),
            GuardDevice.uninstall_suspected_at.is_(None),
            GuardDevice.last_seen_at.isnot(None),
            GuardDevice.last_seen_at < threshold,
        )
        .order_by(GuardDevice.last_seen_at.asc())
        .limit(100)
        .all()
    )
    alerts = 0
    for device in devices:
        alert = mark_uninstall_suspected(
            db,
            device,
            reason=REASON_SILENCE,
            source="silence_scan",
            now=now,
            silence_hours=hours,
        )
        if alert is not None:
            alerts += 1
    if commit and devices:
        db.commit()
    return {"checked": len(devices), "alerts": alerts, "silence_hours": hours}


def _app_config_datetime(db: Session, key: str) -> Optional[datetime]:
    row = db.get(AppConfig, key)
    if row is None:
        return None
    raw = row.value_json
    value = raw.get("value") if isinstance(raw, dict) else raw
    if not isinstance(value, str) or not value.strip():
        return None
    try:
        parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError:
        return None
    return _as_utc(parsed)


def _set_app_config_datetime(db: Session, key: str, value: datetime) -> None:
    row = db.get(AppConfig, key)
    payload = {"value": _as_utc(value).isoformat()}
    if row is None:
        db.add(AppConfig(key=key, value_json=payload))
    else:
        row.value_json = payload


def run_presence_check(
    db: Session,
    *,
    now: Optional[datetime] = None,
    force: bool = False,
    commit: bool = True,
) -> dict[str, Any]:
    """Ask FCM to validate device tokens without showing a notification."""
    settings = get_settings()
    now = _as_utc(now) or _utcnow()
    base = {
        "ran": False,
        "devices": 0,
        "sent": 0,
        "failed": 0,
        "invalid_tokens": 0,
        "alerts": 0,
        "skipped": 0,
    }
    if not push_service.is_configured():
        return {**base, "reason": "fcm_not_configured"}
    interval_hours = max(1, int(settings.uninstall_presence_check_hours))
    last_run = _app_config_datetime(db, PRESENCE_LAST_RUN_KEY)
    if (
        not force
        and last_run is not None
        and (now - last_run) < timedelta(hours=interval_hours)
    ):
        return {**base, "reason": "not_due", "last_run_at": _iso(last_run)}

    rows = (
        db.query(GuardDevice.fcm_token)
        .join(User, User.id == GuardDevice.user_id)
        .filter(
            User.deleted_at.is_(None),
            GuardDevice.fcm_token.isnot(None),
            GuardDevice.uninstall_suspected_at.is_(None),
        )
        .all()
    )
    tokens = sorted({(token or "").strip() for (token,) in rows if (token or "").strip()})
    result = push_service.send_to_tokens(
        tokens,
        data={"type": PRESENCE_MESSAGE_TYPE},
        high_priority=False,
    )
    invalid_tokens = result.invalid_tokens
    handled = handle_invalid_push_tokens(
        db,
        invalid_tokens,
        source=PRESENCE_MESSAGE_TYPE,
        commit=False,
        now=now,
    )
    if result.get("reason") not in {"fcm_not_configured", "fcm_credentials_error"}:
        _set_app_config_datetime(db, PRESENCE_LAST_RUN_KEY, now)
    if commit:
        db.commit()
    return {
        "ran": True,
        "devices": len(tokens),
        "sent": result.sent,
        "failed": result.failed,
        "invalid_tokens": len(invalid_tokens),
        "alerts": handled["alerts"],
        "skipped": int(result.get("skipped", 0)),
        "reason": result.get("reason"),
    }


def run_uninstall_watch_cycle(
    db: Session,
    *,
    now: Optional[datetime] = None,
    allow_silence: bool = True,
    force_presence: bool = False,
    commit: bool = True,
) -> dict[str, Any]:
    presence = run_presence_check(
        db,
        now=now,
        force=force_presence,
        commit=False,
    )
    silence = (
        scan_silent_devices(db, now=now, commit=False)
        if allow_silence
        else {"checked": 0, "alerts": 0, "skipped": True}
    )
    if commit:
        db.commit()
    return {"presence": presence, "silence": silence}


class UninstallWatchEngine:
    """Background loop that detects invalid FCM tokens and silent devices."""

    def __init__(self) -> None:
        self._task: Optional[asyncio.Task[None]] = None

    @property
    def running(self) -> bool:
        return self._task is not None and not self._task.done()

    async def start(self) -> None:
        if self.running:
            return
        self._task = asyncio.create_task(self._run(), name="guardian-uninstall-watch")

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
        settings = get_settings()
        if settings.database_url.startswith("sqlite"):
            return
        interval = max(60, int(settings.uninstall_watch_tick_seconds))
        grace = max(0, min(int(settings.uninstall_watch_startup_grace_seconds), 6 * 3600))
        started = time.monotonic()
        while True:
            try:
                db = SessionLocal()
                try:
                    allow_silence = (time.monotonic() - started) >= grace
                    outcome = run_uninstall_watch_cycle(db, allow_silence=allow_silence)
                    alerts = outcome["presence"].get("alerts", 0) + outcome["silence"].get(
                        "alerts", 0
                    )
                    if alerts:
                        logger.info(
                            "Uninstall watch flagged %s device(s): presence=%s silence=%s",
                            alerts,
                            outcome["presence"],
                            outcome["silence"],
                        )
                finally:
                    db.close()
            except asyncio.CancelledError:
                raise
            except Exception:  # noqa: BLE001 - loop must survive bad ticks
                logger.exception("Uninstall watch tick failed")
            try:
                await asyncio.sleep(interval)
            except asyncio.CancelledError:
                raise


uninstall_watch_engine = UninstallWatchEngine()

from __future__ import annotations

import logging
from datetime import datetime, timezone
from typing import Any

from sqlalchemy.orm import Session

from app.models.entities import AppRelease, GuardDevice
from app.services import push as push_service
from app.services.admin_alerts import record_admin_alert

logger = logging.getLogger(__name__)


def is_force_update(release: AppRelease) -> bool:
    return (release.min_supported_version_code or 1) >= release.version_code


def notification_copy(release: AppRelease) -> tuple[str, str]:
    if is_force_update(release):
        title = f"Guardian AI {release.version_name} required update / আপডেট প্রয়োজন"
        body = (
            f"Guardian AI {release.version_name} must be installed to continue. "
            "Tap to update now. / চালিয়ে যেতে এখনই আপডেট করুন।"
        )
    else:
        title = f"Guardian AI {release.version_name} update available / নতুন আপডেট"
        body = (
            f"Guardian AI {release.version_name} is available. "
            "Tap to update. / নতুন আপডেট পেতে ট্যাপ করুন।"
        )
    first_note = (release.release_notes or "").strip().splitlines()
    note = first_note[0].strip() if first_note else ""
    if note:
        body = f"{note[:200]}\n{body}"
    return title[:160], body[:1900]


def device_push_tokens(db: Session) -> list[str]:
    rows = (
        db.query(GuardDevice.fcm_token)
        .filter(GuardDevice.fcm_token.isnot(None))
        .all()
    )
    return sorted(
        {(token or "").strip() for (token,) in rows if (token or "").strip()}
    )


def send_release_update_push(db: Session, release: AppRelease) -> dict[str, Any]:
    tokens = device_push_tokens(db)
    title, body = notification_copy(release)
    result = push_service.send_to_tokens(
        tokens,
        title=title,
        body=body,
        data={
            "type": "app_update",
            "version_code": str(release.version_code),
            "version_name": release.version_name,
            "apk_url": release.apk_url,
            "min_supported_version_code": str(release.min_supported_version_code or 1),
            "force_update": "true" if is_force_update(release) else "false",
        },
        high_priority=True,
    )
    invalid_tokens = result.invalid_tokens
    if invalid_tokens:
        db.query(GuardDevice).filter(GuardDevice.fcm_token.in_(invalid_tokens)).update(
            {GuardDevice.fcm_token: None},
            synchronize_session=False,
        )
        db.commit()
    stats: dict[str, Any] = {
        "devices": len(tokens),
        "sent": result.sent,
        "failed": result.failed,
        "skipped": int(result.get("skipped", 0)),
        "invalid_tokens": len(invalid_tokens),
        "fcm_configured": push_service.is_configured(),
    }
    if result.get("reason"):
        stats["reason"] = result.get("reason")
    if stats["failed"] > 0 or stats.get("reason") == "fcm_credentials_error":
        reason_text = (
            "FCM service account credentials are invalid or unavailable."
            if stats.get("reason") == "fcm_credentials_error"
            else f"{stats['failed']} of {stats['devices']} device token(s) rejected the push."
        )
        record_admin_alert(
            db,
            category="push",
            severity="warning" if stats["sent"] > 0 else "error",
            title=f"Update push failed: Guardian AI {release.version_name}",
            message=(
                f"Could not deliver the update push announcement for "
                f"Guardian AI {release.version_name}: {reason_text}"
            ),
            resource_type="app_release",
            resource_id=release.id,
            details={
                **stats,
                "version_code": release.version_code,
                "version_name": release.version_name,
            },
        )
        db.commit()
    logger.info(
        "Release %s (code %s) update push across %s device token(s): "
        "sent=%s failed=%s skipped=%s invalid=%s",
        release.version_name,
        release.version_code,
        len(tokens),
        stats["sent"],
        stats["failed"],
        stats["skipped"],
        stats["invalid_tokens"],
    )
    return stats


def broadcast_pending_update_pushes(db: Session) -> list[dict[str, Any]]:
    """Send the update push for each pending active release exactly once.

    The pending flag is cleared before delivery so a partially failed send is
    not retried on every boot. While FCM is not configured the flag stays set
    so the announcement goes out once credentials exist.
    """
    pending = (
        db.query(AppRelease)
        .filter(AppRelease.push_pending.is_(True), AppRelease.is_active.is_(True))
        .order_by(AppRelease.version_code.desc())
        .all()
    )
    results: list[dict[str, Any]] = []
    for release in pending:
        if not push_service.is_configured():
            logger.warning(
                "Update push for release %s (code %s) is pending but FCM is not "
                "configured; keeping it queued.",
                release.version_name,
                release.version_code,
            )
            record_admin_alert(
                db,
                category="push",
                severity="warning",
                title=f"Update push pending: Guardian AI {release.version_name}",
                message=(
                    f"The update push announcement for Guardian AI "
                    f"{release.version_name} (code {release.version_code}) is queued "
                    "but FCM is not configured. Configure FCM credentials so devices "
                    "receive the update notification."
                ),
                resource_type="app_release",
                resource_id=release.id,
                details={
                    "version_code": release.version_code,
                    "version_name": release.version_name,
                    "reason": "fcm_not_configured",
                },
                dedupe_minutes=60,
                commit=True,
            )
            continue
        release.push_pending = False
        release.push_announced_at = datetime.now(timezone.utc)
        db.commit()
        db.refresh(release)
        try:
            stats = send_release_update_push(db, release)
        except Exception as exc:  # noqa: BLE001 - one failed release must not block others
            logger.warning(
                "Update push for release %s (code %s) failed",
                release.version_name,
                release.version_code,
                exc_info=True,
            )
            record_admin_alert(
                db,
                category="push",
                severity="error",
                title=f"Update push failed: Guardian AI {release.version_name}",
                message=(
                    f"The update push announcement for Guardian AI "
                    f"{release.version_name} (code {release.version_code}) crashed. "
                    f"{type(exc).__name__}: {str(exc)[:200]}"
                ),
                resource_type="app_release",
                resource_id=release.id,
                details={
                    "version_code": release.version_code,
                    "version_name": release.version_name,
                    "reason": "send_error",
                    "error_type": type(exc).__name__,
                },
                commit=True,
            )
            stats = {
                "devices": 0,
                "sent": 0,
                "failed": 0,
                "skipped": 0,
                "invalid_tokens": 0,
                "fcm_configured": True,
                "reason": "send_error",
            }
        results.append(
            {
                "version_code": release.version_code,
                "version_name": release.version_name,
                **stats,
            }
        )
    return results

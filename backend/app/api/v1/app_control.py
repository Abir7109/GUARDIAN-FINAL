from __future__ import annotations

from datetime import datetime, timedelta, timezone

from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.core.security import get_current_user
from app.models.entities import (
    AppActivityEvent,
    AppConfig,
    AppRelease,
    GuardDevice,
    Notification,
    User,
)
from app.schemas.dto import (
    AppActivityBatchRequest,
    PushTokenRequest,
)
from app.services.audit import record_audit

router = APIRouter(tags=["App control"])

DEFAULT_APP_CONFIG: dict[str, object] = {
    "admin_messages_enabled": True,
    "photo_capture_default": True,
    "command_poll_minutes": 15,
    "maintenance_banner": "",
    "force_update_message": "A required Guardian AI update is available. Install it to continue.",
}
PUBLIC_CONFIG_KEYS = tuple(DEFAULT_APP_CONFIG.keys())
ALLOWED_ACTIVITY_TYPES = {
    "app_open",
    "session_end",
    "screen_view",
    "feature_used",
    "login",
    "logout",
    "notification_open",
}
MAX_ACTIVITY_METADATA_KEYS = 20
MAX_ACTIVITY_METADATA_VALUE = 500


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _as_utc(value: datetime | None) -> datetime | None:
    if value is None:
        return None
    return value if value.tzinfo else value.replace(tzinfo=timezone.utc)


def _iso(value: datetime | None) -> str | None:
    aware = _as_utc(value)
    return aware.isoformat() if aware else None


def _claim_device(db: Session, user: User, fingerprint: str) -> GuardDevice:
    device = (
        db.query(GuardDevice)
        .filter(GuardDevice.device_fingerprint == fingerprint)
        .first()
    )
    if device is None:
        device = GuardDevice(
            user_id=user.id,
            device_fingerprint=fingerprint,
            label="Android device",
            last_seen_at=_utcnow(),
        )
        db.add(device)
        db.flush()
        return device
    if device.user_id != user.id:
        prior_user_id = device.user_id
        device.user_id = user.id
        record_audit(
            db,
            actor_user_id=user.id,
            actor_role=user.role,
            action="guard.device_reclaimed",
            resource_type="guard_device",
            resource_id=device.id,
            details={
                "device_fingerprint": device.device_fingerprint,
                "previous_user_id": prior_user_id,
            },
        )
    return device


def _public_config(db: Session) -> dict[str, object]:
    merged = dict(DEFAULT_APP_CONFIG)
    for row in db.query(AppConfig).all():
        if row.key in DEFAULT_APP_CONFIG:
            merged[row.key] = row.value_json.get("value") if isinstance(row.value_json, dict) else row.value_json
    return merged


def _sanitize_metadata(raw: dict) -> dict[str, str]:
    cleaned: dict[str, str] = {}
    for key, value in list(raw.items())[:MAX_ACTIVITY_METADATA_KEYS]:
        cleaned[str(key)[:60]] = str(value)[:MAX_ACTIVITY_METADATA_VALUE]
    return cleaned


@router.get("/app/version")
def app_version(
    platform: str = Query(default="android", max_length=16),
    version_code: int = Query(default=0, ge=0),
    db: Session = Depends(get_db),
):
    latest = (
        db.query(AppRelease)
        .filter(AppRelease.platform == platform, AppRelease.is_active.is_(True))
        .order_by(AppRelease.version_code.desc())
        .first()
    )
    if latest is None:
        return {
            "platform": platform,
            "update_available": False,
            "force_update": False,
            "latest": None,
        }
    min_supported = max(1, latest.min_supported_version_code or 1)
    update_available = version_code < latest.version_code
    force_update = version_code < min_supported
    return {
        "platform": platform,
        "current_version_code": version_code,
        "update_available": update_available,
        "force_update": force_update,
        "min_supported_version_code": min_supported,
        "latest": {
            "version_code": latest.version_code,
            "version_name": latest.version_name,
            "apk_url": latest.apk_url,
            "sha256": latest.sha256,
            "size_bytes": latest.size_bytes,
            "release_notes": latest.release_notes or "",
            "published_at": _iso(latest.published_at),
        },
        "message": _public_config(db).get("force_update_message"),
    }


@router.get("/app/config")
def app_config(db: Session = Depends(get_db)):
    values = _public_config(db)
    return {key: values.get(key) for key in PUBLIC_CONFIG_KEYS}


@router.post("/guard/push-token")
def register_push_token(
    body: PushTokenRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    fingerprint = body.device_fingerprint.strip()
    token = body.fcm_token.strip()
    device = _claim_device(db, user, fingerprint)
    db.query(GuardDevice).filter(
        GuardDevice.fcm_token == token,
        GuardDevice.id != device.id,
    ).update(
        {GuardDevice.fcm_token: None, GuardDevice.push_token_updated_at: _utcnow()},
        synchronize_session=False,
    )
    device.fcm_token = token
    device.push_token_updated_at = _utcnow()
    record_audit(
        db,
        actor_user_id=user.id,
        actor_role=user.role,
        action="guard.push_token_registered",
        resource_type="guard_device",
        resource_id=device.id,
        details={"device_fingerprint": fingerprint},
    )
    db.commit()
    return {"device_id": device.id, "status": "registered"}


@router.delete("/guard/push-token")
def clear_push_token(
    device_fingerprint: str = Query(min_length=8, max_length=96),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    device = (
        db.query(GuardDevice)
        .filter(
            GuardDevice.device_fingerprint == device_fingerprint.strip(),
            GuardDevice.user_id == user.id,
        )
        .first()
    )
    if device is None:
        return {"status": "not_registered"}
    device.fcm_token = None
    device.push_token_updated_at = _utcnow()
    db.commit()
    return {"status": "cleared", "device_id": device.id}


@router.get("/notifications")
def list_notifications(
    limit: int = Query(default=50, ge=1, le=200),
    unread_only: bool = Query(default=False),
    after: datetime | None = Query(default=None),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    query = db.query(Notification).filter(
        Notification.user_id == user.id,
        Notification.deleted_by_user_at.is_(None),
        Notification.revoked_at.is_(None),
    )
    if unread_only:
        query = query.filter(Notification.is_read.is_(False))
    aware_after = _as_utc(after)
    if aware_after is not None:
        query = query.filter(Notification.created_at > aware_after)
    rows = query.order_by(Notification.created_at.desc()).limit(limit).all()
    return {
        "notifications": [
            {
                "id": row.id,
                "title": row.title,
                "body": row.body,
                "kind": row.kind,
                "data": row.data_json or {},
                "is_read": row.is_read,
                "target_device_id": row.target_device_id,
                "batch_id": row.batch_id or row.id,
                "sent_at": _iso(row.sent_at),
                "created_at": _iso(row.created_at),
            }
            for row in rows
        ],
        "server_time": _utcnow().isoformat(),
    }


@router.post("/notifications/{notification_id}/read")
def mark_notification_read(
    notification_id: str,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    row = (
        db.query(Notification)
        .filter(
            Notification.id == notification_id,
            Notification.user_id == user.id,
            Notification.deleted_by_user_at.is_(None),
            Notification.revoked_at.is_(None),
        )
        .first()
    )
    if row is None:
        raise HTTPException(status_code=404, detail="Notification not found")
    row.is_read = True
    db.commit()
    return {"id": row.id, "is_read": True}


@router.delete("/notifications/{notification_id}")
def delete_notification(
    notification_id: str,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    row = (
        db.query(Notification)
        .filter(
            Notification.id == notification_id,
            Notification.user_id == user.id,
            Notification.deleted_by_user_at.is_(None),
        )
        .first()
    )
    if row is None:
        raise HTTPException(status_code=404, detail="Notification not found")
    row.deleted_by_user_at = _utcnow()
    if row.is_read is False:
        row.is_read = True
    record_audit(
        db,
        actor_user_id=user.id,
        actor_role=user.role,
        action="notification.deleted_by_user",
        resource_type="notification",
        resource_id=row.id,
        details={"batch_id": row.batch_id or row.id, "kind": row.kind},
    )
    db.commit()
    return {
        "id": row.id,
        "deleted": True,
        "batch_id": row.batch_id or row.id,
    }


@router.post("/notifications/read-all")
def mark_all_notifications_read(
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    updated = (
        db.query(Notification)
        .filter(
            Notification.user_id == user.id,
            Notification.is_read.is_(False),
            Notification.deleted_by_user_at.is_(None),
            Notification.revoked_at.is_(None),
        )
        .update({Notification.is_read: True}, synchronize_session=False)
    )
    db.commit()
    return {"updated": int(updated or 0)}


@router.post("/app/activity")
def ingest_app_activity(
    body: AppActivityBatchRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    if not body.events:
        return {"accepted": 0, "duplicates": 0, "rejected": 0}

    client_ids = [event.client_event_id for event in body.events]
    existing = {
        row[0]
        for row in db.query(AppActivityEvent.client_event_id)
        .filter(
            AppActivityEvent.user_id == user.id,
            AppActivityEvent.client_event_id.in_(client_ids),
        )
        .all()
    }
    accepted = 0
    duplicates = 0
    rejected = 0
    seen: set[str] = set()
    for event in body.events:
        if event.event_type not in ALLOWED_ACTIVITY_TYPES:
            rejected += 1
            continue
        if event.client_event_id in existing or event.client_event_id in seen:
            duplicates += 1
            continue
        seen.add(event.client_event_id)
        db.add(
            AppActivityEvent(
                user_id=user.id,
                device_fingerprint=(body.device_fingerprint or "").strip()[:96] or None,
                event_type=event.event_type,
                screen=(event.screen or "").strip()[:80] or None,
                duration_seconds=event.duration_seconds,
                metadata_json=_sanitize_metadata(event.metadata),
                client_event_id=event.client_event_id[:64],
                occurred_at=_as_utc(event.occurred_at) or _utcnow(),
            )
        )
        accepted += 1
    db.commit()
    return {"accepted": accepted, "duplicates": duplicates, "rejected": rejected}


def usage_window_start(days: int) -> datetime:
    return _utcnow() - timedelta(days=max(1, min(days, 90)))

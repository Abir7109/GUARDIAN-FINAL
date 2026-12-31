from __future__ import annotations

import hashlib
import logging
import secrets
from datetime import datetime, timedelta, timezone
from typing import Any, Optional
from uuid import uuid4

from sqlalchemy import or_
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.models.entities import (
    GuardCaptureMedia,
    GuardCaptureSession,
    GuardDevice,
    GuardEvent,
    Incident,
    User,
)
from app.services.admin_alerts import record_admin_alert
from app.services.emergency_contact import notify_contacts_about_shutdown, owner_display_name

logger = logging.getLogger(__name__)

SHUTDOWN_ALERT_EVENT = "shutdown_alert"
SHUTDOWN_DETECTED_EVENT = "shutdown_detected"
SHUTDOWN_EVENT_TYPES = (SHUTDOWN_ALERT_EVENT, SHUTDOWN_DETECTED_EVENT)
SHUTDOWN_ALERT_CATEGORY = "guard_shutdown"
CAPTURE_LINK_TTL = timedelta(hours=24)
ACTIVE_INCIDENT_STATUSES: set[str] = {
    "active",
    "submitted_for_review",
    "under_review",
    "additional_info_requested",
}
ACTIVE_INCIDENT_LOOKBACK = timedelta(hours=24)


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _as_utc(value: Optional[datetime]) -> Optional[datetime]:
    if value is None:
        return None
    return value if value.tzinfo else value.replace(tzinfo=timezone.utc)


def _iso(value: Optional[datetime]) -> Optional[str]:
    aware = _as_utc(value)
    return aware.isoformat() if aware else None


def maps_link(latitude: Optional[float], longitude: Optional[float]) -> str:
    if latitude is None or longitude is None:
        return ""
    return f"https://maps.google.com/?q={latitude:.6f},{longitude:.6f}"


def public_media_urls(
    base_url: str, session: GuardCaptureSession, media: GuardCaptureMedia
) -> tuple[str, str]:
    root = (base_url or "").rstrip("/")
    view_url = f"{root}/api/v1/guard/media/{session.view_token}"
    photo_url = f"{view_url}/{media.id}"
    return view_url, photo_url


def _preferred_media(session: GuardCaptureSession) -> Optional[GuardCaptureMedia]:
    items = list(session.media or [])
    if not items:
        return None
    items.sort(
        key=lambda item: (
            item.camera != "front",
            -(item.created_at.timestamp() if item.created_at else 0.0),
        )
    )
    return items[0]


def latest_capture_for(
    db: Session,
    *,
    device_id: Optional[str] = None,
    incident_id: Optional[str] = None,
    now: Optional[datetime] = None,
) -> tuple[Optional[GuardCaptureSession], Optional[GuardCaptureMedia]]:
    """Return the newest unexpired capture (preferring front camera) for a device/incident."""
    now = _as_utc(now) or _utcnow()
    if not device_id and not incident_id:
        return None, None
    query = db.query(GuardCaptureSession).filter(GuardCaptureSession.expires_at > now)
    if device_id and incident_id:
        query = query.filter(
            or_(
                GuardCaptureSession.device_id == device_id,
                GuardCaptureSession.incident_id == incident_id,
            )
        )
    elif device_id:
        query = query.filter(GuardCaptureSession.device_id == device_id)
    else:
        query = query.filter(GuardCaptureSession.incident_id == incident_id)
    sessions = query.order_by(GuardCaptureSession.created_at.desc()).limit(20).all()
    sessions.sort(
        key=lambda session: (
            0 if incident_id and session.incident_id == incident_id else 1,
            -(session.created_at.timestamp() if session.created_at else 0.0),
        )
    )
    for session in sessions:
        media = _preferred_media(session)
        if media is not None:
            return session, media
    return None, None


def _active_incident(db: Session, device: GuardDevice, now: datetime) -> Optional[Incident]:
    recent_events = (
        db.query(GuardEvent.incident_id)
        .filter(
            GuardEvent.device_id == device.id,
            GuardEvent.incident_id.isnot(None),
            GuardEvent.occurred_at >= now - ACTIVE_INCIDENT_LOOKBACK,
        )
        .order_by(GuardEvent.occurred_at.desc())
        .limit(40)
        .all()
    )
    seen: set[str] = set()
    for (incident_id,) in recent_events:
        if not incident_id or incident_id in seen:
            continue
        seen.add(incident_id)
        incident = db.get(Incident, incident_id)
        if (
            incident is not None
            and incident.deleted_at is None
            and incident.status in ACTIVE_INCIDENT_STATUSES
        ):
            return incident
    return None


def store_shutdown_capture(
    db: Session,
    *,
    user_id: str,
    device_id: Optional[str],
    incident_id: Optional[str],
    data: bytes,
    camera: str = "front",
    captured_at: Optional[datetime] = None,
    now: Optional[datetime] = None,
) -> GuardCaptureSession:
    now = _as_utc(now) or _utcnow()
    for old_session in (
        db.query(GuardCaptureSession)
        .filter(GuardCaptureSession.expires_at <= now)
        .limit(20)
        .all()
    ):
        db.delete(old_session)
    session = GuardCaptureSession(
        user_id=user_id,
        device_id=device_id,
        incident_id=incident_id,
        view_token=secrets.token_urlsafe(32),
        expires_at=now + CAPTURE_LINK_TTL,
    )
    db.add(session)
    session.media.append(
        GuardCaptureMedia(
            camera=camera if camera in {"front", "rear"} else "front",
            mime_type="image/jpeg",
            size_bytes=len(data),
            sha256=hashlib.sha256(data).hexdigest(),
            captured_at=_as_utc(captured_at) or now,
            data=data,
        )
    )
    return session


async def dispatch_shutdown_alert(
    db: Session,
    device: GuardDevice,
    *,
    detected_by: str,
    action: str = "",
    lockdown_active: bool = False,
    latitude: Optional[float] = None,
    longitude: Optional[float] = None,
    accuracy_meters: Optional[float] = None,
    location_at: Optional[datetime] = None,
    photo_bytes: Optional[bytes] = None,
    photo_camera: str = "front",
    photo_captured_at: Optional[datetime] = None,
    request_base_url: str = "",
    now: Optional[datetime] = None,
) -> dict[str, Any]:
    """Record a forced-shutdown event, alert admins, and SMS consented contacts."""
    now = _as_utc(now) or _utcnow()
    incident = _active_incident(db, device, now)
    owner = db.get(User, device.user_id)
    label = (device.label or "Android device").strip() or "Android device"
    owner_name = owner_display_name(owner)
    owner_email = owner.email if owner is not None else None
    owner_phone = owner.phone if owner is not None else None
    owner_display = owner_name or owner_email or "Unknown user"

    capture_session: Optional[GuardCaptureSession] = None
    if photo_bytes:
        capture_session = store_shutdown_capture(
            db,
            user_id=device.user_id,
            device_id=device.id,
            incident_id=incident.id if incident is not None else None,
            data=photo_bytes,
            camera=photo_camera,
            captured_at=photo_captured_at,
            now=now,
        )
        db.flush()

    base_url = (get_settings().public_base_url or request_base_url or "").rstrip("/")
    view_url: Optional[str] = None
    photo_url: Optional[str] = None
    stored_media: Optional[GuardCaptureMedia] = None
    if capture_session is not None:
        stored_media = _preferred_media(capture_session)
        if stored_media is not None:
            view_url, photo_url = public_media_urls(base_url, capture_session, stored_media)
            if not base_url:
                view_url = f"/api/v1/guard/media/{capture_session.view_token}"
                photo_url = f"{view_url}/{stored_media.id}"

    event_type = (
        SHUTDOWN_ALERT_EVENT if detected_by == "device_shutdown" else SHUTDOWN_DETECTED_EVENT
    )
    effective_lockdown = bool(lockdown_active or device.lockdown_active)
    if detected_by == "device_shutdown":
        source = "power"
        note = f"Device shut down while Guard was armed ({action or 'shutdown'})"
    else:
        source = "presence"
        note = "Device stopped reporting presence while Guard was armed (forced power-off suspected)"
    severity = "critical" if effective_lockdown else "warning"
    maps_url = maps_link(latitude, longitude)

    metadata: dict[str, Any] = {
        "action": action[:64] if action else "",
        "detected_by": detected_by,
        "lockdown_active": effective_lockdown,
        "app_version": device.app_version,
        "photo_stored": stored_media is not None,
        "photo_captured_at": _iso(photo_captured_at),
        "view_url": view_url or "",
        "photo_url": photo_url or "",
        "maps_url": maps_url,
    }
    event = GuardEvent(
        device_id=device.id,
        user_id=device.user_id,
        incident_id=incident.id if incident is not None else None,
        client_event_id=f"shutdown-{uuid4().hex}",
        event_type=event_type,
        severity=severity,
        source=source,
        note=note,
        latitude=latitude,
        longitude=longitude,
        metadata_json=metadata,
        occurred_at=now,
        created_at=now,
    )
    db.add(event)
    db.flush()

    sms_summary = await notify_contacts_about_shutdown(
        db,
        device,
        maps_url=maps_url,
        photo_url=photo_url or "",
        view_url=view_url or "",
        event_id=event.id,
        detected_by=detected_by,
        action=action[:64] if action else "",
    )

    location_text = f" Last known location: {maps_url}." if maps_url else " Last known location is not available."
    photo_text = (
        f" Intruder photo: {photo_url}." if photo_url else " No intruder photo is available."
    )
    if detected_by == "device_shutdown":
        message = (
            f"{owner_display} ({owner_email or 'no email'}; {owner_phone or 'no phone'}) - "
            f"device {label} (app {device.app_version or 'unknown'}) reported a shutdown "
            "while Guard protection was armed."
        )
    else:
        message = (
            f"{owner_display} ({owner_email or 'no email'}; {owner_phone or 'no phone'}) - "
            f"device {label} (app {device.app_version or 'unknown'}) stopped sending Guard "
            "presence pings while armed; a forced power-off is suspected."
        )
    message += location_text + photo_text
    details = {
        "device_id": device.id,
        "user_id": device.user_id,
        "device_label": label,
        "user_name": owner_name or owner_email,
        "user_email": owner_email,
        "user_phone": owner_phone,
        "event_id": event.id,
        "event_type": event_type,
        "detected_by": detected_by,
        "action": action[:64] if action else "",
        "lockdown_active": effective_lockdown,
        "incident_id": incident.id if incident is not None else None,
        "latitude": latitude,
        "longitude": longitude,
        "accuracy_meters": accuracy_meters,
        "location_at": _iso(location_at),
        "maps_url": maps_url,
        "photo_url": photo_url or "",
        "view_url": view_url or "",
        "photo_captured_at": _iso(photo_captured_at),
        "photo_stored": stored_media is not None,
        "app_version": device.app_version,
        "last_seen_at": _iso(device.last_seen_at),
        "sms_sent": sms_summary.get("sent", 0),
        "sms_failed": sms_summary.get("failed", 0),
        "sms_contacts": sms_summary.get("contacts", 0),
    }
    alert = record_admin_alert(
        db,
        category=SHUTDOWN_ALERT_CATEGORY,
        severity="error",
        title=f"Forced shutdown while Guard was ON: {label}",
        message=message,
        resource_type="guard_device",
        resource_id=device.id,
        details=details,
        dedupe_minutes=0,
    )
    db.commit()
    logger.info(
        "Shutdown alert for device %s (by=%s): event=%s alert=%s sms=%s/%s",
        device.id,
        detected_by,
        event.id,
        alert.id if alert is not None else None,
        sms_summary.get("sent", 0),
        sms_summary.get("contacts", 0),
    )
    return {
        "event_id": event.id,
        "event_type": event_type,
        "alert_id": alert.id if alert is not None else None,
        "incident_id": incident.id if incident is not None else None,
        "photo_stored": stored_media is not None,
        "photo_url": photo_url,
        "view_url": view_url,
        "photo_captured_at": _iso(photo_captured_at),
        "maps_url": maps_url,
        "sms": sms_summary,
    }

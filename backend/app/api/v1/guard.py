from __future__ import annotations

import hashlib
import html
import secrets
from datetime import datetime, timedelta, timezone

from fastapi import (
    APIRouter,
    Depends,
    File,
    Form,
    HTTPException,
    Query,
    Request,
    Response,
    UploadFile,
)
from fastapi.responses import HTMLResponse
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.database import get_db
from app.core.security import get_current_user
from app.models.entities import (
    GuardCaptureMedia,
    GuardCaptureSession,
    GuardCommand,
    GuardDevice,
    GuardEvent,
    Incident,
    User,
)
from app.schemas.dto import (
    GuardCommandAckRequest,
    GuardEventBatchRequest,
    GuardHeartbeatRequest,
    GuardLocationPingRequest,
    GuardPresenceRequest,
)
from app.services.admin_alerts import record_admin_alert
from app.services.guard_devices import (
    clear_guard_device_location,
    get_or_register_owned_guard_device,
    get_owned_guard_device,
    has_location_consent,
)
from app.services.shutdown_alerts import SHUTDOWN_EVENT_TYPES, dispatch_shutdown_alert
from app.services.uninstall_watch import clear_uninstall_suspicion

router = APIRouter(prefix="/guard", tags=["Guard Device Telemetry"])

_CAPTURE_MAX_BYTES = 2 * 1024 * 1024
_CAPTURE_LINK_TTL = timedelta(hours=24)


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _as_utc(value: datetime) -> datetime:
    return value if value.tzinfo is not None else value.replace(tzinfo=timezone.utc)


def _record_lockdown_transition(
    db: Session,
    device: GuardDevice,
    was_lockdown: bool,
    is_lockdown: bool,
) -> None:
    if bool(was_lockdown) == bool(is_lockdown):
        return
    label = (device.label or "Guard device").strip()
    if is_lockdown:
        record_admin_alert(
            db,
            category="lockdown",
            severity="critical",
            title="Lockdown confirmed on Guard device",
            message=(
                f"{label} reported that lockdown is active. "
                "Review the device, location, and emergency contacts now."
            ),
            resource_type="guard_device",
            resource_id=device.id,
            details={
                "status": "confirmed",
                "device_id": device.id,
                "user_id": device.user_id,
                "device_label": label,
            },
        )
    else:
        record_admin_alert(
            db,
            category="lockdown",
            severity="warning",
            title="Lockdown ended on Guard device",
            message=f"{label} reported that lockdown is no longer active.",
            resource_type="guard_device",
            resource_id=device.id,
            details={
                "status": "ended",
                "device_id": device.id,
                "user_id": device.user_id,
                "device_label": label,
            },
        )


def _parse_captured_at(raw: str) -> datetime | None:
    text = (raw or "").strip()
    if not text:
        return None
    try:
        parsed = datetime.fromisoformat(text.replace("Z", "+00:00"))
    except ValueError:
        return None
    return _as_utc(parsed)


def _read_capture_upload(upload: UploadFile, camera: str) -> tuple[bytes, str, int]:
    data = upload.file.read(_CAPTURE_MAX_BYTES + 1)
    if not data:
        raise HTTPException(status_code=400, detail=f"{camera} photo is empty")
    if len(data) > _CAPTURE_MAX_BYTES:
        raise HTTPException(status_code=413, detail=f"{camera} photo exceeds the 2 MB limit")
    if not data.startswith(b"\xff\xd8\xff"):
        raise HTTPException(status_code=415, detail=f"{camera} photo must be a JPEG image")
    return data, hashlib.sha256(data).hexdigest(), len(data)


def _apply_location(
    device: GuardDevice,
    *,
    latitude: float,
    longitude: float,
    accuracy_meters: float | None,
    source: str,
    captured_at: datetime | None = None,
) -> None:
    device.last_latitude = latitude
    device.last_longitude = longitude
    device.last_location_accuracy = accuracy_meters
    device.last_location_at = captured_at or _utcnow()
    device.last_location_source = source


def _device_for_user(db: Session, user: User, fingerprint: str) -> GuardDevice:
    return get_owned_guard_device(db, user, fingerprint)


def _device_for_user_or_register(db: Session, user: User, fingerprint: str) -> GuardDevice:
    return get_or_register_owned_guard_device(
        db,
        user,
        fingerprint,
        label="Android device",
        armed=True,
        protection_service_running=True,
        last_seen_at=_utcnow(),
    )


@router.post("/devices/heartbeat")
def guard_heartbeat(
    body: GuardHeartbeatRequest,
    request: Request,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    now = _utcnow()
    device = _device_for_user_or_register(db, user, body.device_fingerprint)
    clear_uninstall_suspicion(device)
    consent = has_location_consent(db, user.id)

    device.label = body.label
    device.manufacturer = body.manufacturer
    device.brand = body.brand
    device.model = body.model
    device.android_version = body.android_version
    device.app_version = body.app_version
    device.security_patch = body.security_patch
    device.secure_lock = body.secure_lock
    device.device_admin = body.device_admin
    device.accessibility_enabled = body.accessibility_enabled
    device.overlay_enabled = body.overlay_enabled
    device.notification_listener = body.notification_listener
    device.armed = body.armed
    was_lockdown = bool(device.lockdown_active)
    device.lockdown_active = bool(body.lockdown_active)
    _record_lockdown_transition(db, device, was_lockdown, device.lockdown_active)
    device.protection_service_running = body.protection_service_running
    device.sim_state = body.sim_state
    device.battery_percent = body.battery_percent
    device.network_type = body.network_type
    if consent:
        device.location_sharing = body.location_sharing
    else:
        clear_guard_device_location(device)
    device.last_ip = request.client.host if request.client else None
    device.last_seen_at = now
    device.last_heartbeat_at = now
    db.commit()
    db.refresh(device)
    return {
        "device_id": device.id,
        "status": "lockdown_active" if device.lockdown_active else "online",
        "server_time": now.isoformat(),
        "monitoring_only": True,
        "remote_privileged_actions_require_local_pin": False,
        "defense": {
            "power_menu_guard": device.accessibility_enabled,
            "volume_key_shield": device.accessibility_enabled,
            "alarm_ui_volume_shield": True,
        },
    }


@router.post("/devices/presence")
def guard_presence(
    body: GuardPresenceRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    now = _utcnow()
    device = _device_for_user_or_register(db, user, body.device_fingerprint)
    clear_uninstall_suspicion(device)
    was_lockdown = bool(device.lockdown_active)
    device.armed = body.armed
    device.lockdown_active = bool(body.lockdown_active) if body.armed else False
    _record_lockdown_transition(db, device, was_lockdown, device.lockdown_active)
    device.last_seen_at = now
    device.last_heartbeat_at = now
    device.last_presence_at = now
    db.commit()
    return {
        "device_id": device.id,
        "status": "accepted",
        "server_time": now.isoformat(),
    }


def _parse_optional_float(raw: str) -> float | None:
    text = (raw or "").strip()
    if not text:
        return None
    try:
        return float(text)
    except ValueError:
        return None


@router.post("/shutdown-alert")
async def report_guard_shutdown(
    request: Request,
    device_fingerprint: str = Form(...),
    action: str = Form(default=""),
    lockdown_active: str = Form(default="false"),
    latitude: str = Form(default=""),
    longitude: str = Form(default=""),
    accuracy_meters: str = Form(default=""),
    captured_at: str = Form(default=""),
    photo_captured_at: str = Form(default=""),
    photo_camera: str = Form(default="front"),
    photo: UploadFile | None = File(default=None),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    now = _utcnow()
    device = _device_for_user_or_register(db, user, device_fingerprint.strip())
    clear_uninstall_suspicion(device)
    lockdown = (lockdown_active or "").strip().lower() in {"1", "true", "yes"}
    if not (device.armed or device.lockdown_active or lockdown):
        raise HTTPException(status_code=409, detail="Guard is not armed on this device")

    recent = (
        db.query(GuardEvent)
        .filter(
            GuardEvent.device_id == device.id,
            GuardEvent.event_type.in_(SHUTDOWN_EVENT_TYPES),
            GuardEvent.occurred_at >= now - timedelta(minutes=2),
        )
        .order_by(GuardEvent.occurred_at.desc())
        .first()
    )
    device.last_seen_at = now
    device.last_heartbeat_at = now
    if recent is not None:
        db.commit()
        return {
            "status": "duplicate",
            "event_id": recent.id,
            "event_type": recent.event_type,
            "server_time": now.isoformat(),
        }

    consent = has_location_consent(db, user.id)
    lat = _parse_optional_float(latitude)
    lng = _parse_optional_float(longitude)
    accuracy = _parse_optional_float(accuracy_meters)
    location_at = _parse_captured_at(captured_at)
    has_coords = (
        consent
        and lat is not None
        and lng is not None
        and -90.0 <= lat <= 90.0
        and -180.0 <= lng <= 180.0
    )
    if has_coords:
        _apply_location(
            device,
            latitude=lat,
            longitude=lng,
            accuracy_meters=accuracy,
            source="shutdown",
            captured_at=location_at or now,
        )
        device.location_sharing = True

    photo_bytes: bytes | None = None
    if photo is not None:
        try:
            photo_bytes, _, _ = _read_capture_upload(photo, "shutdown")
        except HTTPException:
            photo_bytes = None
    camera = photo_camera.strip().lower()
    if camera not in {"front", "rear"}:
        camera = "front"

    result = await dispatch_shutdown_alert(
        db,
        device,
        detected_by="device_shutdown",
        action=(action or "").strip()[:64],
        lockdown_active=lockdown,
        latitude=lat if has_coords else None,
        longitude=lng if has_coords else None,
        accuracy_meters=accuracy if has_coords else None,
        location_at=location_at if has_coords else None,
        photo_bytes=photo_bytes,
        photo_camera=camera,
        photo_captured_at=_parse_captured_at(photo_captured_at) if photo_bytes else None,
        request_base_url=str(request.base_url),
        now=now,
    )
    sms = result.get("sms") or {}
    return {
        "status": "accepted",
        "event_id": result["event_id"],
        "event_type": result["event_type"],
        "alert_id": result.get("alert_id"),
        "incident_id": result.get("incident_id"),
        "photo_stored": bool(result.get("photo_stored")),
        "photo_url": result.get("photo_url"),
        "sms": {
            "contacts": sms.get("contacts", 0),
            "sent": sms.get("sent", 0),
            "failed": sms.get("failed", 0),
            "skipped": sms.get("skipped", 0),
        },
        "server_time": now.isoformat(),
    }


@router.post("/location")
def upload_guard_location(
    body: GuardLocationPingRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    device = _device_for_user_or_register(db, user, body.device_fingerprint)
    clear_uninstall_suspicion(device)
    if not has_location_consent(db, user.id):
        raise HTTPException(
            status_code=403,
            detail="Location sharing consent is required",
        )
    if body.source == "routine" and not device.armed:
        raise HTTPException(
            status_code=409,
            detail="Routine location sharing requires Guard to be armed",
        )
    now = _utcnow()
    _apply_location(
        device,
        latitude=body.latitude,
        longitude=body.longitude,
        accuracy_meters=body.accuracy_meters,
        source=body.source,
        captured_at=body.captured_at or now,
    )
    device.location_sharing = True
    device.last_seen_at = now
    db.commit()
    return {
        "device_id": device.id,
        "status": "accepted",
        "source": body.source,
        "server_time": now.isoformat(),
        "location_at": device.last_location_at.isoformat() if device.last_location_at else None,
    }


@router.post("/events", status_code=202)
def ingest_guard_events(
    body: GuardEventBatchRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    device = _device_for_user(db, user, body.device_fingerprint)
    clear_uninstall_suspicion(device)
    consent = has_location_consent(db, user.id)
    accepted: list[str] = []
    deduplicated: list[str] = []
    latest_coords: tuple[float, float, str] | None = None

    for event in body.events:
        existing = (
            db.query(GuardEvent)
            .filter(
                GuardEvent.device_id == device.id,
                GuardEvent.client_event_id == event.client_event_id,
            )
            .first()
        )
        if existing:
            deduplicated.append(event.client_event_id)
            continue

        incident_id = None
        if event.incident_id:
            incident = db.get(Incident, event.incident_id)
            if incident and incident.user_id == user.id and incident.deleted_at is None:
                incident_id = incident.id

        db.add(
            GuardEvent(
                device_id=device.id,
                user_id=user.id,
                incident_id=incident_id,
                client_event_id=event.client_event_id,
                event_type=event.event_type,
                severity=event.severity,
                source=event.source,
                note=event.note,
                latitude=event.latitude if consent else None,
                longitude=event.longitude if consent else None,
                metadata_json=event.metadata,
                occurred_at=event.occurred_at or _utcnow(),
            )
        )
        accepted.append(event.client_event_id)
        if consent and event.latitude is not None and event.longitude is not None:
            latest_coords = (event.latitude, event.longitude, "event")

    now = _utcnow()
    if latest_coords is not None:
        _apply_location(
            device,
            latitude=latest_coords[0],
            longitude=latest_coords[1],
            accuracy_meters=None,
            source=latest_coords[2],
            captured_at=now,
        )
    device.last_seen_at = now
    db.commit()
    return {
        "accepted_ids": accepted,
        "deduplicated_ids": deduplicated,
        "device_id": device.id,
    }


@router.get("/commands/pending")
def pending_guard_commands(
    device_fingerprint: str = Query(min_length=8, max_length=96),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    device = _device_for_user(db, user, device_fingerprint)
    now = _utcnow()
    expired = (
        db.query(GuardCommand)
        .filter(
            GuardCommand.device_id == device.id,
            GuardCommand.status == "pending",
            GuardCommand.expires_at.isnot(None),
            GuardCommand.expires_at < now,
        )
        .all()
    )
    for command in expired:
        command.status = "expired"
        command.last_error = "Command expired before device poll"
        record_admin_alert(
            db,
            category="guard",
            severity="error" if command.command == "engage_lockdown" else "warning",
            title=f"Guard command expired: {command.command}",
            message=(
                f"The device did not poll this {command.command} command before it "
                "expired, so it was never executed. The device may be offline or "
                "missing a push token."
            ),
            resource_type="guard_device",
            resource_id=device.id,
            details={
                "device_id": device.id,
                "command_id": command.id,
                "command": command.command,
                "expires_at": command.expires_at.isoformat() if command.expires_at else None,
            },
        )

    commands = (
        db.query(GuardCommand)
        .filter(GuardCommand.device_id == device.id, GuardCommand.status == "pending")
        .order_by(GuardCommand.requested_at.asc())
        .limit(20)
        .all()
    )
    for command in commands:
        command.status = "delivered"
        command.delivered_at = now
    db.commit()

    return {
        "device_id": device.id,
        "commands": [
            {
                "id": command.id,
                "command": command.command,
                "payload": command.payload_json,
                "requested_at": command.requested_at.isoformat(),
                "expires_at": command.expires_at.isoformat() if command.expires_at else None,
            }
            for command in commands
        ],
    }


@router.post("/commands/{command_id}/ack")
def acknowledge_guard_command(
    command_id: str,
    body: GuardCommandAckRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    command = db.get(GuardCommand, command_id)
    if not command or command.user_id != user.id:
        raise HTTPException(status_code=404, detail="Guard command not found")
    device = db.get(GuardDevice, command.device_id)
    if (
        not device
        or device.user_id != user.id
        or device.device_fingerprint != body.device_fingerprint.strip()
    ):
        raise HTTPException(status_code=403, detail="Command does not belong to this device")

    if command.status not in {"pending", "delivered"}:
        raise HTTPException(status_code=409, detail="Command is no longer pending")

    now = _utcnow()
    command.status = body.status
    command.result = body.result
    command.last_error = body.error
    command.acknowledged_at = now
    if body.status == "acknowledged" and command.delivered_at is None:
        command.delivered_at = now
    if body.status in {"failed", "rejected"}:
        record_admin_alert(
            db,
            category="guard",
            severity="error" if body.status == "failed" else "warning",
            title=f"Guard command {body.status}: {command.command}",
            message=(
                f"The device {body.status} the {command.command} command "
                + (f"with error: {body.error}" if body.error else "without an error message.")
            ),
            resource_type="guard_device",
            resource_id=device.id,
            details={
                "device_id": device.id,
                "command_id": command.id,
                "command": command.command,
                "status": body.status,
                "error": body.error,
            },
        )
    db.commit()
    return {"command_id": command.id, "status": command.status}


@router.post("/media/sessions", status_code=201)
def create_capture_session(
    request: Request,
    rear: UploadFile | None = File(default=None),
    front: UploadFile | None = File(default=None),
    incident_id: str = Form(default=""),
    device_fingerprint: str = Form(default=""),
    captured_at: str = Form(default=""),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    if rear is None and front is None:
        raise HTTPException(status_code=400, detail="At least one photo is required")

    for old_session in (
        db.query(GuardCaptureSession)
        .filter(GuardCaptureSession.expires_at <= _utcnow())
        .limit(20)
        .all()
    ):
        db.delete(old_session)

    fingerprint = (device_fingerprint or "").strip()
    device = _device_for_user_or_register(db, user, fingerprint) if fingerprint else None

    incident = None
    incident_ref = (incident_id or "").strip()
    if incident_ref:
        incident = db.get(Incident, incident_ref)
        if not incident or incident.user_id != user.id:
            raise HTTPException(status_code=404, detail="Incident not found")

    captured_at_value = _parse_captured_at(captured_at)
    session = GuardCaptureSession(
        user_id=user.id,
        device_id=device.id if device else None,
        incident_id=incident.id if incident else None,
        view_token=secrets.token_urlsafe(32),
        expires_at=_utcnow() + _CAPTURE_LINK_TTL,
    )
    db.add(session)

    for camera, upload in (("rear", rear), ("front", front)):
        if upload is None:
            continue
        data, digest, size = _read_capture_upload(upload, camera)
        session.media.append(
            GuardCaptureMedia(
                camera=camera,
                mime_type="image/jpeg",
                size_bytes=size,
                sha256=digest,
                captured_at=captured_at_value,
                data=data,
            )
        )

    db.commit()
    view_base = (get_settings().public_base_url or str(request.base_url)).rstrip("/")
    view_url = f"{view_base}/api/v1/guard/media/{session.view_token}"
    return {
        "session_id": session.id,
        "view_url": view_url,
        "expires_at": _as_utc(session.expires_at).isoformat(),
        "media_count": len(session.media),
    }


@router.get("/media/{token}", response_class=HTMLResponse, name="view_guard_capture")
def view_capture(token: str, db: Session = Depends(get_db)):
    session = (
        db.query(GuardCaptureSession)
        .filter(GuardCaptureSession.view_token == token)
        .first()
    )
    if not session or _as_utc(session.expires_at) <= _utcnow():
        raise HTTPException(status_code=404, detail="This photo link has expired")

    media_items = sorted(session.media, key=lambda item: (item.camera != "rear", item.created_at or _utcnow()))
    cards = []
    for item in media_items:
        label = "Rear camera" if item.camera == "rear" else "Front camera"
        image_url = f"/api/v1/guard/media/{token}/{item.id}"
        cards.append(
            '<figure class="card">'
            f'<img src="{html.escape(image_url)}" alt="{html.escape(label)} capture">'
            f"<figcaption>{html.escape(label)}</figcaption>"
            "</figure>"
        )

    captured_label = ""
    if media_items and media_items[0].captured_at:
        captured_label = _as_utc(media_items[0].captured_at).strftime("%d %b %Y, %H:%M UTC")
    incident_label = f"Incident {html.escape(session.incident_id[:8])}" if session.incident_id else "Guardian alert"
    body = (
        "<!doctype html><html lang='en'><head><meta charset='utf-8'>"
        "<meta name='viewport' content='width=device-width, initial-scale=1'>"
        "<meta name='robots' content='noindex, nofollow'>"
        f"<title>Guardian captures - {incident_label}</title>"
        "<style>"
        "body{margin:0;padding:24px;background:#f7f3ea;color:#1f1d1a;font-family:system-ui,-apple-system,sans-serif}"
        "h1{font-size:20px;margin:0 0 4px}p{margin:0 0 20px;color:#6b6459;font-size:14px}"
        ".grid{display:grid;gap:16px;grid-template-columns:repeat(auto-fit,minmax(240px,1fr))}"
        ".card{margin:0;background:#fffdf8;border:1px solid #e7dfd2;border-radius:16px;overflow:hidden;box-shadow:0 8px 24px rgba(31,29,26,.08)}"
        ".card img{display:block;width:100%;height:auto}"
        "figcaption{padding:10px 14px;font-size:13px;font-weight:600}"
        "footer{margin-top:24px;font-size:12px;color:#8a8175}"
        "</style></head><body>"
        f"<h1>Guardian intruder photos</h1><p>{incident_label} · {html.escape(captured_label) or 'Capture time unavailable'}</p>"
        f"<div class='grid'>{''.join(cards)}</div>"
        "<footer>This private link expires automatically. If this was not your device, ignore it.</footer>"
        "</body></html>"
    )
    return HTMLResponse(content=body, headers={"Cache-Control": "no-store", "Referrer-Policy": "no-referrer"})


@router.get("/media/{token}/{media_id}")
def get_capture_media(token: str, media_id: str, db: Session = Depends(get_db)):
    session = (
        db.query(GuardCaptureSession)
        .filter(GuardCaptureSession.view_token == token)
        .first()
    )
    if not session or _as_utc(session.expires_at) <= _utcnow():
        raise HTTPException(status_code=404, detail="This photo link has expired")

    item = db.get(GuardCaptureMedia, media_id)
    if not item or item.session_id != session.id:
        raise HTTPException(status_code=404, detail="Photo not found")

    return Response(
        content=item.data,
        media_type=item.mime_type or "image/jpeg",
        headers={
            "Cache-Control": "private, max-age=3600",
            "X-Content-Type-Options": "nosniff",
            "Referrer-Policy": "no-referrer",
        },
    )

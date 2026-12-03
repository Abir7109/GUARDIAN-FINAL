from __future__ import annotations

from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Query, Request
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.core.security import get_current_user
from app.models.entities import GuardCommand, GuardDevice, GuardEvent, Incident, User
from app.schemas.dto import (
    GuardCommandAckRequest,
    GuardEventBatchRequest,
    GuardHeartbeatRequest,
    GuardLocationPingRequest,
)

router = APIRouter(prefix="/guard", tags=["Guard Device Telemetry"])


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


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
    device = (
        db.query(GuardDevice)
        .filter(GuardDevice.device_fingerprint == fingerprint)
        .first()
    )
    if not device:
        raise HTTPException(status_code=404, detail="Guard device is not registered")
    if device.user_id != user.id:
        raise HTTPException(status_code=403, detail="Guard device belongs to another account")
    return device


def _device_for_user_or_register(db: Session, user: User, fingerprint: str) -> GuardDevice:
    device = (
        db.query(GuardDevice)
        .filter(GuardDevice.device_fingerprint == fingerprint)
        .first()
    )
    if device:
        if device.user_id != user.id:
            raise HTTPException(status_code=403, detail="Guard device belongs to another account")
        return device

    device = GuardDevice(
        user_id=user.id,
        device_fingerprint=fingerprint,
        label="Android device",
        armed=True,
        protection_service_running=True,
        last_seen_at=_utcnow(),
    )
    db.add(device)
    db.flush()
    return device


@router.post("/devices/heartbeat")
def guard_heartbeat(
    body: GuardHeartbeatRequest,
    request: Request,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    device = (
        db.query(GuardDevice)
        .filter(GuardDevice.device_fingerprint == body.device_fingerprint)
        .first()
    )
    now = _utcnow()
    if device and device.user_id != user.id:
        raise HTTPException(status_code=409, detail="Device fingerprint already registered")

    if not device:
        device = GuardDevice(
            user_id=user.id,
            device_fingerprint=body.device_fingerprint,
        )
        db.add(device)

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
    device.lockdown_active = body.lockdown_active
    device.protection_service_running = body.protection_service_running
    device.sim_state = body.sim_state
    device.battery_percent = body.battery_percent
    device.network_type = body.network_type
    device.location_sharing = body.location_sharing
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
        "remote_privileged_actions_require_local_pin": True,
        "defense": {
            "power_menu_guard": device.accessibility_enabled,
            "volume_key_shield": device.accessibility_enabled,
            "alarm_ui_volume_shield": True,
        },
    }


@router.post("/location")
def upload_guard_location(
    body: GuardLocationPingRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    device = _device_for_user_or_register(db, user, body.device_fingerprint)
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
                latitude=event.latitude,
                longitude=event.longitude,
                metadata_json=event.metadata,
                occurred_at=event.occurred_at or _utcnow(),
            )
        )
        accepted.append(event.client_event_id)
        if event.latitude is not None and event.longitude is not None:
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

    commands = (
        db.query(GuardCommand)
        .filter(GuardCommand.device_id == device.id, GuardCommand.status == "pending")
        .order_by(GuardCommand.requested_at.asc())
        .limit(20)
        .all()
    )
    for command in commands:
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
    if not device or device.device_fingerprint != body.device_fingerprint:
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
    db.commit()
    return {"command_id": command.id, "status": command.status}

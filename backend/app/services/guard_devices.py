from __future__ import annotations

from datetime import datetime, timezone

from fastapi import HTTPException, status
from sqlalchemy.orm import Session

from app.models.entities import GuardCommand, GuardDevice, GuardEvent, User, UserProfile

MAX_GUARD_DEVICES_PER_USER = 10
_DEVICE_CONFLICT_DETAIL = "This device is already registered to another account."


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


def has_location_consent(db: Session, user_id: str) -> bool:
    profile = (
        db.query(UserProfile)
        .filter(UserProfile.user_id == user_id)
        .first()
    )
    return bool(profile and profile.consent_location_capture)


def clear_guard_device_location(device: GuardDevice) -> None:
    device.location_sharing = False
    device.last_latitude = None
    device.last_longitude = None
    device.last_location_accuracy = None
    device.last_location_at = None
    device.last_location_source = None


def revoke_guard_location_access(db: Session, user_id: str) -> None:
    device_ids = [
        row[0]
        for row in db.query(GuardDevice.id).filter(GuardDevice.user_id == user_id).all()
    ]
    if not device_ids:
        return
    db.query(GuardDevice).filter(GuardDevice.id.in_(device_ids)).update(
        {
            GuardDevice.location_sharing: False,
            GuardDevice.last_latitude: None,
            GuardDevice.last_longitude: None,
            GuardDevice.last_location_accuracy: None,
            GuardDevice.last_location_at: None,
            GuardDevice.last_location_source: None,
        },
        synchronize_session=False,
    )
    db.query(GuardEvent).filter(GuardEvent.device_id.in_(device_ids)).update(
        {
            GuardEvent.latitude: None,
            GuardEvent.longitude: None,
        },
        synchronize_session=False,
    )
    db.query(GuardCommand).filter(
        GuardCommand.user_id == user_id,
        GuardCommand.command == "request_location_ping",
        GuardCommand.status.in_(["pending", "delivered"]),
    ).update(
        {
            GuardCommand.status: "cancelled",
            GuardCommand.last_error: "Location sharing consent was withdrawn",
        },
        synchronize_session=False,
    )



def _normalize_fingerprint(fingerprint: str) -> str:
    normalized = fingerprint.strip()
    if not normalized:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="device_fingerprint cannot be blank",
        )
    return normalized


def find_guard_device(db: Session, fingerprint: str) -> GuardDevice | None:
    normalized = _normalize_fingerprint(fingerprint)
    return (
        db.query(GuardDevice)
        .filter(GuardDevice.device_fingerprint == normalized)
        .first()
    )


def get_owned_guard_device(db: Session, user: User, fingerprint: str) -> GuardDevice:
    device = find_guard_device(db, fingerprint)
    if device is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Guard device is not registered",
        )
    if device.user_id != user.id:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail=_DEVICE_CONFLICT_DETAIL,
        )
    return device


def get_or_register_owned_guard_device(
    db: Session,
    user: User,
    fingerprint: str,
    *,
    label: str = "Android device",
    armed: bool = False,
    protection_service_running: bool = False,
    last_seen_at: datetime | None = None,
) -> GuardDevice:
    normalized = _normalize_fingerprint(fingerprint)
    device = (
        db.query(GuardDevice)
        .filter(GuardDevice.device_fingerprint == normalized)
        .first()
    )
    if device is not None:
        if device.user_id != user.id:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail=_DEVICE_CONFLICT_DETAIL,
            )
        return device

    device_count = (
        db.query(GuardDevice.id)
        .filter(GuardDevice.user_id == user.id)
        .count()
    )
    if device_count >= MAX_GUARD_DEVICES_PER_USER:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Guard device limit reached for this account",
        )

    device = GuardDevice(
        user_id=user.id,
        device_fingerprint=normalized,
        label=label,
        armed=armed,
        protection_service_running=protection_service_running,
        last_seen_at=last_seen_at or _utcnow(),
    )
    db.add(device)
    db.flush()
    return device

from __future__ import annotations

import asyncio
import logging
import re
import time
from datetime import datetime, timedelta, timezone
from typing import Any, Optional

from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.database import SessionLocal
from app.models.entities import GuardDevice, GuardEvent, User
from app.services.guard_devices import has_location_consent
from app.services.shutdown_alerts import (
    SHUTDOWN_EVENT_TYPES,
    dispatch_shutdown_alert,
    latest_capture_for,
)

logger = logging.getLogger(__name__)

DARK_WATCH_MIN_VERSION = (1, 6, 16)
_VERSION_RE = re.compile(r"(\d+)\.(\d+)(?:\.(\d+))?")


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _as_utc(value: Optional[datetime]) -> Optional[datetime]:
    if value is None:
        return None
    return value if value.tzinfo else value.replace(tzinfo=timezone.utc)


def parse_app_version(value: Optional[str]) -> tuple[int, int, int] | None:
    if not value:
        return None
    match = _VERSION_RE.search(value)
    if match is None:
        return None
    return (
        int(match.group(1)),
        int(match.group(2)),
        int(match.group(3) or 0),
    )


def _supports_presence(device: GuardDevice) -> bool:
    parsed = parse_app_version(device.app_version)
    return parsed is not None and parsed >= DARK_WATCH_MIN_VERSION


async def scan_dark_devices(
    db: Session,
    *,
    now: Optional[datetime] = None,
    commit: bool = True,
) -> dict[str, Any]:
    """Alert when an armed 1.6.16+ device stops sending presence pings.

    A phone that is switched off (even by the hardware PMIC button chord) stops
    sending presence immediately. The watch waits a few missed pings, then sends
    the last known location + latest intruder capture to emergency contacts and
    raises an admin pop-up event. Devices that already reported a graceful
    shutdown are skipped via the cooldown check.
    """
    settings = get_settings()
    now = _as_utc(now) or _utcnow()
    armed_timeout = max(30, int(settings.guard_dark_armed_timeout_seconds))
    lockdown_timeout = max(20, int(settings.guard_dark_lockdown_timeout_seconds))
    cooldown = timedelta(minutes=max(1, int(settings.guard_dark_cooldown_minutes)))
    max_lag = max(120, int(getattr(settings, "guard_dark_max_detection_lag_seconds", 600)))

    rows = (
        db.query(GuardDevice)
        .join(User, User.id == GuardDevice.user_id)
        .filter(
            User.deleted_at.is_(None),
            GuardDevice.armed.is_(True),
            GuardDevice.last_presence_at.isnot(None),
        )
        .all()
    )
    result: dict[str, Any] = {"checked": 0, "alerts": 0, "skipped": 0, "events": []}
    for device in rows:
        if not _supports_presence(device):
            result["skipped"] += 1
            continue
        last_presence = _as_utc(device.last_presence_at)
        if last_presence is None:
            result["skipped"] += 1
            continue
        result["checked"] += 1
        threshold = lockdown_timeout if device.lockdown_active else armed_timeout
        stale_seconds = (now - last_presence).total_seconds()
        if stale_seconds <= threshold:
            continue
        if stale_seconds > threshold + max_lag:
            # The dark transition happened long before this watch was running
            # (or the backend was down for too long). Do not flood stale alerts.
            result["skipped"] += 1
            continue
        already = (
            db.query(GuardEvent.id)
            .filter(
                GuardEvent.device_id == device.id,
                GuardEvent.event_type.in_(SHUTDOWN_EVENT_TYPES),
                GuardEvent.occurred_at >= now - cooldown,
            )
            .first()
        )
        if already is not None:
            result["skipped"] += 1
            continue

        consent = has_location_consent(db, device.user_id) and device.location_sharing
        latitude = device.last_latitude if consent else None
        longitude = device.last_longitude if consent else None
        session, media = latest_capture_for(db, device_id=device.id, now=now)
        photo_bytes = media.data if media is not None else None
        photo_camera = media.camera if media is not None else "front"
        photo_captured_at = media.captured_at if media is not None else None
        try:
            dispatched = await dispatch_shutdown_alert(
                db,
                device,
                detected_by="dark_watch",
                action="presence_lost",
                lockdown_active=bool(device.lockdown_active),
                latitude=latitude,
                longitude=longitude,
                accuracy_meters=(
                    device.last_location_accuracy if latitude is not None else None
                ),
                location_at=device.last_location_at if latitude is not None else None,
                photo_bytes=photo_bytes,
                photo_camera=photo_camera,
                photo_captured_at=photo_captured_at,
                request_base_url=settings.public_base_url,
                now=now,
            )
            result["alerts"] += 1
            result["events"].append(
                {
                    "device_id": device.id,
                    "event_id": dispatched["event_id"],
                    "sms_sent": (dispatched.get("sms") or {}).get("sent", 0),
                }
            )
        except Exception:  # noqa: BLE001 - one bad device must not stop the scan
            logger.exception("Dark-device alert failed for device %s", device.id)
            if commit:
                db.rollback()
    if commit:
        db.commit()
    return result


class GuardDarkWatchEngine:
    """Background loop that watches armed devices for silent power-off."""

    def __init__(self) -> None:
        self._task: Optional[asyncio.Task[None]] = None

    @property
    def running(self) -> bool:
        return self._task is not None and not self._task.done()

    async def start(self) -> None:
        if self.running:
            return
        self._task = asyncio.create_task(self._run(), name="guardian-dark-watch")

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
        interval = max(10, int(settings.guard_dark_watch_tick_seconds))
        while True:
            try:
                if settings.guard_dark_watch_enabled:
                    db = SessionLocal()
                    try:
                        outcome = await scan_dark_devices(db)
                        if outcome["alerts"]:
                            logger.info(
                                "Dark-device watch alerted on %s device(s): %s",
                                outcome["alerts"],
                                outcome["events"],
                            )
                    finally:
                        db.close()
            except asyncio.CancelledError:
                raise
            except Exception:  # noqa: BLE001 - loop must survive bad ticks
                logger.exception("Dark-device watch tick failed")
            try:
                await asyncio.sleep(interval)
            except asyncio.CancelledError:
                raise


guard_dark_watch_engine = GuardDarkWatchEngine()

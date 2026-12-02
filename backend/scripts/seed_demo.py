"""Seed a local Guardian AI demo account, incident, device, and Guard telemetry.

Usage (from E:\\GUARDIAN):
    $env:PYTHONPATH="backend"; python backend/scripts/seed_demo.py

Environment overrides:
    DEMO_OWNER_EMAIL
    DEMO_OWNER_PASSWORD
    BOOTSTRAP_ADMIN_EMAIL
    BOOTSTRAP_ADMIN_PASSWORD
"""

from __future__ import annotations

import json
import os
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from app.core.config import get_settings
from app.core.database import SessionLocal
from app.core.security import encrypt_sensitive, hash_password
from app.models.entities import (
    Device,
    GuardDevice,
    GuardEvent,
    Incident,
    IncidentEvent,
    IncidentEvidence,
    IncidentLocation,
    ReportDraft,
    ReportReview,
    User,
    UserProfile,
)
from app.services.case_file import build_deterministic_draft, build_structured_payload
from app.services.seed import DEV_ADMIN_PASSWORD, ensure_default_checklist_for_user, seed_initial_data

DEMO_OWNER_EMAIL = os.getenv("DEMO_OWNER_EMAIL", "demo.owner@guardianai.app")
DEMO_OWNER_PASSWORD = os.getenv("DEMO_OWNER_PASSWORD", "GuardianDemo!2026")
DEMO_CLIENT_INCIDENT_ID = "demo-snatching-001"
DEMO_DEVICE_FINGERPRINT = "demo-device-redmi-note-14-pro-plus"
DEMO_IMEI = "356938035643809"
NOW = datetime.now(timezone.utc)

# Re-running the seed must always produce a live, judge-ready emergency. Every
# timestamp below is relative to the current run so the 30-minute Sentinel /
# live-map window never silently expires between demos.
INCIDENT_AGE_MINUTES = 18
LOCATION_AGE_MINUTES = 14
DEVICE_SEEN_AGE_SECONDS = 45
DEVICE_EVENT_AGES_MINUTES = {
    "demo-guard-trigger": 2,
    "demo-guard-location": 3,
    "demo-guard-sim": 6,
    "demo-guard-keyword": 9,
}
INCIDENT_EVENT_AGES_MINUTES = {
    "demo-inc-created": INCIDENT_AGE_MINUTES,
    "demo-sim-change": 8,
    "demo-guard-trigger": 2,
    "demo-case-file": 10,
}


def _ensure_admin(db) -> tuple[str, str | None]:
    settings = get_settings()
    email = (settings.bootstrap_admin_email or "admin@guardianai.app").strip()
    password = settings.bootstrap_admin_password or DEV_ADMIN_PASSWORD
    admin = db.query(User).filter(User.email == email).first()
    if admin is None:
        admin = User(
            email=email,
            phone="+8801700000000",
            password_hash=hash_password(password),
            role="admin",
        )
        db.add(admin)
        db.flush()
        db.add(
            UserProfile(
                user_id=admin.id,
                full_name="Guardian Security Reviewer",
                preferred_language="en",
                district="Dhaka",
                consent_ai_processing=True,
                consent_location_capture=True,
            )
        )
        ensure_default_checklist_for_user(db, admin.id)
    return email, password


def _ensure_owner(db) -> User:
    owner = db.query(User).filter(User.email == DEMO_OWNER_EMAIL).first()
    if owner is None:
        owner = User(
            email=DEMO_OWNER_EMAIL,
            phone="+8801711000111",
            password_hash=hash_password(DEMO_OWNER_PASSWORD),
            role="user",
        )
        db.add(owner)
        db.flush()
        db.add(
            UserProfile(
                user_id=owner.id,
                full_name="Demo Owner",
                preferred_language="bn",
                district="Dhaka",
                consent_ai_processing=True,
                consent_location_capture=True,
            )
        )
        ensure_default_checklist_for_user(db, owner.id)
    elif owner.profile is None:
        db.add(
            UserProfile(
                user_id=owner.id,
                full_name="Demo Owner",
                preferred_language="bn",
                district="Dhaka",
                consent_ai_processing=True,
                consent_location_capture=True,
            )
        )
    db.flush()
    return owner


def _ensure_phone(db, owner: User) -> Device:
    phone = (
        db.query(Device)
        .filter(Device.user_id == owner.id, Device.model == "Redmi Note 14 Pro+ 5G")
        .first()
    )
    if phone is None:
        phone = Device(
            user_id=owner.id,
            brand="Xiaomi",
            model="Redmi Note 14 Pro+ 5G",
            color="Midnight Black",
            os_type="android",
            imei_encrypted=encrypt_sensitive(DEMO_IMEI),
            imei_last4=DEMO_IMEI[-4:],
            sim_operator="Grameenphone",
            is_primary=True,
        )
        db.add(phone)
        db.flush()
    return phone


def _ensure_guard_device(db, owner: User) -> GuardDevice:
    device = (
        db.query(GuardDevice)
        .filter(GuardDevice.device_fingerprint == DEMO_DEVICE_FINGERPRINT)
        .first()
    )
    if device is None:
        device = GuardDevice(
            user_id=owner.id,
            device_fingerprint=DEMO_DEVICE_FINGERPRINT,
            label="Demo Redmi Note 14 Pro+",
            manufacturer="Xiaomi",
            brand="Redmi",
            model="Note 14 Pro+ 5G",
            android_version="16",
            app_version="1.1.0",
            security_patch="2026-10-01",
            secure_lock=True,
            device_admin=True,
            accessibility_enabled=True,
            overlay_enabled=True,
            notification_listener=True,
            armed=True,
            lockdown_active=True,
            protection_service_running=True,
            sim_state="changed",
            battery_percent=37,
            network_type="mobile",
            last_latitude=23.8069,
            last_longitude=90.3687,
            last_location_accuracy=12.0,
            last_location_at=NOW - timedelta(minutes=LOCATION_AGE_MINUTES),
            last_location_source="guard_emergency",
            location_sharing=True,
            last_seen_at=NOW - timedelta(seconds=DEVICE_SEEN_AGE_SECONDS),
            last_heartbeat_at=NOW - timedelta(seconds=DEVICE_SEEN_AGE_SECONDS),
        )
        db.add(device)
        db.flush()
    else:
        device.user_id = owner.id
        device.label = "Demo Redmi Note 14 Pro+"
        device.armed = True
        device.lockdown_active = True
        device.protection_service_running = True
        device.secure_lock = True
        device.device_admin = True
        device.accessibility_enabled = True
        device.overlay_enabled = True
        device.notification_listener = True
        device.sim_state = "changed"
        device.battery_percent = 37
        device.network_type = "mobile"
        device.last_seen_at = NOW - timedelta(seconds=DEVICE_SEEN_AGE_SECONDS)
        device.last_heartbeat_at = NOW - timedelta(seconds=DEVICE_SEEN_AGE_SECONDS)
        device.last_latitude = 23.8069
        device.last_longitude = 90.3687
        device.last_location_accuracy = 12.0
        device.last_location_source = "guard_emergency"
        device.last_location_at = NOW - timedelta(minutes=LOCATION_AGE_MINUTES)
        device.location_sharing = True
    return device


def _ensure_incident(db, owner: User, phone: Device) -> Incident:
    incident = (
        db.query(Incident)
        .filter(
            Incident.user_id == owner.id,
            Incident.client_incident_id == DEMO_CLIENT_INCIDENT_ID,
        )
        .first()
    )
    if incident is None:
        incident = Incident(
            user_id=owner.id,
            device_id=phone.id,
            client_incident_id=DEMO_CLIENT_INCIDENT_ID,
            category="snatching",
            status="submitted_for_review",
            title="Phone snatched near Mirpur 10",
            description=(
                "My Xiaomi Redmi Note 14 Pro+ was snatched near Mirpur 10 Roundabout "
                "while I was waiting for a rickshaw. The SIM was removed and the device "
                "went offline shortly afterwards."
            ),
            occurred_at=NOW - timedelta(minutes=INCIDENT_AGE_MINUTES),
            device_brand="Xiaomi",
            device_model="Redmi Note 14 Pro+ 5G",
            imei_encrypted=encrypt_sensitive(DEMO_IMEI),
            imei_last4=DEMO_IMEI[-4:],
            missing_fields=["NID copy", "Purchase invoice", "Police station name"],
            review_status="submitted",
        )
        db.add(incident)
        db.flush()
    else:
        incident.user_id = owner.id
        incident.device_id = phone.id
        incident.category = "snatching"
        incident.status = "submitted_for_review"
        incident.title = "Phone snatched near Mirpur 10"
        incident.description = (
            "My Xiaomi Redmi Note 14 Pro+ was snatched near Mirpur 10 Roundabout "
            "while I was waiting for a rickshaw. The SIM was removed and the device "
            "went offline shortly afterwards."
        )
        incident.occurred_at = NOW - timedelta(minutes=INCIDENT_AGE_MINUTES)
        incident.device_brand = "Xiaomi"
        incident.device_model = "Redmi Note 14 Pro+ 5G"
        incident.imei_encrypted = encrypt_sensitive(DEMO_IMEI)
        incident.imei_last4 = DEMO_IMEI[-4:]
        incident.missing_fields = ["NID copy", "Purchase invoice", "Police station name"]
        incident.review_status = "submitted"
        incident.reviewer_notes = None
        incident.ai_summary = None
        incident.deleted_at = None
        incident.updated_at = NOW
        db.query(ReportReview).filter(ReportReview.incident_id == incident.id).delete()
    db.flush()
    return incident


def _ensure_location(db, incident: Incident) -> None:
    captured_at = NOW - timedelta(minutes=LOCATION_AGE_MINUTES)
    coordinates = encrypt_sensitive(json.dumps({"lat": 23.8069, "lng": 90.3687}))
    if incident.locations:
        location = incident.locations[0]
        location.location_label = "Mirpur 10 Roundabout, Dhaka"
        location.coordinates_encrypted = coordinates
        location.accuracy_meters = 12.0
        location.consent_granted = True
        location.captured_at = captured_at
        return
    db.add(
        IncidentLocation(
            incident_id=incident.id,
            location_label="Mirpur 10 Roundabout, Dhaka",
            coordinates_encrypted=coordinates,
            accuracy_meters=12.0,
            consent_granted=True,
            captured_at=captured_at,
        )
    )


def _ensure_incident_events(db, incident: Incident) -> None:
    events = [
        ("demo-inc-created", "incident_created", "Incident created from the emergency flow."),
        ("demo-sim-change", "sim_change_detected", "SIM state changed while Guard was armed."),
        ("demo-guard-trigger", "guard_trigger", "Guard emergency trigger received from the device."),
        ("demo-case-file", "case_file_generated", "On-device draft GD synchronized."),
    ]
    existing = {
        event.client_event_id: event
        for event in db.query(IncidentEvent)
        .filter(IncidentEvent.incident_id == incident.id)
        .all()
    }
    for client_id, event_type, note in events:
        occurred_at = NOW - timedelta(
            minutes=INCIDENT_EVENT_AGES_MINUTES.get(client_id, INCIDENT_AGE_MINUTES)
        )
        event = existing.get(client_id)
        if event is not None:
            event.event_type = event_type
            event.note = note
            event.actor_role = "device" if event_type != "incident_created" else "user"
            event.event_timestamp = occurred_at
            continue
        db.add(
            IncidentEvent(
                incident_id=incident.id,
                client_event_id=client_id,
                event_type=event_type,
                note=note,
                actor_role="device" if event_type != "incident_created" else "user",
                event_timestamp=occurred_at,
            )
        )


def _ensure_guard_events(db, owner: User, device: GuardDevice, incident: Incident) -> None:
    events = [
        (
            "demo-guard-sim",
            "sim_state_changed",
            "critical",
            "SIM state changed from ready to changed.",
            "guard",
        ),
        (
            "demo-guard-keyword",
            "notification_keyword",
            "warning",
            "Suspicious notification matched the Guard keyword list.",
            "notification",
        ),
        (
            "demo-guard-location",
            "location_update",
            "info",
            "Emergency location update received.",
            "guard",
        ),
        (
            "demo-guard-trigger",
            "guard_trigger",
            "critical",
            "Guard emergency trigger received from the device.",
            "guard",
        ),
    ]
    existing = {
        event.client_event_id: event
        for event in db.query(GuardEvent)
        .filter(GuardEvent.device_id == device.id)
        .all()
    }
    for client_id, event_type, severity, note, source in events:
        occurred_at = NOW - timedelta(
            minutes=DEVICE_EVENT_AGES_MINUTES.get(client_id, 5)
        )
        event = existing.get(client_id)
        if event is not None:
            event.user_id = owner.id
            event.incident_id = incident.id
            event.event_type = event_type
            event.severity = severity
            event.source = source
            event.note = note
            event.latitude = 23.8069
            event.longitude = 90.3687
            event.metadata_json = {"demo": True}
            event.occurred_at = occurred_at
            continue
        db.add(
            GuardEvent(
                device_id=device.id,
                user_id=owner.id,
                incident_id=incident.id,
                client_event_id=client_id,
                event_type=event_type,
                severity=severity,
                source=source,
                note=note,
                latitude=23.8069,
                longitude=90.3687,
                metadata_json={"demo": True},
                occurred_at=occurred_at,
            )
        )


def _ensure_case_file(db, incident: Incident) -> None:
    db.query(ReportDraft).filter(ReportDraft.incident_id == incident.id).delete()
    payload = build_structured_payload(db, incident)
    draft_text = build_deterministic_draft(incident, payload)
    db.add(
        ReportDraft(
            incident_id=incident.id,
            version=1,
            is_official_gd=False,
            structured_payload=payload,
            draft_text=draft_text,
            source="on_device",
            user_verified=False,
            created_at=NOW - timedelta(minutes=10),
        )
    )
    evidence = (
        db.query(IncidentEvidence)
        .filter(
            IncidentEvidence.incident_id == incident.id,
            IncidentEvidence.file_name == "demo_purchase_receipt.jpg",
        )
        .first()
    )
    if evidence is None:
        db.add(
            IncidentEvidence(
                incident_id=incident.id,
                evidence_type="document_note",
                file_name="demo_purchase_receipt.jpg",
                mime_type="image/jpeg",
                notes="Demo receipt used by Evidence Lens.",
            )
        )


def main() -> None:
    db = SessionLocal()
    try:
        seed_initial_data(db)
        admin_email, admin_password = _ensure_admin(db)
        owner = _ensure_owner(db)
        phone = _ensure_phone(db, owner)
        device = _ensure_guard_device(db, owner)
        incident = _ensure_incident(db, owner, phone)
        _ensure_location(db, incident)
        _ensure_incident_events(db, incident)
        _ensure_guard_events(db, owner, device, incident)
        _ensure_case_file(db, incident)
        db.commit()
        db.refresh(incident)
        latest_event = (
            db.query(GuardEvent)
            .filter(GuardEvent.incident_id == incident.id)
            .order_by(GuardEvent.occurred_at.desc())
            .first()
        )
        if latest_event is not None:
            occurred_at = latest_event.occurred_at
            if occurred_at.tzinfo is None:
                occurred_at = occurred_at.replace(tzinfo=timezone.utc)
            event_age = int((NOW - occurred_at).total_seconds())
        else:
            event_age = None

        print("Guardian AI demo data ready.")
        print(f"Admin: {admin_email} / {admin_password}")
        print(f"Demo owner: {DEMO_OWNER_EMAIL} / {DEMO_OWNER_PASSWORD}")
        print(f"Incident: {incident.id} (status={incident.status})")
        print(f"Guard device: {device.id}")
        print(
            "Emergency window: "
            + (
                f"active, latest Guard signal {event_age}s ago"
                if event_age is not None and event_age <= 30 * 60
                else "EXPIRED - re-run this seed before the demo"
            )
        )
        print("Dashboard: open Overview, then Incidents, Case files, and Live map.")
    finally:
        db.close()


if __name__ == "__main__":
    main()

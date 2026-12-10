"""Seed rich temporary data for the admin dashboard UI.

Layers on top of ``seed_demo.py`` with multiple users, incidents across every
review state, extra Guard devices, commands, audit logs and device logs so the
whole dashboard can be reviewed locally with realistic data.

Usage (from E:\\GUARDIAN):
    $env:PYTHONPATH="backend"; python backend/scripts/seed_dashboard_demo.py

Re-running is safe: every row this script owns is tagged with a ``dashdemo-``
client id / fingerprint / email suffix and is deleted and re-created.
"""

from __future__ import annotations

import json
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from app.core.database import SessionLocal
from app.core.security import encrypt_sensitive, hash_password
from app.models.entities import (
    AuditLog,
    DeviceLog,
    GuardCommand,
    GuardDevice,
    GuardEvent,
    Incident,
    IncidentEvent,
    IncidentLocation,
    KnowledgeDocument,  # noqa: F401  (ensures mapper config)
    ReportDraft,
    ReportReview,
    SyncEvent,
    User,
    UserProfile,
)
from app.services.case_file import build_deterministic_draft, build_structured_payload
from app.services.seed import ensure_default_checklist_for_user, seed_initial_data

NOW = datetime.now(timezone.utc)
PASSWORD = "GuardianDemo!2026"
DEVICE_PREFIX = "dashdemo-fp-"
CLIENT_PREFIX = "dashdemo-"
ADMIN_EMAIL = "admin@guardianai.app"

DEMO_USERS = [
    ("ayesha.demo@guardianai.app", "Ayesha Siddika", "+8801712345001", "Dhaka", "bn"),
    ("rafiq.demo@guardianai.app", "Rafiq Hasan", "+8801812345002", "Chattogram", "bn"),
    ("nusrat.demo@guardianai.app", "Nusrat Jahan", "+8801912345003", "Khulna", "en"),
    ("imran.demo@guardianai.app", "Imran Kabir", "+8801612345004", "Sylhet", "en"),
    ("tania.demo@guardianai.app", "Tania Akter", "+8801512345005", "Rajshahi", "bn"),
]

# (client_id, owner email, category, status, review_status, title, brand, model,
#  imei_last4, age, description, missing, ai_summary)
INCIDENTS = [
    (
        "dashdemo-inc-01",
        "ayesha.demo@guardianai.app",
        "lost_phone",
        "closed",
        "closed",
        "Lost phone in CNG ride near Dhanmondi",
        "Samsung",
        "Galaxy A54 5G",
        "4417",
        timedelta(days=6),
        "Left the phone on the rear seat of a CNG after paying the fare near Dhanmondi 27.",
        [],
        "Recovered after the CNG driver returned the handset; case closed with no further action.",
    ),
    (
        "dashdemo-inc-02",
        "rafiq.demo@guardianai.app",
        "suspected_theft",
        "under_review",
        "under_review",
        "Suspected theft from gym locker room",
        "Apple",
        "iPhone 13",
        "9203",
        timedelta(days=2),
        "Phone disappeared from a locked gym locker at Agrabad; locker may have been forced.",
        ["CCTV footage request", "Gym locker rental receipt"],
        "High confidence theft signal: device offline minutes after locker access, SIM not yet used.",
    ),
    (
        "dashdemo-inc-03",
        "nusrat.demo@guardianai.app",
        "snatching",
        "additional_info_requested",
        "additional_info_requested",
        "Bag snatching at Farmgate bus stop",
        "Oppo",
        "Reno 8T",
        "1176",
        timedelta(hours=20),
        "Bag with phone and documents was snatched by two riders while waiting at Farmgate.",
        ["Witness contact", "Police station GD number"],
        "Snatching confirmed by witness statement; missing GD number blocks case file approval.",
    ),
    (
        "dashdemo-inc-04",
        "ayesha.demo@guardianai.app",
        "sim_compromise",
        "active",
        "not_submitted",
        "SIM clone suspected after OTP failures",
        "Vivo",
        "Y27s",
        "7734",
        timedelta(minutes=90),
        "Bank OTP SMS stopped arriving and unknown login attempts were reported by the operator.",
        ["NID copy", "Operator complaint ticket"],
        "Active compromise: repeated OTP failures plus SIM state change while Guard was armed.",
    ),
    (
        "dashdemo-inc-05",
        "tania.demo@guardianai.app",
        "lost_phone",
        "approved",
        "approved",
        "Handset missing after wedding event",
        "Realme",
        "C55",
        "6681",
        timedelta(days=3),
        "Phone was last seen at a community centre wedding in Rajshahi before the event ended.",
        [],
        "Draft case file approved for internal use; owner advised to file GD at Boalia thana.",
    ),
    (
        "dashdemo-inc-06",
        "imran.demo@guardianai.app",
        "snatching",
        "submitted_for_review",
        "submitted",
        "Robbery near TSC, DU campus",
        "Xiaomi",
        "Redmi Note 12",
        "5520",
        timedelta(hours=4),
        "Three people on a motorcycle cornered the owner near TSC and took the phone by force.",
        ["Medical report (if injured)", "NID copy"],
        "Violent snatching reported near TSC; no injuries noted; IMEI captured from the box.",
    ),
    (
        "dashdemo-inc-07",
        "nusrat.demo@guardianai.app",
        "suspected_theft",
        "active",
        "not_submitted",
        "Device stolen from university library desk",
        "Samsung",
        "Galaxy M33 5G",
        "3390",
        timedelta(minutes=40),
        "Phone was taken from an unattended library desk during a group study session.",
        ["Library CCTV request"],
        "Active Guard lockdown: SIM changed and power menu used within minutes of the loss.",
    ),
    (
        "dashdemo-inc-08",
        "tania.demo@guardianai.app",
        "lost_phone",
        "draft",
        "not_submitted",
        "Lost handset at Sadarghat launch terminal",
        "Nokia",
        "G21",
        "8842",
        timedelta(hours=12),
        "Handset slipped out of a pocket while boarding a launch at Sadarghat terminal.",
        ["Purchase invoice", "NID copy"],
        None,
    ),
    (
        "dashdemo-inc-09",
        "rafiq.demo@guardianai.app",
        "suspected_theft",
        "closed",
        "closed",
        "Phone snatched at Agrabad traffic signal",
        "OnePlus",
        "Nord CE3",
        "2214",
        timedelta(days=9),
        "Riders grabbed the phone from the owner's hand while the car was stopped at a signal.",
        [],
        "Case closed after the handset was recovered by police from a resale shop.",
    ),
]

# (fingerprint, owner email, label, brand, model, android, armed, lockdown,
#  online_seconds, sharing, lat, lng, battery, network, sim_state)
GUARD_DEVICES = [
    (
        "dashdemo-fp-ayesha",
        "ayesha.demo@guardianai.app",
        "Ayesha's Galaxy A54",
        "Samsung",
        "Galaxy A54 5G",
        "15",
        True,
        False,
        90,
        True,
        23.7509,
        90.3932,
        61,
        "wifi",
        "ready",
    ),
    (
        "dashdemo-fp-rafiq",
        "rafiq.demo@guardianai.app",
        "Rafiq's Nord CE3",
        "OnePlus",
        "Nord CE3",
        "14",
        False,
        False,
        5 * 3600,
        False,
        None,
        None,
        12,
        "mobile",
        "absent",
    ),
    (
        "dashdemo-fp-nusrat",
        "nusrat.demo@guardianai.app",
        "Nusrat's Galaxy M33",
        "Samsung",
        "Galaxy M33 5G",
        "16",
        True,
        True,
        45,
        True,
        23.7287,
        90.3985,
        24,
        "mobile",
        "changed",
    ),
    (
        "dashdemo-fp-tania",
        "tania.demo@guardianai.app",
        "Tania's Realme C55",
        "Realme",
        "C55",
        "14",
        True,
        False,
        240,
        True,
        24.3636,
        88.6241,
        78,
        "wifi",
        "ready",
    ),
]


def _cleanup(db) -> None:
    """Remove every row previously created by this script."""
    emails = [entry[0] for entry in DEMO_USERS]
    emails.append("reviewer.demo@guardianai.app")
    users = db.query(User).filter(User.email.in_(emails)).all()
    user_ids = [user.id for user in users]

    incidents = (
        db.query(Incident)
        .filter(Incident.client_incident_id.like(f"{CLIENT_PREFIX}%"))
        .all()
    )
    incident_ids = [incident.id for incident in incidents]
    if incident_ids:
        db.query(ReportReview).filter(
            ReportReview.incident_id.in_(incident_ids)
        ).delete(synchronize_session=False)
        db.query(ReportDraft).filter(
            ReportDraft.incident_id.in_(incident_ids)
        ).delete(synchronize_session=False)
        db.query(IncidentEvent).filter(
            IncidentEvent.incident_id.in_(incident_ids)
        ).delete(synchronize_session=False)
        db.query(IncidentLocation).filter(
            IncidentLocation.incident_id.in_(incident_ids)
        ).delete(synchronize_session=False)
        db.query(GuardEvent).filter(
            GuardEvent.incident_id.in_(incident_ids)
        ).delete(synchronize_session=False)
        db.query(Incident).filter(Incident.id.in_(incident_ids)).delete(
            synchronize_session=False
        )

    devices = (
        db.query(GuardDevice)
        .filter(GuardDevice.device_fingerprint.like(f"{DEVICE_PREFIX}%"))
        .all()
    )
    device_ids = [device.id for device in devices]
    device_fingerprints = [device.device_fingerprint for device in devices]
    if device_ids:
        db.query(GuardCommand).filter(
            GuardCommand.device_id.in_(device_ids)
        ).delete(synchronize_session=False)
        db.query(GuardEvent).filter(
            GuardEvent.device_id.in_(device_ids)
        ).delete(synchronize_session=False)
        db.query(GuardDevice).filter(GuardDevice.id.in_(device_ids)).delete(
            synchronize_session=False
        )

    if device_fingerprints:
        db.query(DeviceLog).filter(
            DeviceLog.device_id.in_(device_fingerprints)
        ).delete(synchronize_session=False)

    db.query(SyncEvent).filter(
        SyncEvent.client_event_id.like(f"{CLIENT_PREFIX}%")
    ).delete(synchronize_session=False)

    if user_ids:
        db.query(AuditLog).filter(
            AuditLog.actor_user_id.in_(user_ids)
        ).delete(synchronize_session=False)
        db.query(User).filter(User.id.in_(user_ids)).delete(synchronize_session=False)

    db.commit()


def _ensure_users(db) -> dict[str, User]:
    users: dict[str, User] = {}
    for email, full_name, phone, district, language in DEMO_USERS:
        user = User(
            email=email,
            phone=phone,
            password_hash=hash_password(PASSWORD),
            role="user",
        )
        db.add(user)
        db.flush()
        db.add(
            UserProfile(
                user_id=user.id,
                full_name=full_name,
                preferred_language=language,
                district=district,
                consent_ai_processing=True,
                consent_location_capture=True,
            )
        )
        ensure_default_checklist_for_user(db, user.id)
        users[email] = user

    reviewer = User(
        email="reviewer.demo@guardianai.app",
        phone="+8801999990001",
        password_hash=hash_password(PASSWORD),
        role="reviewer",
    )
    db.add(reviewer)
    db.flush()
    db.add(
        UserProfile(
            user_id=reviewer.id,
            full_name="Farhana Islam",
            preferred_language="en",
            district="Dhaka",
            consent_ai_processing=True,
            consent_location_capture=False,
        )
    )
    ensure_default_checklist_for_user(db, reviewer.id)
    users["reviewer.demo@guardianai.app"] = reviewer
    return users


def _ensure_incidents(db, users: dict[str, User]) -> dict[str, Incident]:
    incidents: dict[str, Incident] = {}
    for (
        client_id,
        owner_email,
        category,
        status,
        review_status,
        title,
        brand,
        model,
        imei_last4,
        age,
        description,
        missing,
        ai_summary,
    ) in INCIDENTS:
        owner = users[owner_email]
        incident = Incident(
            user_id=owner.id,
            client_incident_id=client_id,
            category=category,
            status=status,
            title=title,
            description=description,
            occurred_at=NOW - age,
            device_brand=brand,
            device_model=model,
            imei_encrypted=encrypt_sensitive(f"35693{imei_last4}0356438{imei_last4}"),
            imei_last4=imei_last4,
            ai_summary=ai_summary,
            missing_fields=missing,
            review_status=review_status,
            updated_at=NOW - timedelta(minutes=15),
        )
        db.add(incident)
        db.flush()
        incidents[client_id] = incident

        db.add(
            IncidentEvent(
                incident_id=incident.id,
                client_event_id=f"{client_id}-created",
                event_type="incident_created",
                note="Incident filed from the Guardian app.",
                actor_role="user",
                event_timestamp=NOW - age,
            )
        )
        db.add(
            IncidentEvent(
                incident_id=incident.id,
                client_event_id=f"{client_id}-triage",
                event_type="ai_triage_completed",
                note="AI triage summary and missing-information checklist generated.",
                actor_role="system",
                event_timestamp=NOW - age + timedelta(minutes=4),
            )
        )
        if status not in {"draft", "active"}:
            db.add(
                IncidentEvent(
                    incident_id=incident.id,
                    client_event_id=f"{client_id}-status",
                    event_type="status_changed",
                    note=f"Incident moved to {status.replace('_', ' ')}.",
                    actor_role="reviewer",
                    event_timestamp=NOW - timedelta(minutes=30),
                )
            )
        if category in {"snatching", "suspected_theft"}:
            db.add(
                IncidentLocation(
                    incident_id=incident.id,
                    location_label=title.split(" at ")[-1]
                    if " at " in title
                    else "Dhaka, Bangladesh",
                    coordinates_encrypted=encrypt_sensitive(
                        json.dumps({"lat": 23.75, "lng": 90.39})
                    ),
                    accuracy_meters=18.0,
                    consent_granted=True,
                    captured_at=NOW - age,
                )
            )

    drafts = [
        ("dashdemo-inc-01", "on_device", 1),
        ("dashdemo-inc-02", "backend_ai", 2),
        ("dashdemo-inc-03", "on_device", 1),
        ("dashdemo-inc-05", "manual", 1),
        ("dashdemo-inc-06", "backend_ai", 3),
        ("dashdemo-inc-09", "on_device", 1),
    ]
    for client_id, source, version in drafts:
        incident = incidents[client_id]
        payload = build_structured_payload(db, incident)
        db.add(
            ReportDraft(
                incident_id=incident.id,
                version=version,
                is_official_gd=False,
                structured_payload=payload,
                draft_text=build_deterministic_draft(incident, payload),
                source=source,
                user_verified=source == "manual",
                created_at=NOW - timedelta(hours=6),
            )
        )
    return incidents


def _ensure_guard_devices(db, users: dict[str, User]) -> dict[str, GuardDevice]:
    devices: dict[str, GuardDevice] = {}
    for (
        fingerprint,
        owner_email,
        label,
        brand,
        model,
        android,
        armed,
        lockdown,
        online_seconds,
        sharing,
        lat,
        lng,
        battery,
        network,
        sim_state,
    ) in GUARD_DEVICES:
        owner = users[owner_email]
        last_seen = NOW - timedelta(seconds=online_seconds)
        device = GuardDevice(
            user_id=owner.id,
            device_fingerprint=fingerprint,
            label=label,
            manufacturer=brand,
            brand=brand,
            model=model,
            android_version=android,
            app_version="1.1.0",
            security_patch="2026-10-01",
            secure_lock=True,
            device_admin=armed,
            accessibility_enabled=armed,
            overlay_enabled=True,
            notification_listener=True,
            armed=armed,
            lockdown_active=lockdown,
            protection_service_running=armed,
            sim_state=sim_state,
            battery_percent=battery,
            network_type=network,
            last_latitude=lat,
            last_longitude=lng,
            last_location_accuracy=12.0 if sharing else None,
            last_location_at=last_seen if sharing else None,
            last_location_source="guard_emergency" if sharing else None,
            location_sharing=sharing,
            last_seen_at=last_seen,
            last_heartbeat_at=last_seen,
        )
        db.add(device)
        db.flush()
        devices[fingerprint] = device
    return devices


def _ensure_guard_telemetry(
    db, users: dict[str, User], devices: dict[str, GuardDevice], incidents: dict[str, Incident]
) -> None:
    ayesha = devices["dashdemo-fp-ayesha"]
    nusrat = devices["dashdemo-fp-nusrat"]
    rafiq = devices["dashdemo-fp-rafiq"]
    tania = devices["dashdemo-fp-tania"]

    events = [
        (ayesha, incidents["dashdemo-inc-04"], "guard_trigger", "critical", "guard",
         "Guard emergency trigger received after repeated OTP failures.", 6, 23.7509, 90.3932),
        (ayesha, incidents["dashdemo-inc-04"], "location_update", "info", "guard",
         "Emergency location update received.", 7, 23.7509, 90.3932),
        (ayesha, None, "notification_keyword", "warning", "notification",
         "Suspicious OTP message matched the Guard keyword list.", 55, None, None),
        (ayesha, None, "heartbeat_restored", "info", "guard",
         "Device heartbeat restored after network switch.", 180, None, None),
        (nusrat, incidents["dashdemo-inc-07"], "lockdown_engaged", "critical", "guard",
         "Guard lockdown engaged after SIM change while armed.", 9, 23.7287, 90.3985),
        (nusrat, incidents["dashdemo-inc-07"], "sim_state_changed", "critical", "guard",
         "SIM state changed from ready to changed.", 21, 23.7287, 90.3985),
        (nusrat, incidents["dashdemo-inc-07"], "power_menu_dismissed", "warning", "accessibility",
         "System power menu dismissed by the accessibility guard.", 26, 23.7287, 90.3985),
        (nusrat, None, "battery_low", "warning", "guard",
         "Battery dropped below 25% while armed.", 48, None, None),
        (rafiq, None, "app_updated", "info", "system",
         "Guard app updated to 1.1.0.", 300, None, None),
        (rafiq, None, "charger_unplugged", "info", "sensor",
         "Charger unplugged while the device was armed.", 355, None, None),
        (tania, None, "geofence_enter", "info", "sensor",
         "Device entered the home safe zone.", 32, 24.3636, 88.6241),
        (tania, None, "guard_trigger", "warning", "guard",
         "Test emergency trigger from the Guard settings screen.", 120, None, None),
    ]
    for index, (
        device,
        incident,
        event_type,
        severity,
        source,
        note,
        minutes_ago,
        lat,
        lng,
    ) in enumerate(events):
        db.add(
            GuardEvent(
                device_id=device.id,
                user_id=device.user_id,
                incident_id=incident.id if incident else None,
                client_event_id=f"{CLIENT_PREFIX}guard-event-{index:02d}",
                event_type=event_type,
                severity=severity,
                source=source,
                note=note,
                latitude=lat,
                longitude=lng,
                metadata_json={"demo": True},
                occurred_at=NOW - timedelta(minutes=minutes_ago),
            )
        )

    admin = db.query(User).filter(User.email == ADMIN_EMAIL).first()
    admin_id = admin.id if admin else None
    commands = [
        (ayesha, "location_ping", {"reason": "Verify last known location"}, "acknowledged", 40),
        (ayesha, "ring_alarm", {"duration_seconds": 30}, "cancelled", 90),
        (rafiq, "ring_alarm", {"duration_seconds": 30}, "pending", 10),
        (nusrat, "lockdown", {"reason": "Active theft investigation"}, "acknowledged", 8),
        (tania, "location_ping", {"reason": "Routine welfare check"}, "delivered", 25),
    ]
    for device, command, payload, status, minutes_ago in commands:
        requested_at = NOW - timedelta(minutes=minutes_ago)
        db.add(
            GuardCommand(
                device_id=device.id,
                user_id=device.user_id,
                command=command,
                payload_json=payload,
                status=status,
                requested_by_user_id=admin_id,
                requested_at=requested_at,
                delivered_at=requested_at + timedelta(seconds=15)
                if status in {"delivered", "acknowledged"}
                else None,
                acknowledged_at=requested_at + timedelta(seconds=40)
                if status == "acknowledged"
                else None,
                expires_at=requested_at + timedelta(minutes=30),
                result="ok" if status == "acknowledged" else None,
            )
        )

    logs = [
        ("info", "GuardProtectionService", "Protection foreground service started (type=camera|location|dataSync)."),
        ("info", "GuardTriggerManager", "Guard trigger accepted: source=sms keyword=HELP."),
        ("warn", "GuardSmsSender", "Default SIM send returned retryable failure (radio: no service); queued."),
        ("info", "GuardSmsRetryWorker", "SMS retry queue drained: sent=1 pending=0."),
        ("error", "GuardMediaUploadWorker", "Media upload failed (HTTP 403), scheduling retry with backoff."),
        ("info", "GuardMediaUploadWorker", "Media upload succeeded after device reclaim; view link delivered."),
        ("info", "GuardAccessibilityService", "System power menu detected while armed and dismissed."),
        ("info", "GuardPhotoCapture", "Rear camera capture completed (1280x720, 96 KB)."),
        ("info", "GuardPhotoCapture", "Front camera capture completed (1280x720, 88 KB)."),
        ("warn", "GuardLocationHelper", "Fused location timed out after 4s; falling back to GPS provider."),
        ("info", "GuardLocationHelper", "GPS fallback fix acquired (accuracy=14m)."),
        ("info", "GuardNotificationListenerService", "Keyword match in WhatsApp thread; reply context retained."),
        ("warn", "GuardNotificationReplier", "Direct reply action missing; retrying via live notification lookup."),
        ("info", "GuardNotificationReplier", "Photo link reply posted into the triggering chat."),
        ("info", "GuardEventLogger", "Guard event batch uploaded (events=3)."),
        ("info", "GuardSirenService", "Siren started at max alarm volume."),
        ("info", "GuardLockdownController", "Lockdown state persisted; watchdog active."),
        ("warn", "GuardSystemInfo", "SIM ready but SMS capability unverified after reboot."),
        ("info", "GuardSmsStateReceiver", "SIM state change broadcast received; retry worker woken."),
        ("info", "GuardDeviceLogWorker", "Device log batch flushed to backend."),
        ("error", "GuardPhotoCapture", "Camera unavailable (in use by another app); capture skipped."),
        ("info", "GuardForegroundStarter", "Camera-capable FGS promotion succeeded."),
        ("info", "GuardTriggerManager", "Late reply sent after alarm chat cooldown window."),
        ("warn", "GuardRemoteLogger", "Remote log upload skipped: DEVICE_LOG_INGEST_ENABLED=false."),
    ]
    log_devices = [ayesha, nusrat, rafiq, tania]
    for index, (level, tag, message) in enumerate(logs):
        device = log_devices[index % len(log_devices)]
        occurred_at = NOW - timedelta(minutes=(index * 7) + 3)
        db.add(
            DeviceLog(
                device_id=device.device_fingerprint,
                device_label=device.label,
                tester_name="Dashboard Demo" if index % 3 else "QA Tester",
                session_id="dashdemo-session-01",
                app_version="1.1.0",
                android_version=device.android_version,
                client_log_id=f"{CLIENT_PREFIX}log-{index:03d}",
                level=level,
                tag=tag,
                message=message,
                metadata_json={"demo": True, "seq": index},
                occurred_at=occurred_at,
                received_at=occurred_at + timedelta(seconds=2),
            )
        )

    audits = [
        ("auth.login", "user", "user", "Guard admin signed in from the dashboard.", 35),
        ("admin.incident.review", "incident", "reviewer", "Marked incident under review after triage.", 60),
        ("admin.case_file.regenerate", "incident", "admin", "Requested case-file regeneration.", 75),
        ("guard.command.create", "guard_device", "admin", "Queued location ping for Ayesha's Galaxy A54.", 90),
        ("guard.command.cancel", "guard_device", "admin", "Cancelled ring alarm command.", 95),
        ("guard.device_reclaimed", "guard_device", "user", "Device fingerprint re-linked to the signed-in account.", 120),
        ("admin.knowledge.reindex", "knowledge_document", "admin", "Re-indexed knowledge document.", 150),
        ("admin.user.role", "user", "admin", "Changed user role to reviewer.", 180),
        ("auth.login", "user", "reviewer", "Reviewer signed in from the dashboard.", 200),
        ("guard.event.review", "guard_event", "reviewer", "Reviewed critical Guard event cluster.", 220),
        ("admin.knowledge.create", "knowledge_document", "admin", "Added a verified emergency resource document.", 260),
        ("auth.logout", "user", "admin", "Guard admin signed out.", 300),
    ]
    actors = [ayesha, nusrat, rafiq, tania]
    for index, (action, resource_type, role, note, minutes_ago) in enumerate(audits):
        actor = actors[index % len(actors)]
        db.add(
            AuditLog(
                actor_user_id=actor.id,
                actor_role=role,
                action=action,
                resource_type=resource_type,
                resource_id=f"{CLIENT_PREFIX}resource-{index:02d}",
                details={"demo": True, "note": note},
                created_at=NOW - timedelta(minutes=minutes_ago),
            )
        )

    sync_owners = [ayesha, nusrat, rafiq, tania]
    for index in range(8):
        owner = sync_owners[index % len(sync_owners)]
        db.add(
            SyncEvent(
                user_id=owner.id,
                client_event_id=f"{CLIENT_PREFIX}sync-{index:02d}",
                entity_type=["incident", "guard_event", "case_file", "device_log"][index % 4],
                status="processed",
                created_at=NOW - timedelta(minutes=10 + index * 9),
            )
        )


def main() -> None:
    db = SessionLocal()
    try:
        seed_initial_data(db)
        _cleanup(db)
        users = _ensure_users(db)
        incidents = _ensure_incidents(db, users)
        devices = _ensure_guard_devices(db, users)
        _ensure_guard_telemetry(db, users, devices, incidents)
        db.commit()
        print("Dashboard demo data ready.")
        print(f"Admin: {ADMIN_EMAIL} / GuardianAdmin!2026")
        print(f"Demo users (password {PASSWORD}):")
        for email, full_name, *_ in DEMO_USERS:
            print(f"  - {email} ({full_name})")
        print("  - reviewer.demo@guardianai.app (Farhana Islam, reviewer role)")
        print(f"Incidents: {len(incidents)} | Guard devices: {len(devices)}")
    finally:
        db.close()


if __name__ == "__main__":
    main()

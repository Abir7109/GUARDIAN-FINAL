from __future__ import annotations

import json
import logging
from datetime import datetime, timezone
from typing import Any, Optional

from sqlalchemy import func
from sqlalchemy.orm import Session

from app.ai.provider import LLMRouter
from app.core.database import SessionLocal
from app.core.security import decrypt_sensitive
from app.models.entities import (
    AIInteraction,
    ChecklistItem,
    Incident,
    IncidentEvent,
    IncidentLocation,
    ProtectionChecklist,
    ReportDraft,
    User,
    UserProfile,
)
from app.services.admin_alerts import record_admin_alert, record_ai_fallback_alert
from app.services.audit import record_audit

logger = logging.getLogger(__name__)

DRAFT_DISCLAIMER = "DRAFT ONLY — NOT AN OFFICIALLY SUBMITTED GENERAL DIARY"
VALID_CASE_FILE_SOURCES = {"on_device", "backend_ai", "manual"}


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _latest_location(incident: Incident) -> Optional[IncidentLocation]:
    if not incident.locations:
        return None
    return max(incident.locations, key=lambda loc: loc.captured_at or datetime.min.replace(tzinfo=timezone.utc))


def decrypt_incident_coordinates(incident: Incident) -> Optional[dict[str, Any]]:
    """Decrypt the latest consented coordinates for authorized admin views only."""
    location = _latest_location(incident)
    if (
        location is None
        or not location.coordinates_encrypted
        or not location.consent_granted
    ):
        return None
    raw = decrypt_sensitive(location.coordinates_encrypted)
    if not raw:
        return None
    try:
        data = json.loads(raw)
    except (TypeError, ValueError):
        return None
    latitude = data.get("lat")
    longitude = data.get("lng")
    if latitude is None or longitude is None:
        return None
    return {
        "latitude": float(latitude),
        "longitude": float(longitude),
        "accuracy_meters": location.accuracy_meters,
        "captured_at": (location.captured_at or _utcnow()).isoformat(),
        "consent_granted": bool(location.consent_granted),
    }


def _completed_actions(db: Session, user_id: str) -> list[str]:
    checklist = (
        db.query(ProtectionChecklist)
        .filter(ProtectionChecklist.user_id == user_id)
        .first()
    )
    if not checklist:
        return []
    items = db.query(ChecklistItem).filter(ChecklistItem.checklist_id == checklist.id).all()
    return [item.title for item in items if item.is_completed]


def build_structured_payload(db: Session, incident: Incident) -> dict[str, Any]:
    """Canonical, confirmed-fields-only payload shared by sync, AI, and the dashboard."""
    location = _latest_location(incident)
    device_desc = f"{incident.device_brand or 'Not provided'} {incident.device_model or ''}".strip()
    imei_masked = f"***********{incident.imei_last4}" if incident.imei_last4 else "Not provided"
    missing = list(incident.missing_fields or [])
    timeline = sorted(incident.events, key=lambda event: event.event_timestamp or datetime.min.replace(tzinfo=timezone.utc))
    return {
        "incident_id": incident.id,
        "title": incident.title,
        "category": incident.category,
        "status": incident.status,
        "review_status": incident.review_status,
        "is_official_gd": False,
        "disclaimer": DRAFT_DISCLAIMER,
        "occurred_at": (incident.occurred_at or _utcnow()).isoformat(),
        "location": location.location_label if location and location.location_label else "Not provided",
        "location_accuracy_meters": location.accuracy_meters if location else None,
        "coordinates_available": bool(location and location.coordinates_encrypted),
        "device_description": device_desc,
        "imei_masked": imei_masked,
        "narrative": incident.description or "Not provided",
        "actions_completed": _completed_actions(db, incident.user_id),
        "missing_information": missing,
        "timeline": [
            {
                "event_type": event.event_type,
                "note": event.note,
                "actor_role": event.actor_role,
                "timestamp": (event.event_timestamp or event.created_at or _utcnow()).isoformat(),
            }
            for event in timeline
        ],
        "timeline_count": len(timeline),
    }


def build_deterministic_draft(incident: Incident, payload: dict[str, Any]) -> str:
    occurred = incident.occurred_at or _utcnow()
    actions = payload.get("actions_completed") or []
    missing = payload.get("missing_information") or []
    return (
        f"[{DRAFT_DISCLAIMER}]\n\n"
        f"Subject: Draft Case File — {incident.category.replace('_', ' ').title()}\n"
        f"Incident ID: {incident.id}\n"
        f"Date & Time: {occurred.strftime('%Y-%m-%d %H:%M UTC')}\n"
        f"Location: {payload.get('location', 'Not provided')}\n"
        f"Device: {payload.get('device_description', 'Not provided')} (IMEI: {payload.get('imei_masked', 'Not provided')})\n\n"
        f"Incident Narrative:\n{payload.get('narrative', 'Not provided')}\n\n"
        f"Protection Actions Already Taken:\n"
        + ("\n".join(f"- {action}" for action in actions) if actions else "- None recorded yet")
        + "\n\nMissing Details to Verify Before Filing Online GD (https://gd.police.gov.bd/):\n"
        + ("\n".join(f"- {item}" for item in missing) if missing else "- Core fields present; verify NID & invoice.")
    )


def latest_case_file(db: Session, incident_id: str) -> Optional[ReportDraft]:
    return (
        db.query(ReportDraft)
        .filter(ReportDraft.incident_id == incident_id)
        .order_by(ReportDraft.version.desc(), ReportDraft.created_at.desc())
        .first()
    )


def case_file_status(db: Session, incident_id: str) -> str:
    drafts = (
        db.query(ReportDraft)
        .filter(ReportDraft.incident_id == incident_id)
        .order_by(ReportDraft.created_at.desc())
        .all()
    )
    if not drafts:
        return "pending"
    sources = {draft.source for draft in drafts}
    if "backend_ai" in sources:
        return "ai_enhanced"
    if "on_device" in sources:
        return "on_device_draft"
    return "manual_draft"


def _next_version(db: Session, incident_id: str) -> int:
    current = (
        db.query(func.max(ReportDraft.version))
        .filter(ReportDraft.incident_id == incident_id)
        .scalar()
    )
    return int(current or 0) + 1


def _sanitize_device_payload(payload: Optional[dict[str, Any]]) -> dict[str, Any]:
    if not isinstance(payload, dict):
        return {}
    allowed = {
        "trigger_source",
        "on_device_generated_at",
        "device_missing_information",
        "device_timeline_count",
    }
    return {key: payload[key] for key in allowed if key in payload}


def store_on_device_case_file(
    db: Session,
    *,
    incident: Incident,
    draft_text: str,
    actor: Optional[User] = None,
    extra_payload: Optional[dict[str, Any]] = None,
) -> tuple[ReportDraft, bool]:
    """Persist an on-device draft idempotently. Returns (draft, created)."""
    text = (draft_text or "").strip()
    if not text:
        payload = build_structured_payload(db, incident)
        text = build_deterministic_draft(incident, payload)

    existing = (
        db.query(ReportDraft)
        .filter(
            ReportDraft.incident_id == incident.id,
            ReportDraft.source == "on_device",
            ReportDraft.draft_text == text,
        )
        .first()
    )
    if existing:
        return existing, False

    payload = build_structured_payload(db, incident)
    payload.update(_sanitize_device_payload(extra_payload))
    draft = ReportDraft(
        incident_id=incident.id,
        version=_next_version(db, incident.id),
        is_official_gd=False,
        structured_payload=payload,
        draft_text=text,
        source="on_device",
        user_verified=False,
    )
    db.add(draft)
    db.flush()
    db.add(
        IncidentEvent(
            incident_id=incident.id,
            event_type="case_file_generated",
            note="On-device case-file draft synchronized (DRAFT ONLY)",
            actor_role=actor.role if actor else "device",
            event_timestamp=_utcnow(),
        )
    )
    record_audit(
        db,
        actor_user_id=actor.id if actor else None,
        actor_role=actor.role if actor else "device",
        action="case_file.on_device_synced",
        resource_type="report_draft",
        resource_id=draft.id,
        details={"incident_id": incident.id, "version": draft.version},
    )
    return draft, True


def _has_current_ai_enhancement(db: Session, incident_id: str) -> bool:
    latest = latest_case_file(db, incident_id)
    return latest is not None and latest.source == "backend_ai"


async def enhance_case_file(
    incident_id: str,
    *,
    requested_by_user_id: Optional[str] = None,
    actor_role: str = "system",
    force: bool = False,
    feature: str = "case_file_enhancement",
    preferred_provider: str = "gemini",
    model_overrides: Optional[dict[str, str]] = None,
) -> Optional[str]:
    """Build the AI-enhanced draft in its own session so it can run as a background task."""
    db = SessionLocal()
    try:
        incident = db.get(Incident, incident_id)
        if incident is None or incident.deleted_at is not None:
            return None
        owner_profile = (
            db.query(UserProfile)
            .filter(UserProfile.user_id == incident.user_id)
            .first()
        )
        if owner_profile is None or not owner_profile.consent_ai_processing:
            logger.info(
                "Skipping AI case-file enhancement for incident %s: owner AI consent disabled",
                incident_id,
            )
            return None
        if not force and _has_current_ai_enhancement(db, incident_id):
            return latest_case_file(db, incident_id).id  # type: ignore[union-attr]

        payload = build_structured_payload(db, incident)
        deterministic = build_deterministic_draft(incident, payload)
        prompt = (
            "Create an AI-enhanced case-file draft for Guardian AI using ONLY the confirmed "
            "fields below. Prefix the response with the exact disclaimer "
            f"'{DRAFT_DISCLAIMER}'. Never invent facts, suspect identities, exact coordinates, "
            "phone numbers, or IMEIs. Keep missing fields explicit.\n"
            f"{json.dumps(payload, ensure_ascii=False)}"
        )
        result = await LLMRouter().generate(
            user_prompt=prompt,
            deterministic_fallback_text=deterministic,
            contains_sensitive_incident_data=True,
            preferred_provider=preferred_provider,
            model_overrides=model_overrides,
        )
        record_ai_fallback_alert(
            db,
            feature=feature,
            provider=result.provider,
            model=result.model,
            error=result.error,
            resource_type="incident",
            resource_id=incident.id,
        )

        payload_with_ai = dict(payload)
        payload_with_ai["ai_provider"] = result.provider
        payload_with_ai["ai_model"] = result.model
        payload_with_ai["ai_used_fallback"] = result.used_fallback
        draft = ReportDraft(
            incident_id=incident.id,
            version=_next_version(db, incident.id),
            is_official_gd=False,
            structured_payload=payload_with_ai,
            draft_text=result.text,
            source="backend_ai",
            user_verified=False,
        )
        db.add(draft)
        db.add(
            AIInteraction(
                user_id=requested_by_user_id,
                incident_id=incident.id,
                feature=feature,
                provider=result.provider,
                model_name=result.model,
                used_fallback=result.used_fallback,
                latency_ms=result.latency_ms,
                prompt_tokens=result.prompt_tokens,
                completion_tokens=result.completion_tokens,
                status="success" if not result.error else "fallback",
            )
        )
        db.add(
            IncidentEvent(
                incident_id=incident.id,
                event_type="case_file_enhanced",
                note=f"Backend AI case-file enhancement stored via {result.provider}",
                actor_role=actor_role,
                event_timestamp=_utcnow(),
            )
        )
        record_audit(
            db,
            actor_user_id=requested_by_user_id,
            actor_role=actor_role,
            action="case_file.ai_enhanced",
            resource_type="report_draft",
            resource_id=draft.id,
            details={
                "incident_id": incident.id,
                "provider": result.provider,
                "used_fallback": result.used_fallback,
            },
        )
        db.commit()
        return draft.id
    except Exception as exc:  # noqa: BLE001 - background task must never crash the API
        logger.exception("Case-file AI enhancement failed for incident %s", incident_id)
        db.rollback()
        try:
            record_admin_alert(
                db,
                category="ai",
                severity="error",
                title="Case-file AI enhancement failed",
                message=(
                    f"The AI case-file draft could not be generated for incident "
                    f"{incident_id}. {type(exc).__name__}: {str(exc)[:200]}"
                ),
                resource_type="incident",
                resource_id=incident_id,
                details={"feature": feature, "error_type": type(exc).__name__},
                dedupe_minutes=15,
                commit=True,
            )
        except Exception:  # noqa: BLE001 - alerting must never crash the background task
            db.rollback()
            logger.exception("Could not record case-file failure alert")
        return None
    finally:
        db.close()


def handle_incident_case_file_sync(db: Session, user: User, payload: dict[str, Any], client_event_id: str) -> Incident:
    client_incident_id = str(payload.get("client_incident_id") or "").strip()
    if not client_incident_id:
        raise ValueError("Case-file payload is missing client_incident_id")
    incident = (
        db.query(Incident)
        .filter(
            Incident.client_incident_id == client_incident_id,
            Incident.user_id == user.id,
            Incident.deleted_at.is_(None),
        )
        .first()
    )
    if incident is None:
        raise ValueError("Target incident not found for case-file sync")

    draft_text = str(payload.get("draft_text") or payload.get("report_draft_text") or "").strip()
    store_on_device_case_file(
        db,
        incident=incident,
        draft_text=draft_text,
        actor=user,
        extra_payload={
            "trigger_source": payload.get("trigger_source"),
            "on_device_generated_at": payload.get("generated_at"),
            "device_missing_information": payload.get("missing_information"),
            "device_timeline_count": payload.get("timeline_count"),
        },
    )
    return incident

from __future__ import annotations

from datetime import datetime, timedelta, timezone
from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Query
from sqlalchemy import func
from sqlalchemy.orm import Session

from app.ai.provider import LLMRouter
from app.core.config import get_settings
from app.core.database import get_db
from app.core.security import require_roles
from app.ml.inference import MLInferenceService
from app.models.entities import (
    AIInteraction,
    AuditLog,
    GuardCommand,
    GuardDevice,
    GuardEvent,
    Incident,
    IncidentEvent,
    KnowledgeDocument,
    ModelPrediction,
    ReportDraft,
    ReportReview,
    SyncEvent,
    User,
)
from app.rag.pipeline import HybridRAGPipeline
from app.schemas.dto import (
    AdminGuardCommandCreate,
    AdminReviewRequest,
    KnowledgeDocCreate,
    RoleUpdateRequest,
)
from app.services.audit import record_audit
from app.services.case_file import (
    build_structured_payload,
    case_file_status,
    decrypt_incident_coordinates,
    enhance_case_file,
    latest_case_file,
)

router = APIRouter(prefix="/admin", tags=["Administration & Reviewer"])
rag_pipeline = HybridRAGPipeline()
ml_service = MLInferenceService()
llm_router = LLMRouter()

# Reviewer decisions are a subset of the incident state machine. Reviewers may
# close an incident straight from the queue, but cannot resurrect closed or
# cancelled incidents or skip the review pipeline.
REVIEWER_DECISION_TRANSITIONS: dict[str, set[str]] = {
    "submitted_for_review": {"under_review", "additional_info_requested", "closed"},
    "under_review": {"additional_info_requested", "approved", "closed"},
    "additional_info_requested": {"under_review", "closed"},
    "approved": {"closed"},
}


def _as_utc(value: datetime | None) -> datetime | None:
    if value is None:
        return None
    return value if value.tzinfo else value.replace(tzinfo=timezone.utc)


def _age_seconds(now: datetime, value: datetime | None) -> int | None:
    aware = _as_utc(value)
    if aware is None:
        return None
    return max(0, int((now - aware).total_seconds()))


@router.get("/dashboard")
def get_admin_dashboard(
    admin_user: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    total_incidents = db.query(Incident).filter(Incident.deleted_at.is_(None)).count()
    active_incidents = (
        db.query(Incident)
        .filter(Incident.deleted_at.is_(None), Incident.status == "active")
        .count()
    )
    awaiting_review = (
        db.query(Incident)
        .filter(
            Incident.deleted_at.is_(None),
            Incident.status.in_(["submitted_for_review", "under_review", "additional_info_requested"]),
        )
        .count()
    )
    closed_incidents = (
        db.query(Incident)
        .filter(Incident.deleted_at.is_(None), Incident.status.in_(["closed", "approved"]))
        .count()
    )

    by_status = dict(
        db.query(Incident.status, func.count(Incident.id))
        .filter(Incident.deleted_at.is_(None))
        .group_by(Incident.status)
        .all()
    )
    by_category = dict(
        db.query(Incident.category, func.count(Incident.id))
        .filter(Incident.deleted_at.is_(None))
        .group_by(Incident.category)
        .all()
    )
    recent_events = (
        db.query(IncidentEvent)
        .order_by(IncidentEvent.created_at.desc())
        .limit(10)
        .all()
    )
    total_syncs = db.query(SyncEvent).count()
    online_since = datetime.now(timezone.utc) - timedelta(minutes=10)

    return {
        "metrics": {
            "total_incidents": total_incidents,
            "active_incidents": active_incidents,
            "awaiting_review": awaiting_review,
            "closed_incidents": closed_incidents,
            "total_synced_outbox_events": total_syncs,
            "guard_devices": db.query(GuardDevice).count(),
            "guard_devices_online": (
                db.query(GuardDevice)
                .filter(GuardDevice.last_seen_at >= online_since)
                .count()
            ),
            "guard_lockdowns_active": (
                db.query(GuardDevice)
                .filter(GuardDevice.lockdown_active.is_(True))
                .count()
            ),
        },
        "status_breakdown": by_status,
        "category_breakdown": by_category,
        "recent_activity": [
            {
                "id": e.id,
                "incident_id": e.incident_id,
                "event_type": e.event_type,
                "note": e.note,
                "actor_role": e.actor_role,
                "timestamp": e.event_timestamp.isoformat(),
            }
            for e in recent_events
        ],
        "system_health": {
            "database": "connected",
            "ml_models_loaded": ml_service.is_ready,
            "ml_model_version": ml_service.metadata.get("model_version", "unavailable"),
        },
    }


@router.get("/incidents")
def list_admin_incidents(
    status_filter: str | None = Query(default=None, alias="status"),
    reviewer: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    q = db.query(Incident).filter(Incident.deleted_at.is_(None))
    if status_filter:
        q = q.filter(Incident.status == status_filter)
    rows = q.order_by(Incident.updated_at.desc()).limit(100).all()
    items: list[dict] = []
    for inc in rows:
        file_status = case_file_status(db, inc.id)
        items.append(
            {
                "id": inc.id,
                "user_id": inc.user_id,
                "title": inc.title,
                "category": inc.category,
                "status": inc.status,
                "review_status": inc.review_status,
                "device_brand": inc.device_brand,
                "device_model": inc.device_model,
                "device_name": " ".join(
                    part for part in [inc.device_brand, inc.device_model] if part
                )
                or None,
                "imei_masked": f"***********{inc.imei_last4}" if inc.imei_last4 else None,
                "case_file_status": file_status,
                "has_case_file": file_status != "pending",
                "ai_summary": inc.ai_summary,
                "missing_fields": inc.missing_fields or [],
                "reviewer_notes": inc.reviewer_notes,
                "occurred_at": inc.occurred_at.isoformat(),
                "updated_at": inc.updated_at.isoformat(),
            }
        )
    return items


@router.post("/incidents/{incident_id}/review")
def review_incident(
    incident_id: str,
    body: AdminReviewRequest,
    reviewer: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    inc = db.get(Incident, incident_id)
    if not inc or inc.deleted_at is not None:
        raise HTTPException(status_code=404, detail="Incident not found")

    allowed_decisions = REVIEWER_DECISION_TRANSITIONS.get(inc.status, set())
    if body.decision not in allowed_decisions:
        raise HTTPException(
            status_code=400,
            detail=(
                f"Review decision '{body.decision}' is not allowed while incident "
                f"status is '{inc.status}'"
            ),
        )

    prev = inc.status
    inc.status = body.decision
    inc.review_status = body.decision
    inc.reviewer_notes = body.notes

    review = ReportReview(
        incident_id=inc.id,
        reviewer_id=reviewer.id,
        decision=body.decision,
        notes=body.notes,
    )
    db.add(review)
    db.add(
        IncidentEvent(
            incident_id=inc.id,
            event_type="reviewer_decision",
            note=f"Reviewer set status {prev} -> {body.decision}: {body.notes}",
            actor_role=reviewer.role,
        )
    )
    record_audit(
        db,
        actor_user_id=reviewer.id,
        actor_role=reviewer.role,
        action="admin.incident_reviewed",
        resource_type="incident",
        resource_id=inc.id,
        details={"from": prev, "to": body.decision},
    )
    db.commit()
    return {
        "incident_id": inc.id,
        "status": inc.status,
        "review_status": inc.review_status,
        "reviewer_notes": inc.reviewer_notes,
        "disclaimer": "Internal review completed. Reviewer approval does NOT submit a police report.",
    }


@router.get("/users")
def list_users(
    admin: User = Depends(require_roles("admin")),
    db: Session = Depends(get_db),
):
    users = db.query(User).filter(User.deleted_at.is_(None)).order_by(User.created_at.desc()).all()
    return [
        {
            "id": u.id,
            "email": u.email,
            "role": u.role,
            "is_active": u.is_active,
            "full_name": u.profile.full_name if u.profile else u.email,
            "preferred_language": u.profile.preferred_language if u.profile else "en",
            "created_at": u.created_at.isoformat(),
        }
        for u in users
    ]


@router.patch("/users/{user_id}/role")
def update_user_role(
    user_id: str,
    body: RoleUpdateRequest,
    admin: User = Depends(require_roles("admin")),
    db: Session = Depends(get_db),
):
    target = db.get(User, user_id)
    if not target:
        raise HTTPException(status_code=404, detail="User not found")

    losing_admin = target.role == "admin" and (
        body.role != "admin" or body.is_active is False
    )
    if losing_admin:
        other_active_admins = (
            db.query(User)
            .filter(
                User.role == "admin",
                User.is_active.is_(True),
                User.deleted_at.is_(None),
                User.id != target.id,
            )
            .count()
        )
        if other_active_admins == 0:
            raise HTTPException(
                status_code=400,
                detail="Cannot remove the last active admin account",
            )

    prev_role = target.role
    target.role = body.role
    if body.is_active is not None:
        target.is_active = body.is_active
    record_audit(
        db,
        actor_user_id=admin.id,
        actor_role=admin.role,
        action="admin.user_role_updated",
        resource_type="user",
        resource_id=target.id,
        details={"from_role": prev_role, "to_role": body.role, "is_active": target.is_active},
    )
    db.commit()
    return {"user_id": target.id, "role": target.role, "is_active": target.is_active}


@router.get("/knowledge")
def list_knowledge_docs(
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    rag_pipeline.ingest_default_if_empty(db)
    docs = db.query(KnowledgeDocument).order_by(KnowledgeDocument.id.asc()).all()
    return [
        {
            "id": d.id,
            "title": d.title,
            "publisher": d.publisher,
            "source_url": d.source_url,
            "last_verified": d.last_verified,
            "language": d.language,
            "jurisdiction": d.jurisdiction,
            "trust_level": d.trust_level,
            "is_active": d.is_active,
        }
        for d in docs
    ]


@router.post("/knowledge", status_code=201)
def add_knowledge_doc(
    body: KnowledgeDocCreate,
    admin: User = Depends(require_roles("admin")),
    db: Session = Depends(get_db),
):
    if db.get(KnowledgeDocument, body.id):
        raise HTTPException(status_code=409, detail="Document ID already exists")
    doc = KnowledgeDocument(
        id=body.id,
        title=body.title,
        publisher=body.publisher,
        source_url=body.source_url,
        date_retrieved=datetime.now(timezone.utc).strftime("%Y-%m-%d"),
        last_verified=body.last_verified,
        language=body.language,
        jurisdiction=body.jurisdiction,
        content=body.content,
        is_active=True,
    )
    db.add(doc)
    db.flush()
    chunks_count = rag_pipeline.reindex_document(db, doc)
    record_audit(
        db,
        actor_user_id=admin.id,
        actor_role=admin.role,
        action="admin.knowledge_added",
        resource_type="knowledge_document",
        resource_id=doc.id,
        details={"chunks": chunks_count},
    )
    db.commit()
    return {"id": doc.id, "chunks_indexed": chunks_count}


@router.post("/knowledge/{doc_id}/toggle")
def toggle_knowledge_doc(
    doc_id: str,
    admin: User = Depends(require_roles("admin")),
    db: Session = Depends(get_db),
):
    doc = db.get(KnowledgeDocument, doc_id)
    if not doc:
        raise HTTPException(status_code=404, detail="Document not found")
    doc.is_active = not doc.is_active
    record_audit(
        db,
        actor_user_id=admin.id,
        actor_role=admin.role,
        action="admin.knowledge_toggled",
        resource_type="knowledge_document",
        resource_id=doc.id,
        details={"is_active": doc.is_active},
    )
    db.commit()
    return {"id": doc.id, "is_active": doc.is_active}


@router.post("/knowledge/{doc_id}/reindex")
def reindex_knowledge_doc(
    doc_id: str,
    admin: User = Depends(require_roles("admin")),
    db: Session = Depends(get_db),
):
    doc = db.get(KnowledgeDocument, doc_id)
    if not doc:
        raise HTTPException(status_code=404, detail="Document not found")
    count = rag_pipeline.reindex_document(db, doc)
    doc.last_verified = datetime.now(timezone.utc).strftime("%Y-%m-%d")
    record_audit(
        db,
        actor_user_id=admin.id,
        actor_role=admin.role,
        action="admin.knowledge_reindexed",
        resource_type="knowledge_document",
        resource_id=doc.id,
        details={"chunks": count},
    )
    db.commit()
    return {"id": doc.id, "chunks_indexed": count, "last_verified": doc.last_verified}


@router.get("/ai-monitoring")
def get_ai_monitoring(
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    settings = get_settings()
    interactions = db.query(AIInteraction).all()
    total = len(interactions)
    fallback_count = sum(1 for i in interactions if i.used_fallback)
    avg_latency = round(sum(i.latency_ms for i in interactions) / total, 2) if total else 0.0
    total_tokens = sum(i.prompt_tokens + i.completion_tokens for i in interactions)
    ml_count = db.query(ModelPrediction).count()
    feature_counts = dict(
        db.query(AIInteraction.feature, func.count(AIInteraction.id))
        .group_by(AIInteraction.feature)
        .all()
    )
    provider_counts = dict(
        db.query(AIInteraction.provider, func.count(AIInteraction.id))
        .group_by(AIInteraction.provider)
        .all()
    )
    recent = (
        db.query(AIInteraction)
        .order_by(AIInteraction.created_at.desc())
        .limit(20)
        .all()
    )

    return {
        "llm_config": {
            "primary_provider": settings.llm_primary_provider,
            "fallback_provider": settings.llm_fallback_provider,
            "groq_model": settings.groq_model,
            "gemini_model": settings.gemini_model,
            "groq_configured": bool(settings.groq_api_key),
            "gemini_configured": bool(settings.gemini_api_key),
        },
        "ai_stats": {
            "total_requests": total,
            "fallback_requests": fallback_count,
            "avg_latency_ms": avg_latency,
            "total_tokens": total_tokens,
        },
        "ml_stats": {
            "models_loaded": ml_service.is_ready,
            "model_version": ml_service.metadata.get("model_version", "unavailable"),
            "best_activity_classifier": ml_service.metadata.get("best_activity_classifier", "unavailable"),
            "best_anomaly_detector": ml_service.metadata.get("best_anomaly_detector", "unavailable"),
            "total_inferences": ml_count,
        },
        "feature_breakdown": feature_counts,
        "provider_breakdown": provider_counts,
        "recent_interactions": [
            {
                "id": i.id,
                "feature": i.feature,
                "provider": i.provider,
                "model_name": i.model_name,
                "used_fallback": i.used_fallback,
                "latency_ms": i.latency_ms,
                "prompt_tokens": i.prompt_tokens,
                "completion_tokens": i.completion_tokens,
                "status": i.status,
                "created_at": i.created_at.isoformat(),
            }
            for i in recent
        ],
    }


@router.get("/ai/briefing")
async def get_ai_briefing(
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    total_incidents = db.query(Incident).filter(Incident.deleted_at.is_(None)).count()
    awaiting_review = (
        db.query(Incident)
        .filter(
            Incident.deleted_at.is_(None),
            Incident.status.in_(["submitted_for_review", "under_review", "additional_info_requested"]),
        )
        .count()
    )
    active_incidents = (
        db.query(Incident)
        .filter(Incident.deleted_at.is_(None), Incident.status == "active")
        .count()
    )
    since = datetime.now(timezone.utc) - timedelta(hours=24)
    critical_events = (
        db.query(GuardEvent)
        .filter(GuardEvent.severity == "critical", GuardEvent.occurred_at >= since)
        .count()
    )
    online_since = datetime.now(timezone.utc) - timedelta(minutes=10)
    total_devices = db.query(GuardDevice).count()
    online_devices = (
        db.query(GuardDevice).filter(GuardDevice.last_seen_at >= online_since).count()
    )
    lockdowns = (
        db.query(GuardDevice).filter(GuardDevice.lockdown_active.is_(True)).count()
    )
    category_rows = (
        db.query(Incident.category, func.count(Incident.id))
        .filter(Incident.deleted_at.is_(None))
        .group_by(Incident.category)
        .order_by(func.count(Incident.id).desc())
        .first()
    )
    top_category = category_rows[0] if category_rows else "none"
    ai_total = db.query(AIInteraction).count()
    ai_fallback = db.query(AIInteraction).filter(AIInteraction.used_fallback.is_(True)).count()

    deterministic = (
        f"Operational briefing: {total_incidents} total incidents, {active_incidents} active, "
        f"{awaiting_review} awaiting review. Top category: {top_category.replace('_', ' ')}. "
        f"Guard fleet: {online_devices}/{total_devices} online, {lockdowns} lockdown(s), "
        f"{critical_events} critical event(s) in the last 24 hours. "
        f"AI layer: {ai_total} request(s), {ai_fallback} fallback(s). "
        "Recommended next action: clear the review queue and verify any active emergency case files."
    )
    prompt = (
        "Write a concise 3-bullet operations briefing for a Guardian AI reviewer. "
        "Use ONLY the stats below. Do not invent names, numbers, or incidents. "
        "End with one recommended action.\n"
        f"Stats:\n{deterministic}"
    )
    res = await llm_router.generate(
        user_prompt=prompt,
        deterministic_fallback_text=deterministic,
        contains_sensitive_incident_data=False,
        preferred_provider="groq",
    )
    return {
        "briefing": res.text,
        "provider_used": res.provider,
        "model_used": res.model,
        "used_fallback": res.used_fallback,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "stats": {
            "total_incidents": total_incidents,
            "active_incidents": active_incidents,
            "awaiting_review": awaiting_review,
            "online_devices": online_devices,
            "total_devices": total_devices,
            "lockdowns": lockdowns,
            "critical_events_24h": critical_events,
            "top_category": top_category,
            "ai_requests": ai_total,
            "ai_fallbacks": ai_fallback,
        },
    }


@router.get("/audit-logs")
def list_audit_logs(
    limit: int = Query(default=100, ge=1, le=500),
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    logs = db.query(AuditLog).order_by(AuditLog.created_at.desc()).limit(limit).all()
    return [
        {
            "id": l.id,
            "actor_user_id": l.actor_user_id,
            "actor_role": l.actor_role,
            "action": l.action,
            "resource_type": l.resource_type,
            "resource_id": l.resource_id,
            "details": l.details,
            "created_at": l.created_at.isoformat(),
        }
        for l in logs
    ]


@router.get("/guard/devices")
def list_guard_devices(
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    devices = db.query(GuardDevice).order_by(GuardDevice.last_seen_at.desc()).all()
    now = datetime.now(timezone.utc)
    result = []
    for device in devices:
        owner = db.get(User, device.user_id)
        age_seconds = _age_seconds(now, device.last_seen_at)
        location_age_seconds = _age_seconds(now, device.last_location_at)
        pending_commands = (
            db.query(GuardCommand)
            .filter(GuardCommand.device_id == device.id, GuardCommand.status == "pending")
            .count()
        )
        result.append(
            {
                "id": device.id,
                "user_id": device.user_id,
                "user_email": owner.email if owner else None,
                "user_name": owner.profile.full_name if owner and owner.profile else None,
                "device_fingerprint": device.device_fingerprint,
                "label": device.label,
                "manufacturer": device.manufacturer,
                "brand": device.brand,
                "model": device.model,
                "android_version": device.android_version,
                "app_version": device.app_version,
                "security_patch": device.security_patch,
                "secure_lock": device.secure_lock,
                "device_admin": device.device_admin,
                "accessibility_enabled": device.accessibility_enabled,
                "overlay_enabled": device.overlay_enabled,
                "notification_listener": device.notification_listener,
                "armed": device.armed,
                "lockdown_active": device.lockdown_active,
                "protection_service_running": device.protection_service_running,
                "sim_state": device.sim_state,
                "battery_percent": device.battery_percent,
                "network_type": device.network_type,
                "pending_commands": pending_commands,
                "online": age_seconds is not None and age_seconds <= 600,
                "seconds_since_seen": age_seconds,
                "last_seen_at": device.last_seen_at.isoformat() if device.last_seen_at else None,
                "last_heartbeat_at": (
                    device.last_heartbeat_at.isoformat() if device.last_heartbeat_at else None
                ),
                "last_latitude": device.last_latitude,
                "last_longitude": device.last_longitude,
                "last_location_accuracy": device.last_location_accuracy,
                "last_location_at": (
                    device.last_location_at.isoformat() if device.last_location_at else None
                ),
                "last_location_source": device.last_location_source,
                "location_sharing": device.location_sharing,
                "location_age_seconds": location_age_seconds,
            }
        )
    return result


@router.get("/guard/live-map")
def get_guard_live_map(
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    now = datetime.now(timezone.utc)
    devices = db.query(GuardDevice).order_by(GuardDevice.last_seen_at.desc()).all()
    device_items = []
    for device in devices:
        owner = db.get(User, device.user_id)
        age_seconds = _age_seconds(now, device.last_seen_at)
        device_items.append(
            {
                "id": device.id,
                "user_id": device.user_id,
                "user_email": owner.email if owner else None,
                "user_name": owner.profile.full_name if owner and owner.profile else None,
                "label": device.label,
                "brand": device.brand,
                "model": device.model,
                "online": age_seconds is not None and age_seconds <= 600,
                "armed": device.armed,
                "lockdown_active": device.lockdown_active,
                "battery_percent": device.battery_percent,
                "network_type": device.network_type,
                "sim_state": device.sim_state,
                "location_sharing": device.location_sharing,
                "latitude": device.last_latitude,
                "longitude": device.last_longitude,
                "accuracy_meters": device.last_location_accuracy,
                "location_source": device.last_location_source,
                "last_location_at": (
                    device.last_location_at.isoformat() if device.last_location_at else None
                ),
                "location_age_seconds": _age_seconds(now, device.last_location_at),
                "last_seen_at": device.last_seen_at.isoformat() if device.last_seen_at else None,
                "seconds_since_seen": age_seconds,
            }
        )

    cutoff = now - timedelta(minutes=30)
    recent_events = (
        db.query(GuardEvent)
        .filter(GuardEvent.occurred_at >= cutoff, GuardEvent.incident_id.isnot(None))
        .order_by(GuardEvent.occurred_at.desc())
        .limit(200)
        .all()
    )
    emergencies: dict[str, dict] = {}
    for event in recent_events:
        if not event.incident_id or event.incident_id in emergencies:
            continue
        incident = db.get(Incident, event.incident_id)
        if incident is None or incident.deleted_at is not None:
            continue
        if incident.status not in {"active", "under_review", "additional_info_requested"}:
            continue
        if event.severity not in {"critical", "warning"} and event.event_type not in {
            "incident_created",
            "lockdown_engaged",
            "power_menu_dismissed",
            "guard_trigger",
        }:
            continue
        device = db.get(GuardDevice, event.device_id)
        latitude = event.latitude if event.latitude is not None else (
            device.last_latitude if device else None
        )
        longitude = event.longitude if event.longitude is not None else (
            device.last_longitude if device else None
        )
        emergencies[incident.id] = {
            "incident_id": incident.id,
            "device_id": event.device_id,
            "device_label": device.label if device else None,
            "title": incident.title,
            "category": incident.category,
            "status": incident.status,
            "severity": event.severity,
            "source": event.source or event.event_type,
            "note": event.note,
            "latitude": latitude,
            "longitude": longitude,
            "occurred_at": event.occurred_at.isoformat(),
            "case_file_status": case_file_status(db, incident.id),
        }

    return {
        "generated_at": now.isoformat(),
        "devices": device_items,
        "emergencies": list(emergencies.values()),
    }


@router.get("/guard/events")
def list_guard_events(
    device_id: str | None = Query(default=None),
    severity: str | None = Query(default=None),
    limit: int = Query(default=100, ge=1, le=500),
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    query = db.query(GuardEvent)
    if device_id:
        query = query.filter(GuardEvent.device_id == device_id)
    if severity:
        query = query.filter(GuardEvent.severity == severity)
    events = query.order_by(GuardEvent.occurred_at.desc()).limit(limit).all()
    return [
        {
            "id": event.id,
            "device_id": event.device_id,
            "incident_id": event.incident_id,
            "event_type": event.event_type,
            "severity": event.severity,
            "source": event.source,
            "note": event.note,
            "latitude": event.latitude,
            "longitude": event.longitude,
            "metadata": event.metadata_json,
            "occurred_at": event.occurred_at.isoformat(),
        }
        for event in events
    ]


@router.get("/case-files")
def list_case_files(
    source_filter: str | None = Query(default=None, alias="source"),
    status_filter: str | None = Query(default=None, alias="status"),
    limit: int = Query(default=100, ge=1, le=500),
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    drafts = db.query(ReportDraft).order_by(ReportDraft.created_at.desc()).all()
    latest_by_incident: dict[str, ReportDraft] = {}
    for draft in drafts:
        current = latest_by_incident.get(draft.incident_id)
        if current is None or draft.version > current.version:
            latest_by_incident[draft.incident_id] = draft

    items: list[dict] = []
    for incident_id, draft in latest_by_incident.items():
        incident = db.get(Incident, incident_id)
        if incident is None or incident.deleted_at is not None:
            continue
        if status_filter and incident.status != status_filter:
            continue
        if source_filter and draft.source != source_filter:
            continue
        owner = db.get(User, incident.user_id)
        payload = draft.structured_payload or {}
        items.append(
            {
                "id": draft.id,
                "incident_id": incident.id,
                "incident_title": incident.title,
                "category": incident.category,
                "incident_status": incident.status,
                "review_status": incident.review_status,
                "device_name": " ".join(
                    part for part in [incident.device_brand, incident.device_model] if part
                )
                or None,
                "imei_masked": f"***********{incident.imei_last4}"
                if incident.imei_last4
                else None,
                "version": draft.version,
                "source": draft.source,
                "case_file_status": case_file_status(db, incident.id),
                "is_official_gd": draft.is_official_gd,
                "draft_preview": (draft.draft_text or "")[:240],
                "missing_information": payload.get("missing_information", []),
                "owner_email": owner.email if owner else None,
                "owner_name": owner.profile.full_name if owner and owner.profile else None,
                "created_at": draft.created_at.isoformat(),
            }
        )
        if len(items) >= limit:
            break
    return items


@router.get("/incidents/{incident_id}/case-file")
def get_admin_incident_case_file(
    incident_id: str,
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    incident = db.get(Incident, incident_id)
    if incident is None or incident.deleted_at is not None:
        raise HTTPException(status_code=404, detail="Incident not found")

    draft = latest_case_file(db, incident_id)
    payload = (
        draft.structured_payload
        if draft is not None and isinstance(draft.structured_payload, dict)
        else build_structured_payload(db, incident)
    )
    owner = db.get(User, incident.user_id)
    return {
        "incident_id": incident.id,
        "title": incident.title,
        "category": incident.category,
        "status": incident.status,
        "review_status": incident.review_status,
        "device_name": " ".join(
            part for part in [incident.device_brand, incident.device_model] if part
        )
        or None,
        "imei_masked": f"***********{incident.imei_last4}"
        if incident.imei_last4
        else None,
        "case_file_status": case_file_status(db, incident.id),
        "is_official_gd": False,
        "disclaimer": payload.get(
            "disclaimer", "DRAFT ONLY — NOT AN OFFICIALLY SUBMITTED GENERAL DIARY"
        ),
        "structured_payload": payload,
        "draft_text": draft.draft_text if draft else None,
        "draft_source": draft.source if draft else None,
        "draft_version": draft.version if draft else None,
        "draft_created_at": draft.created_at.isoformat() if draft else None,
        "coordinates": decrypt_incident_coordinates(incident),
        "timeline": payload.get("timeline", []),
        "missing_information": payload.get("missing_information", []),
        "owner": {
            "user_id": incident.user_id,
            "email": owner.email if owner else None,
            "name": owner.profile.full_name if owner and owner.profile else None,
        },
    }


@router.post("/case-files/{incident_id}/regenerate", status_code=202)
def regenerate_case_file(
    incident_id: str,
    background_tasks: BackgroundTasks,
    admin: User = Depends(require_roles("admin")),
    db: Session = Depends(get_db),
):
    incident = db.get(Incident, incident_id)
    if incident is None or incident.deleted_at is not None:
        raise HTTPException(status_code=404, detail="Incident not found")
    background_tasks.add_task(
        enhance_case_file,
        incident_id,
        requested_by_user_id=admin.id,
        actor_role=admin.role,
        force=True,
    )
    record_audit(
        db,
        actor_user_id=admin.id,
        actor_role=admin.role,
        action="admin.case_file_regenerate_requested",
        resource_type="incident",
        resource_id=incident.id,
    )
    db.commit()
    return {"incident_id": incident.id, "status": "queued"}


@router.post("/guard/commands", status_code=201)
def create_guard_command(
    body: AdminGuardCommandCreate,
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    device = db.get(GuardDevice, body.device_id)
    if not device:
        raise HTTPException(status_code=404, detail="Guard device not found")
    if body.command == "request_location_ping" and admin.role != "admin":
        raise HTTPException(
            status_code=403,
            detail="Only an admin can queue a location ping request",
        )

    command = GuardCommand(
        device_id=device.id,
        user_id=device.user_id,
        command=body.command,
        payload_json={
            **body.payload,
            "reason": body.reason,
            "requires_local_authorization": False,
            "requested_by": admin.id,
        },
        status="pending",
        requested_by_user_id=admin.id,
        expires_at=datetime.now(timezone.utc) + timedelta(minutes=body.expires_in_minutes),
    )
    db.add(command)
    record_audit(
        db,
        actor_user_id=admin.id,
        actor_role=admin.role,
        action="admin.guard_command_queued",
        resource_type="guard_device",
        resource_id=device.id,
        details={
            "command": body.command,
            "reason": body.reason,
            "expires_in_minutes": body.expires_in_minutes,
            "requires_local_authorization": False,
            "user_id": device.user_id,
        },
    )
    db.commit()
    return {
        "id": command.id,
        "status": command.status,
        "command": command.command,
        "reason": body.reason,
        "expires_at": command.expires_at.isoformat() if command.expires_at else None,
        "note": (
            "Command queued for the next device telemetry sync (up to 15 minutes). "
            "Location pings are accepted while Guard is armed; routine location sharing "
            "is already mandatory while armed."
        ),
    }


@router.post("/guard/commands/{command_id}/cancel")
def cancel_guard_command(
    command_id: str,
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    command = db.get(GuardCommand, command_id)
    if not command:
        raise HTTPException(status_code=404, detail="Guard command not found")
    if command.status not in {"pending", "delivered"}:
        raise HTTPException(status_code=409, detail="Only pending or delivered commands can be cancelled")
    command.status = "cancelled"
    command.last_error = f"Cancelled by {admin.role}"
    record_audit(
        db,
        actor_user_id=admin.id,
        actor_role=admin.role,
        action="admin.guard_command_cancelled",
        resource_type="guard_command",
        resource_id=command.id,
        details={"device_id": command.device_id, "command": command.command},
    )
    db.commit()
    return {"id": command.id, "status": command.status}


@router.get("/guard/commands")
def list_guard_commands(
    device_id: str | None = Query(default=None),
    status_filter: str | None = Query(default=None, alias="status"),
    command_filter: str | None = Query(default=None, alias="command"),
    limit: int = Query(default=50, ge=1, le=200),
    admin: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
):
    query = db.query(GuardCommand)
    if device_id:
        query = query.filter(GuardCommand.device_id == device_id)
    if status_filter:
        query = query.filter(GuardCommand.status == status_filter)
    if command_filter:
        query = query.filter(GuardCommand.command == command_filter)
    commands = query.order_by(GuardCommand.requested_at.desc()).limit(limit).all()
    return [
        {
            "id": command.id,
            "device_id": command.device_id,
            "command": command.command,
            "status": command.status,
            "reason": (command.payload_json or {}).get("reason"),
            "payload": command.payload_json,
            "requested_by_user_id": command.requested_by_user_id,
            "result": command.result,
            "last_error": command.last_error,
            "requested_at": command.requested_at.isoformat(),
            "delivered_at": (
                command.delivered_at.isoformat() if command.delivered_at else None
            ),
            "acknowledged_at": (
                command.acknowledged_at.isoformat() if command.acknowledged_at else None
            ),
            "expires_at": command.expires_at.isoformat() if command.expires_at else None,
        }
        for command in commands
    ]

from __future__ import annotations

import asyncio
import json
import logging
from datetime import datetime, timedelta, timezone
from typing import Any, Optional

from sqlalchemy import func
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.ai.provider import LLMRouter, SYSTEM_SAFETY_PROMPT
from app.core.config import get_settings
from app.core.database import SessionLocal
from app.core.permissions import ELEVATED_ROLES
from app.models.entities import (
    AIInteraction,
    AutopilotActivity,
    AutopilotConfig,
    GuardCommand,
    GuardDevice,
    GuardEvent,
    Incident,
    Notification,
    User,
    UserProfile,
)
from app.services.admin_alerts import record_admin_alert, record_ai_fallback_alert
from app.services.audit import record_audit
from app.services.case_file import enhance_case_file, latest_case_file
from app.services.emergency_contact import (
    dispatch_emergency_contact,
    primary_contact,
)

logger = logging.getLogger(__name__)

AUTOPILOT_ROLE = "autopilot"
AUTOPILOT_INCIDENT_STATUSES = {
    "active",
    "submitted_for_review",
    "under_review",
    "additional_info_requested",
}
ACTION_KINDS = ("gd_draft", "checkin", "notification", "emergency_contact")

# Free-tier quotas the autopilot defaults are sized against (December 2026).
FREE_TIER_QUOTAS: dict[str, dict[str, Optional[int]]] = {
    "gemini": {"requests_per_day": 500, "tokens_per_day": None, "requests_per_minute": 15},
    "groq": {"requests_per_day": 100, "tokens_per_day": 200_000, "requests_per_minute": 10},
}

AUTOPILOT_SYSTEM_PROMPT = (
    SYSTEM_SAFETY_PROMPT
    + """

ADMIN AUTOPILOT RULES:
8. You are assisting human admins while they are away; you can never approve, close, reject, or delete anything, and you never file an official GD.
9. Use only the facts in the provided digest. Never invent events, identities, or outcomes.
10. Output strict JSON when asked. Keep summaries short, factual, and actionable."""
)


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _as_utc(value: Optional[datetime]) -> Optional[datetime]:
    if value is None:
        return None
    return value if value.tzinfo else value.replace(tzinfo=timezone.utc)


def get_autopilot_config(db: Session) -> AutopilotConfig:
    cfg = db.get(AutopilotConfig, 1)
    if cfg is None:
        settings = get_settings()
        cfg = AutopilotConfig(
            id=1,
            daily_token_budget=max(1000, settings.autopilot_daily_token_budget),
            daily_call_budget=max(1, settings.autopilot_daily_call_budget),
            min_llm_interval_seconds=max(0, settings.autopilot_min_llm_interval_seconds),
            max_actions_per_hour=max(1, settings.autopilot_max_actions_per_hour),
            device_cooldown_minutes=max(1, settings.autopilot_device_cooldown_minutes),
            offline_threshold_minutes=max(5, settings.autopilot_offline_threshold_minutes),
            takeover_cycle_seconds=max(5, settings.autopilot_takeover_cycle_seconds),
            provider=(
                settings.autopilot_provider
                if settings.autopilot_provider in {"gemini", "groq"}
                else "gemini"
            ),
            model=settings.autopilot_model,
            fallback_model=settings.autopilot_fallback_model,
            allow_paid_fallback=False,
        )
        db.add(cfg)
        try:
            db.commit()
            db.refresh(cfg)
        except IntegrityError:
            # Another worker/entrypoint created the singleton first.
            db.rollback()
            cfg = db.get(AutopilotConfig, 1)
            if cfg is None:
                raise
    return cfg


def _activity(
    db: Session,
    *,
    kind: str,
    title: str,
    detail: str = "",
    status: str = "info",
    incident_id: Optional[str] = None,
    device_id: Optional[str] = None,
    tokens_used: int = 0,
) -> AutopilotActivity:
    entry = AutopilotActivity(
        kind=kind,
        title=title,
        detail=detail,
        status=status,
        incident_id=incident_id,
        device_id=device_id,
        tokens_used=tokens_used,
    )
    db.add(entry)
    if status in {"warning", "error"} and kind not in {"triage"}:
        resource_type = (
            "guard_device" if device_id else "incident" if incident_id else "autopilot"
        )
        resource_id = device_id or incident_id or "autopilot"
        alert = record_admin_alert(
            db,
            category="autopilot",
            severity="error" if status == "error" else "warning",
            title=title,
            message=detail or f"Autopilot {kind} needs attention.",
            resource_type=resource_type,
            resource_id=resource_id,
            details={
                "kind": kind,
                "incident_id": incident_id,
                "device_id": device_id,
                "autopilot_activity": True,
            },
            dedupe_minutes=60,
        )
        if device_id and "device_id" not in (alert.details or {}):
            alert.details = {**(alert.details or {}), "device_id": device_id}
    return entry


def _day_start(now: datetime) -> datetime:
    return now.replace(hour=0, minute=0, second=0, microsecond=0)


def _autopilot_usage(db: Session, now: datetime) -> tuple[int, int]:
    row = (
        db.query(
            func.count(AIInteraction.id),
            func.coalesce(
                func.sum(AIInteraction.prompt_tokens + AIInteraction.completion_tokens), 0
            ),
        )
        .filter(
            AIInteraction.feature.like("autopilot_%"),
            AIInteraction.created_at >= _day_start(now),
            AIInteraction.provider != "deterministic_fallback",
        )
        .one()
    )
    return int(row[0] or 0), int(row[1] or 0)


def _provider_usage_today(db: Session, now: datetime, provider: str) -> tuple[int, int]:
    row = (
        db.query(
            func.count(AIInteraction.id),
            func.coalesce(
                func.sum(AIInteraction.prompt_tokens + AIInteraction.completion_tokens), 0
            ),
        )
        .filter(
            AIInteraction.provider == provider,
            AIInteraction.created_at >= _day_start(now),
        )
        .one()
    )
    return int(row[0] or 0), int(row[1] or 0)


def _last_autopilot_call_at(db: Session) -> Optional[datetime]:
    row = (
        db.query(AIInteraction.created_at)
        .filter(
            AIInteraction.feature.like("autopilot_%"),
            AIInteraction.provider != "deterministic_fallback",
        )
        .order_by(AIInteraction.created_at.desc())
        .first()
    )
    return _as_utc(row[0]) if row else None


def usage_snapshot(db: Session, cfg: AutopilotConfig, now: Optional[datetime] = None) -> dict[str, Any]:
    now = now or _utcnow()
    calls, tokens = _autopilot_usage(db, now)
    provider_calls, provider_tokens = _provider_usage_today(db, now, cfg.provider)
    quota = FREE_TIER_QUOTAS.get(cfg.provider, {})
    return {
        "calls_today": calls,
        "tokens_today": tokens,
        "calls_cap": cfg.daily_call_budget,
        "tokens_cap": cfg.daily_token_budget,
        "actions_last_hour": _actions_last_hour(db, now),
        "actions_cap": cfg.max_actions_per_hour,
        "provider": cfg.provider,
        "provider_calls_today": provider_calls,
        "provider_tokens_today": provider_tokens,
        "free_requests_per_day": quota.get("requests_per_day"),
        "free_tokens_per_day": quota.get("tokens_per_day"),
        "free_requests_per_minute": quota.get("requests_per_minute"),
        "budget_block_reason": budget_block_reason(db, cfg, now),
    }


def activity_counts_since(db: Session, cfg: AutopilotConfig, now: datetime) -> dict[str, int]:
    since = _as_utc(cfg.last_engaged_at) or (now - timedelta(hours=24))
    rows = (
        db.query(AutopilotActivity.kind, func.count(AutopilotActivity.id))
        .filter(AutopilotActivity.created_at >= since)
        .group_by(AutopilotActivity.kind)
        .all()
    )
    return {kind: int(count) for kind, count in rows}


def _daily_budget_block_reason(db: Session, cfg: AutopilotConfig, now: datetime) -> Optional[str]:
    calls, tokens = _autopilot_usage(db, now)
    if calls >= cfg.daily_call_budget:
        return f"daily call budget reached ({calls}/{cfg.daily_call_budget})"
    if tokens >= cfg.daily_token_budget:
        return f"daily token budget reached ({tokens}/{cfg.daily_token_budget})"
    return None


def budget_block_reason(db: Session, cfg: AutopilotConfig, now: datetime) -> Optional[str]:
    blocked = _daily_budget_block_reason(db, cfg, now)
    if blocked:
        return blocked
    last_call = _last_autopilot_call_at(db)
    if last_call is not None:
        elapsed = (now - last_call).total_seconds()
        if elapsed < cfg.min_llm_interval_seconds:
            return f"LLM cooldown active ({int(elapsed)}s of {cfg.min_llm_interval_seconds}s)"
    return None


def _actions_last_hour(db: Session, now: datetime) -> int:
    since = now - timedelta(hours=1)
    return (
        db.query(AutopilotActivity)
        .filter(
            AutopilotActivity.kind.in_(ACTION_KINDS),
            AutopilotActivity.status == "success",
            AutopilotActivity.created_at >= since,
        )
        .count()
    )


def _action_cap_reached(db: Session, cfg: AutopilotConfig, now: datetime) -> bool:
    return _actions_last_hour(db, now) >= cfg.max_actions_per_hour


def _device_recently_actioned(db: Session, device_id: str, cfg: AutopilotConfig, now: datetime) -> bool:
    since = now - timedelta(minutes=cfg.device_cooldown_minutes)
    return (
        db.query(AutopilotActivity.id)
        .filter(
            AutopilotActivity.device_id == device_id,
            AutopilotActivity.kind.in_(("checkin", "device_offline")),
            AutopilotActivity.created_at >= since,
        )
        .first()
        is not None
    )


def _refresh_enabled(db: Session, cfg: AutopilotConfig) -> bool:
    """Re-read the arm flag so a mid-tick disarm stops pending actions."""
    try:
        db.refresh(cfg)
    except Exception:  # noqa: BLE001 - fail closed if the config row is unavailable
        logger.exception("Could not refresh autopilot config; skipping action")
        db.rollback()
        return False
    return cfg.enabled


def _recent_activity_exists(
    db: Session,
    *,
    kind: str,
    since: datetime,
    incident_id: Optional[str] = None,
    device_id: Optional[str] = None,
) -> bool:
    query = db.query(AutopilotActivity.id).filter(
        AutopilotActivity.kind == kind,
        AutopilotActivity.created_at >= since,
    )
    if incident_id is not None:
        query = query.filter(AutopilotActivity.incident_id == incident_id)
    if device_id is not None:
        query = query.filter(AutopilotActivity.device_id == device_id)
    return query.first() is not None


def _record_interaction(
    db: Session,
    cfg: AutopilotConfig,
    *,
    feature: str,
    provider: str,
    model_name: str,
    used_fallback: bool,
    latency_ms: float,
    prompt_tokens: int,
    completion_tokens: int,
    status: str,
    incident_id: Optional[str] = None,
) -> None:
    db.add(
        AIInteraction(
            user_id=None,
            incident_id=incident_id,
            feature=feature,
            provider=provider,
            model_name=model_name,
            used_fallback=used_fallback,
            latency_ms=latency_ms,
            prompt_tokens=prompt_tokens,
            completion_tokens=completion_tokens,
            status=status,
        )
    )
    db.commit()


def _model_overrides(cfg: AutopilotConfig) -> dict[str, str]:
    settings = get_settings()
    overrides = {cfg.provider: cfg.model}
    fallback = (cfg.fallback_model or "").strip()
    for other, default_model in (
        ("gemini", settings.gemini_model),
        ("groq", settings.groq_model),
    ):
        if other == cfg.provider:
            continue
        if other == "gemini":
            valid = fallback.startswith("gemini-")
        else:
            valid = bool(fallback) and not fallback.startswith("gemini-")
        overrides[other] = fallback if valid else default_model
    return overrides


def _deterministic_triage(events: list[GuardEvent]) -> dict[str, Any]:
    types = [event.event_type for event in events[:4]]
    return {
        "urgency": "high",
        "summary": f"{len(events)} critical guard event(s) detected: " + ", ".join(types),
        "recommended_action": "draft_gd" if any(event.incident_id for event in events) else "notify",
    }


def _parse_triage(result_text: str, parsed: Optional[dict[str, Any]], fallback: dict[str, Any]) -> dict[str, Any]:
    if isinstance(parsed, dict):
        return parsed
    try:
        value = json.loads(result_text)
        if isinstance(value, dict):
            return value
    except (TypeError, ValueError):
        pass
    return fallback


async def _triage_events(
    db: Session,
    cfg: AutopilotConfig,
    events: list[GuardEvent],
    now: datetime,
) -> tuple[dict[str, Any], int]:
    fallback = _deterministic_triage(events)
    blocked = budget_block_reason(db, cfg, now)
    if blocked:
        _activity(
            db,
            kind="budget",
            title="Autopilot triage stayed deterministic",
            detail=blocked,
            status="warning",
        )
        db.commit()
        return fallback, 0

    device_ids = {event.device_id for event in events}
    devices = (
        db.query(GuardDevice).filter(GuardDevice.id.in_(device_ids)).all() if device_ids else []
    )
    digest = {
        "events": [
            {
                "event_type": event.event_type,
                "severity": event.severity,
                "note": (event.note or "")[:240],
                "occurred_at": _as_utc(event.occurred_at).isoformat()
                if _as_utc(event.occurred_at)
                else None,
                "incident_linked": bool(event.incident_id),
            }
            for event in events[:10]
        ],
        "devices": [
            {
                "label": device.label,
                "armed": device.armed,
                "lockdown": device.lockdown_active,
                "battery": device.battery_percent,
                "sim_state": device.sim_state,
            }
            for device in devices[:5]
        ],
    }
    prompt = (
        "Analyse these new critical Guard events for the admin autopilot. "
        "Use only the digest. Return strict JSON with keys urgency (high|medium|low), "
        "summary (max 2 sentences), recommended_action (draft_gd|checkin|notify|monitor).\n"
        + json.dumps(digest, ensure_ascii=False)
    )
    result = await LLMRouter().generate(
        user_prompt=prompt,
        system_prompt=AUTOPILOT_SYSTEM_PROMPT,
        deterministic_fallback_text=json.dumps(fallback, ensure_ascii=False),
        deterministic_fallback_json=fallback,
        json_mode=True,
        preferred_provider=cfg.provider if cfg.provider in {"gemini", "groq"} else "gemini",
        model_overrides=_model_overrides(cfg),
        temperature=0.1,
        max_tokens=350,
    )
    triage = _parse_triage(result.text, result.parsed_json, fallback)
    tokens = result.prompt_tokens + result.completion_tokens
    record_ai_fallback_alert(
        db,
        feature="autopilot_triage",
        provider=result.provider,
        model=result.model,
        error=result.error,
        resource_type="autopilot",
        resource_id="1",
        dedupe_minutes=15,
    )
    _record_interaction(
        db,
        cfg,
        feature="autopilot_triage",
        provider=result.provider,
        model_name=result.model,
        used_fallback=result.used_fallback,
        latency_ms=result.latency_ms,
        prompt_tokens=result.prompt_tokens,
        completion_tokens=result.completion_tokens,
        status="success" if not result.error else "fallback",
    )
    _activity(
        db,
        kind="triage",
        title=f"Triaged {len(events)} critical event(s)",
        detail=(
            f"{triage.get('summary') or fallback['summary']} "
            f"Recommended: {triage.get('recommended_action') or fallback['recommended_action']}. "
            f"Model: {result.provider}/{result.model}."
        ),
        status="warning" if str(triage.get("urgency")) == "high" else "info",
        device_id=events[0].device_id if events else None,
        incident_id=events[0].incident_id if events else None,
        tokens_used=tokens,
    )
    db.commit()
    return triage, tokens


def _find_incident(db: Session, event: GuardEvent) -> Optional[Incident]:
    if event.incident_id:
        incident = db.get(Incident, event.incident_id)
        if incident is not None and incident.deleted_at is None:
            return incident
    since = _utcnow() - timedelta(hours=48)
    return (
        db.query(Incident)
        .filter(
            Incident.user_id == event.user_id,
            Incident.deleted_at.is_(None),
            Incident.status.in_(AUTOPILOT_INCIDENT_STATUSES),
            Incident.occurred_at >= since,
        )
        .order_by(Incident.occurred_at.desc())
        .first()
    )


def _queue_checkin(
    db: Session,
    cfg: AutopilotConfig,
    device: GuardDevice,
    reason: str,
    now: datetime,
) -> Optional[GuardCommand]:
    if cfg.autonomy == "observe" or not cfg.auto_checkin:
        return None
    if not _refresh_enabled(db, cfg):
        return None
    if _device_recently_actioned(db, device.id, cfg, now):
        return None
    if _action_cap_reached(db, cfg, now):
        _activity(
            db,
            kind="budget",
            title="Hourly action cap reached",
            detail=f"Skipped a check-in for {device.label}.",
            status="warning",
            device_id=device.id,
        )
        db.commit()
        return None
    command = GuardCommand(
        device_id=device.id,
        user_id=device.user_id,
        command="request_checkin",
        payload_json={
            "reason": reason,
            "autopilot": True,
            "requires_local_authorization": False,
        },
        status="pending",
        requested_by_user_id=None,
        expires_at=now + timedelta(minutes=15),
    )
    db.add(command)
    record_audit(
        db,
        actor_user_id=None,
        actor_role=AUTOPILOT_ROLE,
        action="autopilot.guard_checkin_queued",
        resource_type="guard_device",
        resource_id=device.id,
        details={"reason": reason},
    )
    _activity(
        db,
        kind="checkin",
        title=f"Check-in queued for {device.label}",
        detail=reason,
        status="success",
        device_id=device.id,
    )
    db.commit()
    return command


async def _draft_gd(
    db: Session,
    cfg: AutopilotConfig,
    incident: Incident,
    now: datetime,
    reason: str,
) -> Optional[str]:
    if cfg.autonomy == "observe" or not cfg.auto_gd_draft:
        return None
    if not _refresh_enabled(db, cfg):
        return None
    latest = latest_case_file(db, incident.id)
    if latest is not None and latest.source == "backend_ai":
        return None
    if _action_cap_reached(db, cfg, now):
        if not _recent_activity_exists(
            db, kind="budget", since=now - timedelta(minutes=60), incident_id=incident.id
        ):
            _activity(
                db,
                kind="budget",
                title="Hourly action cap reached",
                detail=f"Skipped a GD draft for incident {incident.id}.",
                status="warning",
                incident_id=incident.id,
            )
            db.commit()
        return None
    blocked = _daily_budget_block_reason(db, cfg, now)
    if blocked:
        if not _recent_activity_exists(
            db, kind="budget", since=now - timedelta(minutes=60), incident_id=incident.id
        ):
            _activity(
                db,
                kind="budget",
                title="GD draft held by LLM budget",
                detail=blocked,
                status="warning",
                incident_id=incident.id,
            )
            db.commit()
        return None
    started_at = _utcnow()
    draft_id = await enhance_case_file(
        incident.id,
        requested_by_user_id=None,
        actor_role=AUTOPILOT_ROLE,
        force=False,
        feature="autopilot_gd_draft",
        preferred_provider=cfg.provider if cfg.provider in {"gemini", "groq"} else "gemini",
        model_overrides=_model_overrides(cfg),
    )
    tokens = (
        db.query(
            func.coalesce(
                func.sum(AIInteraction.prompt_tokens + AIInteraction.completion_tokens), 0
            )
        )
        .filter(
            AIInteraction.feature == "autopilot_gd_draft",
            AIInteraction.incident_id == incident.id,
            AIInteraction.created_at >= started_at,
        )
        .scalar()
        or 0
    )
    if draft_id:
        _activity(
            db,
            kind="gd_draft",
            title="GD draft prepared",
            detail=reason,
            status="success",
            incident_id=incident.id,
            tokens_used=int(tokens),
        )
    else:
        if not _recent_activity_exists(
            db, kind="gd_draft", since=now - timedelta(hours=6), incident_id=incident.id
        ):
            _activity(
                db,
                kind="gd_draft",
                title="GD draft not created",
                detail="Owner AI consent disabled, missing incident context, or draft already exists.",
                status="warning",
                incident_id=incident.id,
            )
    db.commit()
    return draft_id


async def _escalate_emergency_contact(
    db: Session,
    cfg: AutopilotConfig,
    incident: Incident,
    now: datetime,
    reason: str,
) -> None:
    if not cfg.enabled or not cfg.auto_emergency_contact:
        return
    if not _refresh_enabled(db, cfg):
        return
    draft = latest_case_file(db, incident.id)
    if draft is None or draft.source != "backend_ai" or draft.is_official_gd:
        if not _recent_activity_exists(
            db,
            kind="emergency_contact",
            since=now - timedelta(hours=1),
            incident_id=incident.id,
        ):
            _activity(
                db,
                kind="emergency_contact",
                title="Emergency contact not called",
                detail="No backend AI draft was available; no contact was called.",
                status="warning",
                incident_id=incident.id,
            )
            db.commit()
        return
    contact = primary_contact(db, incident.user_id)
    if contact is None:
        if not _recent_activity_exists(
            db,
            kind="emergency_contact",
            since=now - timedelta(hours=1),
            incident_id=incident.id,
        ):
            _activity(
                db,
                kind="emergency_contact",
                title="Emergency contact not called",
                detail="No consented primary emergency contact is synced for this owner.",
                status="warning",
                incident_id=incident.id,
            )
            db.commit()
        return
    if _action_cap_reached(db, cfg, now):
        _activity(
            db,
            kind="budget",
            title="Hourly action cap reached",
            detail="Skipped emergency-contact escalation.",
            status="warning",
            incident_id=incident.id,
        )
        db.commit()
        return
    try:
        alert = await dispatch_emergency_contact(
            db,
            incident,
            contact,
            draft,
            triggered_by_role=AUTOPILOT_ROLE,
            now=now,
        )
    except Exception:  # noqa: BLE001 - escalation must not break the tick
        logger.exception("Emergency contact escalation failed")
        db.rollback()
        _activity(
            db,
            kind="emergency_contact",
            title="Emergency contact escalation failed",
            detail="Provider error; see audit logs and provider configuration.",
            status="error",
            incident_id=incident.id,
        )
        db.commit()
        return
    if alert is None:
        _activity(
            db,
            kind="emergency_contact",
            title="Emergency contact not called",
            detail="Contact consent or phone validation failed.",
            status="warning",
            incident_id=incident.id,
        )
        db.commit()
        return
    status = "success" if alert.status in {"ready", "sms_sent"} else "error"
    if alert.status == "call_failed":
        status = "warning"
    _activity(
        db,
        kind="emergency_contact",
        title=(
            "Emergency contact called and SMS sent"
            if alert.status == "ready"
            else "Emergency contact SMS sent"
            if alert.status == "sms_sent"
            else "Emergency contact escalation failed"
        ),
        detail=reason,
        status=status,
        incident_id=incident.id,
    )
    db.commit()


def _notify_admins(
    db: Session,
    cfg: AutopilotConfig,
    *,
    title: str,
    body: str,
    now: datetime,
    incident_id: Optional[str] = None,
) -> None:
    if not cfg.notify_admins:
        return
    if not _refresh_enabled(db, cfg):
        return
    if _action_cap_reached(db, cfg, now):
        return
    admins = (
        db.query(User)
        .filter(
            User.role.in_(tuple(ELEVATED_ROLES)),
            User.is_active.is_(True),
            User.deleted_at.is_(None),
        )
        .all()
    )
    for admin in admins:
        db.add(Notification(user_id=admin.id, title=title, body=body))
    if admins:
        _activity(
            db,
            kind="notification",
            title=f"Admins notified ({len(admins)})",
            detail=title,
            status="success",
            incident_id=incident_id,
        )
        db.commit()


async def _handle_critical_events(
    db: Session,
    cfg: AutopilotConfig,
    events: list[GuardEvent],
    now: datetime,
) -> None:
    db.refresh(cfg)
    if not cfg.enabled:
        return
    try:
        triage, _ = await _triage_events(db, cfg, events, now)
    except Exception as exc:  # noqa: BLE001 - a failed triage must not block the action ladder
        logger.exception("Autopilot triage failed; using deterministic summary")
        db.rollback()
        record_admin_alert(
            db,
            category="autopilot",
            severity="error",
            title="Autopilot triage failed",
            message=f"Critical event triage crashed; using a deterministic summary. {type(exc).__name__}: {str(exc)[:200]}",
            resource_type="autopilot",
            resource_id="1",
            details={"event_count": len(events)},
            dedupe_minutes=15,
        )
        db.commit()
        triage = _deterministic_triage(events)
    db.refresh(cfg)
    if not cfg.enabled:
        return
    summary = str(triage.get("summary") or "Critical guard events detected.")
    try:
        _notify_admins(
            db,
            cfg,
            title="Autopilot: critical guard activity",
            body=summary,
            now=now,
            incident_id=events[0].incident_id if events else None,
        )
    except Exception as exc:  # noqa: BLE001
        logger.exception("Autopilot notification failed")
        db.rollback()
        record_admin_alert(
            db,
            category="autopilot",
            severity="error",
            title="Autopilot admin notification failed",
            message=f"Could not save the admin alert for critical guard activity. {type(exc).__name__}: {str(exc)[:200]}",
            resource_type="autopilot",
            resource_id="1",
            dedupe_minutes=15,
            commit=True,
        )

    handled_devices: set[str] = set()
    drafted_incidents: set[str] = set()
    escalated_incidents: set[str] = set()
    for event in events:
        device = db.get(GuardDevice, event.device_id)
        if device is not None and device.id not in handled_devices:
            handled_devices.add(device.id)
            reason = f"Autopilot response to {event.event_type}"
            try:
                _queue_checkin(db, cfg, device, reason, now)
            except Exception as exc:  # noqa: BLE001
                logger.exception("Autopilot check-in queueing failed")
                db.rollback()
                record_admin_alert(
                    db,
                    category="autopilot",
                    severity="error",
                    title="Autopilot check-in queueing failed",
                    message=f"Could not queue a welfare check-in for {device.label}. {type(exc).__name__}: {str(exc)[:200]}",
                    resource_type="guard_device",
                    resource_id=device.id,
                    details={"device_id": device.id},
                    dedupe_minutes=15,
                    commit=True,
                )
        incident = _find_incident(db, event)
        if incident is not None and incident.id not in drafted_incidents:
            drafted_incidents.add(incident.id)
            try:
                draft_id = await _draft_gd(
                    db,
                    cfg,
                    incident,
                    now,
                    f"Emergency draft after {event.event_type}",
                )
                if (
                    incident.id not in escalated_incidents
                    and (draft_id or latest_case_file(db, incident.id) is not None)
                ):
                    escalated_incidents.add(incident.id)
                    await _escalate_emergency_contact(
                        db,
                        cfg,
                        incident,
                        now,
                        f"Emergency escalation after {event.event_type}",
                    )
            except Exception as exc:  # noqa: BLE001
                logger.exception("Autopilot GD draft or emergency contact escalation failed")
                db.rollback()
                record_admin_alert(
                    db,
                    category="autopilot",
                    severity="error",
                    title="Autopilot emergency draft failed",
                    message=f"GD draft or emergency contact escalation crashed for incident {incident.id}. {type(exc).__name__}: {str(exc)[:200]}",
                    resource_type="incident",
                    resource_id=incident.id,
                    details={"incident_id": incident.id},
                    dedupe_minutes=15,
                    commit=True,
                )


async def _scan_active_incidents(db: Session, cfg: AutopilotConfig, now: datetime) -> None:
    db.refresh(cfg)
    if not cfg.enabled:
        return
    since = now - timedelta(hours=24)
    incidents = (
        db.query(Incident)
        .join(UserProfile, UserProfile.user_id == Incident.user_id)
        .filter(
            Incident.deleted_at.is_(None),
            Incident.status == "active",
            Incident.occurred_at >= since,
            UserProfile.consent_ai_processing.is_(True),
        )
        .order_by(Incident.occurred_at.desc())
        .limit(5)
        .all()
    )
    for incident in incidents:
        latest = latest_case_file(db, incident.id)
        if latest is not None and latest.source == "backend_ai":
            continue
        if _action_cap_reached(db, cfg, now):
            break
        await _draft_gd(db, cfg, incident, now, "Proactive emergency draft during admin absence")
        break


def _scan_offline_devices(db: Session, cfg: AutopilotConfig, now: datetime) -> None:
    if not cfg.enabled:
        return
    threshold = now - timedelta(minutes=cfg.offline_threshold_minutes)
    devices = (
        db.query(GuardDevice)
        .filter(GuardDevice.armed.is_(True), GuardDevice.last_seen_at < threshold)
        .order_by(GuardDevice.last_seen_at.asc())
        .limit(5)
        .all()
    )
    for device in devices:
        if _device_recently_actioned(db, device.id, cfg, now):
            continue
        last_seen = _as_utc(device.last_seen_at)
        minutes_offline = int((now - last_seen).total_seconds() // 60) if last_seen else None
        _activity(
            db,
            kind="device_offline",
            title=f"{device.label} is offline",
            detail=(
                f"No telemetry for {minutes_offline} minutes while armed."
                if minutes_offline is not None
                else "No recent telemetry while armed."
            ),
            status="warning",
            device_id=device.id,
        )
        _queue_checkin(
            db,
            cfg,
            device,
            "Autopilot welfare check after telemetry gap",
            now,
        )
        _notify_admins(
            db,
            cfg,
            title=f"Autopilot: {device.label} offline",
            body=f"No telemetry for {minutes_offline or 'several'} minutes while armed.",
            now=now,
        )
        break


async def run_tick(db: Session) -> None:
    cfg = get_autopilot_config(db)
    if not cfg.enabled:
        return
    now = _utcnow()
    cursor = _as_utc(cfg.event_cursor_at) or _as_utc(cfg.last_engaged_at) or now
    events = (
        db.query(GuardEvent)
        .filter(GuardEvent.severity == "critical", GuardEvent.occurred_at > cursor)
        .order_by(GuardEvent.occurred_at.asc())
        .limit(25)
        .all()
    )
    if events:
        await _handle_critical_events(db, cfg, events, now)
        last_event_at = _as_utc(events[-1].occurred_at)
        if last_event_at is not None:
            cfg.event_cursor_at = last_event_at
        # Persist the cursor even if a later scan fails; otherwise the same
        # events would be triaged again (and check-ins re-queued) every tick.
        db.commit()

    last_scan = _as_utc(cfg.incident_scan_at)
    if last_scan is None or (now - last_scan).total_seconds() >= 600:
        try:
            if cfg.enabled:
                await _scan_active_incidents(db, cfg, now)
        except Exception as exc:  # noqa: BLE001 - scans are best-effort
            logger.exception("Autopilot active-incident scan failed")
            db.rollback()
            record_admin_alert(
                db,
                category="autopilot",
                severity="error",
                title="Autopilot active-incident scan failed",
                message=f"The proactive incident scan crashed. {type(exc).__name__}: {str(exc)[:200]}",
                resource_type="autopilot",
                resource_id="1",
                dedupe_minutes=15,
                commit=True,
            )
        try:
            if cfg.enabled:
                _scan_offline_devices(db, cfg, now)
        except Exception as exc:  # noqa: BLE001
            logger.exception("Autopilot offline-device scan failed")
            db.rollback()
            record_admin_alert(
                db,
                category="autopilot",
                severity="error",
                title="Autopilot offline-device scan failed",
                message=f"The offline-device scan crashed. {type(exc).__name__}: {str(exc)[:200]}",
                resource_type="autopilot",
                resource_id="1",
                dedupe_minutes=15,
                commit=True,
            )
        cfg.incident_scan_at = now

    cfg.last_tick_at = now
    db.commit()


def _handover_context(
    db: Session, cfg: AutopilotConfig, now: datetime
) -> tuple[dict[str, int], int, int, str]:
    since = _as_utc(cfg.last_engaged_at) or (now - timedelta(hours=24))
    activities = (
        db.query(AutopilotActivity)
        .filter(AutopilotActivity.created_at >= since)
        .order_by(AutopilotActivity.created_at.asc())
        .all()
    )
    counts: dict[str, int] = {}
    for entry in activities:
        counts[entry.kind] = counts.get(entry.kind, 0) + 1
    calls, tokens = _autopilot_usage(db, now)
    deterministic = (
        "Autopilot handover — "
        f"{counts.get('triage', 0)} triage summary(ies), "
        f"{counts.get('gd_draft', 0)} GD draft action(s), "
        f"{counts.get('checkin', 0)} check-in(s), "
        f"{counts.get('emergency_contact', 0)} emergency-contact action(s), "
        f"{counts.get('notification', 0)} notification(s). "
        f"LLM usage today: {calls} call(s), {tokens} token(s)."
    )
    return counts, calls, tokens, deterministic


async def build_handover(db: Session, cfg: AutopilotConfig, now: datetime) -> str:
    counts, _, _, deterministic = _handover_context(db, cfg, now)
    since = _as_utc(cfg.last_engaged_at) or (now - timedelta(hours=24))
    activities = (
        db.query(AutopilotActivity)
        .filter(AutopilotActivity.created_at >= since)
        .order_by(AutopilotActivity.created_at.asc())
        .all()
    )

    if budget_block_reason(db, cfg, now) is None and activities:
        titles = [entry.title for entry in activities[-12:]]
        prompt = (
            "Write a concise handover note for the human admin returning to the panel. "
            "Use only these autopilot activity titles and counts; never invent outcomes.\n"
            + json.dumps({"counts": counts, "recent_titles": titles}, ensure_ascii=False)
        )
        result = await LLMRouter().generate(
            user_prompt=prompt,
            system_prompt=AUTOPILOT_SYSTEM_PROMPT,
            deterministic_fallback_text=deterministic,
            preferred_provider=cfg.provider if cfg.provider in {"gemini", "groq"} else "gemini",
            model_overrides=_model_overrides(cfg),
            temperature=0.2,
            max_tokens=250,
        )
        record_ai_fallback_alert(
            db,
            feature="autopilot_handover",
            provider=result.provider,
            model=result.model,
            error=result.error,
            resource_type="autopilot",
            resource_id="1",
            dedupe_minutes=15,
        )
        _record_interaction(
            db,
            cfg,
            feature="autopilot_handover",
            provider=result.provider,
            model_name=result.model,
            used_fallback=result.used_fallback,
            latency_ms=result.latency_ms,
            prompt_tokens=result.prompt_tokens,
            completion_tokens=result.completion_tokens,
            status="success" if not result.error else "fallback",
        )
        return result.text

    return deterministic


def engage(db: Session, admin: User) -> AutopilotConfig:
    cfg = get_autopilot_config(db)
    if not cfg.enabled:
        now = _utcnow()
        cfg.enabled = True
        cfg.last_engaged_at = now
        cfg.event_cursor_at = now
        cfg.incident_scan_at = now
        _activity(
            db,
            kind="engaged",
            title="Autopilot armed",
            detail=f"Handed over by {admin.email}.",
            status="success",
        )
        record_audit(
            db,
            actor_user_id=admin.id,
            actor_role=admin.role,
            action="autopilot.engaged",
            resource_type="autopilot",
            resource_id=str(cfg.id),
            details={"provider": cfg.provider, "model": cfg.model},
        )
        db.commit()
    return cfg


async def disengage(db: Session, admin: User) -> AutopilotConfig:
    cfg = get_autopilot_config(db)
    if not cfg.enabled:
        return cfg
    now = _utcnow()
    cfg.enabled = False
    cfg.last_disengaged_at = now
    db.commit()
    _, _, _, deterministic = _handover_context(db, cfg, now)
    try:
        handover = await asyncio.wait_for(build_handover(db, cfg, now), timeout=8.0)
    except Exception as exc:  # noqa: BLE001 - handover must never block disarm
        logger.exception("Autopilot handover generation failed; using deterministic note")
        db.rollback()
        record_admin_alert(
            db,
            category="autopilot",
            severity="warning",
            title="Autopilot handover generation failed",
            message=f"Used the deterministic handover note instead. {type(exc).__name__}: {str(exc)[:200]}",
            resource_type="autopilot",
            resource_id="1",
            dedupe_minutes=15,
        )
        handover = deterministic
    _activity(
        db,
        kind="handover",
        title="Control returned to admin",
        detail=handover,
        status="success",
    )
    record_audit(
        db,
        actor_user_id=admin.id,
        actor_role=admin.role,
        action="autopilot.disengaged",
        resource_type="autopilot",
        resource_id=str(cfg.id),
        details={"handover": handover[:800]},
    )
    db.commit()
    return cfg


class AutopilotEngine:
    """Single-process background loop. Started from the FastAPI lifespan."""

    def __init__(self) -> None:
        self._task: Optional[asyncio.Task[None]] = None
        self._wake = asyncio.Event()
        self._loop: Optional[asyncio.AbstractEventLoop] = None

    @property
    def running(self) -> bool:
        return self._task is not None and not self._task.done()

    def wake(self) -> None:
        """Request an immediate tick (safe to call from FastAPI's sync threadpool)."""
        loop = self._loop
        if loop is None or loop.is_closed():
            return
        try:
            loop.call_soon_threadsafe(self._wake.set)
        except RuntimeError:
            # The lifespan is shutting down; the next start binds a fresh event.
            return

    async def start(self) -> None:
        if self.running:
            return
        # The engine is a process-wide singleton, but each TestClient/lifespan
        # cycle may run on a fresh event loop. Bind fresh loop/event per start.
        self._loop = asyncio.get_running_loop()
        self._wake = asyncio.Event()
        self._task = asyncio.create_task(self._run(), name="guardian-autopilot")

    async def stop(self) -> None:
        if self._task is None:
            return
        self._wake.set()
        self._task.cancel()
        try:
            await self._task
        except asyncio.CancelledError:
            pass
        finally:
            self._task = None
            self._loop = None

    async def _run(self) -> None:
        settings = get_settings()
        interval = max(15, int(settings.autopilot_tick_seconds))
        while True:
            try:
                db = SessionLocal()
                try:
                    await run_tick(db)
                finally:
                    db.close()
            except asyncio.CancelledError:
                raise
            except Exception:  # noqa: BLE001 - the loop must survive bad ticks
                logger.exception("Autopilot tick failed")
                try:
                    db = SessionLocal()
                    try:
                        cfg = get_autopilot_config(db)
                        if cfg.enabled:
                            _activity(
                                db,
                                kind="error",
                                title="Autopilot tick failed",
                                detail="Check backend logs for the traceback.",
                                status="error",
                            )
                            db.commit()
                    finally:
                        db.close()
                except Exception:  # noqa: BLE001
                    logger.exception("Could not record autopilot tick failure")
            try:
                await asyncio.wait_for(self._wake.wait(), timeout=interval)
                self._wake.clear()
            except asyncio.TimeoutError:
                pass


autopilot_engine = AutopilotEngine()


def wake_engine() -> None:
    autopilot_engine.wake()

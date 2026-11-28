from __future__ import annotations

import json
from datetime import datetime, timezone
from typing import Any, Optional

from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import StreamingResponse
from pydantic import BaseModel
from sqlalchemy.orm import Session

from app.ai.provider import LLMRouter, redact_sensitive_fields
from app.core.database import get_db
from app.core.rate_limit import ai_rate_limiter, rate_limit_by_user
from app.core.security import get_current_user
from app.ml.inference import MLInferenceService
from app.models.entities import (
    AIInteraction,
    ChecklistItem,
    Incident,
    ModelPrediction,
    ProtectionChecklist,
    ReportDraft,
    User,
    UserProfile,
)
from app.nlp.extractor import extract_incident_fields
from app.rag.pipeline import HybridRAGPipeline, detect_language
from app.schemas.dto import (
    AIActionPlanRequest,
    AIActionPlanResponse,
    AIChatRequest,
    AIChatResponse,
    AIExtractRequest,
    ActionPlanStep,
    CitationItem,
    ReportDraftRequest,
    ReportDraftResponse,
)
from app.services.audit import record_audit
from app.services.case_file import (
    _next_version,
    build_deterministic_draft,
    build_structured_payload,
)

router = APIRouter(prefix="/ai", tags=["AI, RAG, NLP & ML Inference"])
llm_router = LLMRouter()
rag_pipeline = HybridRAGPipeline()
ml_service = MLInferenceService()


def _require_ai_consent(db: Session, user_id: str) -> None:
    profile = (
        db.query(UserProfile).filter(UserProfile.user_id == user_id).first()
    )
    if profile is not None and not profile.consent_ai_processing:
        raise HTTPException(
            status_code=403,
            detail="AI processing consent is disabled for this account. Update privacy settings to enable AI features.",
        )


class RetrieveRequest(BaseModel):
    query: str
    top_k: int = 4
    mode: str = "hybrid"


class SensorContextRequest(BaseModel):
    incident_id: Optional[str] = None
    features: list[float]


def _log_ai(
    db: Session,
    *,
    user_id: Optional[str],
    incident_id: Optional[str],
    feature: str,
    provider: str,
    model_name: str,
    used_fallback: bool,
    latency_ms: float,
    pt: int = 0,
    ct: int = 0,
    status: str = "success",
) -> None:
    db.add(
        AIInteraction(
            user_id=user_id,
            incident_id=incident_id,
            feature=feature,
            provider=provider,
            model_name=model_name,
            used_fallback=used_fallback,
            latency_ms=latency_ms,
            prompt_tokens=pt,
            completion_tokens=ct,
            status=status,
        )
    )


def _incident_chat_fallback(payload: dict[str, Any], lang: str) -> str:
    missing = payload.get("missing_information") or []
    actions = payload.get("actions_completed") or []
    if lang == "bn":
        return (
            "আপনার নিশ্চিত ঘটনা রেকর্ড অনুযায়ী:\n"
            f"- ডিভাইস: {payload.get('device_description', 'অজানা')}\n"
            f"- অবস্থান: {payload.get('location', 'প্রদান করা হয়নি')}\n"
            f"- সম্পন্ন পদক্ষেপ: {', '.join(actions) if actions else 'কোনোটি নয়'}\n"
            f"- অসম্পূর্ণ তথ্য: {', '.join(missing) if missing else 'নেই'}\n"
            "পরবর্তী ধাপ: সিম ও বিকাশ/নগদ ব্লক করুন, Find Hub দিয়ে ফোন লক করুন, "
            "তারপর প্রস্তুত জিডি খসড়া নিয়ে নিকটস্থ থানায় যান বা gd.police.gov.bd-এ দাখিল করুন। "
            "জরুরি হলে ৯৯৯-এ কল করুন।"
        )
    return (
        "Based on your confirmed incident record:\n"
        f"- Device: {payload.get('device_description', 'Unknown')}\n"
        f"- Location: {payload.get('location', 'Not provided')}\n"
        f"- Actions completed: {', '.join(actions) if actions else 'None recorded'}\n"
        f"- Missing information: {', '.join(missing) if missing else 'None'}\n"
        "Next steps: block the SIM and MFS wallets, lock the device via Find Hub, "
        "then file the prefilled GD at the nearest Thana or gd.police.gov.bd. "
        "Call 999 if you are in immediate danger."
    )


def _extract_json_object(text: str) -> Optional[dict[str, Any]]:
    if not text:
        return None
    cleaned = text.strip()
    if cleaned.startswith("```"):
        cleaned = cleaned.strip("`")
        if cleaned.lower().startswith("json"):
            cleaned = cleaned[4:]
    start = cleaned.find("{")
    end = cleaned.rfind("}")
    if start == -1 or end <= start:
        return None
    try:
        parsed = json.loads(cleaned[start : end + 1])
    except (TypeError, ValueError):
        return None
    return parsed if isinstance(parsed, dict) else None


def _checklist_state(db: Session, user_id: str) -> dict[str, bool]:
    checklist = (
        db.query(ProtectionChecklist)
        .filter(ProtectionChecklist.user_id == user_id)
        .first()
    )
    if checklist is None:
        return {}
    items = db.query(ChecklistItem).filter(ChecklistItem.checklist_id == checklist.id).all()
    return {item.category: bool(item.is_completed) for item in items}


def _deterministic_action_plan(
    *,
    category: str,
    completed: dict[str, bool],
    missing: list[str],
    bn: bool,
) -> tuple[str, list[dict[str, Any]]]:
    steps: list[dict[str, Any]] = []

    def add(
        key: str,
        title_en: str,
        title_bn: str,
        detail_en: str,
        detail_bn: str,
        priority: str,
        timeframe_en: str,
        timeframe_bn: str,
        done: bool = False,
    ) -> None:
        steps.append(
            {
                "key": key,
                "title": title_bn if bn else title_en,
                "detail": detail_bn if bn else detail_en,
                "priority": priority,
                "timeframe": timeframe_bn if bn else timeframe_en,
                "completed": done,
            }
        )

    if category == "snatching":
        add(
            "emergency_999",
            "Call 999 or go to the nearest Thana",
            "৯৯৯-এ কল করুন বা নিকটস্থ থানায় যান",
            "Your safety comes first. Report the snatching immediately and note the time, place, and any suspect description.",
            "আপনার নিরাপত্তাই প্রথম। ছিনতাইয়ের ঘটনা সঙ্গে সঙ্গে জানান এবং সময়, স্থান ও সন্দেহভাজনের বর্ণনা লিখে রাখুন।",
            "critical",
            "Immediately",
            "অবিলম্বে",
        )

    add(
        "sim",
        "Block the lost SIM",
        "হারানো সিম ব্লক করুন",
        "Call your operator customer care (121 from the same network; GP from another number: 01711594594) with your NID to suspend the SIM.",
        "আপনার NID দিয়ে অপারেটরের কাস্টমার কেয়ারে (স্ব-স্ব নেটওয়ার্ক থেকে ১২১; অন্য নম্বর থেকে জিপি: ০১৭১১৫৯৪৫৯৪) কল করে সিম স্থগিত করুন।",
        "critical",
        "Within 15 minutes",
        "১৫ মিনিটের মধ্যে",
        bool(completed.get("sim_operator")),
    )
    add(
        "mfs",
        "Freeze bKash / Nagad / Rocket",
        "বিকাশ / নগদ / রকেট ফ্রিজ করুন",
        "Call bKash 16247, Nagad 16167, or Rocket 16216 and ask to temporarily lock the wallet. Never share PIN or OTP.",
        "বিকাশ ১৬২৪৭, নগদ ১৬১৬৭ বা রকেট ১৬২১৬-এ কল করে ওয়ালেট সাময়িকভাবে লক করুন। পিন বা ওটিপি কখনো শেয়ার করবেন না।",
        "critical",
        "Within 15 minutes",
        "১৫ মিনিটের মধ্যে",
        bool(completed.get("mfs")),
    )
    add(
        "lock_device",
        "Lock the device remotely",
        "রিমোটে ডিভাইস লক করুন",
        "Use Google Find Hub (google.com/android/find) or Apple Find My to lock the phone and show a recovery message.",
        "Google Find Hub (google.com/android/find) বা Apple Find My দিয়ে ফোন লক করুন এবং ফেরত পাওয়ার বার্তা দেখান।",
        "high",
        "Within 30 minutes",
        "৩০ মিনিটের মধ্যে",
        bool(completed.get("google_account") or completed.get("apple_account")),
    )
    add(
        "bank",
        "Freeze cards and mobile banking",
        "কার্ড ও মোবাইল ব্যাংকিং ফ্রিজ করুন",
        "Call your bank hotline from another phone and disable mobile banking sessions linked to the lost SIM.",
        "অন্য ফোন থেকে ব্যাংক হটলাইনে কল করে হারানো সিমের সঙ্গে যুক্ত মোবাইল ব্যাংকিং সেশন বন্ধ করুন।",
        "high",
        "Within 1 hour",
        "১ ঘণ্টার মধ্যে",
        bool(completed.get("banking")),
    )
    add(
        "accounts",
        "Secure email and social accounts",
        "ইমেইল ও সোশ্যাল অ্যাকাউন্ট সুরক্ষিত করুন",
        "Change your Google/Apple password and revoke sessions on email, Facebook, Instagram, WhatsApp, and Telegram.",
        "Google/Apple পাসওয়ার্ড পরিবর্তন করুন এবং ইমেইল, ফেসবুক, ইনস্টাগ্রাম, হোয়াটসঅ্যাপ ও টেলিগ্রামের সেশন বাতিল করুন।",
        "medium",
        "Today",
        "আজকের মধ্যে",
        bool(
            completed.get("email")
            or completed.get("social_media")
            or completed.get("messaging")
        ),
    )
    if missing:
        add(
            "missing_info",
            "Gather the missing GD details",
            "জিডির অসম্পূর্ণ তথ্য সংগ্রহ করুন",
            "Before filing, collect: " + ", ".join(missing) + ". Bring NID and the original purchase invoice.",
            "দাখিলের আগে সংগ্রহ করুন: " + ", ".join(missing) + "। NID ও কেনার মূল ক্যাশ মেমো সঙ্গে রাখুন।",
            "medium",
            "Before filing",
            "দাখিলের আগে",
        )
    add(
        "gd",
        "File the police GD with the prefilled draft",
        "প্রস্তুত খসড়া দিয়ে পুলিশ জিডি করুন",
        "Open gd.police.gov.bd or visit the nearest Thana with the Guardian draft, NID, invoice, and 15-digit IMEI. Keep the GD copy for SIM replacement and BTRC/NEIR follow-up.",
        "Guardian খসড়া, NID, ক্যাশ মেমো ও ১৫-ডিজিট IMEI নিয়ে gd.police.gov.bd-এ বা নিকটস্থ থানায় জিডি করুন। সিম প্রতিস্থাপন ও BTRC/NEIR অনুসরণের জন্য জিডির কপি রাখুন।",
        "high",
        "Today",
        "আজকের মধ্যে",
        bool(completed.get("police_gd")),
    )

    if bn:
        headline = (
            "ছিনতাই: প্রথমে ৯৯৯/থানা, তারপর সিম ও টাকা সুরক্ষিত করুন।"
            if category == "snatching"
            else "প্রথমে সিম ও টাকা সুরক্ষিত করুন, তারপর প্রস্তুত জিডি দাখিল করুন।"
        )
    else:
        headline = (
            "Snatching: contact 999/Thana first, then secure your SIM and money."
            if category == "snatching"
            else "Secure your SIM and money first, then file the prefilled GD."
        )
    return headline, steps


@router.post("/action-plan", response_model=AIActionPlanResponse)
async def ai_action_plan(
    body: AIActionPlanRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
    _: None = Depends(rate_limit_by_user(ai_rate_limiter)),
):
    _require_ai_consent(db, user.id)
    bn = body.language == "bn"
    incident: Optional[Incident] = None
    payload: Optional[dict[str, Any]] = None
    owner_id = user.id
    if body.incident_id:
        incident = db.get(Incident, body.incident_id)
        if (
            incident is None
            or incident.deleted_at is not None
            or (incident.user_id != user.id and user.role not in {"reviewer", "admin"})
        ):
            raise HTTPException(status_code=403, detail="Unauthorized incident context")
        owner_id = incident.user_id
        payload = build_structured_payload(db, incident)

    completed = _checklist_state(db, owner_id)
    category = incident.category if incident else "suspected_theft"
    missing = list(payload.get("missing_information") or []) if payload else []
    headline, steps = _deterministic_action_plan(
        category=category,
        completed=completed,
        missing=missing,
        bn=bn,
    )

    rag_query = body.query or (
        "Bangladesh 999 police emergency snatching stolen phone"
        if category == "snatching"
        else "Bangladesh police online GD stolen phone block SIM bKash"
    )
    rag_out = rag_pipeline.retrieve(db, rag_query, top_k=3, mode="hybrid")
    citations = [
        CitationItem(
            doc_id=r.doc_id,
            title=r.title,
            publisher=r.publisher,
            source_url=r.source_url,
            last_verified=r.last_verified,
            score=r.hybrid_score,
            excerpt=r.content[:260],
        )
        for r in rag_out["results"]
    ]

    fallback_plan = {
        "headline": headline,
        "details": {step["key"]: step["detail"] for step in steps},
    }
    prompt = (
        f"Reply in {'Bangla (বাংলা)' if bn else 'English'} as strict JSON only, no markdown.\n"
        "You are Guardian AI, a Bangladesh phone-theft response planner. Personalise the headline "
        "and each step detail using ONLY the confirmed incident record and verified evidence below. "
        "Never invent facts, suspects, exact coordinates, phone numbers, or IMEIs.\n"
        'Return: {"headline": "one sentence", "details": {"step_key": "1-2 sentence practical detail"}}.\n'
        f"Step keys: {', '.join(step['key'] for step in steps)}\n"
        f"Confirmed incident record: {json.dumps(payload, ensure_ascii=False) if payload else 'No incident selected'}\n"
        f"Verified evidence: {json.dumps([c.excerpt for c in citations], ensure_ascii=False)}\n"
    )
    result = await llm_router.generate(
        user_prompt=prompt,
        deterministic_fallback_text=json.dumps(fallback_plan, ensure_ascii=False),
        contains_sensitive_incident_data=payload is not None,
        preferred_provider="gemini",
    )
    parsed = _extract_json_object(result.text)
    provider_used = result.provider
    model_used = result.model
    used_fallback = result.used_fallback
    if parsed:
        candidate_headline = parsed.get("headline")
        if isinstance(candidate_headline, str) and candidate_headline.strip():
            headline = candidate_headline.strip()[:280]
        details = parsed.get("details")
        if isinstance(details, dict):
            for step in steps:
                candidate = details.get(step["key"])
                if isinstance(candidate, str) and candidate.strip():
                    step["detail"] = candidate.strip()[:600]
    else:
        provider_used = "deterministic_fallback"
        model_used = "action-plan-v1"
        used_fallback = True

    _log_ai(
        db,
        user_id=user.id,
        incident_id=incident.id if incident else None,
        feature="action_plan",
        provider=provider_used,
        model_name=model_used,
        used_fallback=used_fallback,
        latency_ms=result.latency_ms,
        pt=result.prompt_tokens,
        ct=result.completion_tokens,
    )
    record_audit(
        db,
        actor_user_id=user.id,
        actor_role=user.role,
        action="ai.action_plan",
        resource_type="ai_interaction",
        resource_id=incident.id if incident else None,
        details={"grounded": rag_out["grounded"], "provider": provider_used},
    )
    db.commit()

    return AIActionPlanResponse(
        headline=headline,
        steps=[ActionPlanStep(**step) for step in steps],
        language=body.language,
        provider_used=provider_used,
        model_used=model_used,
        used_fallback=used_fallback,
        grounded=rag_out["grounded"],
        citations=citations,
        missing_information=missing,
        disclaimer=(
            "এটি শুধুমাত্র নির্দেশনা — অফিসিয়াল পুলিশ রিপোর্ট নয়। তথ্য যাচাই করে জিডি দাখিল করুন।"
            if bn
            else "GUIDANCE ONLY — not a police report. Verify every detail before filing the GD."
        ),
        generated_at=datetime.now(timezone.utc),
    )


@router.post("/retrieve")

def retrieve_knowledge(
    body: RetrieveRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
    _: None = Depends(rate_limit_by_user(ai_rate_limiter)),
):
    _require_ai_consent(db, user.id)
    out = rag_pipeline.retrieve(db, body.query, top_k=body.top_k, mode=body.mode)
    return {
        "grounded": out["grounded"],
        "method": out["method"],
        "citations": [
            {
                "doc_id": r.doc_id,
                "title": r.title,
                "publisher": r.publisher,
                "source_url": r.source_url,
                "last_verified": r.last_verified,
                "score": r.hybrid_score,
                "bm25_score": r.bm25_score,
                "dense_score": r.dense_score,
                "excerpt": r.content[:280],
            }
            for r in out["results"]
        ],
    }


@router.post("/chat", response_model=AIChatResponse)
async def ai_chat(
    body: AIChatRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
    _: None = Depends(rate_limit_by_user(ai_rate_limiter)),
):
    _require_ai_consent(db, user.id)
    lang = body.language
    if lang == "auto":
        detected = detect_language(body.query)
        lang = "bn" if detected == "bn" else "en"

    rag_out = rag_pipeline.retrieve(db, body.query, top_k=3, mode="hybrid")
    citations = [
        CitationItem(
            doc_id=r.doc_id,
            title=r.title,
            publisher=r.publisher,
            source_url=r.source_url,
            last_verified=r.last_verified,
            score=r.hybrid_score,
            excerpt=r.content[:260],
        )
        for r in rag_out["results"]
    ]

    incident_ctx_text = ""
    incident_payload: Optional[dict[str, Any]] = None
    contains_sensitive = False
    if body.include_incident_context and body.incident_id:
        inc = db.get(Incident, body.incident_id)
        if (
            not inc
            or inc.deleted_at is not None
            or (inc.user_id != user.id and user.role not in {"reviewer", "admin"})
        ):
            raise HTTPException(status_code=403, detail="Unauthorized incident context")
        contains_sensitive = True
        incident_payload = build_structured_payload(db, inc)
        occurred = incident_payload.get("occurred_at", "Unknown")
        actions = incident_payload.get("actions_completed") or []
        narrative = (incident_payload.get("narrative") or "Not provided").strip()
        if len(narrative) > 600:
            narrative = narrative[:600] + "…"
        incident_ctx_text = (
            f"\nConfirmed Incident Record (owner-verified, masked):\n"
            f"- Category: {inc.category}, Status: {inc.status}, Occurred: {occurred}\n"
            f"- Location: {incident_payload.get('location', 'Not provided')}\n"
            f"- Device: {incident_payload.get('device_description', 'Unknown')}\n"
            f"- IMEI (masked): {incident_payload.get('imei_masked', 'Not provided')}\n"
            f"- Narrative excerpt: {narrative}\n"
            f"- Protection actions completed: {', '.join(actions) if actions else 'None recorded'}\n"
            f"- Timeline events: {incident_payload.get('timeline_count', 0)}\n"
            f"- Missing information: {', '.join(incident_payload.get('missing_information') or []) or 'None'}\n"
        )

    if not rag_out["grounded"] and not incident_ctx_text:
        no_evidence_msg = (
            "আমাদের যাচাইকৃত জ্ঞানভাণ্ডারে এই প্রশ্নের জন্য নির্ভরযোগ্য অফিসিয়াল তথ্য পাওয়া যায়নি। অনুগ্রহ করে সরাসরি বাংলাদেশ পুলিশ (৯৯৯ / gd.police.gov.bd) বা সংশ্লিষ্ট অফিসিয়াল হেল্পলাইনে যোগাযোগ করুন।"
            if lang == "bn"
            else "I could not find verified official documentation in our knowledge base to reliably answer this question. Please verify directly with Bangladesh Police (999 / gd.police.gov.bd) or your official provider."
        )
        _log_ai(
            db,
            user_id=user.id,
            incident_id=body.incident_id,
            feature="chat_insufficient_evidence",
            provider="rag_guardrail",
            model_name="strict-grounding-v1",
            used_fallback=True,
            latency_ms=1.0,
        )
        db.commit()
        return AIChatResponse(
            answer=no_evidence_msg,
            language=lang,
            provider_used="rag_guardrail",
            model_used="strict-grounding-v1",
            used_fallback=True,
            grounded=False,
            citations=[],
            uncertainty_notice="Insufficient verified evidence in knowledge base.",
        )

    evidence_block = "\n\n".join(
        f"[{c.doc_id} | Verified {c.last_verified} | {c.source_url}]\n{c.excerpt}"
        for c in citations
    )
    if citations:
        fallback_text = (
            f"যাচাইকৃত অফিসিয়াল তথ্য অনুযায়ী:\n" + "\n• ".join([c.excerpt for c in citations])
            if lang == "bn"
            else "Based on verified official Guardian AI guidance:\n• " + "\n• ".join([c.excerpt for c in citations])
        )
    elif incident_payload is not None:
        fallback_text = _incident_chat_fallback(incident_payload, lang)
    else:
        fallback_text = (
            "যাচাইকৃত অফিসিয়াল তথ্য পাওয়া যায়নি। অনুগ্রহ করে ৯৯৯ অথবা gd.police.gov.bd দেখুন।"
            if lang == "bn"
            else "No verified official evidence was retrieved. Please verify with 999 or gd.police.gov.bd."
        )
    if incident_ctx_text and citations:
        fallback_text = f"{fallback_text}\n{incident_ctx_text}"

    prompt = (
        f"Reply in {'Bangla (বাংলা)' if lang == 'bn' else 'English'}.\n"
        f"User Question: {body.query}\n"
        f"{incident_ctx_text}\n"
        f"Verified Knowledge Context:\n{evidence_block or 'NONE RETRIEVED'}\n"
        "If verified context is NONE, do not invent official facts, numbers, or URLs; "
        "answer only from the confirmed incident record and universal safety steps, and state uncertainty. "
        "Cite source titles and verification dates when evidence is provided."
    )

    res = await llm_router.generate(
        user_prompt=prompt,
        deterministic_fallback_text=fallback_text,
        contains_sensitive_incident_data=contains_sensitive,
        preferred_provider="groq",
    )
    _log_ai(
        db,
        user_id=user.id,
        incident_id=body.incident_id,
        feature="chat",
        provider=res.provider,
        model_name=res.model,
        used_fallback=res.used_fallback,
        latency_ms=res.latency_ms,
        pt=res.prompt_tokens,
        ct=res.completion_tokens,
    )
    record_audit(
        db,
        actor_user_id=user.id,
        actor_role=user.role,
        action="ai.chat",
        resource_type="ai_interaction",
        resource_id=body.incident_id,
        details={"provider": res.provider, "grounded": rag_out["grounded"]},
    )
    db.commit()

    return AIChatResponse(
        answer=res.text,
        language=lang,
        provider_used=res.provider,
        model_used=res.model,
        used_fallback=res.used_fallback,
        grounded=rag_out["grounded"],
        citations=citations,
        uncertainty_notice=(
            "Generated using deterministic verified-source fallback because live LLM API key was unavailable."
            if res.provider == "deterministic_fallback"
            else None
        ),
    )


@router.post("/chat/stream")
async def ai_chat_stream(
    body: AIChatRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
    _: None = Depends(rate_limit_by_user(ai_rate_limiter)),
):
    resp = await ai_chat(body=body, user=user, db=db)

    async def event_stream():
        async for chunk in llm_router.stream_chunks(resp.answer):
            yield f"data: {json.dumps({'delta': chunk})}\n\n"
        yield f"data: {json.dumps({'done': True, 'provider': resp.provider_used, 'citations': [c.model_dump() for c in resp.citations]})}\n\n"

    return StreamingResponse(event_stream(), media_type="text/event-stream")


@router.post("/extract")
def nlp_extract(
    body: AIExtractRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
    _: None = Depends(rate_limit_by_user(ai_rate_limiter)),
):
    _require_ai_consent(db, user.id)
    return extract_incident_fields(body.narrative)


@router.post("/summarise")
async def summarise_incident(
    incident_id: str,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
    _: None = Depends(rate_limit_by_user(ai_rate_limiter)),
):
    inc = db.get(Incident, incident_id)
    if (
        not inc
        or inc.deleted_at is not None
        or (inc.user_id != user.id and user.role not in {"reviewer", "admin"})
    ):
        raise HTTPException(status_code=404, detail="Incident not found")
    _require_ai_consent(db, inc.user_id)

    timeline_txt = "\n".join(
        f"- {e.event_timestamp.isoformat()} [{e.event_type}]: {e.note}"
        for e in sorted(inc.events, key=lambda x: x.event_timestamp)
    )
    deterministic = (
        f"Incident '{inc.title}' ({inc.category}, status={inc.status}). "
        f"Device: {inc.device_brand or 'Unknown'} {inc.device_model or ''}. "
        f"Timeline events: {len(inc.events)}. Missing fields: {', '.join(inc.missing_fields or []) or 'None'}."
    )
    prompt = (
        f"Summarise ONLY the confirmed facts below without inventing anything:\n"
        f"Title: {inc.title}\nCategory: {inc.category}\nStatus: {inc.status}\n"
        f"Description: {redact_sensitive_fields(inc.description)}\n"
        f"Timeline:\n{timeline_txt}"
    )
    res = await llm_router.generate(
        user_prompt=prompt,
        deterministic_fallback_text=deterministic,
        contains_sensitive_incident_data=True,
        preferred_provider="groq",
    )
    inc.ai_summary = res.text
    _log_ai(
        db,
        user_id=user.id,
        incident_id=inc.id,
        feature="summarise",
        provider=res.provider,
        model_name=res.model,
        used_fallback=res.used_fallback,
        latency_ms=res.latency_ms,
    )
    db.commit()
    return {
        "incident_id": inc.id,
        "summary": res.text,
        "provider_used": res.provider,
        "used_fallback": res.used_fallback,
    }


@router.post("/report-draft", response_model=ReportDraftResponse)
async def generate_report_draft(
    body: ReportDraftRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
    _: None = Depends(rate_limit_by_user(ai_rate_limiter)),
):
    inc = db.get(Incident, body.incident_id)
    if not inc or inc.deleted_at is not None or inc.user_id != user.id:
        raise HTTPException(status_code=404, detail="Incident not found")
    _require_ai_consent(db, inc.user_id)

    structured_payload = build_structured_payload(db, inc)
    deterministic_draft = build_deterministic_draft(inc, structured_payload)
    missing = structured_payload.get("missing_information", [])

    prompt = (
        f"Draft a polite, factual police General Diary (GD) preparation note in "
        f"{'Bangla' if body.language == 'bn' else 'English'} using ONLY these confirmed fields. "
        f"Prefix with 'DRAFT ONLY — NOT AN OFFICIALLY SUBMITTED GD'. Do not invent any facts.\n"
        f"{json.dumps(structured_payload, ensure_ascii=False)}"
    )
    res = await llm_router.generate(
        user_prompt=prompt,
        deterministic_fallback_text=deterministic_draft,
        contains_sensitive_incident_data=True,
        preferred_provider="gemini",
    )

    draft = ReportDraft(
        incident_id=inc.id,
        version=_next_version(db, inc.id),
        is_official_gd=False,
        structured_payload=structured_payload,
        draft_text=res.text,
        source="manual" if res.used_fallback else "backend_ai",
        user_verified=False,
    )
    db.add(draft)
    _log_ai(
        db,
        user_id=user.id,
        incident_id=inc.id,
        feature="report_draft",
        provider=res.provider,
        model_name=res.model,
        used_fallback=res.used_fallback,
        latency_ms=res.latency_ms,
    )
    record_audit(
        db,
        actor_user_id=user.id,
        actor_role=user.role,
        action="ai.report_draft_generated",
        resource_type="report_draft",
        resource_id=draft.id,
    )
    db.commit()
    db.refresh(draft)

    return ReportDraftResponse(
        id=draft.id,
        incident_id=inc.id,
        is_official_gd=False,
        disclaimer="DRAFT ONLY: Guardian AI does not submit reports to Bangladesh Police or Online GD.",
        structured_payload=structured_payload,
        draft_text=draft.draft_text,
        missing_information=missing,
        provider_used=res.provider,
        created_at=draft.created_at,
    )


@router.get("/assess/{incident_id}")
def assess_incident(
    incident_id: str,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
    _: None = Depends(rate_limit_by_user(ai_rate_limiter)),
):
    inc = db.get(Incident, incident_id)
    if (
        not inc
        or inc.deleted_at is not None
        or (inc.user_id != user.id and user.role not in {"reviewer", "admin"})
    ):
        raise HTTPException(status_code=404, detail="Incident not found")

    checklist = (
        db.query(ProtectionChecklist)
        .filter(ProtectionChecklist.user_id == inc.user_id)
        .first()
    )
    completed = 0
    total = 9
    if checklist:
        items = db.query(ChecklistItem).filter(ChecklistItem.checklist_id == checklist.id).all()
        total = len(items)
        completed = sum(1 for i in items if i.is_completed)

    latest_loc = inc.locations[-1] if inc.locations else None
    return ml_service.assess_incident_rules(
        category=inc.category,
        description=inc.description,
        has_imei=bool(inc.imei_last4),
        has_device_info=bool(inc.device_brand and inc.device_model),
        has_location=bool(latest_loc and latest_loc.location_label),
        completed_checklist_count=completed,
        total_checklist_count=total,
        timeline_count=len(inc.events),
    )


@router.post("/ml/predict-context")
def predict_ml_context(
    body: SensorContextRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
    _: None = Depends(rate_limit_by_user(ai_rate_limiter)),
):
    incident_id = body.incident_id
    if incident_id:
        incident = db.get(Incident, incident_id)
        if (
            incident is None
            or incident.deleted_at is not None
            or (incident.user_id != user.id and user.role not in {"reviewer", "admin"})
        ):
            raise HTTPException(status_code=404, detail="Incident not found")
    try:
        result = ml_service.predict_sensor_context(body.features)
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc
    except RuntimeError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc

    db.add(
        ModelPrediction(
            incident_id=incident_id,
            task_name=result["task"],
            predicted_label=result["predicted_activity"],
            confidence=result["confidence"],
            anomaly_score=result["motion_anomaly_score"],
            explanation_json={"top_signals": result["xai_top_signals"]},
        )
    )
    db.commit()
    return result

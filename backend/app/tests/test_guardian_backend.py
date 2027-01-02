from __future__ import annotations

import asyncio
import json
import os
import shutil
import sys
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest.mock import AsyncMock, patch

import pytest
from fastapi.testclient import TestClient

# Ensure backend package resolves cleanly
sys.path.insert(0, str(Path("backend").resolve()))
os.environ["DATABASE_URL"] = "sqlite:///./backend/test_guardian.db"
os.environ["GUARD_LOG_INGEST_KEY"] = "test-guard-log-key"
os.environ["DEVICE_LOG_INGEST_ENABLED"] = "true"
os.environ["DEVICE_LOG_DIR"] = "backend/test_device_logs"
os.environ["EMERGENCY_PROVIDER"] = "mock"

from app.ai.provider import LLMResult, redact_sensitive_fields  # noqa: E402
from app.api.v1.ai import _agent_output_is_safe  # noqa: E402
from app.core.database import Base, SessionLocal, engine  # noqa: E402
from app.core.rate_limit import (  # noqa: E402
    ai_rate_limiter,
    auth_rate_limiter,
    gd_intake_rate_limiter,
)
from app.core.ttl_cache import sentinel_brief_cache  # noqa: E402
from app.main import app  # noqa: E402
from app.models.entities import (  # noqa: E402
    AppRelease,
    GuardCommand,
    GuardDevice,
    GuardEvent,
)
from app.rag.pipeline import HybridRAGPipeline  # noqa: E402
from app.services.push import PushResult  # noqa: E402
from app.services.seed import seed_initial_data  # noqa: E402


@pytest.fixture(scope="module", autouse=True)
def setup_test_db():
    db_path = Path("backend/test_guardian.db")
    if db_path.exists():
        db_path.unlink()
    log_dir = Path("backend/test_device_logs")
    if log_dir.exists():
        shutil.rmtree(log_dir)
    Base.metadata.create_all(bind=engine)
    db = SessionLocal()
    try:
        seed_initial_data(db)
        HybridRAGPipeline().ingest_default_if_empty(db)
    finally:
        db.close()
    yield
    # Dispose the SQLAlchemy pool before deleting the SQLite file so Windows
    # releases the file handle between module runs.
    engine.dispose()
    if db_path.exists():
        db_path.unlink()
    shutil.rmtree(log_dir, ignore_errors=True)


@pytest.fixture(autouse=True)
def reset_rate_limits():
    from app.ai import provider as provider_module

    auth_rate_limiter.reset()
    ai_rate_limiter.reset()
    gd_intake_rate_limiter.reset()
    sentinel_brief_cache.clear()
    provider_module._PROVIDER_COOLDOWN_UNTIL.clear()


@pytest.fixture()
def client():
    with TestClient(app) as c:
        yield c


def _auth_header(token: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {token}"}


def _set_guard_location_consent(
    client: TestClient,
    headers: dict[str, str],
    granted: bool = True,
) -> None:
    response = client.patch(
        "/api/v1/users/me",
        headers=headers,
        json={"consent_location_capture": granted},
    )
    assert response.status_code == 200, response.text
    assert response.json()["consent_location_capture"] is granted


def test_health_and_resources(client: TestClient):
    r = client.get("/health")
    assert r.status_code == 200
    assert r.json()["status"] == "ok"

    res = client.get("/api/v1/resources")
    assert res.status_code == 200
    items = res.json()
    assert any(x["contact_number"] == "999" and x["is_verified"] for x in items)


def test_full_13_step_workflow_and_security(client: TestClient):
    # 1. User registers
    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "nusrat@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Nusrat Jahan",
            "phone": "+8801711000111",
            "preferred_language": "bn",
        },
    )
    assert reg.status_code == 201
    user_token = reg.json()["access_token"]

    # Register a second user to test ownership isolation
    reg2 = client.post(
        "/api/v1/auth/register",
        json={
            "email": "other@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Other User",
        },
    )
    assert reg2.status_code == 201
    other_token = reg2.json()["access_token"]

    # 2 & 3. User creates an incident (also simulating offline sync)
    inc_resp = client.post(
        "/api/v1/incidents",
        headers=_auth_header(user_token),
        json={
            "client_incident_id": "offline-inc-001",
            "category": "snatching",
            "status": "active",
            "title": "Phone snatched near Farmgate",
            "description": "My Samsung Galaxy A54 was snatched at Farmgate Bus Stand around 5:30 PM.",
            "device_brand": "Samsung",
            "device_model": "Galaxy A54",
            "imei": "356938035643809",
            "location": {
                "location_label": "Farmgate Bus Stand, Dhaka",
                "latitude": 23.7561,
                "longitude": 90.3872,
                "accuracy_meters": 18.5,
                "consent_granted": True,
            },
        },
    )
    assert inc_resp.status_code == 201
    inc_data = inc_resp.json()
    inc_id = inc_data["id"]
    # Verify IMEI is masked and never returned raw
    assert inc_data["imei_masked"] == "***********3809"
    assert "356938035643809" not in json.dumps(inc_data)

    # Verify other user cannot access Nusrat's incident
    forbidden = client.get(f"/api/v1/incidents/{inc_id}", headers=_auth_header(other_token))
    assert forbidden.status_code == 403

    # Verify invalid state transition is blocked
    bad_state = client.patch(
        f"/api/v1/incidents/{inc_id}",
        headers=_auth_header(user_token),
        json={"status": "approved"},
    )
    assert bad_state.status_code == 400

    # 4. Offline outbox sync idempotency test
    sync_payload = {
        "items": [
            {
                "client_event_id": "outbox-ev-001",
                "entity_type": "incident_event",
                "payload": {
                    "client_incident_id": "offline-inc-001",
                    "event_type": "observation",
                    "note": "Checked nearby police box at Farmgate",
                },
                "original_timestamp": "2026-11-16T11:45:00Z",
            }
        ]
    }
    s1 = client.post("/api/v1/sync/outbox", headers=_auth_header(user_token), json=sync_payload)
    assert s1.status_code == 200
    assert s1.json()["processed_ids"] == ["outbox-ev-001"]
    # Re-sending same client_event_id deduplicates safely
    s2 = client.post("/api/v1/sync/outbox", headers=_auth_header(user_token), json=sync_payload)
    assert s2.status_code == 200
    assert s2.json()["deduplicated_ids"] == ["outbox-ev-001"]
    # Deduplicated syncs still return the client -> server incident mapping.
    assert s2.json()["incident_id_map"] == {"offline-inc-001": inc_id}

    # Offline incident edits propagate on sync and return the server id mapping.
    sync_upsert = {
        "items": [
            {
                "client_event_id": "outbox-up-001",
                "entity_type": "incident_upsert",
                "payload": {
                    "client_incident_id": "offline-inc-001",
                    "title": "Phone snatched near Farmgate",
                    "description": "My Samsung Galaxy A54 with a Grameenphone SIM was snatched at Farmgate Bus Stand.",
                    "status": "active",
                    "device_brand": "Samsung",
                    "device_model": "Galaxy A54",
                },
                "original_timestamp": "2026-11-16T12:00:00Z",
            }
        ]
    }
    s3 = client.post("/api/v1/sync/outbox", headers=_auth_header(user_token), json=sync_upsert)
    assert s3.status_code == 200
    assert s3.json()["processed_ids"] == ["outbox-up-001"]
    assert s3.json()["incident_id_map"] == {"offline-inc-001": inc_id}
    fetched = client.get(f"/api/v1/incidents/{inc_id}", headers=_auth_header(user_token))
    assert fetched.status_code == 200
    assert "Grameenphone" in fetched.json()["description"]

    # 5. User completes protection checklist steps
    cl = client.get("/api/v1/protection/checklist", headers=_auth_header(user_token))
    assert cl.status_code == 200
    items = cl.json()
    assert len(items) >= 9
    first_item_id = items[0]["id"]
    upd_cl = client.patch(
        f"/api/v1/protection/checklist/{first_item_id}",
        headers=_auth_header(user_token),
        json={"is_completed": True, "notes": "Blocked GP SIM via 121"},
    )
    assert upd_cl.status_code == 200
    assert upd_cl.json()["is_completed"] is True

    # 6. AI summarises confirmed incident (deterministic fallback when keys unset)
    summ = client.post(
        f"/api/v1/ai/summarise?incident_id={inc_id}",
        headers=_auth_header(user_token),
    )
    assert summ.status_code == 200
    assert "Farmgate" in summ.json()["summary"]

    # 7. RAG retrieves relevant Bangladesh Online GD guidance in Bangla & English
    rag_en = client.post(
        "/api/v1/ai/retrieve",
        headers=_auth_header(user_token),
        json={"query": "How do I file an Online GD in Bangladesh?", "mode": "hybrid"},
    )
    assert rag_en.status_code == 200
    assert rag_en.json()["grounded"] is True
    assert any("gd.police.gov.bd" in c["source_url"] for c in rag_en.json()["citations"])

    rag_bn = client.post(
        "/api/v1/ai/chat",
        headers=_auth_header(user_token),
        json={"query": "আমার ফোন চুরি হয়েছে, সিম ব্লক ও জিডি করার নিয়ম কী?", "language": "bn"},
    )
    assert rag_bn.status_code == 200
    assert rag_bn.json()["grounded"] is True
    assert len(rag_bn.json()["citations"]) >= 1

    # Out-of-scope query returns insufficient evidence notice
    oos = client.post(
        "/api/v1/ai/chat",
        headers=_auth_header(user_token),
        json={"query": "How do I bake a chocolate croissant recipe?", "language": "en"},
    )
    assert oos.status_code == 200
    assert oos.json()["grounded"] is False

    # 8. Report draft generation & deterministic rule assessment
    draft = client.post(
        "/api/v1/ai/report-draft",
        headers=_auth_header(user_token),
        json={"incident_id": inc_id, "language": "en"},
    )
    assert draft.status_code == 200
    assert draft.json()["is_official_gd"] is False
    assert "DRAFT ONLY" in draft.json()["draft_text"]

    assess = client.get(f"/api/v1/ai/assess/{inc_id}", headers=_auth_header(user_token))
    assert assess.status_code == 200
    assert assess.json()["gd_readiness_score"] >= 70

    # Submit incident for review
    sub = client.patch(
        f"/api/v1/incidents/{inc_id}",
        headers=_auth_header(user_token),
        json={"status": "submitted_for_review"},
    )
    assert sub.status_code == 200

    # Regular user cannot access admin endpoints
    no_admin = client.get("/api/v1/admin/dashboard", headers=_auth_header(user_token))
    assert no_admin.status_code == 403

    # 9-12. Admin/Reviewer logs in, inspects, requests info, user updates, reviewer closes
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_token = admin_login.json()["access_token"]

    dash = client.get("/api/v1/admin/dashboard", headers=_auth_header(admin_token))
    assert dash.status_code == 200
    assert dash.json()["metrics"]["total_incidents"] >= 1

    rev_req = client.post(
        f"/api/v1/admin/incidents/{inc_id}/review",
        headers=_auth_header(admin_token),
        json={"decision": "additional_info_requested", "notes": "Please add SIM operator name."},
    )
    assert rev_req.status_code == 200
    assert rev_req.json()["status"] == "additional_info_requested"

    user_upd = client.patch(
        f"/api/v1/incidents/{inc_id}",
        headers=_auth_header(user_token),
        json={
            "status": "submitted_for_review",
            "description": "My Samsung Galaxy A54 with Grameenphone SIM was snatched at Farmgate Bus Stand at 5:30 PM.",
        },
    )
    assert user_upd.status_code == 200

    rev_close = client.post(
        f"/api/v1/admin/incidents/{inc_id}/review",
        headers=_auth_header(admin_token),
        json={"decision": "closed", "notes": "Internal guidance and draft review completed."},
    )
    assert rev_close.status_code == 200
    assert rev_close.json()["status"] == "closed"

    # 13. Audit logs recorded actions
    logs = client.get("/api/v1/admin/audit-logs", headers=_auth_header(admin_token))
    assert logs.status_code == 200
    actions = {entry["action"] for entry in logs.json()}
    assert "auth.register" in actions
    assert "incident.created" in actions
    assert "sync.outbox_batch" in actions
    assert "admin.incident_reviewed" in actions


def test_incident_agent_dossier_consent_and_guard_context(client: TestClient):
    owner_reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "agent-owner@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Agent Owner",
            "preferred_language": "en",
        },
    )
    assert owner_reg.status_code == 201, owner_reg.text
    owner_token = owner_reg.json()["access_token"]

    other_reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "agent-other@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Agent Other",
        },
    )
    assert other_reg.status_code == 201, other_reg.text
    other_token = other_reg.json()["access_token"]
    _set_guard_location_consent(client, _auth_header(owner_token), True)

    inc_resp = client.post(
        "/api/v1/incidents",
        headers=_auth_header(owner_token),
        json={
            "client_incident_id": "agent-incident-001",
            "category": "snatching",
            "status": "active",
            "title": "Phone snatched near Mirpur 10",
            "description": (
                "My Xiaomi Redmi Note 14 Pro+ was snatched near Mirpur 10 "
                "Roundabout while I was waiting for a rickshaw."
            ),
            "device_brand": "Xiaomi",
            "device_model": "Redmi Note 14 Pro+ 5G",
            "imei": "356938035643809",
            "location": {
                "location_label": "Mirpur 10 Roundabout, Dhaka",
                "latitude": 23.8069,
                "longitude": 90.3687,
                "accuracy_meters": 12.0,
                "consent_granted": True,
            },
        },
    )
    assert inc_resp.status_code == 201, inc_resp.text
    inc_id = inc_resp.json()["id"]

    fingerprint = "agent-guard-fingerprint-0001"
    heartbeat = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=_auth_header(owner_token),
        json={
            "device_fingerprint": fingerprint,
            "label": "Agent Guard phone",
            "armed": True,
            "lockdown_active": True,
            "sim_state": "changed",
            "battery_percent": 37,
            "location_sharing": True,
        },
    )
    assert heartbeat.status_code == 200, heartbeat.text
    device_id = heartbeat.json()["device_id"]

    dossier = client.post(
        "/api/v1/ai/incident-agent",
        headers=_auth_header(owner_token),
        json={
            "incident_id": inc_id,
            "query": "What should I do first?",
            "language": "auto",
            "include_guard_context": True,
        },
    )
    assert dossier.status_code == 200, dossier.text
    body = dossier.json()
    assert body["incident_id"] == inc_id
    assert body["language"] == "en"
    assert body["summary"]
    assert body["timeline"]
    assert body["readiness"]["score"] >= 70
    assert body["next_actions"]
    assert body["missing_info"]
    assert body["draft"].startswith("[DRAFT ONLY")
    assert body["citations"]
    assert body["grounded"] is True
    assert body["requires_confirmation"] is True
    assert body["tool_trace"]
    assert body["guard_context"]["device_id"] == device_id
    assert "latitude" not in body["guard_context"]
    assert "longitude" not in body["guard_context"]
    assert "23.8069" not in dossier.text
    assert "90.3687" not in dossier.text
    assert "356938035643809" not in dossier.text

    no_guard = client.post(
        "/api/v1/ai/incident-agent",
        headers=_auth_header(owner_token),
        json={"incident_id": inc_id, "include_guard_context": False},
    )
    assert no_guard.status_code == 200, no_guard.text
    assert no_guard.json()["guard_context"] is None

    location_off = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=_auth_header(owner_token),
        json={
            "device_fingerprint": fingerprint,
            "label": "Agent Guard phone",
            "armed": True,
            "lockdown_active": True,
            "sim_state": "changed",
            "battery_percent": 37,
            "location_sharing": False,
        },
    )
    assert location_off.status_code == 200, location_off.text
    privacy_body = client.post(
        "/api/v1/ai/incident-agent",
        headers=_auth_header(owner_token),
        json={"incident_id": inc_id, "include_guard_context": True},
    )
    assert privacy_body.status_code == 200, privacy_body.text
    private_guard = privacy_body.json()["guard_context"]
    assert private_guard["location_sharing"] is False
    assert private_guard["location_age_seconds"] is None

    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_token = admin_login.json()["access_token"]
    admin_view = client.post(
        "/api/v1/ai/incident-agent",
        headers=_auth_header(admin_token),
        json={"incident_id": inc_id},
    )
    assert admin_view.status_code == 200, admin_view.text
    assert admin_view.json()["requires_confirmation"] is True

    cross_user = client.post(
        "/api/v1/ai/incident-agent",
        headers=_auth_header(other_token),
        json={"incident_id": inc_id},
    )
    assert cross_user.status_code == 403

    consent_off = client.patch(
        "/api/v1/users/me",
        headers=_auth_header(owner_token),
        json={"consent_ai_processing": False},
    )
    assert consent_off.status_code == 200
    denied = client.post(
        "/api/v1/ai/incident-agent",
        headers=_auth_header(owner_token),
        json={"incident_id": inc_id},
    )
    assert denied.status_code == 403

    logs = client.get("/api/v1/admin/audit-logs", headers=_auth_header(admin_token))
    assert logs.status_code == 200
    assert "ai.incident_agent" in {entry["action"] for entry in logs.json()}


def test_incident_agent_output_guard():
    assert _agent_output_is_safe("Verify the draft and call 999 if there is immediate danger.")
    assert _agent_output_is_safe(
        "This is not an official police report; verify every field before filing."
    )
    assert not _agent_output_is_safe("The phone was seen at 23.8069, 90.3687.")
    assert not _agent_output_is_safe("IMEI 356938035643809 is confirmed.")
    assert not _agent_output_is_safe("Call the suspect at 01712345678.")
    assert not _agent_output_is_safe("The GD has been filed successfully.")
    assert not _agent_output_is_safe("I have blocked the SIM.")
    assert not _agent_output_is_safe("This is an official police report.")


def test_claim_verifier_flags_invented_phone_and_url(client: TestClient):
    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "trust-check@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Trust Check",
        },
    )
    assert reg.status_code == 201
    token = reg.json()["access_token"]

    text = (
        "Visit https://gd.police.gov.bd/ and call 999. "
        "For faster help call 01399999999 or visit https://gd-police-help.example."
    )
    resp = client.post(
        "/api/v1/ai/verify-claims",
        headers=_auth_header(token),
        json={"text": text},
    )
    assert resp.status_code == 200
    data = resp.json()
    assert len(data["verified_claims"]) == 1
    assert len(data["unsupported_claims"]) == 1
    unsupported = data["unsupported_claims"][0]
    assert "01399999999" in unsupported["entities"]
    assert "https://gd-police-help.example" in unsupported["entities"]
    assert data["checked_entities"] == 4
    assert data["coverage"] == 0.5
    assert {citation["source_url"] for citation in data["citations_used"]} == {
        "https://gd.police.gov.bd/",
        "https://nhd.gov.bd/999",
    }

    lookalike = client.post(
        "/api/v1/ai/verify-claims",
        headers=_auth_header(token),
        json={"text": "Open https://gd.police.gov.bd.evil.example/ now."},
    )
    assert lookalike.status_code == 200
    lookalike_data = lookalike.json()
    assert lookalike_data["unsupported_claims"]
    assert lookalike_data["coverage"] == 0.0


def test_claim_verifier_handles_text_without_contact_entities(client: TestClient):
    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "trust-empty@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Trust Empty",
        },
    )
    assert reg.status_code == 201
    token = reg.json()["access_token"]

    resp = client.post(
        "/api/v1/ai/verify-claims",
        headers=_auth_header(token),
        json={"text": "Verify the draft before filing."},
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["verified_claims"] == []
    assert data["unsupported_claims"] == []
    assert data["checked_entities"] == 0
    assert data["coverage"] == 1.0


def test_llm_redaction_masks_imei_phone_and_coordinates():
    text = (
        "IMEI 356938035643809, phone 01712345678 / +8801812345678, "
        "location 23.806912, 90.368712."
    )
    redacted = redact_sensitive_fields(text)
    assert "356938035643809" not in redacted
    assert "01712345678" not in redacted
    assert "+8801812345678" not in redacted
    assert "23.806" in redacted
    assert "23.806912" not in redacted
    assert "90.368712" not in redacted


def test_ml_inference_and_nlp_extract(client: TestClient):
    reg = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert reg.status_code == 200, reg.text
    token = reg.json()["access_token"]

    ext = client.post(
        "/api/v1/ai/extract",
        headers=_auth_header(token),
        json={"narrative": "গতকাল মিরপুর ১০ এলাকায় আমার Samsung ফোন চুরি হয়েছে।"},
    )
    assert ext.status_code == 200
    assert ext.json()["device_brand"] == "Samsung"
    assert ext.json()["intent"] == "report_theft"

    # Test real ML model loading & inference if training completed
    model_meta = Path("ml/models/model_metadata.json")
    if model_meta.exists():
        bad_vec = client.post(
            "/api/v1/ai/ml/predict-context",
            headers=_auth_header(token),
            json={"features": [0.1, 0.2]},
        )
        assert bad_vec.status_code == 422

        valid_vec = client.post(
            "/api/v1/ai/ml/predict-context",
            headers=_auth_header(token),
            json={"features": [0.0] * 561},
        )
        assert valid_vec.status_code == 200
        data = valid_vec.json()
        assert "predicted_activity" in data
        assert "xai_top_signals" in data


def test_guard_live_map_location_and_case_file_flow(client: TestClient):
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_token = admin_login.json()["access_token"]

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "guard-owner@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Guard Owner",
        },
    )
    assert reg.status_code == 201
    user_token = reg.json()["access_token"]
    user_headers = _auth_header(user_token)
    _set_guard_location_consent(client, user_headers, True)

    inc_resp = client.post(
        "/api/v1/incidents",
        headers=_auth_header(user_token),
        json={
            "client_incident_id": "guard-offline-001",
            "category": "suspected_theft",
            "status": "active",
            "title": "Guard emergency incident",
            "description": "My phone was taken while walking near Dhanmondi Lake at 9 PM.",
            "location": {
                "location_label": "Dhanmondi Lake, Dhaka",
                "latitude": 23.7465,
                "longitude": 90.3760,
                "accuracy_meters": 12.0,
                "consent_granted": True,
            },
        },
    )
    assert inc_resp.status_code == 201, inc_resp.text
    inc_id = inc_resp.json()["id"]

    transition = client.patch(
        f"/api/v1/incidents/{inc_id}",
        headers=_auth_header(user_token),
        json={"status": "submitted_for_review"},
    )
    assert transition.status_code == 200, transition.text
    assert transition.json()["status"] == "submitted_for_review"

    fingerprint = "guard-device-fingerprint-0001"
    heartbeat = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=_auth_header(user_token),
        json={
            "device_fingerprint": fingerprint,
            "label": "Guard test phone",
            "manufacturer": "Google",
            "brand": "Google",
            "model": "Pixel 7",
            "armed": True,
            "protection_service_running": True,
            "location_sharing": False,
        },
    )
    assert heartbeat.status_code == 200, heartbeat.text
    device_id = heartbeat.json()["device_id"]

    ping = client.post(
        "/api/v1/guard/location",
        headers=_auth_header(user_token),
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.7501,
            "longitude": 90.3802,
            "accuracy_meters": 8.5,
            "source": "routine",
        },
    )
    assert ping.status_code == 200, ping.text
    assert ping.json()["status"] == "accepted"

    devices = client.get("/api/v1/admin/guard/devices", headers=_auth_header(admin_token))
    assert devices.status_code == 200
    device = next(item for item in devices.json() if item["id"] == device_id)
    assert device["last_latitude"] == pytest.approx(23.7501)
    assert device["last_longitude"] == pytest.approx(90.3802)
    assert device["last_location_source"] == "routine"
    assert device["location_sharing"] is True
    assert device["location_age_seconds"] is not None

    live = client.get("/api/v1/admin/guard/live-map", headers=_auth_header(admin_token))
    assert live.status_code == 200
    live_device = next(item for item in live.json()["devices"] if item["id"] == device_id)
    assert live_device["latitude"] == pytest.approx(23.7501)
    assert live_device["armed"] is True

    event_batch = client.post(
        "/api/v1/guard/events",
        headers=_auth_header(user_token),
        json={
            "device_fingerprint": fingerprint,
            "events": [
                {
                    "client_event_id": "guard-event-0001",
                    "event_type": "incident_created",
                    "severity": "warning",
                    "source": "guard_trigger",
                    "note": "Guard alarm triggered; incident synced",
                    "incident_id": inc_id,
                    "latitude": 23.7512,
                    "longitude": 90.3813,
                }
            ],
        },
    )
    assert event_batch.status_code == 202, event_batch.text
    assert event_batch.json()["accepted_ids"] == ["guard-event-0001"]

    live_after_event = client.get(
        "/api/v1/admin/guard/live-map", headers=_auth_header(admin_token)
    )
    assert live_after_event.status_code == 200
    emergency = next(
        item for item in live_after_event.json()["emergencies"] if item["incident_id"] == inc_id
    )
    assert emergency["latitude"] == pytest.approx(23.7512)
    assert emergency["case_file_status"] == "pending"

    sync = client.post(
        "/api/v1/sync/outbox",
        headers=_auth_header(user_token),
        json={
            "items": [
                {
                    "client_event_id": "guard-casefile-0001",
                    "entity_type": "incident_case_file",
                    "payload": {
                        "client_incident_id": "guard-offline-001",
                        "trigger_source": "guard_emergency",
                        "generated_at": "2026-11-27T10:00:00Z",
                        "draft_text": (
                            "[DRAFT ONLY — NOT AN OFFICIALLY SUBMITTED GENERAL DIARY]\n\n"
                            "Subject: On-device guard case file\n"
                            "Narrative: Phone taken near Dhanmondi Lake."
                        ),
                        "missing_information": ["device_invoice"],
                        "timeline_count": 1,
                    },
                    "original_timestamp": "2026-11-27T10:00:00Z",
                }
            ]
        },
    )
    assert sync.status_code == 200, sync.text
    assert sync.json()["processed_ids"] == ["guard-casefile-0001"]

    case_files = client.get("/api/v1/admin/case-files", headers=_auth_header(admin_token))
    assert case_files.status_code == 200
    case_file = next(item for item in case_files.json() if item["incident_id"] == inc_id)
    assert case_file["source"] == "backend_ai"
    assert case_file["case_file_status"] == "ai_enhanced"
    assert case_file["is_official_gd"] is False

    detail = client.get(
        f"/api/v1/admin/incidents/{inc_id}/case-file",
        headers=_auth_header(admin_token),
    )
    assert detail.status_code == 200
    detail_body = detail.json()
    assert "DRAFT ONLY" in detail_body["draft_text"]
    assert detail_body["is_official_gd"] is False
    assert detail_body["coordinates"]["latitude"] == pytest.approx(23.7465)
    assert detail_body["coordinates"]["longitude"] == pytest.approx(90.3760)
    assert any(
        event["event_type"] == "case_file_generated" for event in detail_body["timeline"]
    )

    owner_view = client.get(f"/api/v1/incidents/{inc_id}", headers=_auth_header(user_token))
    assert owner_view.status_code == 200
    assert "23.7465" not in owner_view.text

    incident_row = next(
        item
        for item in client.get(
            "/api/v1/admin/incidents", headers=_auth_header(admin_token)
        ).json()
        if item["id"] == inc_id
    )
    assert "device_name" in incident_row
    assert incident_row["has_case_file"] is True
    assert incident_row["case_file_status"] in {"ai_enhanced", "on_device_draft"}
    assert case_file["device_name"] is None or isinstance(case_file["device_name"], str)

    plan = client.post(
        "/api/v1/ai/action-plan",
        headers=_auth_header(user_token),
        json={"incident_id": inc_id, "language": "en"},
    )
    assert plan.status_code == 200, plan.text
    plan_body = plan.json()
    assert plan_body["steps"]
    assert any(step["key"] == "gd" for step in plan_body["steps"])
    assert plan_body["disclaimer"]
    assert plan_body["language"] == "en"

    plan_auto = client.post(
        "/api/v1/ai/action-plan",
        headers=_auth_header(user_token),
        json={"incident_id": inc_id, "language": "auto"},
    )
    assert plan_auto.status_code == 200, plan_auto.text
    assert plan_auto.json()["language"] in {"en", "bn"}
    assert plan_auto.json()["steps"]

    plan_auto_bn = client.post(
        "/api/v1/ai/action-plan",
        headers=_auth_header(user_token),
        json={
            "incident_id": inc_id,
            "language": "auto",
            "query": "ফোন চুরি হলে এখন কী করব?",
        },
    )
    assert plan_auto_bn.status_code == 200, plan_auto_bn.text
    assert plan_auto_bn.json()["language"] == "bn"
    assert any("\u0980" <= ch <= "\u09FF" for ch in plan_auto_bn.json()["headline"])

    brief = client.get(
        "/api/v1/admin/ai/emergency-brief",
        headers=_auth_header(admin_token),
        params={"incident_id": inc_id, "window_minutes": 30},
    )
    assert brief.status_code == 200, brief.text
    brief_body = brief.json()
    assert brief_body["incident_id"] == inc_id
    assert brief_body["severity"] in {"high", "critical"}
    assert brief_body["confidence"] in {"medium", "high"}
    assert brief_body["summary"]
    assert brief_body["bullets"]
    assert any(action["key"] == "call_owner" for action in brief_body["recommended_actions"])
    assert all(
        action["requires_confirmation"] for action in brief_body["recommended_actions"]
    )
    assert brief_body["data_freshness"]["events_age_seconds"] is not None
    assert brief_body["sources"]
    assert brief_body["grounded"] is True
    assert brief_body["disclaimer"]
    for raw_coordinate in ("23.7465", "90.3760", "23.7501", "90.3802", "23.7512", "90.3813"):
        assert raw_coordinate not in brief.text

    by_device = client.get(
        "/api/v1/admin/ai/emergency-brief",
        headers=_auth_header(admin_token),
        params={"device_id": device_id},
    )
    assert by_device.status_code == 200, by_device.text
    assert by_device.json()["incident_id"] == inc_id

    missing = client.get(
        "/api/v1/admin/ai/emergency-brief",
        headers=_auth_header(admin_token),
        params={"incident_id": "missing-incident"},
    )
    assert missing.status_code == 404

    cached = client.get(
        "/api/v1/admin/ai/emergency-brief",
        headers=_auth_header(admin_token),
        params={"incident_id": inc_id, "window_minutes": 30},
    )
    assert cached.status_code == 200, cached.text
    assert cached.json()["summary_cached"] is True

    db = SessionLocal()
    try:
        device_row = db.get(GuardDevice, device_id)
        assert device_row is not None
        stale_at = datetime.now(timezone.utc) - timedelta(hours=2)
        device_row.last_seen_at = stale_at
        device_row.last_location_at = stale_at
        device_row.location_sharing = True
        device_row.sim_state = "changed"
        device_row.battery_percent = 4
        db.commit()
    finally:
        db.close()

    stale_brief = client.get(
        "/api/v1/admin/ai/emergency-brief",
        headers=_auth_header(admin_token),
        params={"incident_id": inc_id, "window_minutes": 30},
    )
    assert stale_brief.status_code == 200, stale_brief.text
    stale_body = stale_brief.json()
    assert stale_body["summary_cached"] is False
    assert stale_body["severity"] == "critical"
    assert stale_body["data_freshness"]["device_seen_age_seconds"] >= 7000
    assert stale_body["data_freshness"]["location_age_seconds"] >= 7000
    assert any(
        action["key"] == "secure_sim" for action in stale_body["recommended_actions"]
    )
    assert any(
        action["key"] == "treat_location_as_stale"
        for action in stale_body["recommended_actions"]
    )
    for raw_coordinate in ("23.7465", "90.3760", "23.7501", "90.3802", "23.7512", "90.3813"):
        assert raw_coordinate not in stale_brief.text


def test_guard_command_center_permissions_and_cancel(client: TestClient):
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    admin_token = admin_login.json()["access_token"]

    reviewer_reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "guard-reviewer@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Guard Reviewer",
        },
    )
    assert reviewer_reg.status_code == 201
    reviewer_id = reviewer_reg.json()["user_id"]
    reviewer_token = reviewer_reg.json()["access_token"]

    role_update = client.patch(
        f"/api/v1/admin/users/{reviewer_id}/role",
        headers=_auth_header(admin_token),
        json={"role": "reviewer"},
    )
    assert role_update.status_code == 200

    fingerprint = "guard-device-fingerprint-0001"
    devices = client.get("/api/v1/admin/guard/devices", headers=_auth_header(admin_token))
    device_id = next(
        item["id"] for item in devices.json() if item["label"] == "Guard test phone"
    )

    missing_reason = client.post(
        "/api/v1/admin/guard/commands",
        headers=_auth_header(reviewer_token),
        json={"device_id": device_id, "command": "request_checkin"},
    )
    assert missing_reason.status_code == 422

    reviewer_ping = client.post(
        "/api/v1/admin/guard/commands",
        headers=_auth_header(reviewer_token),
        json={
            "device_id": device_id,
            "command": "request_location_ping",
            "reason": "Reviewer should not be able to force a location ping",
        },
    )
    assert reviewer_ping.status_code == 403

    reviewer_checkin = client.post(
        "/api/v1/admin/guard/commands",
        headers=_auth_header(reviewer_token),
        json={
            "device_id": device_id,
            "command": "request_checkin",
            "reason": "Confirm the owner is safe after the guard alarm",
        },
    )
    assert reviewer_checkin.status_code == 201, reviewer_checkin.text
    checkin_id = reviewer_checkin.json()["id"]

    owner_login = client.post(
        "/api/v1/auth/login",
        json={"email": "guard-owner@example.com", "password": "StrongPassword!2026"},
    )
    assert owner_login.status_code == 200
    owner_headers = _auth_header(owner_login.json()["access_token"])
    _set_guard_location_consent(client, owner_headers, True)

    admin_ping = client.post(
        "/api/v1/admin/guard/commands",
        headers=_auth_header(admin_token),
        json={
            "device_id": device_id,
            "command": "request_location_ping",
            "reason": "Active emergency requires a fresh location fix",
        },
    )
    assert admin_ping.status_code == 201, admin_ping.text

    pending = client.get(
        f"/api/v1/guard/commands/pending?device_fingerprint={fingerprint}",
        headers=owner_headers,
    )
    assert pending.status_code == 200
    pending_ids = {item["id"] for item in pending.json()["commands"]}
    assert checkin_id in pending_ids
    admin_ping_id = admin_ping.json()["id"]
    assert admin_ping_id in pending_ids

    second_pending = client.get(
        f"/api/v1/guard/commands/pending?device_fingerprint={fingerprint}",
        headers=owner_headers,
    )
    assert second_pending.status_code == 200
    assert admin_ping_id not in {item["id"] for item in second_pending.json()["commands"]}

    history = client.get(
        f"/api/v1/admin/guard/commands?device_id={device_id}",
        headers=_auth_header(admin_token),
    )
    assert history.status_code == 200
    checkin_entry = next(item for item in history.json() if item["id"] == checkin_id)
    assert checkin_entry["reason"] == "Confirm the owner is safe after the guard alarm"
    assert checkin_entry["status"] == "delivered"

    reviewer_cancel_checkin = client.post(
        f"/api/v1/admin/guard/commands/{checkin_id}/cancel",
        headers=_auth_header(reviewer_token),
    )
    assert reviewer_cancel_checkin.status_code == 403

    reviewer_cancel_ping = client.post(
        f"/api/v1/admin/guard/commands/{admin_ping_id}/cancel",
        headers=_auth_header(reviewer_token),
    )
    assert reviewer_cancel_ping.status_code == 403

    cancelled = client.post(
        f"/api/v1/admin/guard/commands/{checkin_id}/cancel",
        headers=_auth_header(admin_token),
    )
    assert cancelled.status_code == 200
    assert cancelled.json()["status"] == "cancelled"

    cancel_again = client.post(
        f"/api/v1/admin/guard/commands/{checkin_id}/cancel",
        headers=_auth_header(admin_token),
    )
    assert cancel_again.status_code == 409

    case_files = client.get("/api/v1/admin/case-files", headers=_auth_header(admin_token))
    incident_id = next(
        item["incident_id"]
        for item in case_files.json()
        if item["incident_id"] and item["incident_title"] == "Guard emergency incident"
    )
    reviewer_regenerate = client.post(
        f"/api/v1/admin/case-files/{incident_id}/regenerate",
        headers=_auth_header(reviewer_token),
    )
    assert reviewer_regenerate.status_code == 403

    admin_regenerate = client.post(
        f"/api/v1/admin/case-files/{incident_id}/regenerate",
        headers=_auth_header(admin_token),
    )
    assert admin_regenerate.status_code == 202
    assert admin_regenerate.json()["status"] == "queued"


def test_guard_location_registers_device_and_admin_can_delete(client: TestClient):
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_token = admin_login.json()["access_token"]

    register = client.post(
        "/api/v1/auth/register",
        json={
            "email": "guard-auto-register@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Guard Auto Register",
        },
    )
    assert register.status_code == 201
    user_token = register.json()["access_token"]
    user_headers = _auth_header(user_token)
    _set_guard_location_consent(client, user_headers, True)

    fingerprint = "guard-location-first-device-0001"
    ping = client.post(
        "/api/v1/guard/location",
        headers=_auth_header(user_token),
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.7801,
            "longitude": 90.4102,
            "accuracy_meters": 7.5,
            "source": "routine",
        },
    )
    assert ping.status_code == 200, ping.text
    assert ping.json()["status"] == "accepted"
    device_id = ping.json()["device_id"]

    devices = client.get("/api/v1/admin/guard/devices", headers=_auth_header(admin_token))
    assert devices.status_code == 200
    device = next(item for item in devices.json() if item["id"] == device_id)
    assert device["armed"] is True
    assert device["protection_service_running"] is True
    assert device["location_sharing"] is True
    assert device["last_latitude"] == pytest.approx(23.7801)
    assert device["last_longitude"] == pytest.approx(90.4102)

    live = client.get("/api/v1/admin/guard/live-map", headers=_auth_header(admin_token))
    assert live.status_code == 200
    live_device = next(item for item in live.json()["devices"] if item["id"] == device_id)
    assert live_device["latitude"] == pytest.approx(23.7801)
    assert live_device["longitude"] == pytest.approx(90.4102)

    owner_delete = client.delete(
        f"/api/v1/admin/guard/devices/{device_id}",
        headers=_auth_header(user_token),
    )
    assert owner_delete.status_code == 403

    reviewer_reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "guard-device-reviewer@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Guard Device Reviewer",
        },
    )
    assert reviewer_reg.status_code == 201
    reviewer_id = reviewer_reg.json()["user_id"]
    reviewer_token = reviewer_reg.json()["access_token"]
    role_update = client.patch(
        f"/api/v1/admin/users/{reviewer_id}/role",
        headers=_auth_header(admin_token),
        json={"role": "reviewer"},
    )
    assert role_update.status_code == 200

    reviewer_delete = client.delete(
        f"/api/v1/admin/guard/devices/{device_id}",
        headers=_auth_header(reviewer_token),
    )
    assert reviewer_delete.status_code == 403

    event_batch = client.post(
        "/api/v1/guard/events",
        headers=_auth_header(user_token),
        json={
            "device_fingerprint": fingerprint,
            "events": [
                {
                    "client_event_id": "guard-auto-register-event-0001",
                    "event_type": "guard_armed",
                    "severity": "info",
                    "source": "guard",
                    "note": "Device auto-registered from location telemetry",
                }
            ],
        },
    )
    assert event_batch.status_code == 202, event_batch.text

    deleted = client.delete(
        f"/api/v1/admin/guard/devices/{device_id}",
        headers=_auth_header(admin_token),
    )
    assert deleted.status_code == 200, deleted.text
    deleted_body = deleted.json()
    assert deleted_body["status"] == "deleted"
    assert deleted_body["device_id"] == device_id
    assert deleted_body["events_deleted"] == 1
    assert deleted_body["user_deleted"] is False
    assert deleted_body["owner_retained"] is True
    assert deleted_body["user_email"] == "guard-auto-register@example.com"

    owner_relogin = client.post(
        "/api/v1/auth/login",
        json={"email": "guard-auto-register@example.com", "password": "StrongPassword!2026"},
    )
    assert owner_relogin.status_code == 200

    users_after = client.get("/api/v1/admin/users", headers=_auth_header(admin_token))
    assert users_after.status_code == 200
    assert any(
        item["email"] == "guard-auto-register@example.com" for item in users_after.json()
    )

    devices_after = client.get(
        "/api/v1/admin/guard/devices", headers=_auth_header(admin_token)
    )
    assert devices_after.status_code == 200
    assert all(item["id"] != device_id for item in devices_after.json())

    live_after = client.get("/api/v1/admin/guard/live-map", headers=_auth_header(admin_token))
    assert live_after.status_code == 200
    assert all(item["id"] != device_id for item in live_after.json()["devices"])

    delete_again = client.delete(
        f"/api/v1/admin/guard/devices/{device_id}",
        headers=_auth_header(admin_token),
    )
    assert delete_again.status_code == 404


def test_production_config_validation():
    from cryptography.fernet import Fernet

    from app.core.config import Settings

    insecure = Settings(app_env="production", _env_file=None)
    with pytest.raises(RuntimeError, match="Insecure production configuration"):
        insecure.validate_for_environment()

    secure = Settings(
        app_env="production",
        _env_file=None,
        jwt_secret="x" * 48,
        field_encryption_key=Fernet.generate_key().decode(),
        database_url="postgresql+psycopg://guardian:strong-password@db:5432/guardian",
    )
    secure.validate_for_environment()


def test_auth_email_case_insensitive_for_legacy_mixed_case_user(client: TestClient):
    from app.core.security import hash_password
    from app.models.entities import User, UserProfile

    db = SessionLocal()
    try:
        legacy = User(
            email="Legacy.Mixed@Example.com",
            password_hash=hash_password("StrongPassword!2026"),
            role="user",
        )
        db.add(legacy)
        db.flush()
        db.add(
            UserProfile(
                user_id=legacy.id,
                full_name="Legacy Mixed Case",
                preferred_language="en",
            )
        )
        db.commit()
    finally:
        db.close()

    login = client.post(
        "/api/v1/auth/login",
        json={"email": "legacy.mixed@example.com", "password": "StrongPassword!2026"},
    )
    assert login.status_code == 200, login.text
    assert login.json()["email"].lower() == "legacy.mixed@example.com"

    duplicate = client.post(
        "/api/v1/auth/register",
        json={
            "email": "LEGACY.MIXED@EXAMPLE.COM",
            "password": "StrongPassword!2026",
            "full_name": "Duplicate Attempt",
        },
    )
    assert duplicate.status_code == 409, duplicate.text


def test_neon_database_url_normalizes_for_psycopg():
    from app.core.config import Settings

    neon_url = (
        "postgresql://guardian:strong-password@"
        "ep-cool-name.ap-southeast-1.aws.neon.tech/guardian_ai"
        "?sslmode=require&channel_binding=require"
    )
    settings = Settings(database_url=neon_url, _env_file=None)
    assert settings.database_url == (
        "postgresql+psycopg://guardian:strong-password@"
        "ep-cool-name.ap-southeast-1.aws.neon.tech/guardian_ai"
        "?sslmode=require&channel_binding=require"
    )

    postgres_scheme = Settings(
        database_url=neon_url.replace("postgresql://", "postgres://", 1),
        _env_file=None,
    )
    assert postgres_scheme.database_url == settings.database_url

    pooled = neon_url.replace("ep-cool-name", "ep-cool-name-pooler")
    split = Settings(
        database_url=pooled,
        database_url_unpooled=neon_url,
        _env_file=None,
    )
    assert split.database_url.startswith("postgresql+psycopg://")
    assert "-pooler" in split.database_url
    assert split.migration_database_url.startswith("postgresql+psycopg://")
    assert "-pooler" not in split.migration_database_url


def test_llm_provider_fallback_behavior():
    from app.ai.provider import LLMRouter
    from app.core.config import Settings

    s = Settings(
        groq_api_key="test-groq-key",
        gemini_api_key="test-gemini-key",
        llm_primary_provider="groq",
        llm_fallback_provider="gemini",
        llm_allow_sensitive_fallback=True,
    )
    router = LLMRouter(settings=s)
    with (
        patch.object(router.providers["groq"], "generate_text", new=AsyncMock(side_effect=RuntimeError("Groq 503"))),
        patch.object(
            router.providers["gemini"],
            "generate_text",
            new=AsyncMock(
                return_value=LLMResult(
                    text="Recovered via Gemini",
                    provider="gemini",
                    model="gemini-2.5-flash",
                )
            ),
        ),
    ):
        res = asyncio.run(
            router.generate(
                user_prompt="How to block SIM?",
                deterministic_fallback_text="Fallback text",
                contains_sensitive_incident_data=False,
            )
        )
        assert res.provider == "gemini"
        assert res.used_fallback is True
        assert res.text == "Recovered via Gemini"


def test_llm_router_uses_configured_primary_for_sensitive_prompts():
    from app.ai.provider import LLMRouter
    from app.core.config import Settings

    s = Settings(
        _env_file=None,
        groq_api_key="test-groq-key",
        gemini_api_key="",
        llm_primary_provider="groq",
        llm_fallback_provider="gemini",
        llm_allow_sensitive_fallback=False,
    )
    router = LLMRouter(settings=s)
    groq_mock = AsyncMock(
        return_value=LLMResult(
            text="Recovered via configured primary",
            provider="groq",
            model="openai/gpt-oss-120b",
        )
    )
    with patch.object(router.providers["groq"], "generate_text", new=groq_mock):
        res = asyncio.run(
            router.generate(
                user_prompt="Sensitive incident dossier prompt",
                deterministic_fallback_text="Fallback text",
                contains_sensitive_incident_data=True,
                preferred_provider="gemini",
            )
        )
    assert res.provider == "groq"
    assert res.text == "Recovered via configured primary"
    assert res.used_fallback is False
    assert groq_mock.await_count == 1


def test_llm_router_blocks_secondary_provider_for_sensitive_prompts():
    from app.ai.provider import LLMRouter
    from app.core.config import Settings

    s = Settings(
        _env_file=None,
        groq_api_key="test-groq-key",
        gemini_api_key="test-gemini-key",
        llm_primary_provider="groq",
        llm_fallback_provider="gemini",
        llm_allow_sensitive_fallback=False,
    )
    router = LLMRouter(settings=s)
    groq_mock = AsyncMock(side_effect=RuntimeError("Groq 503"))
    gemini_mock = AsyncMock(
        return_value=LLMResult(text="Should not be used", provider="gemini", model="gemini-3.5-flash-lite")
    )
    with (
        patch.object(router.providers["groq"], "generate_text", new=groq_mock),
        patch.object(router.providers["gemini"], "generate_text", new=gemini_mock),
    ):
        res = asyncio.run(
            router.generate(
                user_prompt="Sensitive incident dossier prompt",
                deterministic_fallback_text="Fallback text",
                contains_sensitive_incident_data=True,
            )
        )
    assert res.provider == "deterministic_fallback"
    assert res.text == "Fallback text"
    assert res.used_fallback is True
    assert groq_mock.await_count == 2
    assert gemini_mock.await_count == 0


def test_device_diagnostics_ingest_and_live_tail(client: TestClient):
    batch = {
        "device_id": "did-test-device-001",
        "device_label": "Test Pixel",
        "tester_name": "Tester One",
        "session_id": "sess-test-001",
        "app_version": "1.1.0",
        "android_version": "Android 15 (API 35)",
        "logs": [
            {
                "client_log_id": "log-0001",
                "level": "info",
                "tag": "trigger",
                "message": "Chat keyword matched; starting alarm",
                "metadata": {"package": "com.whatsapp", "matched": "true"},
                "occurred_at": datetime.now(timezone.utc).isoformat(),
            },
            {
                "client_log_id": "log-0002",
                "level": "warn",
                "tag": "trigger",
                "message": "Keyword matched but Guard is disarmed",
                "metadata": {"package": "com.whatsapp", "armed": "false"},
                "occurred_at": datetime.now(timezone.utc).isoformat(),
            },
        ],
    }

    denied = client.post("/api/v1/diagnostics/logs", json=batch)
    assert denied.status_code == 401

    accepted = client.post(
        "/api/v1/diagnostics/logs",
        json=batch,
        headers={"X-Guard-Log-Key": "test-guard-log-key"},
    )
    assert accepted.status_code == 200, accepted.text
    body = accepted.json()
    assert body["accepted"] == 2
    assert body["duplicates"] == 0
    assert body["stored_file"]

    duplicate = client.post(
        "/api/v1/diagnostics/logs",
        json=batch,
        headers={"X-Guard-Log-Key": "test-guard-log-key"},
    )
    assert duplicate.status_code == 200
    assert duplicate.json()["accepted"] == 0
    assert duplicate.json()["duplicates"] == 2

    user_login = client.post(
        "/api/v1/auth/register",
        json={
            "email": "diagnostics-user@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Diagnostics User",
        },
    )
    assert user_login.status_code == 201
    forbidden = client.get(
        "/api/v1/diagnostics/logs",
        headers=_auth_header(user_login.json()["access_token"]),
    )
    assert forbidden.status_code == 403

    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    tail = client.get(
        "/api/v1/diagnostics/logs?tester=Tester%20One",
        headers=admin_headers,
    )
    assert tail.status_code == 200, tail.text
    logs = tail.json()["logs"]
    assert len(logs) == 2
    assert all(log["tester_name"] == "Tester One" for log in logs)
    assert {log["level"] for log in logs} == {"info", "warn"}
    assert any(log["metadata"].get("package") == "com.whatsapp" for log in logs)
    assert all(
        log["received_at"].endswith(("Z", "+00:00"))
        and log["occurred_at"].endswith(("Z", "+00:00"))
        for log in logs
    )

    server_time = tail.json()["server_time"]
    no_new = client.get(
        "/api/v1/diagnostics/logs",
        params={"after": server_time, "tester": "Tester One"},
        headers=admin_headers,
    )
    assert no_new.status_code == 200, no_new.text
    assert no_new.json()["logs"] == []

    replay = client.get(
        "/api/v1/diagnostics/logs",
        params={"after": "2000-01-01T00:00:00+00:00", "tester": "Tester One"},
        headers=admin_headers,
    )
    assert replay.status_code == 200, replay.text
    assert len(replay.json()["logs"]) == 2

    cleared = client.delete(
        "/api/v1/diagnostics/logs?tester=Tester%20One",
        headers=admin_headers,
    )
    assert cleared.status_code == 200
    assert cleared.json()["deleted"] == 2


def test_guard_capture_media_upload_and_expiring_view(client: TestClient):
    from urllib.parse import urlparse

    from app.models.entities import GuardCaptureSession

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "capture-photos@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Capture Photos",
        },
    )
    assert reg.status_code == 201
    headers = _auth_header(reg.json()["access_token"])

    rear_jpeg = b"\xff\xd8\xff\xe0" + b"rear" * 64
    front_jpeg = b"\xff\xd8\xff\xe0" + b"front" * 64

    unauth = client.post(
        "/api/v1/guard/media/sessions",
        files={"rear": ("rear.jpg", rear_jpeg, "image/jpeg")},
    )
    assert unauth.status_code == 401

    created = client.post(
        "/api/v1/guard/media/sessions",
        headers=headers,
        data={
            "device_fingerprint": "capture-test-device",
            "captured_at": "2026-12-09T10:00:00Z",
        },
        files={
            "rear": ("rear.jpg", rear_jpeg, "image/jpeg"),
            "front": ("front.jpg", front_jpeg, "image/jpeg"),
        },
    )
    assert created.status_code == 201, created.text
    body = created.json()
    assert body["media_count"] == 2
    assert body["expires_at"].endswith(("Z", "+00:00"))

    view_path = urlparse(body["view_url"]).path
    assert view_path.startswith("/api/v1/guard/media/")
    view_token = view_path.rsplit("/", 1)[-1]

    page = client.get(view_path)
    assert page.status_code == 200
    assert "Guardian intruder photos" in page.text
    assert "Rear camera" in page.text and "Front camera" in page.text
    assert page.headers["cache-control"] == "no-store"

    db = SessionLocal()
    try:
        session = (
            db.query(GuardCaptureSession)
            .filter(GuardCaptureSession.view_token == view_token)
            .first()
        )
        assert session is not None
        media_ids = {item.camera: item.id for item in session.media}
        session_id = session.id
    finally:
        db.close()
    assert set(media_ids) == {"rear", "front"}

    image = client.get(f"{view_path}/{media_ids['rear']}")
    assert image.status_code == 200
    assert image.headers["content-type"] == "image/jpeg"
    assert image.headers["x-content-type-options"] == "nosniff"
    assert image.content == rear_jpeg

    wrong_media = client.get(f"{view_path}/does-not-exist")
    assert wrong_media.status_code == 404

    not_jpeg = client.post(
        "/api/v1/guard/media/sessions",
        headers=headers,
        files={"rear": ("rear.jpg", b"not-a-jpeg", "image/jpeg")},
    )
    assert not_jpeg.status_code == 415

    oversized = client.post(
        "/api/v1/guard/media/sessions",
        headers=headers,
        files={
            "rear": (
                "rear.jpg",
                b"\xff\xd8\xff\xe0" + b"0" * (2 * 1024 * 1024),
                "image/jpeg",
            )
        },
    )
    assert oversized.status_code == 413

    empty = client.post(
        "/api/v1/guard/media/sessions",
        headers=headers,
    )
    assert empty.status_code == 400

    db = SessionLocal()
    try:
        session = db.get(GuardCaptureSession, session_id)
        session.expires_at = datetime.now(timezone.utc) - timedelta(minutes=1)
        db.commit()
    finally:
        db.close()

    expired_page = client.get(view_path)
    assert expired_page.status_code == 404
    expired_image = client.get(f"{view_path}/{media_ids['front']}")
    assert expired_image.status_code == 404


def test_guard_device_ownership_is_not_transferred_between_accounts(client: TestClient):
    first = client.post(
        "/api/v1/auth/register",
        json={
            "email": "device-claim-first@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Device First",
        },
    )
    assert first.status_code == 201
    first_user_id = first.json()["user_id"]
    first_headers = _auth_header(first.json()["access_token"])
    _set_guard_location_consent(client, first_headers, True)

    fingerprint = "reinstall-same-phone-fingerprint"
    initial = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=first_headers,
        json={
            "device_fingerprint": fingerprint,
            "label": "Old account phone",
            "armed": True,
            "protection_service_running": True,
        },
    )
    assert initial.status_code == 200, initial.text
    device_id = initial.json()["device_id"]

    first_push_token = "a" * 64
    first_push = client.post(
        "/api/v1/guard/push-token",
        headers=first_headers,
        json={"device_fingerprint": fingerprint, "fcm_token": first_push_token},
    )
    assert first_push.status_code == 200, first_push.text
    assert first_push.json()["device_id"] == device_id

    second = client.post(
        "/api/v1/auth/register",
        json={
            "email": "device-claim-second@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Device Second",
        },
    )
    assert second.status_code == 201
    second_headers = _auth_header(second.json()["access_token"])

    reclaimed = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=second_headers,
        json={"device_fingerprint": fingerprint, "label": "Reinstalled phone"},
    )
    assert reclaimed.status_code == 409
    assert reclaimed.json()["detail"] == "This device is already registered to another account."

    location = client.post(
        "/api/v1/guard/location",
        headers=second_headers,
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.8103,
            "longitude": 90.4125,
            "accuracy_meters": 15.0,
            "source": "emergency",
        },
    )
    assert location.status_code == 409

    events = client.post(
        "/api/v1/guard/events",
        headers=second_headers,
        json={
            "device_fingerprint": fingerprint,
            "events": [
                {
                    "client_event_id": "cross-account-event-0001",
                    "event_type": "guard_armed",
                    "note": "Attempted cross-account telemetry write",
                }
            ],
        },
    )
    assert events.status_code == 409

    pending = client.get(
        f"/api/v1/guard/commands/pending?device_fingerprint={fingerprint}",
        headers=second_headers,
    )
    assert pending.status_code == 409

    media = client.post(
        "/api/v1/guard/media/sessions",
        headers=second_headers,
        data={"device_fingerprint": fingerprint},
        files={"rear": ("rear.jpg", b"\xff\xd8\xff\xe0" + b"rear" * 32, "image/jpeg")},
    )
    assert media.status_code == 409

    stolen_push = client.post(
        "/api/v1/guard/push-token",
        headers=second_headers,
        json={"device_fingerprint": fingerprint, "fcm_token": "b" * 64},
    )
    assert stolen_push.status_code == 409

    cleared = client.delete(
        f"/api/v1/guard/push-token?device_fingerprint={fingerprint}",
        headers=second_headers,
    )
    assert cleared.status_code == 200
    assert cleared.json()["status"] == "not_registered"

    db = SessionLocal()
    try:
        row = db.query(GuardDevice).filter(GuardDevice.id == device_id).one()
        assert row.user_id == first_user_id
        assert row.fcm_token == first_push_token
        assert row.label == "Old account phone"
    finally:
        db.close()

    still_owned = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=first_headers,
        json={
            "device_fingerprint": fingerprint,
            "label": "Original account phone",
            "armed": True,
            "protection_service_running": True,
        },
    )
    assert still_owned.status_code == 200, still_owned.text
    assert still_owned.json()["device_id"] == device_id

    location = client.post(
        "/api/v1/guard/location",
        headers=first_headers,
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.8103,
            "longitude": 90.4125,
            "accuracy_meters": 15.0,
            "source": "emergency",
        },
    )
    assert location.status_code == 200, location.text

    pending = client.get(
        f"/api/v1/guard/commands/pending?device_fingerprint={fingerprint}",
        headers=first_headers,
    )
    assert pending.status_code == 200, pending.text


def test_guard_location_consent_revocation_and_enforcement(client: TestClient):
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "guard-consent-enforcement@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Guard Consent Enforcement",
        },
    )
    assert reg.status_code == 201, reg.text
    headers = _auth_header(reg.json()["access_token"])
    fingerprint = "guard-consent-enforcement-device-0001"

    heartbeat = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=headers,
        json={
            "device_fingerprint": fingerprint,
            "label": "Consent test phone",
            "armed": True,
            "protection_service_running": True,
            "location_sharing": True,
        },
    )
    assert heartbeat.status_code == 200, heartbeat.text
    device_id = heartbeat.json()["device_id"]

    devices = client.get("/api/v1/admin/guard/devices", headers=admin_headers)
    assert devices.status_code == 200
    device = next(item for item in devices.json() if item["id"] == device_id)
    assert device["location_sharing"] is False
    assert device["last_latitude"] is None
    assert device["last_longitude"] is None

    denied_ping = client.post(
        "/api/v1/guard/location",
        headers=headers,
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.8001,
            "longitude": 90.4001,
            "source": "routine",
        },
    )
    assert denied_ping.status_code == 403
    assert denied_ping.json()["detail"] == "Location sharing consent is required"

    denied_emergency = client.post(
        "/api/v1/guard/location",
        headers=headers,
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.8002,
            "longitude": 90.4002,
            "source": "emergency",
        },
    )
    assert denied_emergency.status_code == 403

    denied_command = client.post(
        "/api/v1/admin/guard/commands",
        headers=admin_headers,
        json={
            "device_id": device_id,
            "command": "request_location_ping",
            "reason": "Consent has not been granted",
        },
    )
    assert denied_command.status_code == 409
    assert denied_command.json()["detail"] == (
        "Location sharing consent is required before requesting a location ping"
    )

    stripped_events = client.post(
        "/api/v1/guard/events",
        headers=headers,
        json={
            "device_fingerprint": fingerprint,
            "events": [
                {
                    "client_event_id": "guard-consent-event-0001",
                    "event_type": "guard_trigger",
                    "severity": "warning",
                    "note": "Coordinates must not be stored without consent",
                    "latitude": 23.8003,
                    "longitude": 90.4003,
                }
            ],
        },
    )
    assert stripped_events.status_code == 202, stripped_events.text
    assert stripped_events.json()["accepted_ids"] == ["guard-consent-event-0001"]

    db = SessionLocal()
    try:
        event_row = (
            db.query(GuardEvent)
            .filter(GuardEvent.client_event_id == "guard-consent-event-0001")
            .one()
        )
        assert event_row.latitude is None
        assert event_row.longitude is None
        device_row = db.get(GuardDevice, device_id)
        assert device_row is not None
        assert device_row.location_sharing is False
        assert device_row.last_latitude is None
    finally:
        db.close()

    _set_guard_location_consent(client, headers, True)

    ping = client.post(
        "/api/v1/guard/location",
        headers=headers,
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.8101,
            "longitude": 90.4101,
            "source": "routine",
        },
    )
    assert ping.status_code == 200, ping.text

    event_with_coords = client.post(
        "/api/v1/guard/events",
        headers=headers,
        json={
            "device_fingerprint": fingerprint,
            "events": [
                {
                    "client_event_id": "guard-consent-event-0002",
                    "event_type": "lockdown_engaged",
                    "severity": "warning",
                    "note": "Emergency coordinates with active consent",
                    "latitude": 23.8102,
                    "longitude": 90.4102,
                }
            ],
        },
    )
    assert event_with_coords.status_code == 202, event_with_coords.text

    live = client.get("/api/v1/admin/guard/live-map", headers=admin_headers)
    assert live.status_code == 200
    live_device = next(item for item in live.json()["devices"] if item["id"] == device_id)
    assert live_device["location_sharing"] is True
    assert live_device["latitude"] == pytest.approx(23.8102)
    assert live_device["longitude"] == pytest.approx(90.4102)

    queued_ping = client.post(
        "/api/v1/admin/guard/commands",
        headers=admin_headers,
        json={
            "device_id": device_id,
            "command": "request_location_ping",
            "reason": "Consent is active",
        },
    )
    assert queued_ping.status_code == 201, queued_ping.text
    queued_command_id = queued_ping.json()["id"]

    _set_guard_location_consent(client, headers, False)

    db = SessionLocal()
    try:
        device_row = db.get(GuardDevice, device_id)
        assert device_row is not None
        assert device_row.location_sharing is False
        assert device_row.last_latitude is None
        assert device_row.last_longitude is None
        assert device_row.last_location_at is None
        assert device_row.last_location_source is None
        event_rows = (
            db.query(GuardEvent)
            .filter(GuardEvent.device_id == device_id)
            .all()
        )
        assert len(event_rows) == 2
        assert all(row.latitude is None and row.longitude is None for row in event_rows)
        queued_row = db.get(GuardCommand, queued_command_id)
        assert queued_row is not None
        assert queued_row.status == "cancelled"
        assert queued_row.last_error == "Location sharing consent was withdrawn"
    finally:
        db.close()

    devices = client.get("/api/v1/admin/guard/devices", headers=admin_headers)
    assert devices.status_code == 200
    device = next(item for item in devices.json() if item["id"] == device_id)
    assert device["location_sharing"] is False
    assert device["last_latitude"] is None
    assert device["last_longitude"] is None

    live = client.get("/api/v1/admin/guard/live-map", headers=admin_headers)
    assert live.status_code == 200
    live_device = next(item for item in live.json()["devices"] if item["id"] == device_id)
    assert live_device["location_sharing"] is False
    assert live_device["latitude"] is None
    assert live_device["longitude"] is None

    admin_events = client.get(
        "/api/v1/admin/guard/events",
        headers=admin_headers,
        params={"device_id": device_id},
    )
    assert admin_events.status_code == 200
    assert all(item["latitude"] is None and item["longitude"] is None for item in admin_events.json())

    denied_after_revoke = client.post(
        "/api/v1/guard/location",
        headers=headers,
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.8201,
            "longitude": 90.4201,
            "source": "emergency",
        },
    )
    assert denied_after_revoke.status_code == 403

    _set_guard_location_consent(client, headers, True)
    devices = client.get("/api/v1/admin/guard/devices", headers=admin_headers)
    assert devices.status_code == 200
    device = next(item for item in devices.json() if item["id"] == device_id)
    assert device["location_sharing"] is False
    assert device["last_latitude"] is None
    assert device["last_longitude"] is None

    fresh_ping = client.post(
        "/api/v1/guard/location",
        headers=headers,
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.8301,
            "longitude": 90.4301,
            "source": "routine",
        },
    )
    assert fresh_ping.status_code == 200, fresh_ping.text
    devices = client.get("/api/v1/admin/guard/devices", headers=admin_headers)
    device = next(item for item in devices.json() if item["id"] == device_id)
    assert device["location_sharing"] is True
    assert device["last_latitude"] == pytest.approx(23.8301)
    assert device["last_longitude"] == pytest.approx(90.4301)


def test_guard_device_registration_is_capped_per_account(client: TestClient):
    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "device-registration-cap@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Device Cap",
        },
    )
    assert reg.status_code == 201
    headers = _auth_header(reg.json()["access_token"])

    for index in range(10):
        heartbeat = client.post(
            "/api/v1/guard/devices/heartbeat",
            headers=headers,
            json={"device_fingerprint": f"device-cap-fingerprint-{index:04d}"},
        )
        assert heartbeat.status_code == 200, heartbeat.text

    overflow = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=headers,
        json={"device_fingerprint": "device-cap-fingerprint-overflow"},
    )
    assert overflow.status_code == 409
    assert overflow.json()["detail"] == "Guard device limit reached for this account"

    existing = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=headers,
        json={"device_fingerprint": "device-cap-fingerprint-0000"},
    )
    assert existing.status_code == 200, existing.text


def test_guard_capture_view_url_prefers_public_base_url(client: TestClient):
    from urllib.parse import urlparse

    from app.core.config import get_settings

    settings = get_settings()
    original = settings.public_base_url
    settings.public_base_url = "https://guardian-api-edy8.onrender.com"
    try:
        reg = client.post(
            "/api/v1/auth/register",
            json={
                "email": "capture-public-url@example.com",
                "password": "StrongPassword!2026",
                "full_name": "Public URL",
            },
        )
        assert reg.status_code == 201
        headers = _auth_header(reg.json()["access_token"])

        created = client.post(
            "/api/v1/guard/media/sessions",
            headers=headers,
            files={"rear": ("rear.jpg", b"\xff\xd8\xff\xe0" + b"rear" * 16, "image/jpeg")},
        )
        assert created.status_code == 201, created.text
        view_url = created.json()["view_url"]
        assert view_url.startswith("https://guardian-api-edy8.onrender.com/api/v1/guard/media/")

        view_path = urlparse(view_url).path
        page = client.get(view_path)
        assert page.status_code == 200
        assert "Guardian intruder photos" in page.text
    finally:
        settings.public_base_url = original


def test_autopilot_admin_lifecycle_and_guardrails(client: TestClient):
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    headers = _auth_header(admin_login.json()["access_token"])

    # The autopilot must start disarmed and the safety rails must be locked off.
    settings = client.get("/api/v1/admin/autopilot/settings", headers=headers)
    assert settings.status_code == 200, settings.text
    config = settings.json()
    assert config["autonomy"] == "draft"
    assert config["allow_paid_fallback"] is False
    assert config["auto_location_ping"] is False
    assert config["provider"] == "gemini"
    assert config["takeover_cycle_seconds"] == 15

    original_cycle = config["takeover_cycle_seconds"]
    original_calls = config["daily_call_budget"]
    updated = client.put(
        "/api/v1/admin/autopilot/settings",
        headers=headers,
        json={"takeover_cycle_seconds": 20, "daily_call_budget": 55},
    )
    assert updated.status_code == 200, updated.text
    assert updated.json()["takeover_cycle_seconds"] == 20
    assert updated.json()["daily_call_budget"] == 55
    # The DTO rejects values outside the safe range.
    assert (
        client.put(
            "/api/v1/admin/autopilot/settings",
            headers=headers,
            json={"takeover_cycle_seconds": 1},
        ).status_code
        == 422
    )
    client.put(
        "/api/v1/admin/autopilot/settings",
        headers=headers,
        json={
            "takeover_cycle_seconds": original_cycle,
            "daily_call_budget": original_calls,
        },
    )

    status = client.get("/api/v1/admin/autopilot/status", headers=headers)
    assert status.status_code == 200, status.text
    body = status.json()
    assert body["armed"] is False
    assert body["usage"]["free_requests_per_day"] == 500
    assert body["usage"]["free_requests_per_minute"] == 15

    engaged = client.post("/api/v1/admin/autopilot/engage", headers=headers)
    assert engaged.status_code == 200, engaged.text
    assert engaged.json()["armed"] is True
    assert engaged.json()["engaged_at"]
    assert any(entry["kind"] == "engaged" for entry in engaged.json()["activity"])

    armed_status = client.get("/api/v1/admin/autopilot/status", headers=headers)
    assert armed_status.status_code == 200
    assert armed_status.json()["armed"] is True

    disengaged = client.post("/api/v1/admin/autopilot/disengage", headers=headers)
    assert disengaged.status_code == 200, disengaged.text
    assert disengaged.json()["armed"] is False
    assert any(entry["kind"] == "handover" for entry in disengaged.json()["activity"])

    # Non-admins cannot read or arm the autopilot.
    reviewer = client.post(
        "/api/v1/auth/register",
        json={
            "email": "autopilot-guard-user@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Autopilot Guard User",
        },
    )
    assert reviewer.status_code == 201
    reviewer_headers = _auth_header(reviewer.json()["access_token"])
    assert client.get("/api/v1/admin/autopilot/status", headers=reviewer_headers).status_code == 403
    assert client.post("/api/v1/admin/autopilot/engage", headers=reviewer_headers).status_code == 403


def test_autopilot_budget_guard_and_provider_pricing():
    from app.ai.provider import estimate_cost_usd
    from app.models.entities import AIInteraction
    from app.services import autopilot as autopilot_service

    # Free-tier defaults must still produce informational paid-tier costs.
    assert estimate_cost_usd("gemini-3.5-flash-lite", 1_000_000, 0) == pytest.approx(0.30)
    assert estimate_cost_usd("gemini-3.5-flash-lite", 0, 1_000_000) == pytest.approx(2.50)
    assert estimate_cost_usd("openai/gpt-oss-20b", 1_000_000, 0) == pytest.approx(0.075)
    assert estimate_cost_usd("not-a-real-model", 1_000, 1_000) == 0.0

    db = SessionLocal()
    started = datetime.now(timezone.utc)
    try:
        cfg = autopilot_service.get_autopilot_config(db)
        original_calls = cfg.daily_call_budget
        original_tokens = cfg.daily_token_budget
        original_interval = cfg.min_llm_interval_seconds
        calls_before, _ = autopilot_service._autopilot_usage(
            db, datetime.now(timezone.utc)
        )
        expected_calls = calls_before + 1

        cfg.daily_call_budget = expected_calls
        cfg.daily_token_budget = 1000
        cfg.min_llm_interval_seconds = 0
        db.add(
            AIInteraction(
                user_id=None,
                feature="autopilot_test_budget",
                provider="gemini",
                model_name="gemini-3.5-flash-lite",
                used_fallback=False,
                latency_ms=1.0,
                prompt_tokens=700,
                completion_tokens=400,
                status="success",
            )
        )
        db.commit()

        assert (
            autopilot_service.budget_block_reason(db, cfg, datetime.now(timezone.utc))
            == f"daily call budget reached ({expected_calls}/{expected_calls})"
        )
        cfg.daily_call_budget = 50
        db.commit()
        reason = autopilot_service.budget_block_reason(db, cfg, datetime.now(timezone.utc))
        assert reason is not None and "token budget" in reason
    finally:
        from app.models.entities import AIInteraction as InteractionModel

        db.query(InteractionModel).filter(
            InteractionModel.feature == "autopilot_test_budget",
            InteractionModel.created_at >= started,
        ).delete(synchronize_session=False)
        cfg = autopilot_service.get_autopilot_config(db)
        cfg.daily_call_budget = original_calls
        cfg.daily_token_budget = original_tokens
        cfg.min_llm_interval_seconds = original_interval
        db.commit()
        db.close()


def test_autopilot_cursor_skips_old_events_and_disarms_cleanly():
    from app.models.entities import (
        AIInteraction,
        AuditLog,
        AutopilotActivity,
        GuardDevice,
        GuardEvent,
        User,
    )
    from app.services import autopilot as autopilot_service

    db = SessionLocal()
    started = datetime.now(timezone.utc)
    admin = db.query(User).filter(User.role.in_(("super_admin", "admin"))).first()
    assert admin is not None
    device = GuardDevice(
        user_id=admin.id,
        device_fingerprint=f"autopilot-test-{int(started.timestamp())}",
        label="Autopilot test device",
        armed=False,
        last_seen_at=started,
    )
    db.add(device)
    db.commit()
    cfg = autopilot_service.get_autopilot_config(db)
    originals = {
        "enabled": cfg.enabled,
        "autonomy": cfg.autonomy,
        "notify_admins": cfg.notify_admins,
        "min_llm_interval_seconds": cfg.min_llm_interval_seconds,
        "daily_call_budget": cfg.daily_call_budget,
        "daily_token_budget": cfg.daily_token_budget,
        "event_cursor_at": cfg.event_cursor_at,
        "incident_scan_at": cfg.incident_scan_at,
    }
    try:
        cfg.enabled = True
        cfg.autonomy = "observe"
        cfg.notify_admins = False
        cfg.min_llm_interval_seconds = 0
        cfg.daily_call_budget = 1000
        cfg.daily_token_budget = 2_000_000
        now = datetime.now(timezone.utc)
        cfg.event_cursor_at = now - timedelta(seconds=10)
        cfg.incident_scan_at = now
        db.add(
            GuardEvent(
                device_id=device.id,
                user_id=admin.id,
                client_event_id="autopilot-old-event",
                event_type="guard_trigger",
                severity="critical",
                note="Old event that predates the engage cursor",
                occurred_at=now - timedelta(minutes=5),
            )
        )
        db.commit()

        before = db.query(AutopilotActivity).count()
        asyncio.run(autopilot_service.run_tick(db))
        assert db.query(AutopilotActivity).count() == before

        new_event = GuardEvent(
            device_id=device.id,
            user_id=admin.id,
            client_event_id="autopilot-new-event",
            event_type="guard_trigger",
            severity="critical",
            note="New critical event after the engage cursor",
            occurred_at=datetime.now(timezone.utc),
        )
        db.add(new_event)
        db.commit()

        asyncio.run(autopilot_service.run_tick(db))
        triage_count = (
            db.query(AutopilotActivity)
            .filter(
                AutopilotActivity.kind == "triage",
                AutopilotActivity.created_at >= started,
            )
            .count()
        )
        assert triage_count == 1
        db.refresh(cfg)
        assert cfg.last_tick_at is not None

        # A second tick with no new events must not duplicate the triage entry.
        asyncio.run(autopilot_service.run_tick(db))
        triage_count = (
            db.query(AutopilotActivity)
            .filter(
                AutopilotActivity.kind == "triage",
                AutopilotActivity.created_at >= started,
            )
            .count()
        )
        assert triage_count == 1
    finally:
        db.query(AutopilotActivity).filter(AutopilotActivity.created_at >= started).delete(
            synchronize_session=False
        )
        db.query(AIInteraction).filter(
            AIInteraction.feature.like("autopilot_%"),
            AIInteraction.created_at >= started,
        ).delete(synchronize_session=False)
        db.query(AuditLog).filter(
            AuditLog.action.like("autopilot.%"),
            AuditLog.created_at >= started,
        ).delete(synchronize_session=False)
        db.query(GuardEvent).filter(GuardEvent.device_id == device.id).delete(
            synchronize_session=False
        )
        db.query(GuardDevice).filter(GuardDevice.id == device.id).delete(synchronize_session=False)
        cfg = autopilot_service.get_autopilot_config(db)
        cfg.enabled = originals["enabled"]
        cfg.autonomy = originals["autonomy"]
        cfg.notify_admins = originals["notify_admins"]
        cfg.min_llm_interval_seconds = originals["min_llm_interval_seconds"]
        cfg.daily_call_budget = originals["daily_call_budget"]
        cfg.daily_token_budget = originals["daily_token_budget"]
        cfg.event_cursor_at = originals["event_cursor_at"]
        cfg.incident_scan_at = originals["incident_scan_at"]
        db.commit()
        db.close()

def test_llm_router_orders_providers_and_parses_fenced_json():
    from app.ai.provider import LLMRouter, _parse_json_object
    from app.core.config import Settings

    settings = Settings(
        groq_api_key="test-groq",
        gemini_api_key="test-gemini",
        llm_primary_provider="gemini",
        llm_fallback_provider="gemini",
    )
    router = LLMRouter(settings)
    assert [provider.name for provider in router._ordered_providers()] == ["gemini", "groq"]
    assert [provider.name for provider in router._ordered_providers("groq")] == ["groq", "gemini"]
    assert _parse_json_object('```json\n{"urgency": "high"}\n```') == {"urgency": "high"}
    with pytest.raises(ValueError):
        _parse_json_object("not json at all")


def test_llm_router_survives_malformed_provider_payloads():
    from app.ai.provider import LLMResult, LLMRouter
    from app.core.config import Settings

    class _MalformedProvider:
        name = "gemini"

        async def generate_text(self, **_: object) -> LLMResult:
            raise TypeError("response payload shape changed")

    class _HealthyProvider:
        name = "groq"

        async def generate_text(self, **_: object) -> LLMResult:
            return LLMResult(text="ok", provider="groq", model="openai/gpt-oss-20b")

    settings = Settings(
        groq_api_key="test-groq",
        gemini_api_key="test-gemini",
        llm_primary_provider="gemini",
        llm_fallback_provider="groq",
    )
    router = LLMRouter(settings)
    router.providers = {"gemini": _MalformedProvider(), "groq": _HealthyProvider()}
    result = asyncio.run(
        router.generate(
            user_prompt="digest",
            deterministic_fallback_text="fallback",
        )
    )
    assert result.provider == "groq"
    assert result.used_fallback is True
    assert result.text == "ok"


def test_autopilot_provider_defaults_and_utc_iso():
    from types import SimpleNamespace

    from app.api.v1.admin import _iso
    from app.services import autopilot as autopilot_service

    assert _iso(datetime(2026, 12, 10, 12, 0, 0)).endswith("+00:00")

    groq_cfg = SimpleNamespace(
        provider="groq",
        model="openai/gpt-oss-120b",
        fallback_model="openai/gpt-oss-20b",
    )
    overrides = autopilot_service._model_overrides(groq_cfg)
    assert overrides["groq"] == "openai/gpt-oss-120b"
    assert overrides["gemini"].startswith("gemini-")


def test_autopilot_disengage_is_idempotent_and_handover_times_out():
    from app.models.entities import AuditLog, AutopilotActivity, User
    from app.services import autopilot as autopilot_service

    db = SessionLocal()
    started = datetime.now(timezone.utc)
    admin = db.query(User).filter(User.role.in_(("super_admin", "admin"))).first()
    assert admin is not None
    cfg = autopilot_service.get_autopilot_config(db)
    originals = {
        "enabled": cfg.enabled,
        "last_engaged_at": cfg.last_engaged_at,
        "last_disengaged_at": cfg.last_disengaged_at,
    }
    try:
        cfg.enabled = True
        cfg.last_engaged_at = started
        cfg.last_disengaged_at = None
        db.commit()
        handovers_before = (
            db.query(AutopilotActivity)
            .filter(AutopilotActivity.kind == "handover")
            .count()
        )

        async def _slow_handover(*_: object, **__: object) -> str:
            raise asyncio.TimeoutError()

        with patch.object(autopilot_service, "build_handover", new=_slow_handover):
            asyncio.run(autopilot_service.disengage(db, admin))
        assert cfg.enabled is False
        handovers_after = (
            db.query(AutopilotActivity)
            .filter(AutopilotActivity.kind == "handover")
            .count()
        )
        assert handovers_after == handovers_before + 1

        # A second disarm is a no-op, not a duplicate handover.
        asyncio.run(autopilot_service.disengage(db, admin))
        assert (
            db.query(AutopilotActivity)
            .filter(AutopilotActivity.kind == "handover")
            .count()
            == handovers_after
        )
    finally:
        db.query(AutopilotActivity).filter(AutopilotActivity.created_at >= started).delete(
            synchronize_session=False
        )
        db.query(AuditLog).filter(
            AuditLog.action.like("autopilot.%"),
            AuditLog.created_at >= started,
        ).delete(synchronize_session=False)
        cfg = autopilot_service.get_autopilot_config(db)
        cfg.enabled = originals["enabled"]
        cfg.last_engaged_at = originals["last_engaged_at"]
        cfg.last_disengaged_at = originals["last_disengaged_at"]
        db.commit()
        db.close()


def test_autopilot_gd_draft_respects_budget_and_action_cap_counts_successes():
    from types import SimpleNamespace

    from app.models.entities import AutopilotActivity
    from app.services import autopilot as autopilot_service

    db = SessionLocal()
    started = datetime.now(timezone.utc)
    cfg = autopilot_service.get_autopilot_config(db)
    originals = {
        "enabled": cfg.enabled,
        "autonomy": cfg.autonomy,
        "auto_gd_draft": cfg.auto_gd_draft,
        "daily_call_budget": cfg.daily_call_budget,
        "max_actions_per_hour": cfg.max_actions_per_hour,
    }
    incident = SimpleNamespace(id="autopilot-budget-missing-incident")
    try:

        cfg.enabled = True
        cfg.autonomy = "draft"
        cfg.auto_gd_draft = True
        cfg.daily_call_budget = 0
        cfg.max_actions_per_hour = 10
        db.add(
            AutopilotActivity(
                kind="gd_draft",
                title="warning action",
                status="warning",
                incident_id=incident.id,
            )
        )
        db.add(
            AutopilotActivity(
                kind="checkin",
                title="successful action",
                status="success",
                incident_id=incident.id,
            )
        )
        db.commit()

        with patch.object(
            autopilot_service, "enhance_case_file", new=AsyncMock()
        ) as mocked_enhance:
            draft = asyncio.run(
                autopilot_service._draft_gd(
                    db,
                    cfg,
                    incident,
                    datetime.now(timezone.utc),
                    "budget test",
                )
            )
        assert draft is None
        mocked_enhance.assert_not_awaited()
        assert autopilot_service._actions_last_hour(db, datetime.now(timezone.utc)) == 1

        db.query(AutopilotActivity).filter(
            AutopilotActivity.title == "successful action"
        ).delete(synchronize_session=False)
        db.commit()
        assert autopilot_service._actions_last_hour(db, datetime.now(timezone.utc)) == 0
    finally:
        db.query(AutopilotActivity).filter(AutopilotActivity.created_at >= started).delete(
            synchronize_session=False
        )
        cfg = autopilot_service.get_autopilot_config(db)
        cfg.enabled = originals["enabled"]
        cfg.autonomy = originals["autonomy"]
        cfg.auto_gd_draft = originals["auto_gd_draft"]
        cfg.daily_call_budget = originals["daily_call_budget"]
        cfg.max_actions_per_hour = originals["max_actions_per_hour"]
        db.commit()
        db.close()


def test_autopilot_cursor_survives_scan_failure():
    from app.models.entities import (
        AIInteraction,
        AutopilotActivity,
        GuardDevice,
        GuardEvent,
        User,
    )
    from app.services import autopilot as autopilot_service

    db = SessionLocal()
    started = datetime.now(timezone.utc)
    admin = db.query(User).filter(User.role.in_(("super_admin", "admin"))).first()
    assert admin is not None
    device = GuardDevice(
        user_id=admin.id,
        device_fingerprint=f"autopilot-scan-failure-{int(started.timestamp())}",
        label="Scan failure device",
        armed=False,
        last_seen_at=started,
    )
    db.add(device)
    db.commit()
    cfg = autopilot_service.get_autopilot_config(db)
    originals = {
        "enabled": cfg.enabled,
        "autonomy": cfg.autonomy,
        "notify_admins": cfg.notify_admins,
        "min_llm_interval_seconds": cfg.min_llm_interval_seconds,
        "daily_call_budget": cfg.daily_call_budget,
        "daily_token_budget": cfg.daily_token_budget,
        "event_cursor_at": cfg.event_cursor_at,
        "incident_scan_at": cfg.incident_scan_at,
    }
    try:
        now = datetime.now(timezone.utc)
        cfg.enabled = True
        cfg.autonomy = "observe"
        cfg.notify_admins = False
        cfg.min_llm_interval_seconds = 0
        cfg.daily_call_budget = 1000
        cfg.daily_token_budget = 2_000_000
        cfg.event_cursor_at = now - timedelta(seconds=5)
        cfg.incident_scan_at = now - timedelta(minutes=15)
        event = GuardEvent(
            device_id=device.id,
            user_id=admin.id,
            client_event_id="autopilot-scan-failure-event",
            event_type="guard_trigger",
            severity="critical",
            note="Cursor must advance even when a scan fails",
            occurred_at=now,
        )
        db.add(event)
        db.commit()

        with patch.object(
            autopilot_service,
            "_scan_active_incidents",
            new=AsyncMock(side_effect=RuntimeError("scan exploded")),
        ):
            asyncio.run(autopilot_service.run_tick(db))

        triage_count = (
            db.query(AutopilotActivity)
            .filter(
                AutopilotActivity.kind == "triage",
                AutopilotActivity.created_at >= started,
            )
            .count()
        )
        assert triage_count == 1
        db.refresh(cfg)
        assert cfg.last_tick_at is not None
        assert cfg.incident_scan_at is not None
        assert autopilot_service._as_utc(cfg.event_cursor_at) >= event.occurred_at

        # The persisted cursor prevents a replay on the next tick.
        with patch.object(
            autopilot_service,
            "_scan_active_incidents",
            new=AsyncMock(side_effect=RuntimeError("scan exploded")),
        ):
            asyncio.run(autopilot_service.run_tick(db))
        triage_after = (
            db.query(AutopilotActivity)
            .filter(
                AutopilotActivity.kind == "triage",
                AutopilotActivity.created_at >= started,
            )
            .count()
        )
        assert triage_after == 1
    finally:
        db.query(AutopilotActivity).filter(AutopilotActivity.created_at >= started).delete(
            synchronize_session=False
        )
        db.query(AIInteraction).filter(
            AIInteraction.feature.like("autopilot_%"),
            AIInteraction.created_at >= started,
        ).delete(synchronize_session=False)
        db.query(GuardEvent).filter(GuardEvent.device_id == device.id).delete(
            synchronize_session=False
        )
        db.query(GuardDevice).filter(GuardDevice.id == device.id).delete(synchronize_session=False)
        cfg = autopilot_service.get_autopilot_config(db)
        cfg.enabled = originals["enabled"]
        cfg.autonomy = originals["autonomy"]
        cfg.notify_admins = originals["notify_admins"]
        cfg.min_llm_interval_seconds = originals["min_llm_interval_seconds"]
        cfg.daily_call_budget = originals["daily_call_budget"]
        cfg.daily_token_budget = originals["daily_token_budget"]
        cfg.event_cursor_at = originals["event_cursor_at"]
        cfg.incident_scan_at = originals["incident_scan_at"]
        db.commit()
        db.close()


def test_llm_router_429_cooldown_skips_provider_then_falls_back():
    import httpx

    from app.ai import provider as provider_module
    from app.ai.provider import LLMResult, LLMRouter
    from app.core.config import Settings

    class _RateLimitedProvider:
        name = "gemini"
        calls = 0

        async def generate_text(self, **_: object) -> LLMResult:
            self.calls += 1
            request = httpx.Request("POST", "https://example.test/gemini")
            response = httpx.Response(429, request=request, headers={"retry-after": "30"})
            raise httpx.HTTPStatusError("429 Too Many Requests", request=request, response=response)

    class _HealthyProvider:
        name = "groq"

        async def generate_text(self, **_: object) -> LLMResult:
            return LLMResult(text="ok", provider="groq", model="openai/gpt-oss-20b")

    settings = Settings(
        groq_api_key="test-groq",
        gemini_api_key="test-gemini",
        llm_primary_provider="gemini",
        llm_fallback_provider="groq",
    )
    rate_limited = _RateLimitedProvider()
    router = LLMRouter(settings)
    router.providers = {"gemini": rate_limited, "groq": _HealthyProvider()}
    try:
        result = asyncio.run(
            router.generate(
                user_prompt="digest",
                deterministic_fallback_text="fallback",
                preferred_provider="gemini",
            )
        )
        assert result.provider == "groq"
        assert result.used_fallback is True
        assert rate_limited.calls == 1
        assert provider_module.provider_is_cooling_down("gemini")

        # Cooldown skips the rate-limited provider entirely on the next call.
        second = asyncio.run(
            router.generate(
                user_prompt="digest",
                deterministic_fallback_text="fallback",
                preferred_provider="gemini",
            )
        )
        assert second.provider == "groq"
        assert rate_limited.calls == 1
    finally:
        provider_module._PROVIDER_COOLDOWN_UNTIL.pop("gemini", None)
def test_emergency_contact_sync_mock_escalation_and_secure_pdf(client: TestClient):
    from app.models.entities import (
        AuditLog,
        AutopilotConfig,
        EmergencyContactAlert,
        GuardDevice,
        Incident,
        ReportDraft,
        TrustedContact,
        User,
    )
    from app.services import autopilot as autopilot_service
    from app.services import emergency_contact as emergency_service
    from app.services.case_file import build_structured_payload

    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "emergency-contact-owner@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Emergency Contact Owner",
        },
    )
    assert reg.status_code == 201
    owner_headers = _auth_header(reg.json()["access_token"])

    incident_resp = client.post(
        "/api/v1/incidents",
        headers=owner_headers,
        json={
            "client_incident_id": "emergency-contact-incident-001",
            "category": "snatching",
            "status": "active",
            "title": "Emergency contact test incident",
            "description": "Phone was taken near the emergency contact test location.",
            "device_brand": "Samsung",
            "device_model": "Galaxy A54",
            "imei": "356938035643809",
        },
    )
    assert incident_resp.status_code == 201, incident_resp.text
    incident_id = incident_resp.json()["id"]

    first = client.put(
        "/api/v1/contacts/emergency-contact-001",
        headers=owner_headers,
        json={
            "client_contact_id": "emergency-contact-001",
            "name": "Ayesha Rahman",
            "relationship_label": "Sister",
            "phone": "01712345678",
            "preferred_language": "bn",
            "emergency_consent": True,
            "notify_sms_consent": True,
        },
    )
    assert first.status_code == 200, first.text
    assert first.json()["is_primary_emergency"] is True
    assert first.json()["phone_masked"].endswith("5678")

    second = client.put(
        "/api/v1/contacts/emergency-contact-002",
        headers=owner_headers,
        json={
            "client_contact_id": "emergency-contact-002",
            "name": "Rahim Uddin",
            "relationship_label": "Brother",
            "phone": "01812345678",
            "preferred_language": "bn",
            "emergency_consent": True,
            "notify_sms_consent": True,
        },
    )
    assert second.status_code == 200, second.text
    assert second.json()["is_primary_emergency"] is True

    contacts = client.get("/api/v1/contacts", headers=owner_headers)
    assert contacts.status_code == 200
    by_name = {item["name"]: item for item in contacts.json()}
    assert by_name["Ayesha Rahman"]["is_primary_emergency"] is False
    assert by_name["Ayesha Rahman"]["phone"] is None
    assert by_name["Rahim Uddin"]["is_primary_emergency"] is True
    assert by_name["Rahim Uddin"]["preferred_language"] == "bn"
    assert by_name["Rahim Uddin"]["phone"] == "+8801812345678"

    reviewer_reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "emergency-contact-reviewer@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Emergency Contact Reviewer",
        },
    )
    assert reviewer_reg.status_code == 201
    reviewer_id = reviewer_reg.json()["user_id"]
    reviewer_headers = _auth_header(reviewer_reg.json()["access_token"])
    role_update = client.patch(
        f"/api/v1/admin/users/{reviewer_id}/role",
        headers=admin_headers,
        json={"role": "reviewer"},
    )
    assert role_update.status_code == 200

    db = SessionLocal()
    started = datetime.now(timezone.utc)
    cfg = None
    originals = {}
    try:
        owner = db.query(User).filter(User.email == "emergency-contact-owner@example.com").first()
        incident = db.get(Incident, incident_id)
        contact = (
            db.query(TrustedContact)
            .filter(
                TrustedContact.user_id == owner.id,
                TrustedContact.client_contact_id == "emergency-contact-002",
            )
            .first()
        )
        assert owner is not None and incident is not None and contact is not None
        draft = ReportDraft(
            incident_id=incident.id,
            version=1,
            is_official_gd=False,
            structured_payload=build_structured_payload(db, incident),
            draft_text="DRAFT ONLY - test case file. Call 999 if the owner is in danger.",
            source="backend_ai",
            user_verified=False,
        )
        db.add(draft)
        db.commit()
        db.refresh(draft)

        cfg = autopilot_service.get_autopilot_config(db)
        originals = {
            "enabled": cfg.enabled,
            "autonomy": cfg.autonomy,
            "auto_emergency_contact": cfg.auto_emergency_contact,
            "max_actions_per_hour": cfg.max_actions_per_hour,
        }
        cfg.enabled = True
        cfg.autonomy = "draft"
        cfg.auto_emergency_contact = True
        cfg.max_actions_per_hour = 100
        db.commit()

        asyncio.run(
            autopilot_service._escalate_emergency_contact(
                db,
                cfg,
                incident,
                datetime.now(timezone.utc),
                "Emergency contact test escalation",
            )
        )
        alert = (
            db.query(EmergencyContactAlert)
            .filter(EmergencyContactAlert.incident_id == incident.id)
            .one()
        )
        assert alert.status == "ready"
        assert alert.provider == "mock"
        assert alert.voice_call_sid.startswith("MOCKCALL")
        assert alert.sms_message_sid.startswith("MOCKSMS")

        asyncio.run(
            autopilot_service._escalate_emergency_contact(
                db,
                cfg,
                incident,
                datetime.now(timezone.utc),
                "Duplicate escalation must be suppressed",
            )
        )
        assert (
            db.query(EmergencyContactAlert)
            .filter(EmergencyContactAlert.incident_id == incident.id)
            .count()
            == 1
        )

        masked = client.get(
            f"/api/v1/admin/incidents/{incident.id}/emergency-contact",
            headers=reviewer_headers,
        )
        assert masked.status_code == 200, masked.text
        assert masked.json()["contact"]["phone_masked"].endswith("5678")
        assert "phone_e164" not in masked.json()["contact"]
        reviewer_call = client.post(
            f"/api/v1/admin/incidents/{incident.id}/emergency-contact/call-intent",
            headers=reviewer_headers,
        )
        assert reviewer_call.status_code == 403

        admin_view = client.get(
            f"/api/v1/admin/incidents/{incident.id}/emergency-contact",
            headers=admin_headers,
        )
        assert admin_view.status_code == 200
        assert admin_view.json()["contact"]["alert"]["status"] == "ready"
        call_intent = client.post(
            f"/api/v1/admin/incidents/{incident.id}/emergency-contact/call-intent",
            headers=admin_headers,
        )
        assert call_intent.status_code == 200, call_intent.text
        assert call_intent.json()["phone_e164"] == "+8801812345678"
        assert (
            db.query(AuditLog)
            .filter(
                AuditLog.action == "admin.emergency_contact_revealed",
                AuditLog.created_at >= started,
            )
            .count()
            >= 1
        )

        lockdown_device = GuardDevice(
            user_id=owner.id,
            device_fingerprint=f"emergency-contact-lockdown-{int(started.timestamp())}",
            label="Emergency contact lockdown phone",
            armed=True,
            lockdown_active=True,
            last_seen_at=started,
        )
        db.add(lockdown_device)
        db.commit()
        db.refresh(lockdown_device)

        reviewer_device_call = client.post(
            f"/api/v1/admin/guard/devices/{lockdown_device.id}/emergency-contact/call-intent",
            headers=reviewer_headers,
        )
        assert reviewer_device_call.status_code == 403
        owner_device_call = client.post(
            f"/api/v1/admin/guard/devices/{lockdown_device.id}/emergency-contact/call-intent",
            headers=owner_headers,
        )
        assert owner_device_call.status_code == 403

        admin_device_call = client.post(
            f"/api/v1/admin/guard/devices/{lockdown_device.id}/emergency-contact/call-intent",
            headers=admin_headers,
        )
        assert admin_device_call.status_code == 200, admin_device_call.text
        assert admin_device_call.json()["phone_e164"] == "+8801812345678"
        assert admin_device_call.json()["device_id"] == lockdown_device.id
        assert admin_device_call.json()["incident_id"] is None
        device_audit = (
            db.query(AuditLog)
            .filter(
                AuditLog.action == "admin.emergency_contact_revealed",
                AuditLog.created_at >= started,
            )
            .order_by(AuditLog.created_at.desc())
            .first()
        )
        assert device_audit is not None
        assert device_audit.details.get("device_id") == lockdown_device.id

        lockdown_device.lockdown_active = False
        db.commit()
        not_locked = client.post(
            f"/api/v1/admin/guard/devices/{lockdown_device.id}/emergency-contact/call-intent",
            headers=admin_headers,
        )
        assert not_locked.status_code == 409
        lockdown_device.lockdown_active = True
        db.commit()

        token, token_hash = emergency_service._new_token()
        alert.link_token_hash = token_hash
        alert.link_expires_at = datetime.now(timezone.utc) + timedelta(hours=1)
        db.commit()
        pdf_response = client.get(f"/api/v1/e/{token}")
        assert pdf_response.status_code == 200, pdf_response.text
        assert pdf_response.content.startswith(b"%PDF")
        assert "no-store" in pdf_response.headers["cache-control"]
        assert "356938035643809" not in pdf_response.text

        db.refresh(alert)
        assert alert.download_count >= 1
        alert.link_expires_at = datetime.now(timezone.utc) - timedelta(minutes=1)
        db.commit()
        expired = client.get(f"/api/v1/e/{token}")
        assert expired.status_code == 410
    finally:
        if cfg is not None:
            cfg.enabled = originals.get("enabled", False)
            cfg.autonomy = originals.get("autonomy", "draft")
            cfg.auto_emergency_contact = originals.get("auto_emergency_contact", False)
            cfg.max_actions_per_hour = originals.get("max_actions_per_hour", 6)
            db.commit()
        db.query(EmergencyContactAlert).filter(
            EmergencyContactAlert.incident_id == incident_id
        ).delete(synchronize_session=False)
        db.query(ReportDraft).filter(ReportDraft.incident_id == incident_id).delete(
            synchronize_session=False
        )
        db.query(TrustedContact).filter(
            TrustedContact.client_contact_id.in_(
                ["emergency-contact-001", "emergency-contact-002"]
            )
        ).delete(synchronize_session=False)
        db.query(Incident).filter(Incident.id == incident_id).delete(
            synchronize_session=False
        )
        db.query(AuditLog).filter(AuditLog.created_at >= started).delete(
            synchronize_session=False
        )
        db.commit()
        db.close()


def test_textbee_provider_status_and_sms_send():
    from types import SimpleNamespace

    from app.core.config import Settings
    from app.services import emergency_contact as ec

    settings = Settings(
        _env_file=None,
        emergency_provider="textbee",
        textbee_api_key="test-textbee-key",
        textbee_device_id="device-123",
    )

    class FakeResponse:
        status_code = 200

        def json(self):
            return {
                "data": {
                    "success": True,
                    "message": "queued",
                    "smsBatchId": "batch-001",
                }
            }

    captured: dict[str, object] = {}

    class FakeAsyncClient:
        def __init__(self, *args, **kwargs):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, *exc_info):
            return False

        async def post(self, url, json=None, headers=None):
            captured["url"] = url
            captured["json"] = json
            captured["headers"] = headers
            return FakeResponse()

    contact = SimpleNamespace(preferred_language="en")
    incident = SimpleNamespace(id="incident-textbee-0001")

    with patch.object(ec, "get_settings", return_value=settings):
        status = ec.provider_status()
        assert status["provider"] == "textbee"
        assert status["configured"] is True
        assert status["voice_sender_configured"] is False

        provider = ec.TextBeeEmergencyProvider()
        with patch.object(ec.httpx, "AsyncClient", FakeAsyncClient):
            result = asyncio.run(
                provider.sms(contact, incident, "+8801712345678", "Guardian AI test")
            )
        assert result.ok is True
        assert result.sid == "batch-001"
        assert str(captured["url"]).endswith("/api/v1/gateway/send-sms")
        assert captured["json"] == {
            "recipients": ["+8801712345678"],
            "message": "Guardian AI test",
            "deviceId": "device-123",
        }
        assert captured["headers"] == {"x-api-key": "test-textbee-key"}

        voice = asyncio.run(provider.call(contact, incident, "+8801712345678"))
        assert voice.ok is False
        assert voice.error_code == "textbee_voice_unsupported"
        assert voice.error_ignored is True

    unconfigured = Settings(_env_file=None, emergency_provider="textbee", textbee_api_key="")
    with patch.object(ec, "get_settings", return_value=unconfigured):
        assert ec.provider_status()["configured"] is False

def test_admin_can_permanently_delete_user(client: TestClient):
    from app.models.entities import (
        Incident as IncidentModel,
        Notification,
        TrustedContact,
        User,
    )

    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_id = admin_login.json()["user_id"]
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "delete-forever@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Delete Forever",
        },
    )
    assert reg.status_code == 201
    user_id = reg.json()["user_id"]
    user_headers = _auth_header(reg.json()["access_token"])

    incident_resp = client.post(
        "/api/v1/incidents",
        headers=user_headers,
        json={
            "client_incident_id": "delete-forever-incident-001",
            "category": "snatching",
            "status": "active",
            "title": "Delete forever incident",
            "description": "Temporary incident owned by an account that will be purged.",
        },
    )
    assert incident_resp.status_code == 201, incident_resp.text

    contact_resp = client.put(
        "/api/v1/contacts/delete-forever-contact-001",
        headers=user_headers,
        json={
            "client_contact_id": "delete-forever-contact-001",
            "name": "Temporary Contact",
            "relationship_label": "Friend",
            "phone": "01712345678",
            "preferred_language": "en",
            "emergency_consent": True,
            "notify_sms_consent": True,
        },
    )
    assert contact_resp.status_code == 200, contact_resp.text

    db = SessionLocal()
    try:
        db.add(Notification(user_id=user_id, title="Temp", body="Temporary notification"))
        db.commit()
    finally:
        db.close()

    forbidden = client.delete(f"/api/v1/admin/users/{admin_id}", headers=user_headers)
    assert forbidden.status_code == 403

    self_delete = client.delete(f"/api/v1/admin/users/{admin_id}", headers=admin_headers)
    assert self_delete.status_code == 400

    missing = client.delete(
        "/api/v1/admin/users/00000000-0000-0000-0000-000000000000",
        headers=admin_headers,
    )
    assert missing.status_code == 404

    deleted = client.delete(f"/api/v1/admin/users/{user_id}", headers=admin_headers)
    assert deleted.status_code == 200, deleted.text
    assert deleted.json()["status"] == "deleted"
    assert deleted.json()["soft_deleted"] is True
    assert deleted.json()["user_id"] == user_id
    assert deleted.json()["purge_after"] is not None

    relogin = client.post(
        "/api/v1/auth/login",
        json={"email": "delete-forever@example.com", "password": "StrongPassword!2026"},
    )
    assert relogin.status_code == 401

    listed = client.get("/api/v1/admin/users", headers=admin_headers)
    assert listed.status_code == 200
    assert all(item["id"] != user_id for item in listed.json())
    listed_with_deleted = client.get(
        "/api/v1/admin/users?include_deleted=true", headers=admin_headers
    )
    assert listed_with_deleted.status_code == 200
    deleted_row = next(
        item for item in listed_with_deleted.json() if item["id"] == user_id
    )
    assert deleted_row["deleted_at"] is not None
    assert deleted_row["purge_after"] is not None

    db = SessionLocal()
    try:
        kept = db.get(User, user_id)
        assert kept is not None
        assert kept.is_active is False
        assert kept.deleted_at is not None
        assert db.query(TrustedContact).filter(TrustedContact.user_id == user_id).count() == 1
        assert db.query(IncidentModel).filter(IncidentModel.user_id == user_id).count() == 1
        assert db.query(Notification).filter(Notification.user_id == user_id).count() == 1
    finally:
        db.close()

    restored = client.post(
        f"/api/v1/admin/users/{user_id}/restore", headers=admin_headers
    )
    assert restored.status_code == 200, restored.text
    assert restored.json()["status"] == "restored"
    assert restored.json()["is_active"] is True

    relogin_restored = client.post(
        "/api/v1/auth/login",
        json={"email": "delete-forever@example.com", "password": "StrongPassword!2026"},
    )
    assert relogin_restored.status_code == 200

    deleted_again = client.delete(
        f"/api/v1/admin/users/{user_id}", headers=admin_headers
    )
    assert deleted_again.status_code == 200, deleted_again.text

    purged = client.delete(
        f"/api/v1/admin/users/{user_id}/purge", headers=admin_headers
    )
    assert purged.status_code == 200, purged.text
    assert purged.json()["status"] == "permanently_deleted"

    db = SessionLocal()
    try:
        assert db.get(User, user_id) is None
        assert db.query(TrustedContact).filter(TrustedContact.user_id == user_id).count() == 0
        assert db.query(IncidentModel).filter(IncidentModel.user_id == user_id).count() == 0
        assert db.query(Notification).filter(Notification.user_id == user_id).count() == 0
    finally:
        db.close()

    purge_missing = client.delete(
        f"/api/v1/admin/users/{user_id}/purge", headers=admin_headers
    )
    assert purge_missing.status_code == 404


def test_admin_can_block_and_unblock_user(client: TestClient):
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])
    admin_id = admin_login.json()["user_id"]

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "block-target@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Block Target",
        },
    )
    assert reg.status_code == 201
    user_id = reg.json()["user_id"]
    user_headers = _auth_header(reg.json()["access_token"])
    refresh_token = reg.json()["refresh_token"]

    self_block = client.post(
        f"/api/v1/admin/users/{admin_id}/block",
        headers=admin_headers,
        json={"reason": "should not work"},
    )
    assert self_block.status_code == 400

    blocked = client.post(
        f"/api/v1/admin/users/{user_id}/block",
        headers=admin_headers,
        json={"reason": "Abusive behavior"},
    )
    assert blocked.status_code == 200, blocked.text
    assert blocked.json()["is_active"] is False
    assert blocked.json()["blocked_reason"] == "Abusive behavior"

    relogin = client.post(
        "/api/v1/auth/login",
        json={"email": "block-target@example.com", "password": "StrongPassword!2026"},
    )
    assert relogin.status_code == 403
    assert relogin.json()["detail"] == "Account blocked by administrator"

    refresh = client.post("/api/v1/auth/refresh", json={"refresh_token": refresh_token})
    assert refresh.status_code == 403

    existing_token = client.get("/api/v1/users/me", headers=user_headers)
    assert existing_token.status_code == 401

    listed = client.get("/api/v1/admin/users", headers=admin_headers)
    assert listed.status_code == 200
    row = next(item for item in listed.json() if item["id"] == user_id)
    assert row["is_active"] is False
    assert row["blocked_reason"] == "Abusive behavior"

    unblocked = client.post(
        f"/api/v1/admin/users/{user_id}/unblock",
        headers=admin_headers,
    )
    assert unblocked.status_code == 200
    assert unblocked.json()["is_active"] is True

    relogin_after = client.post(
        "/api/v1/auth/login",
        json={"email": "block-target@example.com", "password": "StrongPassword!2026"},
    )
    assert relogin_after.status_code == 200

    block_again = client.post(
        f"/api/v1/admin/users/{user_id}/unblock",
        headers=admin_headers,
    )
    assert block_again.status_code == 409


def test_app_release_version_and_remote_config(client: TestClient):
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    publish = client.post(
        "/api/v1/admin/app/releases",
        headers=admin_headers,
        json={
            "version_code": 7,
            "version_name": "1.6.0",
            "min_supported_version_code": 7,
            "apk_url": "https://example.com/guardian-1.6.0.apk",
            "sha256": "a" * 64,
            "size_bytes": 12345678,
            "release_notes": "Admin app control test release",
            "is_active": True,
        },
    )
    assert publish.status_code == 201, publish.text
    release_id = publish.json()["id"]

    invalid_publish = client.post(
        "/api/v1/admin/app/releases",
        headers=admin_headers,
        json={
            "version_code": 7,
            "version_name": "1.6.1",
            "min_supported_version_code": 8,
            "apk_url": "https://example.com/guardian-1.6.1.apk",
            "is_active": True,
        },
    )
    assert invalid_publish.status_code == 400

    invalid_update = client.patch(
        f"/api/v1/admin/app/releases/{release_id}",
        headers=admin_headers,
        json={"min_supported_version_code": 8},
    )
    assert invalid_update.status_code == 400
    assert client.get("/api/v1/app/version?platform=android&version_code=6").json()["min_supported_version_code"] == 7

    old_version = client.get("/api/v1/app/version?platform=android&version_code=6")
    assert old_version.status_code == 200
    payload = old_version.json()
    assert payload["update_available"] is True
    assert payload["force_update"] is True
    assert payload["min_supported_version_code"] == 7
    assert payload["latest"]["version_code"] == 7

    current = client.get("/api/v1/app/version?platform=android&version_code=7")
    assert current.status_code == 200
    assert current.json()["update_available"] is False
    assert current.json()["force_update"] is False

    updated = client.patch(
        f"/api/v1/admin/app/releases/{release_id}",
        headers=admin_headers,
        json={"is_active": False},
    )
    assert updated.status_code == 200
    inactive = client.get("/api/v1/app/version?platform=android&version_code=6")
    assert inactive.status_code == 200
    assert inactive.json()["latest"] is None
    assert inactive.json()["force_update"] is False

    config_patch = client.patch(
        "/api/v1/admin/app/config",
        headers=admin_headers,
        json={"values": {"command_poll_minutes": 20}},
    )
    assert config_patch.status_code == 200, config_patch.text
    public_config = client.get("/api/v1/app/config")
    assert public_config.status_code == 200
    assert public_config.json()["command_poll_minutes"] == 20

    bad_key = client.patch(
        "/api/v1/admin/app/config",
        headers=admin_headers,
        json={"values": {"unknown_flag": True}},
    )
    assert bad_key.status_code == 400

    restore = client.patch(
        "/api/v1/admin/app/config",
        headers=admin_headers,
        json={"values": {"command_poll_minutes": 15, "admin_messages_enabled": True}},
    )
    assert restore.status_code == 200


def test_force_update_release_push_notifies_every_device(client: TestClient):
    from app.services import update_push as update_push_service

    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "release-push-target@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Release Push Target",
        },
    )
    assert reg.status_code == 201, reg.text
    user_headers = _auth_header(reg.json()["access_token"])
    _set_guard_location_consent(client, user_headers, True)
    token_reg = client.post(
        "/api/v1/guard/push-token",
        headers=user_headers,
        json={
            "device_fingerprint": "release-push-device-fingerprint-0001",
            "fcm_token": "e" * 64,
        },
    )
    assert token_reg.status_code == 200, token_reg.text

    db = SessionLocal()
    try:
        db.query(AppRelease).update(
            {AppRelease.push_pending: False}, synchronize_session=False
        )
        db.commit()
        expected_tokens = sorted(
            {
                (row.fcm_token or "").strip()
                for row in db.query(GuardDevice)
                .filter(GuardDevice.fcm_token.isnot(None))
                .all()
                if (row.fcm_token or "").strip()
            }
        )
    finally:
        db.close()
    assert expected_tokens
    assert "e" * 64 in expected_tokens

    sent_calls: list[dict] = []

    def fake_send_to_tokens(tokens, *, title=None, body=None, data=None, high_priority=True):
        token_list = sorted(tokens)
        sent_calls.append(
            {
                "tokens": token_list,
                "title": title,
                "body": body,
                "data": data,
                "high_priority": high_priority,
            }
        )
        return PushResult(sent=len(token_list), failed=0, invalid_tokens=[], skipped=0)

    force_release = {
        "version_code": 91,
        "version_name": "9.1.0",
        "min_supported_version_code": 91,
        "apk_url": "https://example.com/guardian-9.1.0.apk",
        "sha256": "c" * 64,
        "size_bytes": 41000000,
        "release_notes": "Critical security update",
        "is_active": True,
    }

    with patch("app.services.push.is_configured", return_value=True), patch(
        "app.services.push.send_to_tokens", side_effect=fake_send_to_tokens
    ):
        publish = client.post(
            "/api/v1/admin/app/releases",
            headers=admin_headers,
            json=force_release,
        )
        assert publish.status_code == 201, publish.text
        published = publish.json()
        release_id = published["id"]
        assert published["push_pending"] is False
        assert published["push_announced_at"] is not None
        assert published["push"]["devices"] == len(expected_tokens)
        assert published["push"]["sent"] == len(expected_tokens)
        assert published["push"]["fcm_configured"] is True
        assert len(sent_calls) == 1
        call = sent_calls[0]
        assert call["tokens"] == expected_tokens
        assert call["data"]["type"] == "app_update"
        assert call["data"]["version_code"] == "91"
        assert call["data"]["version_name"] == "9.1.0"
        assert call["data"]["apk_url"] == "https://example.com/guardian-9.1.0.apk"
        assert call["data"]["force_update"] == "true"
        assert "9.1.0" in call["title"]
        assert "Critical security update" in call["body"]
        assert call["high_priority"] is True

        republish = client.post(
            "/api/v1/admin/app/releases",
            headers=admin_headers,
            json=force_release,
        )
        assert republish.status_code == 201, republish.text
        assert republish.json()["push_pending"] is False
        assert "push" not in republish.json()
        assert len(sent_calls) == 1

        stop_force = client.patch(
            f"/api/v1/admin/app/releases/{release_id}",
            headers=admin_headers,
            json={"min_supported_version_code": 1},
        )
        assert stop_force.status_code == 200, stop_force.text
        assert stop_force.json()["push_pending"] is False
        assert "push" not in stop_force.json()
        assert len(sent_calls) == 1

        enable_force = client.patch(
            f"/api/v1/admin/app/releases/{release_id}",
            headers=admin_headers,
            json={"min_supported_version_code": 91},
        )
        assert enable_force.status_code == 200, enable_force.text
        assert enable_force.json()["push"]["sent"] == len(expected_tokens)
        assert len(sent_calls) == 2
        assert sent_calls[1]["data"]["force_update"] == "true"

        silent = client.post(
            "/api/v1/admin/app/releases",
            headers=admin_headers,
            json={
                "version_code": 92,
                "version_name": "9.2.0",
                "min_supported_version_code": 92,
                "apk_url": "https://example.com/guardian-9.2.0.apk",
                "is_active": True,
                "notify_devices": False,
            },
        )
        assert silent.status_code == 201, silent.text
        assert silent.json()["push_pending"] is False
        assert "push" not in silent.json()
        assert len(sent_calls) == 2
        silent_id = silent.json()["id"]

        db = SessionLocal()
        try:
            pending_release = db.get(AppRelease, silent_id)
            pending_release.push_pending = True
            db.commit()
            first = update_push_service.broadcast_pending_update_pushes(db)
            second = update_push_service.broadcast_pending_update_pushes(db)
            db.refresh(pending_release)
            assert [item["version_code"] for item in first] == [92]
            assert first[0]["sent"] == len(expected_tokens)
            assert second == []
            assert pending_release.push_pending is False
            assert pending_release.push_announced_at is not None
        finally:
            db.close()
        assert len(sent_calls) == 3

        for rid in (release_id, silent_id):
            deactivate = client.patch(
                f"/api/v1/admin/app/releases/{rid}",
                headers=admin_headers,
                json={"is_active": False},
            )
            assert deactivate.status_code == 200

    with patch("app.services.push.is_configured", return_value=False):
        db = SessionLocal()
        try:
            release = db.get(AppRelease, release_id)
            release.push_pending = True
            release.push_announced_at = None
            db.commit()
            skipped = update_push_service.broadcast_pending_update_pushes(db)
            db.refresh(release)
            assert skipped == []
            assert release.push_pending is True
            assert release.push_announced_at is None
            release.push_pending = False
            db.commit()
        finally:
            db.close()
    assert len(sent_calls) == 3


def test_admin_push_notifications_inbox_and_device_target(client: TestClient):
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "notify-target@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Notify Target",
        },
    )
    assert reg.status_code == 201
    user_id = reg.json()["user_id"]
    user_headers = _auth_header(reg.json()["access_token"])
    _set_guard_location_consent(client, user_headers, True)

    sent = client.post(
        "/api/v1/admin/notifications/send",
        headers=admin_headers,
        json={
            "target_type": "user",
            "target_id": user_id,
            "title": "Security notice",
            "body": "Please verify your emergency contacts.",
            "data": {"deeplink": "settings"},
        },
    )
    assert sent.status_code == 201, sent.text
    body = sent.json()
    assert body["recipients"] == 1
    assert body["fcm_configured"] is False

    inbox = client.get("/api/v1/notifications", headers=user_headers)
    assert inbox.status_code == 200
    items = inbox.json()["notifications"]
    assert len(items) == 1
    assert items[0]["title"] == "Security notice"
    assert items[0]["data"] == {"deeplink": "settings"}
    assert items[0]["is_read"] is False

    notification_id = items[0]["id"]
    marked = client.post(
        f"/api/v1/notifications/{notification_id}/read",
        headers=user_headers,
    )
    assert marked.status_code == 200
    unread = client.get("/api/v1/notifications?unread_only=true", headers=user_headers)
    assert unread.status_code == 200
    assert unread.json()["notifications"] == []

    rerun = client.post("/api/v1/notifications/read-all", headers=user_headers)
    assert rerun.status_code == 200

    fingerprint = "notify-device-target-0001"
    ping = client.post(
        "/api/v1/guard/location",
        headers=user_headers,
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.77,
            "longitude": 90.40,
            "source": "routine",
        },
    )
    assert ping.status_code == 200
    device_id = ping.json()["device_id"]

    device_send = client.post(
        "/api/v1/admin/notifications/send",
        headers=admin_headers,
        json={
            "target_type": "device",
            "target_id": device_id,
            "title": "Device message",
            "body": "This message targets one device.",
        },
    )
    assert device_send.status_code == 201, device_send.text
    assert device_send.json()["recipients"] == 1

    db = SessionLocal()
    try:
        from app.models.entities import Notification

        row = (
            db.query(Notification)
            .filter(
                Notification.user_id == user_id,
                Notification.title == "Device message",
            )
            .first()
        )
        assert row is not None
        assert row.target_device_id == device_id
    finally:
        db.close()


def test_push_token_app_activity_and_usage_dashboard(client: TestClient):
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "activity-target@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Activity Target",
        },
    )
    assert reg.status_code == 201
    user_id = reg.json()["user_id"]
    user_headers = _auth_header(reg.json()["access_token"])
    _set_guard_location_consent(client, user_headers, True)

    fingerprint = "activity-device-fingerprint-0001"
    ping = client.post(
        "/api/v1/guard/location",
        headers=user_headers,
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.75,
            "longitude": 90.39,
            "source": "routine",
        },
    )
    assert ping.status_code == 200
    device_id = ping.json()["device_id"]

    token_reg = client.post(
        "/api/v1/guard/push-token",
        headers=user_headers,
        json={"device_fingerprint": fingerprint, "fcm_token": "f" * 64},
    )
    assert token_reg.status_code == 200, token_reg.text

    devices = client.get("/api/v1/admin/guard/devices", headers=admin_headers)
    assert devices.status_code == 200
    device = next(item for item in devices.json() if item["id"] == device_id)
    assert device["push_ready"] is True

    activity = client.post(
        "/api/v1/app/activity",
        headers=user_headers,
        json={
            "device_fingerprint": fingerprint,
            "events": [
                {
                    "client_event_id": "activity-ev-0001",
                    "event_type": "app_open",
                    "screen": "home",
                },
                {
                    "client_event_id": "activity-ev-0002",
                    "event_type": "screen_view",
                    "screen": "guard",
                },
                {
                    "client_event_id": "activity-ev-0003",
                    "event_type": "feature_used",
                    "screen": "ai_chat",
                },
                {
                    "client_event_id": "activity-ev-0004",
                    "event_type": "session_end",
                    "duration_seconds": 120,
                },
                {
                    "client_event_id": "activity-ev-0005",
                    "event_type": "not_a_real_event",
                },
            ],
        },
    )
    assert activity.status_code == 200, activity.text
    assert activity.json() == {"accepted": 4, "duplicates": 0, "rejected": 1}

    duplicate = client.post(
        "/api/v1/app/activity",
        headers=user_headers,
        json={
            "events": [
                {
                    "client_event_id": "activity-ev-0001",
                    "event_type": "app_open",
                    "screen": "home",
                }
            ]
        },
    )
    assert duplicate.status_code == 200
    assert duplicate.json()["duplicates"] == 1

    overview = client.get("/api/v1/admin/usage/overview?days=7", headers=admin_headers)
    assert overview.status_code == 200, overview.text
    data = overview.json()
    assert data["sessions"] >= 1
    assert data["active_users"] >= 1
    assert any(item["screen"] == "guard" for item in data["top_screens"])
    assert any(item["feature"] == "ai_chat" for item in data["top_features"])
    assert data["push_ready_devices"] >= 1

    per_user = client.get(
        f"/api/v1/admin/users/{user_id}/usage?days=7",
        headers=admin_headers,
    )
    assert per_user.status_code == 200, per_user.text
    assert per_user.json()["sessions"] >= 1
    assert per_user.json()["event_counts"]["app_open"] == 1
    assert per_user.json()["devices"][0]["push_ready"] is True

    push_send = client.post(
        "/api/v1/admin/notifications/send",
        headers=admin_headers,
        json={
            "target_type": "device",
            "target_id": device_id,
            "title": "Push ready",
            "body": "This device has a token but FCM is not configured in tests.",
        },
    )
    assert push_send.status_code == 201
    assert push_send.json()["recipients"] == 1
    assert push_send.json()["push"]["skipped"] >= 1


def test_extended_guard_remote_commands_and_permissions(client: TestClient):
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "remote-command-owner@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Remote Command Owner",
        },
    )
    assert reg.status_code == 201
    user_headers = _auth_header(reg.json()["access_token"])
    _set_guard_location_consent(client, user_headers, True)

    reviewer_reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "remote-command-reviewer@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Remote Command Reviewer",
        },
    )
    assert reviewer_reg.status_code == 201
    reviewer_id = reviewer_reg.json()["user_id"]
    reviewer_headers = _auth_header(reviewer_reg.json()["access_token"])
    role_update = client.patch(
        f"/api/v1/admin/users/{reviewer_id}/role",
        headers=admin_headers,
        json={"role": "reviewer"},
    )
    assert role_update.status_code == 200

    fingerprint = "remote-command-device-0001"
    heartbeat = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=user_headers,
        json={"device_fingerprint": fingerprint, "armed": True},
    )
    assert heartbeat.status_code == 200, heartbeat.text
    assert heartbeat.json()["remote_privileged_actions_require_local_pin"] is False
    device_id = heartbeat.json()["device_id"]

    ping = client.post(
        "/api/v1/guard/location",
        headers=user_headers,
        json={
            "device_fingerprint": fingerprint,
            "latitude": 23.81,
            "longitude": 90.41,
            "source": "routine",
        },
    )
    assert ping.status_code == 200
    assert ping.json()["device_id"] == device_id

    for command in (
        "sync_now",
        "request_location_ping",
        "engage_lockdown",
        "end_lockdown",
        "stop_siren",
    ):
        denied = client.post(
            "/api/v1/admin/guard/commands",
            headers=reviewer_headers,
            json={
                "device_id": device_id,
                "command": command,
                "reason": f"Reviewer should not be allowed to queue {command}",
            },
        )
        assert denied.status_code == 403

    queued_commands = ("sync_now", "engage_lockdown", "end_lockdown", "stop_siren")
    for command in queued_commands:
        response = client.post(
            "/api/v1/admin/guard/commands",
            headers=admin_headers,
            json={
                "device_id": device_id,
                "command": command,
                "reason": f"Admin remote control test: {command}",
            },
        )
        assert response.status_code == 201, response.text

    def fleet_device() -> dict:
        fleet = client.get("/api/v1/admin/guard/devices", headers=admin_headers)
        assert fleet.status_code == 200
        return next(item for item in fleet.json() if item["id"] == device_id)

    assert fleet_device()["pending_commands"] == len(queued_commands)

    pending = client.get(
        f"/api/v1/guard/commands/pending?device_fingerprint={fingerprint}",
        headers=user_headers,
    )
    assert pending.status_code == 200
    queued = pending.json()["commands"]
    assert {item["command"] for item in queued} == set(queued_commands)
    queue_ids = {item["id"] for item in queued}
    assert fleet_device()["pending_commands"] == len(queued_commands)

    delivered = client.get(
        f"/api/v1/admin/guard/commands?device_id={device_id}",
        headers=admin_headers,
    )
    assert delivered.status_code == 200
    delivered_status = {
        item["id"]: item["status"] for item in delivered.json() if item["id"] in queue_ids
    }
    assert set(delivered_status.values()) == {"delivered"}

    for item in queued:
        ack = client.post(
            f"/api/v1/guard/commands/{item['id']}/ack",
            headers=user_headers,
            json={
                "device_fingerprint": fingerprint,
                "status": "acknowledged",
                "result": "test ack",
            },
        )
        assert ack.status_code == 200, ack.text

    assert fleet_device()["pending_commands"] == 0

    listed = client.get("/api/v1/admin/guard/commands?limit=20", headers=admin_headers)
    assert listed.status_code == 200
    commands = listed.json()
    assert any(item["command"] == "sync_now" for item in commands)
    assert any(item["command"] == "engage_lockdown" for item in commands)
    assert any(item["command"] == "stop_siren" for item in commands)


def test_security_audit_captures_ip_user_agent_and_admin_visits(client: TestClient):
    failed = client.post(
        "/api/v1/auth/login",
        headers={
            "X-Forwarded-For": "203.0.113.77, 10.0.0.1",
            "X-Real-IP": "198.51.100.9",
            "User-Agent": "GuardianAuditTest/1.0",
        },
        json={"email": "admin@guardianai.app", "password": "DefinitelyWrong!2026"},
    )
    assert failed.status_code == 401

    login = client.post(
        "/api/v1/auth/login",
        headers={
            "X-Forwarded-For": "198.51.100.44",
            "User-Agent": "GuardianAdminBrowser/2.0",
        },
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert login.status_code == 200
    token = login.json()["access_token"]

    unauthorised_visit = client.post("/api/v1/admin/visit?view=audit")
    assert unauthorised_visit.status_code == 401

    visit = client.post(
        "/api/v1/admin/visit?view=audit",
        headers={
            **_auth_header(token),
            "X-Forwarded-For": "198.51.100.44",
            "User-Agent": "GuardianAdminBrowser/2.0",
        },
    )
    assert visit.status_code == 200
    assert visit.json() == {"recorded": True, "view": "audit"}

    logs = client.get("/api/v1/admin/audit-logs?limit=50", headers=_auth_header(token))
    assert logs.status_code == 200
    entries = logs.json()

    failed_entry = next(
        entry
        for entry in entries
        if entry["action"] == "auth.login_failed"
        and entry["details"].get("ip") == "203.0.113.77"
    )
    assert failed_entry["actor_email"] == "admin@guardianai.app"
    assert failed_entry["details"]["ip_source"] == "x-forwarded-for"
    assert failed_entry["details"]["user_agent"] == "GuardianAuditTest/1.0"
    assert failed_entry["details"]["path"] == "/api/v1/auth/login"
    assert failed_entry["details"]["method"] == "POST"
    assert failed_entry["details"]["email"] == "admin@guardianai.app"
    assert "password" not in json.dumps(failed_entry["details"]).lower()

    login_entry = next(
        entry
        for entry in entries
        if entry["action"] == "auth.login"
        and entry["details"].get("ip") == "198.51.100.44"
    )
    assert login_entry["actor_email"] == "admin@guardianai.app"
    assert login_entry["details"]["user_agent"] == "GuardianAdminBrowser/2.0"

    visit_entry = next(
        entry
        for entry in entries
        if entry["action"] == "admin.panel_visited"
        and entry["details"].get("ip") == "198.51.100.44"
    )
    assert visit_entry["actor_email"] == "admin@guardianai.app"
    assert visit_entry["details"]["view"] == "audit"
    assert visit_entry["details"]["path"] == "/api/v1/admin/visit"
    assert visit_entry["details"]["method"] == "POST"

def test_notification_delete_and_admin_unsend(client: TestClient):
    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "unsend-target@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Unsend Target",
        },
    )
    assert reg.status_code == 201
    user_id = reg.json()["user_id"]
    user_headers = _auth_header(reg.json()["access_token"])

    sent = client.post(
        "/api/v1/admin/notifications/send",
        headers=admin_headers,
        json={
            "target_type": "user",
            "target_id": user_id,
            "title": "Can be unsent",
            "body": "This notification should be revocable.",
        },
    )
    assert sent.status_code == 201, sent.text
    inbox = client.get("/api/v1/notifications", headers=user_headers).json()["notifications"]
    row = next(item for item in inbox if item["title"] == "Can be unsent")
    notification_id = row["id"]
    batch_id = row["batch_id"]
    assert batch_id

    deleted = client.delete(f"/api/v1/notifications/{notification_id}", headers=user_headers)
    assert deleted.status_code == 200, deleted.text
    assert deleted.json()["deleted"] is True
    inbox_after_delete = client.get("/api/v1/notifications", headers=user_headers).json()
    assert all(item["id"] != notification_id for item in inbox_after_delete["notifications"])
    marked_deleted = client.post(
        f"/api/v1/notifications/{notification_id}/read", headers=user_headers
    )
    assert marked_deleted.status_code == 404

    sent_second = client.post(
        "/api/v1/admin/notifications/send",
        headers=admin_headers,
        json={
            "target_type": "user",
            "target_id": user_id,
            "title": "Admin unsend",
            "body": "Admin will revoke this notification.",
        },
    )
    assert sent_second.status_code == 201
    inbox = client.get("/api/v1/notifications", headers=user_headers).json()["notifications"]
    second = next(item for item in inbox if item["title"] == "Admin unsend")
    unsend = client.post(
        f"/api/v1/admin/notifications/batches/{second['batch_id']}/unsend",
        headers=admin_headers,
    )
    assert unsend.status_code == 200, unsend.text
    assert unsend.json()["revoked"] == 1
    inbox_after_unsend = client.get("/api/v1/notifications", headers=user_headers).json()
    assert all(item["id"] != second["id"] for item in inbox_after_unsend["notifications"])
    admin_rows = client.get("/api/v1/admin/notifications", headers=admin_headers).json()
    revoked_row = next(item for item in admin_rows if item["id"] == second["id"])
    assert revoked_row["revoked_at"] is not None


def test_gd_intake_public_form_finalize_and_pdf(client: TestClient):
    from app.core.security import decrypt_sensitive
    from app.models.entities import (
        GdIntakeAttachment,
        GdIntakeLink,
        GdIntakeMessage,
        GdIntakeSubmission,
    )

    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "gd-intake@example.com",
            "password": "StrongPassword!2026",
            "full_name": "GD Reporter",
        },
    )
    assert reg.status_code == 201
    user_headers = _auth_header(reg.json()["access_token"])
    primary = client.put(
        "/api/v1/contacts/gd-intake-primary",
        headers=user_headers,
        json={
            "client_contact_id": "gd-intake-primary",
            "name": "GD Intake Primary",
            "relationship_label": "Family",
            "phone": "01555000333",
            "preferred_language": "bn",
            "emergency_consent": True,
            "notify_sms_consent": True,
        },
    )
    assert primary.status_code == 200, primary.text

    incident = client.post(
        "/api/v1/incidents",
        headers=user_headers,
        json={
            "client_incident_id": "gd-intake-incident-001",
            "category": "lost_phone",
            "status": "active",
            "title": "Phone lost at Mirpur",
            "description": "The phone was lost while travelling to Mirpur.",
            "device_brand": "Samsung",
            "device_model": "Galaxy A15",
        },
    )
    assert incident.status_code == 201, incident.text
    incident_id = incident.json()["id"]

    link_resp = client.post(
        "/api/v1/guard/gd-intake/links",
        headers=user_headers,
        json={
            "incident_id": incident_id,
            "trigger_channel": "whatsapp",
            "trigger_sender_masked": "+8801712345678",
            "trigger_sender_phone": "01712345678",
            "trigger_package": "com.whatsapp",
            "chat_available": True,
        },
    )
    assert link_resp.status_code == 200, link_resp.text
    link_data = link_resp.json()
    assert link_data["created"] is True
    assert link_data["link"]["recipient_kind"] == "trigger_sender"
    assert link_data["link"]["status"] == "awaiting_chat"
    assert "+8801712345678" not in str(link_data["link"]["recipient_masked"])
    assert str(link_data["link"]["recipient_masked"]).endswith("5678")
    token = link_data["token"]
    link_id = link_data["link"]["id"]

    delivery = client.post(
        f"/api/v1/guard/gd-intake/links/{link_id}/delivery",
        headers=user_headers,
        json={"success": True, "message_id": "wamid.test"},
    )
    assert delivery.status_code == 200, delivery.text
    assert delivery.json()["link"]["status"] == "chat_sent"

    form = client.get(f"/gd/{token}")
    assert form.status_code == 200, form.text
    assert "Submit information" in form.text
    assert form.headers["x-content-type-options"] == "nosniff"
    assert f'action="{token}"' in form.text

    png = b"\x89PNG\r\n\x1a\n" + b"\x00" * 64
    submitted = client.post(
        f"/gd/{token}",
        data={
            "reporter_name": "GD Reporter",
            "reporter_phone": "01999998888",
            "imei": "490154203237518",
            "device_brand": "Samsung",
            "device_model": "Galaxy A15",
            "occurred_at": "2026-12-01T10:30",
            "location_label": "Mirpur 10, Dhaka",
            "thana": "Mirpur",
            "district": "Dhaka",
            "narrative": "My mobile phone was lost near Mirpur 10 while travelling by bus.",
            "notes": "Box and purchase receipt are available.",
        },
        files=[("files", ("receipt.png", png, "image/png"))],
    )
    assert submitted.status_code == 200, submitted.text
    assert "Thank you" in submitted.text

    db = SessionLocal()
    try:
        link = db.get(GdIntakeLink, link_id)
        submission = (
            db.query(GdIntakeSubmission)
            .filter(GdIntakeSubmission.link_id == link_id)
            .first()
        )
        assert link is not None and submission is not None
        assert submission.status == "finalized"
        assert submission.processing_error is None
        final_token = decrypt_sensitive(submission.final_token_encrypted)
        assert final_token
        assert submission.final_report_draft_id
        attachment_row = (
            db.query(GdIntakeAttachment)
            .filter(GdIntakeAttachment.submission_id == submission.id)
            .first()
        )
        assert attachment_row is not None
        attachment_id = attachment_row.id
        final_messages = (
            db.query(GdIntakeMessage)
            .filter(
                GdIntakeMessage.submission_id == submission.id,
                GdIntakeMessage.kind == "final",
            )
            .all()
        )
        assert final_messages
        assert all(str(row.recipient_masked).endswith("0333") for row in final_messages)
        assert all("5678" not in str(row.recipient_masked) for row in final_messages)
        assert all("8888" not in str(row.recipient_masked) for row in final_messages)
    finally:
        db.close()

    final_pdf = client.get(f"/gd-final/{final_token}")
    assert final_pdf.status_code == 200, final_pdf.text
    assert final_pdf.content.startswith(b"%PDF-")
    assert final_pdf.headers["content-type"].startswith("application/pdf")
    assert (
        f"/gd-final/{final_token}/attachments/{attachment_id}".encode()
        in final_pdf.content
    )

    resent = client.post(
        f"/api/v1/admin/gd-intake/submissions/{submission.id}/resend-final",
        headers=admin_headers,
    )
    assert resent.status_code == 200, resent.text
    db = SessionLocal()
    try:
        refreshed = db.get(GdIntakeSubmission, submission.id)
        assert refreshed is not None
        assert decrypt_sensitive(refreshed.final_token_encrypted) == final_token
    finally:
        db.close()

    admin_list = client.get("/api/v1/admin/gd-intake", headers=admin_headers)
    assert admin_list.status_code == 200, admin_list.text
    assert any(item["id"] == submission.id for item in admin_list.json()["submissions"])

    detail = client.get(
        f"/api/v1/admin/gd-intake/submissions/{submission.id}", headers=admin_headers
    )
    assert detail.status_code == 200, detail.text
    detail_data = detail.json()
    assert detail_data["status"] == "finalized"
    assert detail_data["attachments"][0]["mime_type"] == "image/png"
    attachment_id = detail_data["attachments"][0]["id"]
    attachment = client.get(
        f"/api/v1/admin/gd-intake/attachments/{attachment_id}", headers=admin_headers
    )
    assert attachment.status_code == 200
    assert attachment.content == png

    public_attachment = client.get(
        f"/gd-final/{final_token}/attachments/{attachment_id}"
    )
    assert public_attachment.status_code == 200
    assert public_attachment.content == png
    assert public_attachment.headers["content-type"].startswith("image/png")
    assert public_attachment.headers["cache-control"] == "no-store"
    missing_attachment = client.get(
        f"/gd-final/{final_token}/attachments/00000000-0000-0000-0000-000000000000"
    )
    assert missing_attachment.status_code == 404

    retry = client.post(
        f"/api/v1/admin/gd-intake/submissions/{submission.id}/finalize",
        headers=admin_headers,
    )
    assert retry.status_code == 200, retry.text
    assert retry.json()["status"] == "finalized"

    revoked = client.post(
        f"/api/v1/admin/gd-intake/links/{link_id}/revoke",
        headers=admin_headers,
    )
    assert revoked.status_code == 200, revoked.text
    assert revoked.json()["link"]["status"] == "revoked"

    revoked_pdf = client.get(f"/gd-final/{final_token}")
    assert revoked_pdf.status_code == 410, revoked_pdf.text
    revoked_attachment = client.get(
        f"/gd-final/{final_token}/attachments/{attachment_id}"
    )
    assert revoked_attachment.status_code == 410, revoked_attachment.text
    revoked_form = client.get(f"/gd/{token}")
    assert revoked_form.status_code == 410, revoked_form.text


def test_gd_intake_allows_missing_imei_and_keeps_input_on_validation_error(client: TestClient):
    from app.core.database import SessionLocal
    from app.models.entities import GdIntakeLink, GdIntakeSubmission, Incident, ReportDraft

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "gd-intake-optional-imei@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Partial Reporter",
        },
    )
    assert reg.status_code == 201, reg.text
    headers = _auth_header(reg.json()["access_token"])
    consent = client.patch(
        "/api/v1/users/me", headers=headers, json={"consent_ai_processing": False}
    )
    assert consent.status_code == 200, consent.text
    incident = client.post(
        "/api/v1/incidents",
        headers=headers,
        json={
            "client_incident_id": "gd-intake-optional-imei-001",
            "category": "lost_phone",
            "status": "active",
            "title": "Phone lost near Dhanmondi",
            "description": "The phone was lost while walking near Dhanmondi lake.",
            "device_brand": "Xiaomi",
            "device_model": "Redmi 13C",
        },
    )
    assert incident.status_code == 201, incident.text
    incident_id = incident.json()["id"]
    link_resp = client.post(
        "/api/v1/guard/gd-intake/links",
        headers=headers,
        json={"incident_id": incident_id, "trigger_channel": "sms"},
    )
    assert link_resp.status_code == 200, link_resp.text
    token = link_resp.json()["token"]
    link_id = link_resp.json()["link"]["id"]

    form = client.get(f"/gd/{token}")
    assert form.status_code == 200
    imei_input_attrs = form.text.split('name="imei"', 1)[1].split(">", 1)[0]
    assert "required" not in imei_input_attrs

    rejected = client.post(
        f"/gd/{token}",
        data={
            "reporter_name": "Partial Reporter",
            "reporter_phone": "01712345678",
            "imei": "12345",
            "narrative": "My phone was lost near Dhanmondi lake in the evening.",
            "thana": "Dhanmondi",
        },
    )
    assert rejected.status_code == 400
    assert "IMEI সঠিক নয়" in rejected.text
    assert 'value="Partial Reporter"' in rejected.text
    assert 'value="12345"' in rejected.text
    assert 'value="Dhanmondi"' in rejected.text
    assert 'role="alert"' in rejected.text

    db = SessionLocal()
    try:
        assert (
            db.query(GdIntakeSubmission)
            .filter(GdIntakeSubmission.link_id == link_id)
            .count()
            == 0
        )
    finally:
        db.close()

    submitted = client.post(
        f"/gd/{token}",
        data={
            "reporter_name": "Partial Reporter",
            "reporter_phone": "01712345678",
            "imei": "",
            "device_brand": "Xiaomi",
            "device_model": "Redmi 13C",
            "location_label": "Dhanmondi, Dhaka",
            "narrative": "My phone was lost near Dhanmondi lake in the evening.",
            "thana": "Dhanmondi",
            "district": "Dhaka",
        },
    )
    assert submitted.status_code == 200, submitted.text
    assert "Thank you" in submitted.text

    db = SessionLocal()
    try:
        link = db.get(GdIntakeLink, link_id)
        submission = (
            db.query(GdIntakeSubmission)
            .filter(GdIntakeSubmission.link_id == link_id)
            .first()
        )
        assert link is not None and submission is not None
        assert submission.status == "finalized"
        assert submission.imei_last4 == ""
        assert submission.imei_encrypted == ""
        inc = db.get(Incident, incident_id)
        assert inc is not None
        assert inc.imei_last4 is None
        assert "imei_15_digit" in (inc.missing_fields or [])
        draft = db.get(ReportDraft, submission.final_report_draft_id)
        assert draft is not None
        assert "IMEI: Not provided" in draft.draft_text
        assert "Full IMEI: Not provided" not in draft.draft_text
        assert (draft.structured_payload or {}).get("imei_masked") is None
    finally:
        db.close()


def test_gd_intake_missing_imei_does_not_overwrite_incident_imei(client: TestClient):
    from app.core.database import SessionLocal
    from app.core.security import decrypt_sensitive
    from app.models.entities import GdIntakeSubmission, Incident

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "gd-intake-keep-imei@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Keep IMEI Reporter",
        },
    )
    assert reg.status_code == 201, reg.text
    headers = _auth_header(reg.json()["access_token"])
    consent = client.patch(
        "/api/v1/users/me", headers=headers, json={"consent_ai_processing": False}
    )
    assert consent.status_code == 200, consent.text
    incident = client.post(
        "/api/v1/incidents",
        headers=headers,
        json={
            "client_incident_id": "gd-intake-keep-imei-001",
            "category": "suspected_theft",
            "status": "active",
            "title": "Phone stolen in Uttara",
            "description": "The phone was stolen from a CNG on the way home in Uttara.",
            "device_brand": "Samsung",
            "device_model": "Galaxy A15",
            "imei": "356938035643809",
        },
    )
    assert incident.status_code == 201, incident.text
    incident_id = incident.json()["id"]
    link_resp = client.post(
        "/api/v1/guard/gd-intake/links",
        headers=headers,
        json={"incident_id": incident_id, "trigger_channel": "sms"},
    )
    assert link_resp.status_code == 200, link_resp.text
    token = link_resp.json()["token"]
    link_id = link_resp.json()["link"]["id"]

    submitted = client.post(
        f"/gd/{token}",
        data={
            "reporter_name": "Keep IMEI Reporter",
            "reporter_phone": "01812345678",
            "imei": "",
            "narrative": "The phone was stolen from a CNG rickshaw in Uttara sector 7.",
        },
    )
    assert submitted.status_code == 200, submitted.text

    db = SessionLocal()
    try:
        inc = db.get(Incident, incident_id)
        submission = (
            db.query(GdIntakeSubmission)
            .filter(GdIntakeSubmission.link_id == link_id)
            .first()
        )
        assert inc is not None and submission is not None
        assert submission.imei_last4 == ""
        assert inc.imei_last4 == "3809"
        assert decrypt_sensitive(inc.imei_encrypted) == "356938035643809"
    finally:
        db.close()


def test_gd_sms_only_targets_trigger_sender_never_reporter_phone(client: TestClient):
    from app.services.emergency_contact import ProviderResult

    calls: list[tuple[str, str]] = []

    async def fake_send(phone: str, body: str) -> ProviderResult:
        calls.append((phone, body))
        return ProviderResult(sid=f"TESTGD{len(calls)}")

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "gd-sms-target@example.com",
            "password": "StrongPassword!2026",
            "full_name": "GD SMS Target",
        },
    )
    assert reg.status_code == 201, reg.text
    user_headers = _auth_header(reg.json()["access_token"])
    incident = client.post(
        "/api/v1/incidents",
        headers=user_headers,
        json={
            "client_incident_id": "gd-sms-target-001",
            "category": "lost_phone",
            "status": "active",
            "title": "Phone lost for SMS recipient check",
            "description": "The phone was lost while travelling in Dhaka.",
            "device_brand": "Samsung",
            "device_model": "Galaxy A15",
        },
    )
    assert incident.status_code == 201, incident.text
    with patch("app.services.gd_intake.send_plain_sms", new=fake_send):
        link_resp = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident.json()["id"],
                "trigger_channel": "sms",
                "trigger_sender_masked": "+8801712345678",
                "trigger_sender_phone": "01712345678",
                "chat_available": False,
            },
        )
        assert link_resp.status_code == 200, link_resp.text
        assert len(calls) == 1
        token = link_resp.json()["token"]
        submitted = client.post(
            f"/gd/{token}",
            data={
                "reporter_name": "GD SMS Target",
                "reporter_phone": "01877776666",
                "imei": "490154203237518",
                "device_brand": "Samsung",
                "device_model": "Galaxy A15",
                "occurred_at": "2026-12-01T10:30",
                "location_label": "Mirpur 10, Dhaka",
                "thana": "Mirpur",
                "district": "Dhaka",
                "narrative": "My mobile phone was lost near Mirpur 10 while travelling by bus.",
            },
        )
        assert submitted.status_code == 200, submitted.text

    assert len(calls) == 2
    assert [phone for phone, _ in calls] == ["+8801712345678", "+8801712345678"]
    assert all("01877776666" not in body for _, body in calls)
    assert all("01877776666" not in phone for phone, _ in calls)
    assert "/gd/" in calls[0][1]
    assert "/gd-final/" in calls[1][1]


def test_gd_sms_link_retargets_reused_incident_to_new_trigger_sender(client: TestClient):
    from app.services.emergency_contact import ProviderResult

    calls: list[tuple[str, str]] = []

    async def fake_send(phone: str, body: str) -> ProviderResult:
        calls.append((phone, body))
        return ProviderResult(sid=f"TESTRETARGET{len(calls)}")

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "gd-sms-retarget@example.com",
            "password": "StrongPassword!2026",
            "full_name": "GD Retarget",
        },
    )
    assert reg.status_code == 201, reg.text
    user_headers = _auth_header(reg.json()["access_token"])
    primary = client.put(
        "/api/v1/contacts/gd-retarget-primary",
        headers=user_headers,
        json={
            "client_contact_id": "gd-retarget-primary",
            "name": "Primary Contact",
            "relationship_label": "Family",
            "phone": "01555000111",
            "preferred_language": "bn",
            "emergency_consent": True,
            "notify_sms_consent": True,
        },
    )
    assert primary.status_code == 200, primary.text
    incident = client.post(
        "/api/v1/incidents",
        headers=user_headers,
        json={
            "client_incident_id": "gd-sms-retarget-001",
            "category": "lost_phone",
            "status": "active",
            "title": "Phone lost for retarget check",
            "description": "The phone was lost while travelling in Dhaka.",
            "device_brand": "Samsung",
            "device_model": "Galaxy A15",
        },
    )
    assert incident.status_code == 201, incident.text
    incident_id = incident.json()["id"]

    with patch("app.services.gd_intake.send_plain_sms", new=fake_send):
        first = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident_id,
                "trigger_channel": "sms",
                "trigger_sender_masked": "+8801712345678",
                "trigger_sender_phone": "01712345678",
                "chat_available": False,
            },
        )
        assert first.status_code == 200, first.text
        first_link = first.json()["link"]
        link_id = first_link["id"]
        assert first.json()["created"] is True
        assert first_link["recipient_kind"] == "trigger_sender"
        assert first_link["status"] == "sms_sent"
        assert [phone for phone, _ in calls] == ["+8801712345678"]

        duplicate = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident_id,
                "trigger_channel": "sms",
                "trigger_sender_masked": "+8801712345678",
                "trigger_sender_phone": "01712345678",
                "chat_available": False,
            },
        )
        assert duplicate.status_code == 200, duplicate.text
        assert duplicate.json()["created"] is False
        assert duplicate.json()["link"]["id"] == link_id
        assert len(calls) == 1

        same_sender_retry = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident_id,
                "trigger_channel": "sms",
                "trigger_sender_masked": "+8801712345678",
                "trigger_sender_phone": "",
                "chat_available": False,
            },
        )
        assert same_sender_retry.status_code == 200, same_sender_retry.text
        retry_link = same_sender_retry.json()["link"]
        assert same_sender_retry.json()["created"] is False
        assert retry_link["id"] == link_id
        assert retry_link["recipient_kind"] == "trigger_sender"
        assert retry_link["status"] == "sms_sent"
        assert len(calls) == 1

        second = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident_id,
                "trigger_channel": "sms",
                "trigger_sender_masked": "+8801987654321",
                "trigger_sender_phone": "01987654321",
                "chat_available": False,
            },
        )
        assert second.status_code == 200, second.text
        assert second.json()["created"] is False
        second_link = second.json()["link"]
        assert second_link["id"] == link_id
        assert second_link["recipient_kind"] == "trigger_sender"
        assert str(second_link["recipient_masked"]).endswith("4321")
        assert second_link["status"] == "sms_sent"
        assert [phone for phone, _ in calls] == [
            "+8801712345678",
            "+8801987654321",
        ]

        fallback = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident_id,
                "trigger_channel": "sms",
                "trigger_sender_masked": "Unknown sender",
                "trigger_sender_phone": "",
                "chat_available": False,
            },
        )
        assert fallback.status_code == 200, fallback.text
        fallback_link = fallback.json()["link"]
        assert fallback_link["id"] == link_id
        assert fallback_link["recipient_kind"] == "trusted_contact"
        assert fallback_link["status"] == "sms_sent"
        assert [phone for phone, _ in calls] == [
            "+8801712345678",
            "+8801987654321",
            "+8801555000111",
        ]


def test_gd_chat_link_retargets_after_sent_when_new_trigger_sender_arrives(client: TestClient):
    from app.services.emergency_contact import ProviderResult

    calls: list[str] = []

    async def fake_send(phone: str, body: str) -> ProviderResult:
        calls.append(phone)
        return ProviderResult(sid="SHOULD_NOT_SEND_CHAT")

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "gd-chat-retarget@example.com",
            "password": "StrongPassword!2026",
            "full_name": "GD Chat Retarget",
        },
    )
    assert reg.status_code == 201, reg.text
    user_headers = _auth_header(reg.json()["access_token"])
    incident = client.post(
        "/api/v1/incidents",
        headers=user_headers,
        json={
            "client_incident_id": "gd-chat-retarget-001",
            "category": "lost_phone",
            "status": "active",
            "title": "Phone lost for chat retarget check",
            "description": "The phone was lost while travelling in Dhaka.",
            "device_brand": "Samsung",
            "device_model": "Galaxy A15",
        },
    )
    assert incident.status_code == 201, incident.text
    incident_id = incident.json()["id"]

    with patch("app.services.gd_intake.send_plain_sms", new=fake_send):
        first = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident_id,
                "trigger_channel": "whatsapp",
                "trigger_sender_masked": "+8801712345678",
                "trigger_sender_phone": "01712345678",
                "trigger_package": "com.whatsapp",
                "chat_available": True,
            },
        )
        assert first.status_code == 200, first.text
        first_link = first.json()["link"]
        link_id = first_link["id"]
        assert first_link["status"] == "awaiting_chat"
        delivered = client.post(
            f"/api/v1/guard/gd-intake/links/{link_id}/delivery",
            headers=user_headers,
            json={"success": True, "message_id": "wamid.retarget.1"},
        )
        assert delivered.status_code == 200, delivered.text
        assert delivered.json()["link"]["status"] == "chat_sent"

        second = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident_id,
                "trigger_channel": "whatsapp",
                "trigger_sender_masked": "+8801987654321",
                "trigger_sender_phone": "01987654321",
                "trigger_package": "com.whatsapp",
                "chat_available": True,
            },
        )
        assert second.status_code == 200, second.text
        assert second.json()["created"] is False
        second_link = second.json()["link"]
        assert second_link["id"] == link_id
        assert second_link["channel"] == "chat"
        assert second_link["recipient_kind"] == "trigger_sender"
        assert str(second_link["recipient_masked"]).endswith("4321")
        assert second_link["status"] == "awaiting_chat"
        assert calls == []


def test_gd_masked_sender_without_phone_uses_primary_only_for_sms(client: TestClient):
    from app.services.emergency_contact import ProviderResult

    calls: list[str] = []

    async def fake_send(phone: str, body: str) -> ProviderResult:
        calls.append(phone)
        return ProviderResult(sid=f"TESTMASKED{len(calls)}")

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "gd-masked-fallback@example.com",
            "password": "StrongPassword!2026",
            "full_name": "GD Masked Fallback",
        },
    )
    assert reg.status_code == 201, reg.text
    user_headers = _auth_header(reg.json()["access_token"])
    primary = client.put(
        "/api/v1/contacts/gd-masked-primary",
        headers=user_headers,
        json={
            "client_contact_id": "gd-masked-primary",
            "name": "Masked Primary",
            "relationship_label": "Family",
            "phone": "01555000222",
            "preferred_language": "bn",
            "emergency_consent": True,
            "notify_sms_consent": True,
        },
    )
    assert primary.status_code == 200, primary.text
    incident = client.post(
        "/api/v1/incidents",
        headers=user_headers,
        json={
            "client_incident_id": "gd-masked-sms-001",
            "category": "lost_phone",
            "status": "active",
            "title": "Phone lost for masked SMS check",
            "description": "The phone was lost while travelling in Dhaka.",
            "device_brand": "Samsung",
            "device_model": "Galaxy A15",
        },
    )
    assert incident.status_code == 201, incident.text

    with patch("app.services.gd_intake.send_plain_sms", new=fake_send):
        sms_link = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident.json()["id"],
                "trigger_channel": "sms",
                "trigger_sender_masked": "+8801712345678",
                "trigger_sender_phone": "",
                "chat_available": False,
            },
        )
        assert sms_link.status_code == 200, sms_link.text
        assert sms_link.json()["link"]["recipient_kind"] == "trusted_contact"
        assert sms_link.json()["link"]["status"] == "sms_sent"
        assert calls == ["+8801555000222"]

    chat_incident = client.post(
        "/api/v1/incidents",
        headers=user_headers,
        json={
            "client_incident_id": "gd-masked-chat-001",
            "category": "lost_phone",
            "status": "active",
            "title": "Phone lost for masked chat check",
            "description": "The phone was lost while travelling in Dhaka.",
            "device_brand": "Samsung",
            "device_model": "Galaxy A15",
        },
    )
    assert chat_incident.status_code == 201, chat_incident.text
    chat_link = client.post(
        "/api/v1/guard/gd-intake/links",
        headers=user_headers,
        json={
            "incident_id": chat_incident.json()["id"],
            "trigger_channel": "whatsapp",
            "trigger_sender_masked": "+8801712345678",
            "trigger_sender_phone": "",
            "trigger_package": "com.whatsapp",
            "chat_available": True,
        },
    )
    assert chat_link.status_code == 200, chat_link.text
    assert chat_link.json()["link"]["recipient_kind"] == "trigger_sender"
    assert chat_link.json()["link"]["channel"] == "chat"
    assert chat_link.json()["link"]["status"] == "awaiting_chat"
    assert calls == ["+8801555000222"]


def test_gd_chat_trigger_never_sms_trigger_sender_even_after_chat_failure(client: TestClient):
    from app.services.emergency_contact import ProviderResult

    calls: list[str] = []

    async def fake_send(phone: str, body: str) -> ProviderResult:
        calls.append(phone)
        return ProviderResult(sid="SHOULD_NOT_SEND_CHAT_FAILURE")

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "gd-chat-no-sms@example.com",
            "password": "StrongPassword!2026",
            "full_name": "GD Chat No SMS",
        },
    )
    assert reg.status_code == 201, reg.text
    user_headers = _auth_header(reg.json()["access_token"])
    incident = client.post(
        "/api/v1/incidents",
        headers=user_headers,
        json={
            "client_incident_id": "gd-chat-no-sms-001",
            "category": "suspected_theft",
            "status": "active",
            "title": "Phone stolen for chat routing check",
            "description": "The phone was stolen while travelling in Dhaka.",
            "device_brand": "Xiaomi",
            "device_model": "24115RA8EG",
        },
    )
    assert incident.status_code == 201, incident.text
    incident_id = incident.json()["id"]

    with patch("app.services.gd_intake.send_plain_sms", new=fake_send):
        link_resp = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident_id,
                "trigger_channel": "notification",
                "trigger_sender_masked": "+8801712345678",
                "trigger_sender_phone": "01712345678",
                "trigger_package": "com.whatsapp",
                "chat_available": True,
            },
        )
        assert link_resp.status_code == 200, link_resp.text
        link_data = link_resp.json()["link"]
        link_id = link_data["id"]
        assert link_data["channel"] == "chat"
        assert link_data["recipient_kind"] == "trigger_sender"
        assert link_data["status"] == "awaiting_chat"
        assert calls == []

        failed = client.post(
            f"/api/v1/guard/gd-intake/links/{link_id}/delivery",
            headers=user_headers,
            json={"success": False, "error": "Reply action unavailable"},
        )
        assert failed.status_code == 200, failed.text
        failed_data = failed.json()
        assert failed_data["link"]["status"] == "chat_failed"
        assert failed_data["sms_fallback"]["ok"] is False
        assert failed_data["sms_fallback"]["error"] == "sms_to_trigger_sender_blocked"
        assert failed_data["sms_fallback"]["suppressed"] is True
        assert calls == []

        admin_login = client.post(
            "/api/v1/auth/login",
            json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
        )
        assert admin_login.status_code == 200, admin_login.text
        admin_headers = _auth_header(admin_login.json()["access_token"])
        resend = client.post(
            f"/api/v1/admin/gd-intake/links/{link_id}/resend",
            headers=admin_headers,
        )
        assert resend.status_code == 200, resend.text
        assert resend.json()["sms"]["ok"] is False
        assert resend.json()["sms"]["error"] == "sms_to_trigger_sender_blocked"
        assert calls == []

        second_incident = client.post(
            "/api/v1/incidents",
            headers=user_headers,
            json={
                "client_incident_id": "gd-chat-no-sms-002",
                "category": "suspected_theft",
                "status": "active",
                "title": "Phone stolen for fallback routing check",
                "description": "The phone was stolen while travelling in Dhaka.",
                "device_brand": "Xiaomi",
                "device_model": "24115RA8EG",
            },
        )
        assert second_incident.status_code == 201, second_incident.text
        fallback_create = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": second_incident.json()["id"],
                "trigger_channel": "notification",
                "trigger_sender_masked": "+8801712345678",
                "trigger_sender_phone": "01712345678",
                "trigger_package": "org.telegram.messenger",
                "chat_available": False,
            },
        )
        assert fallback_create.status_code == 200, fallback_create.text
        create_data = fallback_create.json()
        assert create_data["link"]["recipient_kind"] == "none"
        assert create_data["sms"]["ok"] is False
        assert create_data["sms"]["error"] == "no_recipient_phone"
        assert calls == []


def test_gd_chat_trigger_failure_falls_back_to_trusted_contact_not_sender(client: TestClient):
    from app.services.emergency_contact import ProviderResult

    calls: list[str] = []

    async def fake_send(phone: str, body: str) -> ProviderResult:
        calls.append(phone)
        return ProviderResult(sid=f"CHATFALLBACK{len(calls)}")

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "gd-chat-safe-fallback@example.com",
            "password": "StrongPassword!2026",
            "full_name": "GD Chat Safe Fallback",
        },
    )
    assert reg.status_code == 201, reg.text
    user_headers = _auth_header(reg.json()["access_token"])
    primary = client.put(
        "/api/v1/contacts/gd-chat-safe-primary",
        headers=user_headers,
        json={
            "client_contact_id": "gd-chat-safe-primary",
            "name": "Safe Primary",
            "relationship_label": "Family",
            "phone": "01555000444",
            "preferred_language": "bn",
            "emergency_consent": True,
            "notify_sms_consent": True,
        },
    )
    assert primary.status_code == 200, primary.text
    incident = client.post(
        "/api/v1/incidents",
        headers=user_headers,
        json={
            "client_incident_id": "gd-chat-safe-fallback-001",
            "category": "suspected_theft",
            "status": "active",
            "title": "Phone stolen for trusted fallback check",
            "description": "The phone was stolen while travelling in Dhaka.",
            "device_brand": "Xiaomi",
            "device_model": "24115RA8EG",
        },
    )
    assert incident.status_code == 201, incident.text

    with patch("app.services.gd_intake.send_plain_sms", new=fake_send):
        link_resp = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident.json()["id"],
                "trigger_channel": "notification",
                "trigger_sender_masked": "+8801712345678",
                "trigger_sender_phone": "01712345678",
                "trigger_package": "com.whatsapp",
                "chat_available": True,
            },
        )
        assert link_resp.status_code == 200, link_resp.text
        link_id = link_resp.json()["link"]["id"]
        assert calls == []

        failed = client.post(
            f"/api/v1/guard/gd-intake/links/{link_id}/delivery",
            headers=user_headers,
            json={"success": False, "error": "Reply action unavailable"},
        )
        assert failed.status_code == 200, failed.text
        data = failed.json()
        assert data["sms_fallback"]["ok"] is True
        assert data["link"]["recipient_kind"] == "trusted_contact"
        assert str(data["link"]["recipient_masked"]).endswith("0444")
        assert data["link"]["status"] == "sms_sent"
        assert calls == ["+8801555000444"]


def test_gd_chat_trigger_excludes_trusted_contact_matching_trigger_sender(client: TestClient):
    from app.services.emergency_contact import ProviderResult

    calls: list[str] = []

    async def fake_send(phone: str, body: str) -> ProviderResult:
        calls.append(phone)
        return ProviderResult(sid="SHOULD_NOT_SEND_SAME_CONTACT")

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "gd-chat-same-contact@example.com",
            "password": "StrongPassword!2026",
            "full_name": "GD Chat Same Contact",
        },
    )
    assert reg.status_code == 201, reg.text
    user_headers = _auth_header(reg.json()["access_token"])
    primary = client.put(
        "/api/v1/contacts/gd-chat-same-primary",
        headers=user_headers,
        json={
            "client_contact_id": "gd-chat-same-primary",
            "name": "Same Number Primary",
            "relationship_label": "Family",
            "phone": "01712345678",
            "preferred_language": "bn",
            "emergency_consent": True,
            "notify_sms_consent": True,
        },
    )
    assert primary.status_code == 200, primary.text
    incident = client.post(
        "/api/v1/incidents",
        headers=user_headers,
        json={
            "client_incident_id": "gd-chat-same-contact-001",
            "category": "suspected_theft",
            "status": "active",
            "title": "Phone stolen for sender exclusion check",
            "description": "The phone was stolen while travelling in Dhaka.",
            "device_brand": "Xiaomi",
            "device_model": "24115RA8EG",
        },
    )
    assert incident.status_code == 201, incident.text

    with patch("app.services.gd_intake.send_plain_sms", new=fake_send):
        link_resp = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=user_headers,
            json={
                "incident_id": incident.json()["id"],
                "trigger_channel": "whatsapp",
                "trigger_sender_masked": "+8801712345678",
                "trigger_sender_phone": "01712345678",
                "trigger_package": "com.whatsapp",
                "chat_available": True,
            },
        )
        assert link_resp.status_code == 200, link_resp.text
        link_id = link_resp.json()["link"]["id"]
        failed = client.post(
            f"/api/v1/guard/gd-intake/links/{link_id}/delivery",
            headers=user_headers,
            json={"success": False, "error": "Reply action unavailable"},
        )
        assert failed.status_code == 200, failed.text
        assert failed.json()["sms_fallback"]["error"] == "sms_to_trigger_sender_blocked"
        assert calls == []


def test_gd_final_pdf_embeds_uploaded_proof_image(client: TestClient):
    from io import BytesIO

    from PIL import Image

    from app.core.security import decrypt_sensitive
    from app.models.entities import GdIntakeSubmission

    image_buffer = BytesIO()
    Image.new("RGB", (320, 200), (30, 120, 80)).save(image_buffer, format="PNG")
    proof_png = image_buffer.getvalue()

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "gd-proof-image@example.com",
            "password": "StrongPassword!2026",
            "full_name": "GD Proof Image",
        },
    )
    assert reg.status_code == 201, reg.text
    user_headers = _auth_header(reg.json()["access_token"])
    incident = client.post(
        "/api/v1/incidents",
        headers=user_headers,
        json={
            "client_incident_id": "gd-proof-image-001",
            "category": "lost_phone",
            "status": "active",
            "title": "Phone lost with proof image",
            "description": "The phone was lost while travelling in Dhaka.",
            "device_brand": "Samsung",
            "device_model": "Galaxy A15",
        },
    )
    assert incident.status_code == 201, incident.text
    link_resp = client.post(
        "/api/v1/guard/gd-intake/links",
        headers=user_headers,
        json={
            "incident_id": incident.json()["id"],
            "trigger_channel": "whatsapp",
            "trigger_sender_phone": "01712345678",
            "trigger_package": "com.whatsapp",
            "chat_available": True,
        },
    )
    assert link_resp.status_code == 200, link_resp.text
    link_id = link_resp.json()["link"]["id"]
    token = link_resp.json()["token"]
    delivery = client.post(
        f"/api/v1/guard/gd-intake/links/{link_id}/delivery",
        headers=user_headers,
        json={"success": True, "message_id": "wamid.proof"},
    )
    assert delivery.status_code == 200, delivery.text
    submitted = client.post(
        f"/gd/{token}",
        data={
            "reporter_name": "GD Proof Image",
            "reporter_phone": "01712345678",
            "imei": "490154203237518",
            "device_brand": "Samsung",
            "device_model": "Galaxy A15",
            "occurred_at": "2026-12-01T10:30",
            "location_label": "Mirpur 10, Dhaka",
            "thana": "Mirpur",
            "district": "Dhaka",
            "narrative": "My mobile phone was lost near Mirpur 10 while travelling by bus.",
        },
        files=[("files", ("proof.png", proof_png, "image/png"))],
    )
    assert submitted.status_code == 200, submitted.text

    db = SessionLocal()
    try:
        submission = (
            db.query(GdIntakeSubmission)
            .filter(GdIntakeSubmission.link_id == link_id)
            .first()
        )
        assert submission is not None
        assert submission.status == "finalized"
        final_token = decrypt_sensitive(submission.final_token_encrypted)
    finally:
        db.close()
    final_pdf = client.get(f"/gd-final/{final_token}")
    assert final_pdf.status_code == 200, final_pdf.text
    assert final_pdf.content.startswith(b"%PDF-")
    assert b"/Subtype /Image" in final_pdf.content
    assert f"/gd-final/{final_token}/attachments/".encode() in final_pdf.content


def test_gd_ai_payload_redacts_formatted_identifiers():
    from app.services.gd_intake import _payload_for_ai

    payload = {
        "title": "Call +880 1712-345678 for details",
        "narrative": (
            "IMEI 490154 203237518; NID 1234 5678 9012; "
            "call 01712345678 or 01999999999 after finding it."
        ),
        "timeline": [{"note": "Reach me at +880-1712-345678"}],
        "location_label": "Mirpur 10, Dhaka",
    }
    redacted = _payload_for_ai(
        payload,
        reporter_phone="+8801712345678",
        imei="490154203237518",
        nid="123456789012",
    )
    serialized = json.dumps(redacted)
    assert "1712345678" not in serialized
    assert "1712-345678" not in serialized
    assert "490154203237518" not in serialized
    assert "123456789012" not in serialized
    assert "01999999999" not in serialized
    assert "[REDACTED]" in serialized
    assert redacted["location_label"] == "Mirpur 10, Dhaka"


def test_gd_mask_sender_hides_slash_formatted_phone():
    from app.services.gd_intake import mask_sender

    masked = mask_sender("Ayesha +880 1712/345678")
    assert "1712/345678" not in masked
    assert masked.endswith("5678")


def test_sensitive_access_log_filter_redacts_gd_tokens():
    import logging

    from app.main import SensitiveAccessLogFilter

    record = logging.LogRecord(
        "uvicorn.access",
        logging.INFO,
        "",
        0,
        '%s - "%s %s HTTP/%s" %s',
        ("1.2.3.4:1234", "GET", "/gd/secret-token?x=1", "1.1", 200),
        None,
    )
    assert SensitiveAccessLogFilter().filter(record) is True
    assert "secret-token" not in record.args[2]
    assert "[redacted]" in record.args[2]

    final_record = logging.LogRecord(
        "uvicorn.access",
        logging.INFO,
        "",
        0,
        '%s - "%s %s HTTP/%s" %s',
        ("1.2.3.4:1234", "GET", "/gd-final/another-secret", "1.1", 200),
        None,
    )
    assert SensitiveAccessLogFilter().filter(final_record) is True
    assert "another-secret" not in final_record.args[2]


def test_lockdown_sms_and_contact_change_sms(client: TestClient):
    from app.models.entities import AuditLog, User
    from app.services.emergency_contact import ProviderResult

    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "lockdown-sms-owner@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Lockdown Sms Owner",
        },
    )
    assert reg.status_code == 201, reg.text
    owner_headers = _auth_header(reg.json()["access_token"])

    sent: list[dict[str, str]] = []

    async def fake_send(phone: str, body: str) -> ProviderResult:
        sent.append({"phone": phone, "body": body})
        return ProviderResult(sid=f"TESTSMS{len(sent)}")

    primary_payload = {
        "client_contact_id": "lockdown-sms-primary-001",
        "name": "Primary Amma",
        "relationship_label": "Mother",
        "phone": "01712345678",
        "preferred_language": "bn",
        "emergency_consent": True,
        "notify_sms_consent": True,
    }

    with patch("app.services.emergency_contact.send_plain_sms", new=fake_send):
        primary = client.put(
            "/api/v1/contacts/lockdown-sms-primary-001",
            headers=owner_headers,
            json=primary_payload,
        )
        assert primary.status_code == 200, primary.text
        assert primary.json()["is_primary_emergency"] is True
        assert primary.json()["sms_notified"] is True
        assert len(sent) == 1
        assert sent[0]["phone"] == "+8801712345678"
        assert "ইমার্জেন্সি পরিচিতি" in sent[0]["body"]

        replay = client.put(
            "/api/v1/contacts/lockdown-sms-primary-001",
            headers=owner_headers,
            json=primary_payload,
        )
        assert replay.status_code == 200, replay.text
        assert replay.json()["sms_notified"] is None
        assert len(sent) == 1

        updated = client.put(
            "/api/v1/contacts/lockdown-sms-primary-001",
            headers=owner_headers,
            json={**primary_payload, "name": "Primary Amma Updated"},
        )
        assert updated.status_code == 200, updated.text
        assert updated.json()["sms_notified"] is True
        assert len(sent) == 2
        assert "আপডেট" in sent[1]["body"]

        additional = client.put(
            "/api/v1/contacts/lockdown-sms-extra-001",
            headers=owner_headers,
            json={
                "client_contact_id": "lockdown-sms-extra-001",
                "name": "Brother Rahim",
                "relationship_label": "Brother",
                "phone": "01812345678",
                "preferred_language": "en",
                "emergency_consent": True,
                "notify_sms_consent": True,
                "is_primary_emergency": False,
            },
        )
        assert additional.status_code == 200, additional.text
        assert additional.json()["is_primary_emergency"] is False
        assert additional.json()["sms_notified"] is True
        assert len(sent) == 3
        assert sent[2]["phone"] == "+8801812345678"
        assert "added as an emergency contact" in sent[2]["body"]

        contacts = client.get("/api/v1/contacts", headers=owner_headers)
        assert contacts.status_code == 200
        by_name = {item["name"]: item for item in contacts.json()}
        assert by_name["Primary Amma Updated"]["is_primary_emergency"] is True
        assert by_name["Brother Rahim"]["is_primary_emergency"] is False
        assert by_name["Brother Rahim"]["phone"] is None

        heartbeat = client.post(
            "/api/v1/guard/devices/heartbeat",
            headers=owner_headers,
            json={"device_fingerprint": "lockdown-sms-device-0001", "armed": True},
        )
        assert heartbeat.status_code == 200, heartbeat.text
        device_id = heartbeat.json()["device_id"]

        sync_cmd = client.post(
            "/api/v1/admin/guard/commands",
            headers=admin_headers,
            json={"device_id": device_id, "command": "sync_now", "reason": "no sms"},
        )
        assert sync_cmd.status_code == 201, sync_cmd.text
        assert sync_cmd.json()["sms_notifications"] is None
        assert len(sent) == 3

        lockdown = client.post(
            "/api/v1/admin/guard/commands",
            headers=admin_headers,
            json={
                "device_id": device_id,
                "command": "engage_lockdown",
                "reason": "Stolen phone lockdown",
            },
        )
        assert lockdown.status_code == 201, lockdown.text
        payload = lockdown.json()
        sms = payload["sms_notifications"]
        assert sms["contacts"] == 2
        assert sms["sent"] == 2
        assert sms["failed"] == 0
        assert sms["skipped"] == 0
        assert "Lockdown SMS sent immediately to 2 emergency contact(s)." in payload["note"]
        assert len(sent) == 5
        lockdown_by_phone = {item["phone"]: item for item in sent[3:]}
        assert set(lockdown_by_phone) == {"+8801712345678", "+8801812345678"}
        assert "লকডাউন" in lockdown_by_phone["+8801712345678"]["body"]
        assert "locked down" in lockdown_by_phone["+8801812345678"]["body"]

        async def failing_send(phone: str, body: str) -> ProviderResult:
            return ProviderResult(
                error_code="textbee_http_error",
                error_detail="gateway down",
            )

        with patch("app.services.emergency_contact.send_plain_sms", new=failing_send):
            retry = client.post(
                "/api/v1/admin/guard/commands",
                headers=admin_headers,
                json={
                    "device_id": device_id,
                    "command": "engage_lockdown",
                    "reason": "Gateway failure must not block lockdown",
                },
            )
        assert retry.status_code == 201, retry.text
        retry_sms = retry.json()["sms_notifications"]
        assert retry_sms["contacts"] == 2
        assert retry_sms["sent"] == 0
        assert retry_sms["failed"] == 2
        assert "sent to 0 of 2 emergency contact(s)" in retry.json()["note"]

        post_contact = client.post(
            "/api/v1/contacts",
            headers=owner_headers,
            json={
                "name": "Friend Karim",
                "relationship_label": "Friend",
                "phone": "01912345678",
                "notify_sms_consent": True,
            },
        )
        assert post_contact.status_code == 201, post_contact.text
        assert post_contact.json()["sms_notified"] is True
        assert len(sent) == 6
        assert sent[-1]["phone"] == "+8801912345678"

    db = SessionLocal()
    try:
        owner = db.query(User).filter(User.email == "lockdown-sms-owner@example.com").first()
        assert owner is not None
        lockdown_audits = (
            db.query(AuditLog)
            .filter(
                AuditLog.action == "guard.lockdown_emergency_sms",
                AuditLog.resource_id == device_id,
            )
            .order_by(AuditLog.created_at.asc())
            .all()
        )
        assert len(lockdown_audits) == 2
        assert lockdown_audits[0].details["contacts"] == 2
        assert lockdown_audits[0].details["sent"] == 2
        assert lockdown_audits[1].details["sent"] == 0
        assert lockdown_audits[1].details["failed"] == 2
        assert (
            db.query(AuditLog)
            .filter(
                AuditLog.action == "contact.change_sms_notified",
                AuditLog.actor_user_id == owner.id,
            )
            .count()
            == 4
        )
    finally:
        db.close()

def test_admin_alerts_record_sms_failures(client: TestClient):
    from app.services.emergency_contact import ProviderResult

    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200, admin_login.text
    admin_id = admin_login.json()["user_id"]
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "alerts-owner@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Alerts Owner",
        },
    )
    assert reg.status_code == 201, reg.text
    owner_headers = _auth_header(reg.json()["access_token"])
    heartbeat = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=owner_headers,
        json={"device_fingerprint": "alerts-device-0001", "armed": True},
    )
    assert heartbeat.status_code == 200, heartbeat.text
    device_id = heartbeat.json()["device_id"]

    baseline = client.get("/api/v1/admin/alerts", headers=admin_headers)
    assert baseline.status_code == 200, baseline.text
    base_unread = baseline.json()["unread"]

    no_contact = client.post(
        "/api/v1/admin/guard/commands",
        headers=admin_headers,
        json={
            "device_id": device_id,
            "command": "engage_lockdown",
            "reason": "No contact alert test",
        },
    )
    assert no_contact.status_code == 201, no_contact.text
    alerts = client.get("/api/v1/admin/alerts", headers=admin_headers).json()
    assert alerts["unread"] == base_unread + 3
    latest = alerts["items"][0]
    assert latest["title"] == "Guard command push skipped: engage_lockdown"
    assert latest["category"] == "push"
    assert latest["severity"] == "warning"
    assert latest["resource_type"] == "guard_device"
    queued_alert = next(
        i for i in alerts["items"] if i["title"] == "Lockdown command queued on Guard device"
    )
    assert queued_alert["category"] == "lockdown"
    assert queued_alert["severity"] == "warning"
    assert queued_alert["resource_type"] == "guard_device"
    assert queued_alert["resource_id"] == device_id
    assert queued_alert["details"]["status"] == "queued"
    assert queued_alert["details"]["device_id"] == device_id
    assert queued_alert["details"]["command"] == "engage_lockdown"
    assert queued_alert["details"]["requested_by_user_id"] == admin_id
    assert queued_alert["details"]["expires_at"]
    sms_alert = next(i for i in alerts["items"] if i["title"] == "Lockdown SMS not sent")
    assert sms_alert["category"] == "sms"
    assert sms_alert["severity"] == "warning"
    assert sms_alert["is_read"] is False
    assert sms_alert["resource_id"] == device_id
    assert "no consented emergency contact" in sms_alert["message"].lower()

    async def out_of_credit(phone: str, body: str) -> ProviderResult:
        return ProviderResult(
            error_code="textbee_http_error",
            error_detail="Insufficient credits: top up your SMS balance",
        )

    with patch(
        "app.services.emergency_contact.send_plain_sms", new=out_of_credit
    ):
        added = client.post(
            "/api/v1/contacts",
            headers=owner_headers,
            json={
                "name": "Alert Amma",
                "relationship_label": "Mother",
                "phone": "01712345678",
                "notify_sms_consent": True,
            },
        )
    assert added.status_code == 201, added.text
    assert added.json()["sms_notified"] is False
    alerts = client.get("/api/v1/admin/alerts", headers=admin_headers).json()
    assert alerts["unread"] == base_unread + 4
    latest = alerts["items"][0]
    assert latest["title"] == "Emergency contact SMS failed: Alert Amma"
    assert latest["severity"] == "error"
    assert latest["category"] == "sms"
    assert latest["resource_type"] == "trusted_contact"
    assert "Insufficient credits" in latest["message"]
    assert "balance or quota may be exhausted" in latest["message"]

    with patch(
        "app.services.emergency_contact.send_plain_sms", new=out_of_credit
    ):
        lockdown = client.post(
            "/api/v1/admin/guard/commands",
            headers=admin_headers,
            json={
                "device_id": device_id,
                "command": "engage_lockdown",
                "reason": "Out of credit test",
            },
        )
    assert lockdown.status_code == 201, lockdown.text
    payload = lockdown.json()
    assert payload["sms_notifications"]["contacts"] == 1
    assert payload["sms_notifications"]["sent"] == 0
    assert payload["sms_notifications"]["failed"] == 1
    assert "sent to 0 of 1 emergency contact(s)" in payload["note"]
    assert "balance or quota" in payload["note"]
    alerts = client.get("/api/v1/admin/alerts", headers=admin_headers).json()
    assert alerts["unread"] == base_unread + 7
    latest = alerts["items"][0]
    assert latest["title"] == "Guard command push skipped: engage_lockdown"
    sms_failure = next(
        i for i in alerts["items"] if i["title"] == "Lockdown SMS failed: Alert Amma"
    )
    assert "Insufficient credits" in sms_failure["message"]
    assert (
        sms_failure["details"]["error_detail"]
        == "Insufficient credits: top up your SMS balance"
    )
    assert sms_failure["details"]["device_id"] == device_id

    read = client.post(
        f"/api/v1/admin/alerts/{sms_failure['id']}/read", headers=admin_headers
    )
    assert read.status_code == 200, read.text
    assert read.json()["is_read"] is True
    assert read.json()["read_by_user_id"] is not None

    missing = client.post("/api/v1/admin/alerts/not-a-real-alert/read", headers=admin_headers)
    assert missing.status_code == 404

    unread_only = client.get(
        "/api/v1/admin/alerts?unread_only=true", headers=admin_headers
    ).json()
    assert all(item["is_read"] is False for item in unread_only["items"])
    assert unread_only["unread"] == base_unread + 6

    read_all = client.post("/api/v1/admin/alerts/read-all", headers=admin_headers)
    assert read_all.status_code == 200, read_all.text
    assert read_all.json()["unread"] == 0
    assert read_all.json()["marked_read"] >= 5
    assert all(item["is_read"] for item in read_all.json()["items"])

    assert client.get("/api/v1/admin/alerts").status_code == 401
    assert client.post("/api/v1/admin/alerts/read-all").status_code == 401


def test_admin_alerts_cover_all_failure_kinds(client: TestClient):
    from app.ai.provider import LLMResult, plain_chat_text
    from app.models.entities import GuardCommand
    from app.services import autopilot as autopilot_service
    from app.services.emergency_contact import ProviderResult

    clean = plain_chat_text(
        "**Step 1:** Call 999.\n\n### What to do\n* Block SIM via `121`\n"
        "1. File GD at [gd.police.gov.bd](https://gd.police.gov.bd)\n\n"
        "Use *carefully* __details__."
    )
    assert "**" not in clean and "`" not in clean and "#" not in clean
    assert "Step 1: Call 999." in clean
    assert "• Block SIM via 121" in clean
    assert "gd.police.gov.bd (https://gd.police.gov.bd)" in clean
    assert "Use carefully details." in clean
    assert "\n\n\n" not in clean

    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200, admin_login.text
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "all-alerts-owner@example.com",
            "password": "StrongPassword!2026",
            "full_name": "All Alerts Owner",
        },
    )
    assert reg.status_code == 201, reg.text
    owner_headers = _auth_header(reg.json()["access_token"])
    fingerprint = "all-alerts-device-0001"
    heartbeat = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=owner_headers,
        json={"device_fingerprint": fingerprint, "armed": True},
    )
    assert heartbeat.status_code == 200, heartbeat.text
    device_id = heartbeat.json()["device_id"]
    push_token = client.post(
        "/api/v1/guard/push-token",
        headers=owner_headers,
        json={"device_fingerprint": fingerprint, "fcm_token": "c" * 64},
    )
    assert push_token.status_code == 200, push_token.text

    def alerts_by_title(title: str) -> list[dict]:
        items = client.get(
            "/api/v1/admin/alerts?limit=100", headers=admin_headers
        ).json()["items"]
        return [item for item in items if item["title"] == title]

    with patch(
        "app.api.v1.admin.push_service.send_to_tokens",
        return_value=PushResult(
            sent=0, failed=1, invalid_tokens=[], skipped=0, reason="fcm_error"
        ),
    ):
        push_fail = client.post(
            "/api/v1/admin/guard/commands",
            headers=admin_headers,
            json={
                "device_id": device_id,
                "command": "sync_now",
                "reason": "Push failure coverage",
            },
        )
    assert push_fail.status_code == 201, push_fail.text
    alert = alerts_by_title("Guard command push failed: sync_now")[0]
    assert alert["category"] == "push"
    assert alert["severity"] == "error"
    assert alert["resource_type"] == "guard_device"
    assert alert["details"]["device_id"] == device_id
    client.post(
        f"/api/v1/admin/guard/commands/{push_fail.json()['id']}/cancel",
        headers=admin_headers,
    )

    expired = client.post(
        "/api/v1/admin/guard/commands",
        headers=admin_headers,
        json={
            "device_id": device_id,
            "command": "request_checkin",
            "reason": "Expiry coverage",
        },
    )
    assert expired.status_code == 201, expired.text
    db = SessionLocal()
    try:
        row = db.get(GuardCommand, expired.json()["id"])
        assert row is not None
        row.expires_at = datetime.now(timezone.utc) - timedelta(minutes=2)
        db.commit()
    finally:
        db.close()
    pending = client.get(
        f"/api/v1/guard/commands/pending?device_fingerprint={fingerprint}",
        headers=owner_headers,
    )
    assert pending.status_code == 200, pending.text
    alert = alerts_by_title("Guard command expired: request_checkin")[0]
    assert alert["category"] == "guard"
    assert alert["severity"] == "warning"
    assert alert["details"]["device_id"] == device_id

    ack_cmd = client.post(
        "/api/v1/admin/guard/commands",
        headers=admin_headers,
        json={
            "device_id": device_id,
            "command": "request_checkin",
            "reason": "Failed ack coverage",
        },
    )
    assert ack_cmd.status_code == 201, ack_cmd.text
    pending = client.get(
        f"/api/v1/guard/commands/pending?device_fingerprint={fingerprint}",
        headers=owner_headers,
    )
    assert pending.status_code == 200, pending.text
    delivered_ids = [item["id"] for item in pending.json()["commands"]]
    assert ack_cmd.json()["id"] in delivered_ids
    ack = client.post(
        f"/api/v1/guard/commands/{ack_cmd.json()['id']}/ack",
        headers=owner_headers,
        json={
            "device_fingerprint": fingerprint,
            "status": "failed",
            "error": "Monthly SMS quota exhausted",
        },
    )
    assert ack.status_code == 200, ack.text
    alert = alerts_by_title("Guard command failed: request_checkin")[0]
    assert alert["category"] == "guard"
    assert alert["severity"] == "error"
    assert "Monthly SMS quota exhausted" in alert["message"]

    db = SessionLocal()
    try:
        autopilot_service._activity(
            db,
            kind="sla",
            title="Autopilot SLA warning",
            detail="No admin response within target window.",
            status="error",
            device_id=device_id,
        )
        db.commit()
    finally:
        db.close()
    alert = alerts_by_title("Autopilot SLA warning")[0]
    assert alert["category"] == "autopilot"
    assert alert["severity"] == "error"
    assert alert["resource_type"] == "guard_device"
    assert alert["details"]["device_id"] == device_id

    fake_result = LLMResult(
        text="**Call 999.**\n* Keep the IMEI box safe.",
        provider="deterministic_fallback",
        model="clean-chat-test",
        used_fallback=True,
        error="primary provider unavailable",
    )
    from app.models.entities import AdminAlert

    db = SessionLocal()
    try:
        db.query(AdminAlert).filter(
            AdminAlert.title == "AI fallback used: assistant_chat"
        ).delete(synchronize_session=False)
        db.commit()
    finally:
        db.close()
    with patch(
        "app.api.v1.ai.llm_router.generate", new=AsyncMock(return_value=fake_result)
    ):
        chat = client.post(
            "/api/v1/ai/chat",
            headers=owner_headers,
            json={
                "query": "How do I file an Online GD in Bangladesh?",
                "language": "en",
            },
        )
    assert chat.status_code == 200, chat.text
    assert chat.json()["answer"] == "Call 999.\n• Keep the IMEI box safe."
    alert = alerts_by_title("AI fallback used: assistant_chat")[0]
    assert alert["category"] == "ai"
    assert alert["severity"] == "warning"
    assert "primary provider unavailable" in alert["message"]

    sync = client.post(
        "/api/v1/sync/outbox",
        headers=owner_headers,
        json={
            "items": [
                {
                    "client_event_id": "bad-sync-item-001",
                    "entity_type": "incident_event",
                    "payload": {
                        "client_incident_id": "missing-offline-incident-001",
                        "event_type": "observation",
                        "note": "Target incident does not exist",
                    },
                    "original_timestamp": "2026-12-28T10:00:00Z",
                }
            ]
        },
    )
    assert sync.status_code == 200, sync.text
    assert len(sync.json()["failed"]) == 1
    alert = alerts_by_title("Offline sync items failed")[0]
    assert alert["category"] == "sync"
    assert alert["severity"] == "warning"
    assert alert["details"]["failed"] == 1

    incident = client.post(
        "/api/v1/incidents",
        headers=owner_headers,
        json={
            "client_incident_id": "gd-sms-alert-incident-001",
            "category": "lost_phone",
            "status": "active",
            "title": "Phone lost for GD SMS alert test",
            "description": "The phone was lost near Mirpur 10 while travelling by bus.",
            "device_brand": "Samsung",
            "device_model": "Galaxy A15",
        },
    )
    assert incident.status_code == 201, incident.text

    async def gd_sms_down(phone: str, body: str) -> ProviderResult:
        return ProviderResult(
            error_code="textbee_http_error",
            error_detail="SMS gateway temporarily unreachable",
        )

    with patch("app.services.gd_intake.send_plain_sms", new=gd_sms_down):
        link = client.post(
            "/api/v1/guard/gd-intake/links",
            headers=owner_headers,
            json={
                "incident_id": incident.json()["id"],
                "trigger_channel": "sms",
                "trigger_sender_masked": "+8801712345678",
                "trigger_sender_phone": "01712345678",
                "chat_available": False,
            },
        )
    assert link.status_code == 200, link.text
    assert link.json()["sms"]["ok"] is False
    alert = alerts_by_title("GD intake SMS failed")[0]
    assert alert["category"] == "sms"
    assert alert["severity"] == "error"
    assert alert["resource_type"] == "gd_intake_link"
    assert "SMS gateway temporarily unreachable" in alert["message"]


def test_uninstall_watch_flags_invalid_push_token_with_contact(client: TestClient):
    from app.models.entities import AdminAlert
    from app.services import uninstall_watch
    from app.services import update_push as update_push_service

    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200, admin_login.text
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "uninstall-contact@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Uninstall Contact",
            "phone": "+8801799000111",
        },
    )
    assert reg.status_code == 201, reg.text
    owner_headers = _auth_header(reg.json()["access_token"])
    fingerprint = "uninstall-watch-device-0001"
    heartbeat = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=owner_headers,
        json={
            "device_fingerprint": fingerprint,
            "label": "Uninstall Test Phone",
            "app_version": "1.6.11",
            "armed": True,
        },
    )
    assert heartbeat.status_code == 200, heartbeat.text
    device_id = heartbeat.json()["device_id"]
    first_token = "u" * 64
    token_reg = client.post(
        "/api/v1/guard/push-token",
        headers=owner_headers,
        json={"device_fingerprint": fingerprint, "fcm_token": first_token},
    )
    assert token_reg.status_code == 200, token_reg.text

    db = SessionLocal()
    try:
        outcome = uninstall_watch.handle_invalid_push_tokens(
            db, [first_token], source="test_push"
        )
        assert outcome == {"invalid_tokens": 1, "devices_flagged": 1, "alerts": 1}
        device = db.get(GuardDevice, device_id)
        assert device is not None
        assert device.fcm_token is None
        assert device.uninstall_suspected_at is not None
        assert device.uninstall_suspected_reason == "fcm_token_invalid"

        alerts = (
            db.query(AdminAlert)
            .filter(
                AdminAlert.category == "uninstall",
                AdminAlert.resource_id == device_id,
            )
            .all()
        )
        assert len(alerts) == 1
        alert = alerts[0]
        assert alert.severity == "warning"
        assert alert.resource_type == "guard_device"
        assert alert.details["device_id"] == device_id
        assert alert.details["user_email"] == "uninstall-contact@example.com"
        assert alert.details["user_phone"] == "+8801799000111"
        assert alert.details["user_name"] == "Uninstall Contact"
        assert alert.details["reason"] == "fcm_token_invalid"
        assert alert.details["source"] == "test_push"
        assert "uninstall-contact@example.com" in alert.message
        assert "+8801799000111" in alert.message

        duplicate = uninstall_watch.handle_invalid_push_tokens(
            db, [first_token], source="test_push"
        )
        assert duplicate["alerts"] == 0
        assert (
            db.query(AdminAlert)
            .filter(
                AdminAlert.category == "uninstall",
                AdminAlert.resource_id == device_id,
            )
            .count()
            == 1
        )
    finally:
        db.close()

    listed = client.get("/api/v1/admin/alerts?limit=200", headers=admin_headers)
    assert listed.status_code == 200, listed.text
    matches = [
        item
        for item in listed.json()["items"]
        if item["category"] == "uninstall" and item["resource_id"] == device_id
    ]
    assert len(matches) == 1
    assert matches[0]["details"]["user_phone"] == "+8801799000111"
    devices = client.get("/api/v1/admin/guard/devices", headers=admin_headers)
    assert devices.status_code == 200, devices.text
    device_payload = next(item for item in devices.json() if item["id"] == device_id)
    assert device_payload["uninstall_suspected_reason"] == "fcm_token_invalid"
    assert device_payload["uninstall_suspected_at"] is not None

    second_token = "v" * 64
    token_reg = client.post(
        "/api/v1/guard/push-token",
        headers=owner_headers,
        json={"device_fingerprint": fingerprint, "fcm_token": second_token},
    )
    assert token_reg.status_code == 200, token_reg.text
    db = SessionLocal()
    try:
        device = db.get(GuardDevice, device_id)
        assert device is not None
        assert device.uninstall_suspected_at is None
        assert device.uninstall_suspected_reason is None
        assert device.fcm_token == second_token
        release = AppRelease(
            id="test-uninstall-release",
            version_code=999,
            version_name="9.9.9",
            min_supported_version_code=999,
            apk_url="https://example.com/test-uninstall.apk",
            release_notes="Uninstall watch test release",
            is_active=True,
        )
        with patch("app.services.push.is_configured", return_value=True), patch(
            "app.services.push.send_to_tokens",
            return_value=PushResult(
                sent=0,
                failed=1,
                invalid_tokens=[second_token],
                skipped=0,
            ),
        ):
            stats = update_push_service.send_release_update_push(db, release)
        assert stats["invalid_tokens"] == 1
        assert (
            db.query(AdminAlert)
            .filter(
                AdminAlert.category == "uninstall",
                AdminAlert.resource_id == device_id,
            )
            .count()
            == 2
        )
    finally:
        db.close()


def test_uninstall_watch_flags_silence_and_presence_check(client: TestClient):
    from app.models.entities import AdminAlert, AppConfig
    from app.services import uninstall_watch

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "uninstall-silence@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Silence Target",
            "phone": "+8801799000222",
        },
    )
    assert reg.status_code == 201, reg.text
    owner_headers = _auth_header(reg.json()["access_token"])
    fingerprint = "uninstall-silence-device-0001"
    heartbeat = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=owner_headers,
        json={"device_fingerprint": fingerprint, "label": "Silent Phone"},
    )
    assert heartbeat.status_code == 200, heartbeat.text
    device_id = heartbeat.json()["device_id"]
    token = "s" * 64
    token_reg = client.post(
        "/api/v1/guard/push-token",
        headers=owner_headers,
        json={"device_fingerprint": fingerprint, "fcm_token": token},
    )
    assert token_reg.status_code == 200, token_reg.text

    now = datetime.now(timezone.utc)
    db = SessionLocal()
    try:
        device = db.get(GuardDevice, device_id)
        assert device is not None
        device.last_seen_at = now - timedelta(hours=25)
        device.last_heartbeat_at = now - timedelta(hours=25)
        db.commit()

        outcome = uninstall_watch.scan_silent_devices(
            db, now=now, silence_hours=24
        )
        assert outcome["alerts"] >= 1
        db.refresh(device)
        assert device.uninstall_suspected_at is not None
        assert device.uninstall_suspected_reason == "telemetry_silence"
        assert device.fcm_token == token
        alerts = (
            db.query(AdminAlert)
            .filter(
                AdminAlert.category == "uninstall",
                AdminAlert.resource_id == device_id,
            )
            .all()
        )
        assert len(alerts) == 1
        assert alerts[0].details["reason"] == "telemetry_silence"
        assert alerts[0].details["user_email"] == "uninstall-silence@example.com"
        assert alerts[0].details["user_phone"] == "+8801799000222"
        assert "No telemetry has been received" in alerts[0].message

        repeat = uninstall_watch.scan_silent_devices(
            db, now=now, silence_hours=24
        )
        assert repeat["alerts"] == 0
        assert (
            db.query(AdminAlert)
            .filter(
                AdminAlert.category == "uninstall",
                AdminAlert.resource_id == device_id,
            )
            .count()
            == 1
        )
    finally:
        db.close()

    recovered = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=owner_headers,
        json={"device_fingerprint": fingerprint, "label": "Silent Phone"},
    )
    assert recovered.status_code == 200, recovered.text
    db = SessionLocal()
    try:
        device = db.get(GuardDevice, device_id)
        assert device is not None
        assert device.uninstall_suspected_at is None
        assert device.uninstall_suspected_reason is None
    finally:
        db.close()

    presence_token = "p" * 64
    token_reg = client.post(
        "/api/v1/guard/push-token",
        headers=owner_headers,
        json={"device_fingerprint": fingerprint, "fcm_token": presence_token},
    )
    assert token_reg.status_code == 200, token_reg.text
    calls: list[dict] = []

    def fake_send(tokens, *, title=None, body=None, data=None, high_priority=True):
        token_list = sorted(tokens)
        calls.append(
            {
                "tokens": token_list,
                "title": title,
                "body": body,
                "data": data,
                "high_priority": high_priority,
            }
        )
        if presence_token in token_list:
            return PushResult(
                sent=len(token_list) - 1,
                failed=1,
                invalid_tokens=[presence_token],
                skipped=0,
            )
        return PushResult(
            sent=len(token_list),
            failed=0,
            invalid_tokens=[],
            skipped=0,
        )

    db = SessionLocal()
    try:
        with patch("app.services.push.is_configured", return_value=True), patch(
            "app.services.push.send_to_tokens", side_effect=fake_send
        ):
            presence = uninstall_watch.run_presence_check(
                db, now=now, force=True
            )
            assert presence["ran"] is True
            assert presence["invalid_tokens"] == 1
            assert presence["alerts"] == 1
            assert len(calls) == 1
            assert presence_token in calls[0]["tokens"]
            assert calls[0]["data"] == {"type": "presence_check"}
            assert calls[0]["title"] is None
            assert calls[0]["body"] is None
            assert calls[0]["high_priority"] is False

            not_due = uninstall_watch.run_presence_check(
                db, now=now + timedelta(hours=1)
            )
            assert not_due["ran"] is False
            assert not_due["reason"] == "not_due"
            assert len(calls) == 1

        device = db.get(GuardDevice, device_id)
        assert device is not None
        db.refresh(device)
        assert device.fcm_token is None
        assert device.uninstall_suspected_reason == "fcm_token_invalid"
        assert (
            db.query(AdminAlert)
            .filter(
                AdminAlert.category == "uninstall",
                AdminAlert.resource_id == device_id,
            )
            .count()
            == 2
        )
        stored_run = db.get(AppConfig, uninstall_watch.PRESENCE_LAST_RUN_KEY)
        assert stored_run is not None
    finally:
        db.close()

def test_guard_shutdown_alert_photos_sms_admin_and_live_map(client: TestClient):
    from urllib.parse import urlparse

    from app.models.entities import AdminAlert, GuardEvent
    from app.services.emergency_contact import ProviderResult

    admin_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert admin_login.status_code == 200
    admin_headers = _auth_header(admin_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "shutdown-alert-owner@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Shutdown Owner",
        },
    )
    assert reg.status_code == 201, reg.text
    owner_headers = _auth_header(reg.json()["access_token"])
    _set_guard_location_consent(client, owner_headers, True)

    sent: list[dict[str, str]] = []

    async def fake_send(phone: str, body: str) -> ProviderResult:
        sent.append({"phone": phone, "body": body})
        return ProviderResult(sid=f"SHUTDOWNSMS{len(sent)}")

    fingerprint = "shutdown-alert-device-0001"
    jpeg = b"\xff\xd8\xff\xe0" + b"intruder" * 64

    with patch("app.services.emergency_contact.send_plain_sms", new=fake_send):
        contact = client.put(
            "/api/v1/contacts/shutdown-sms-primary-001",
            headers=owner_headers,
            json={
                "client_contact_id": "shutdown-sms-primary-001",
                "name": "Primary Contact",
                "relationship_label": "Family",
                "phone": "01712345678",
                "preferred_language": "en",
                "emergency_consent": True,
                "notify_sms_consent": True,
            },
        )
        assert contact.status_code == 200, contact.text
        sent.clear()

        heartbeat = client.post(
            "/api/v1/guard/devices/heartbeat",
            headers=owner_headers,
            json={
                "device_fingerprint": fingerprint,
                "label": "Shutdown Phone",
                "armed": True,
                "protection_service_running": True,
                "app_version": "1.6.16",
            },
        )
        assert heartbeat.status_code == 200, heartbeat.text
        device_id = heartbeat.json()["device_id"]

        payload = {
            "device_fingerprint": fingerprint,
            "action": "android.intent.action.ACTION_SHUTDOWN",
            "lockdown_active": "false",
            "latitude": "23.8103",
            "longitude": "90.4125",
            "accuracy_meters": "12.5",
            "captured_at": "2026-12-31T10:00:00Z",
            "photo_captured_at": "2026-12-31T09:59:30Z",
            "photo_camera": "front",
        }
        response = client.post(
            "/api/v1/guard/shutdown-alert",
            headers=owner_headers,
            data=payload,
            files={"photo": ("intruder.jpg", jpeg, "image/jpeg")},
        )
        assert response.status_code == 200, response.text
        body = response.json()
        assert body["status"] == "accepted"
        assert body["event_type"] == "shutdown_alert"
        assert body["photo_stored"] is True
        assert body["sms"]["sent"] == 1
        assert body["photo_url"]

        assert len(sent) == 1
        sms_body = sent[0]["body"]
        assert "switched off while Guard protection was ON" in sms_body
        assert "https://maps.google.com/?q=23.810300,90.412500" in sms_body
        assert "/api/v1/guard/media/" in sms_body
        assert sent[0]["phone"] == "+8801712345678"

        duplicate = client.post(
            "/api/v1/guard/shutdown-alert",
            headers=owner_headers,
            data=payload,
            files={"photo": ("intruder.jpg", jpeg, "image/jpeg")},
        )
        assert duplicate.status_code == 200, duplicate.text
        assert duplicate.json()["status"] == "duplicate"
        assert len(sent) == 1

    live = client.get("/api/v1/admin/guard/live-map", headers=admin_headers)
    assert live.status_code == 200, live.text
    live_data = live.json()
    alert = next(item for item in live_data["shutdown_alerts"] if item["device_id"] == device_id)
    assert alert["event_type"] == "shutdown_alert"
    assert alert["detected_by"] == "device_shutdown"
    assert alert["latitude"] == pytest.approx(23.8103)
    assert alert["longitude"] == pytest.approx(90.4125)
    assert alert["photo_url"]
    assert alert["photo_captured_at"] is not None

    photo_resp = client.get(urlparse(alert["photo_url"]).path)
    assert photo_resp.status_code == 200
    assert photo_resp.headers["content-type"] == "image/jpeg"
    assert photo_resp.content == jpeg

    db = SessionLocal()
    try:
        alerts = (
            db.query(AdminAlert)
            .filter(
                AdminAlert.category == "guard_shutdown",
                AdminAlert.resource_id == device_id,
            )
            .all()
        )
        assert len(alerts) == 1
        assert alerts[0].details["photo_stored"] is True
        assert alerts[0].details["maps_url"] == "https://maps.google.com/?q=23.810300,90.412500"
        events = (
            db.query(GuardEvent)
            .filter(
                GuardEvent.device_id == device_id,
                GuardEvent.event_type == "shutdown_alert",
            )
            .all()
        )
        assert len(events) == 1
        assert events[0].latitude == pytest.approx(23.8103)
    finally:
        db.close()


def test_dark_watch_detects_forced_power_off_once(client: TestClient):
    from urllib.parse import urlparse

    from app.models.entities import AdminAlert, GuardDevice, GuardEvent
    from app.services import guard_dark_watch
    from app.services.emergency_contact import ProviderResult

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "dark-watch-owner@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Dark Watch Owner",
        },
    )
    assert reg.status_code == 201, reg.text
    owner_headers = _auth_header(reg.json()["access_token"])
    _set_guard_location_consent(client, owner_headers, True)

    sent: list[dict[str, str]] = []

    async def fake_send(phone: str, body: str) -> ProviderResult:
        sent.append({"phone": phone, "body": body})
        return ProviderResult(sid=f"DARKWATCHSMS{len(sent)}")

    with patch("app.services.emergency_contact.send_plain_sms", new=fake_send):
        contact = client.put(
            "/api/v1/contacts/dark-watch-primary-001",
            headers=owner_headers,
            json={
                "client_contact_id": "dark-watch-primary-001",
                "name": "Dark Watch Contact",
                "relationship_label": "Family",
                "phone": "01812345678",
                "preferred_language": "en",
                "emergency_consent": True,
                "notify_sms_consent": True,
            },
        )
        assert contact.status_code == 200, contact.text
        sent.clear()

        new_fp = "dark-watch-device-1616"
        old_fp = "dark-watch-device-1615"
        device_id = ""
        for fp, label, version in (
            (new_fp, "Dark Watch Phone", "1.6.16"),
            (old_fp, "Old Version Phone", "1.6.15"),
        ):
            heartbeat = client.post(
                "/api/v1/guard/devices/heartbeat",
                headers=owner_headers,
                json={
                    "device_fingerprint": fp,
                    "label": label,
                    "armed": True,
                    "protection_service_running": True,
                    "app_version": version,
                },
            )
            assert heartbeat.status_code == 200, heartbeat.text
            if fp == new_fp:
                device_id = heartbeat.json()["device_id"]
            presence = client.post(
                "/api/v1/guard/devices/presence",
                headers=owner_headers,
                json={
                    "device_fingerprint": fp,
                    "armed": True,
                    "lockdown_active": False,
                },
            )
            assert presence.status_code == 200, presence.text
        assert device_id


        location = client.post(
            "/api/v1/guard/location",
            headers=owner_headers,
            json={
                "device_fingerprint": new_fp,
                "latitude": 23.7001,
                "longitude": 90.4002,
                "accuracy_meters": 9.0,
                "source": "routine",
            },
        )
        assert location.status_code == 200, location.text

        front_jpeg = b"\xff\xd8\xff\xe0" + b"darkwatch" * 64
        capture = client.post(
            "/api/v1/guard/media/sessions",
            headers=owner_headers,
            data={
                "device_fingerprint": new_fp,
                "captured_at": "2026-12-31T09:00:00Z",
            },
            files={"front": ("front.jpg", front_jpeg, "image/jpeg")},
        )
        assert capture.status_code == 201, capture.text

        now = datetime.now(timezone.utc)
        db = SessionLocal()
        try:
            new_device = db.get(GuardDevice, device_id)
            assert new_device is not None
            assert new_device.last_presence_at is not None
            new_device.last_presence_at = now - timedelta(seconds=200)
            for old_device in (
                db.query(GuardDevice)
                .filter(GuardDevice.device_fingerprint == old_fp)
                .all()
            ):
                old_device.last_presence_at = now - timedelta(seconds=200)
            db.commit()

            outcome = asyncio.run(
                guard_dark_watch.scan_dark_devices(db, now=now)
            )
            assert outcome["alerts"] >= 1
            alerted = next(
                event for event in outcome["events"] if event["device_id"] == device_id
            )
            assert alerted["sms_sent"] == 1
            assert all(event["device_id"] != old_fp for event in outcome["events"])

            repeat = asyncio.run(
                guard_dark_watch.scan_dark_devices(
                    db, now=now + timedelta(seconds=30)
                )
            )
            assert all(event["device_id"] != device_id for event in repeat["events"])

            db.refresh(new_device)
            events = (
                db.query(GuardEvent)
                .filter(
                    GuardEvent.device_id == device_id,
                    GuardEvent.event_type == "shutdown_detected",
                )
                .all()
            )
            assert len(events) == 1
            assert events[0].metadata_json["detected_by"] == "dark_watch"
            assert events[0].latitude == pytest.approx(23.7001)
            alerts = (
                db.query(AdminAlert)
                .filter(
                    AdminAlert.category == "guard_shutdown",
                    AdminAlert.resource_id == device_id,
                )
                .all()
            )
            assert len(alerts) == 1
        finally:
            db.close()

        assert len(sent) == 1
        sms_body = sent[0]["body"]
        assert "switched off while Guard protection was ON" in sms_body
        assert "https://maps.google.com/?q=23.700100,90.400200" in sms_body
        photo_path = urlparse(
            sms_body.split("Intruder photo: ", 1)[1].split(" ", 1)[0].rstrip(".")
        ).path
        assert "/api/v1/guard/media/" in photo_path
        photo_resp = client.get(photo_path)
        assert photo_resp.status_code == 200
        assert photo_resp.content == front_jpeg


def test_seed_admin_is_super_admin():
    from app.models.entities import User

    db = SessionLocal()
    try:
        admin = db.query(User).filter(User.email == "admin@guardianai.app").one()
        assert admin.role == "super_admin"
    finally:
        db.close()


def test_admin_auth_mfa_sessions_enrollment_step_up_and_logout(client: TestClient):
    import base64

    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import ec

    from app.models.entities import AdminDevice, AdminMfaCredential, AuthSession, User
    from app.services import admin_auth as admin_auth_service

    email = "admin-auth-flow@example.com"
    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": email,
            "password": "StrongPassword!2026",
            "full_name": "Admin Auth Flow",
        },
    )
    assert reg.status_code == 201, reg.text
    admin_user_id = reg.json()["user_id"]
    db = SessionLocal()
    try:
        target = db.get(User, admin_user_id)
        target.role = "admin"
        db.commit()
    finally:
        db.close()

    wrong_password = client.post(
        "/api/v1/admin/auth/login",
        json={"email": email, "password": "WrongPassword!2026"},
    )
    assert wrong_password.status_code == 401

    first_login = client.post(
        "/api/v1/admin/auth/login",
        json={"email": email, "password": "StrongPassword!2026"},
    )
    assert first_login.status_code == 200, first_login.text
    first_body = first_login.json()
    assert first_body["mfa_required"] is True
    assert first_body["setup_required"] is True
    assert first_body["mfa_token"]

    setup = client.post(
        "/api/v1/admin/auth/mfa/setup",
        json={"mfa_token": first_body["mfa_token"]},
    )
    assert setup.status_code == 200, setup.text
    setup_body = setup.json()
    secret = setup_body["secret"]
    assert setup_body["otpauth_uri"].startswith("otpauth://totp/Guardian%20Admin%3A")
    assert setup_body["digits"] == 6

    setup_verify = client.post(
        "/api/v1/admin/auth/mfa/verify",
        json={
            "mfa_token": first_body["mfa_token"],
            "totp_code": admin_auth_service.generate_totp_code(secret),
        },
    )
    assert setup_verify.status_code == 200, setup_verify.text
    setup_session = setup_verify.json()
    assert setup_session["mfa_method"] == "totp_setup"
    assert len(setup_session["recovery_codes"]) == 10
    assert setup_session["device_enrollment_required"] is True
    access1 = setup_session["access_token"]
    refresh1 = setup_session["refresh_token"]

    me = client.get("/api/v1/admin/auth/me", headers=_auth_header(access1))
    assert me.status_code == 200, me.text
    assert me.json()["mfa_enrolled"] is True
    assert me.json()["recovery_codes_remaining"] == 10
    assert me.json()["active_sessions"] == 1

    refreshed = client.post(
        "/api/v1/admin/auth/refresh", json={"refresh_token": refresh1}
    )
    assert refreshed.status_code == 200, refreshed.text
    access2 = refreshed.json()["access_token"]
    refresh2 = refreshed.json()["refresh_token"]
    assert refresh2 != refresh1

    reuse = client.post(
        "/api/v1/admin/auth/refresh", json={"refresh_token": refresh1}
    )
    assert reuse.status_code == 401
    assert "reuse" in reuse.json()["detail"].lower()
    revoked_me = client.get("/api/v1/admin/auth/me", headers=_auth_header(access2))
    assert revoked_me.status_code == 401

    db = SessionLocal()
    try:
        credential = (
            db.query(AdminMfaCredential)
            .filter(AdminMfaCredential.user_id == admin_user_id)
            .one()
        )
        next_step = int(credential.last_used_step or 0) + 1
        next_totp = admin_auth_service._totp_code_for_step(secret, next_step)
    finally:
        db.close()

    totp_login = client.post(
        "/api/v1/admin/auth/login",
        json={
            "email": email,
            "password": "StrongPassword!2026",
            "totp_code": next_totp,
        },
    )
    assert totp_login.status_code == 200, totp_login.text
    login_body = totp_login.json()
    assert login_body["mfa_method"] == "totp"
    access3 = login_body["access_token"]
    refresh3 = login_body["refresh_token"]
    session3_id = login_body["session_id"]

    device_id = "android-admin-test-0001"
    enroll_start = client.post(
        "/api/v1/admin/auth/devices/enroll/start",
        headers=_auth_header(access3),
        json={"device_id": device_id, "label": "Test Admin Phone"},
    )
    assert enroll_start.status_code == 200, enroll_start.text
    start_body = enroll_start.json()
    assert start_body["algorithm"] == "ES256"
    assert start_body["canonical"].startswith("guardian-admin-device-enroll-v1\n")

    private_key = ec.generate_private_key(ec.SECP256R1())
    public_pem = private_key.public_key().public_bytes(
        serialization.Encoding.PEM,
        serialization.PublicFormat.SubjectPublicKeyInfo,
    ).decode("utf-8")
    enroll_signature = base64.b64encode(
        private_key.sign(start_body["canonical"].encode("utf-8"), ec.ECDSA(hashes.SHA256()))
    ).decode("ascii")
    enroll_complete = client.post(
        "/api/v1/admin/auth/devices/enroll/complete",
        headers=_auth_header(access3),
        json={
            "device_id": device_id,
            "public_key_pem": public_pem,
            "signature": enroll_signature,
            "attestation_summary": {"test_key": True},
        },
    )
    assert enroll_complete.status_code == 200, enroll_complete.text
    assert enroll_complete.json()["status"] == "active"
    assert enroll_complete.json()["session_bound"] is True
    device_record_id = enroll_complete.json()["device"]["id"]

    devices = client.get("/api/v1/admin/auth/devices", headers=_auth_header(access3))
    assert devices.status_code == 200
    enrolled = next(item for item in devices.json()["devices"] if item["id"] == device_record_id)
    assert enrolled["status"] == "active"
    assert enrolled["hardware_backed"] is True

    push_token = client.post(
        f"/api/v1/admin/auth/devices/{device_record_id}/push-token",
        headers=_auth_header(access3),
        json={
            "fcm_token": "admin-fcm-token-1234567890",
            "push_enabled": True,
            "notify_categories": ["lockdown", "user"],
        },
    )
    assert push_token.status_code == 200, push_token.text

    owner_reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "admin-stepup-owner@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Step Up Owner",
        },
    )
    assert owner_reg.status_code == 201, owner_reg.text
    heartbeat = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=_auth_header(owner_reg.json()["access_token"]),
        json={"device_fingerprint": "admin-stepup-guard-device-0001", "armed": True},
    )
    assert heartbeat.status_code == 200, heartbeat.text
    guard_device_id = heartbeat.json()["device_id"]

    command_body = {
        "device_id": guard_device_id,
        "command": "request_checkin",
        "reason": "Verify biometric step-up for Guard commands",
    }
    denied = client.post(
        "/api/v1/admin/guard/commands",
        headers=_auth_header(access3),
        json=command_body,
    )
    assert denied.status_code == 428, denied.text
    challenge = denied.json()["detail"]["step_up"]
    assert challenge["action"] == "guard_command.create"
    assert challenge["target"] == guard_device_id
    assert challenge["canonical"].startswith("guardian-admin-stepup-v1\n")
    step_signature = base64.b64encode(
        private_key.sign(challenge["canonical"].encode("utf-8"), ec.ECDSA(hashes.SHA256()))
    ).decode("ascii")
    step_headers = {
        **_auth_header(access3),
        "X-Admin-Device-Id": device_id,
        "X-Admin-Step-Up": f"{challenge['challenge_id']}.{step_signature}",
    }
    allowed = client.post(
        "/api/v1/admin/guard/commands",
        headers=step_headers,
        json=command_body,
    )
    assert allowed.status_code == 201, allowed.text
    assert allowed.json()["command"] == "request_checkin"

    end_body = {
        "device_id": guard_device_id,
        "command": "end_lockdown",
        "reason": "End lockdown after verifying owner safety",
        "confirmation_phrase": "END LOCKDOWN",
    }
    missing_phrase = client.post(
        "/api/v1/admin/guard/commands",
        headers=_auth_header(access3),
        json={**end_body, "confirmation_phrase": None},
    )
    assert missing_phrase.status_code == 400, missing_phrase.text
    assert "END LOCKDOWN" in missing_phrase.json()["detail"]
    wrong_phrase = client.post(
        "/api/v1/admin/guard/commands",
        headers=_auth_header(access3),
        json={**end_body, "confirmation_phrase": "end lockdown"},
    )
    assert wrong_phrase.status_code == 400, wrong_phrase.text
    end_denied = client.post(
        "/api/v1/admin/guard/commands",
        headers=_auth_header(access3),
        json=end_body,
    )
    assert end_denied.status_code == 428, end_denied.text
    end_challenge = end_denied.json()["detail"]["step_up"]
    end_signature = base64.b64encode(
        private_key.sign(
            end_challenge["canonical"].encode("utf-8"), ec.ECDSA(hashes.SHA256())
        )
    ).decode("ascii")
    end_allowed = client.post(
        "/api/v1/admin/guard/commands",
        headers={
            **_auth_header(access3),
            "X-Admin-Device-Id": device_id,
            "X-Admin-Step-Up": (
                f"{end_challenge['challenge_id']}.{end_signature}"
            ),
        },
        json=end_body,
    )
    assert end_allowed.status_code == 201, end_allowed.text
    assert end_allowed.json()["command"] == "end_lockdown"

    replay = client.post(
        "/api/v1/admin/guard/commands",
        headers=step_headers,
        json=command_body,
    )
    assert replay.status_code == 428, replay.text
    assert replay.json()["detail"]["code"] == "step_up_replayed"

    rotated = client.post(
        "/api/v1/admin/auth/refresh", json={"refresh_token": refresh3}
    )
    assert rotated.status_code == 200, rotated.text
    access3 = rotated.json()["access_token"]
    logout = client.post("/api/v1/admin/auth/logout", headers=_auth_header(access3))
    assert logout.status_code == 200, logout.text
    after_logout = client.get("/api/v1/admin/auth/me", headers=_auth_header(access3))
    assert after_logout.status_code == 401

    db = SessionLocal()
    try:
        stored = db.get(AuthSession, session3_id)
        assert stored is not None and stored.revoked_reason == "logout"
        device_row = db.get(AdminDevice, device_record_id)
        assert device_row is not None and device_row.status == "active"
        assert device_row.fcm_token == "admin-fcm-token-1234567890"
    finally:
        db.close()


def test_admin_alert_outbox_push_filtering_and_invalid_token_cleanup():
    from unittest.mock import patch

    from app.models.entities import (
        AdminAlert,
        AdminDevice,
        AdminPushOutbox,
        User,
    )
    from app.services.admin_alerts import record_admin_alert
    from app.services.admin_push import drain_admin_push_outbox
    from app.services.push import PushResult

    email = "admin-outbox-target@example.com"
    db = SessionLocal()
    try:
        admin = User(
            email=email,
            password_hash="not-used-in-this-test",
            role="admin",
            is_active=True,
        )
        db.add(admin)
        db.flush()
        good_device = AdminDevice(
            user_id=admin.id,
            device_id="outbox-device-0001",
            label="Good device",
            status="active",
            public_key_pem="dummy-public-key",
            fcm_token="token-good-1234567890",
            push_enabled=True,
            notify_categories=["outbox"],
        )
        category_device = AdminDevice(
            user_id=admin.id,
            device_id="outbox-device-0002",
            label="Category filtered device",
            status="active",
            public_key_pem="dummy-public-key",
            fcm_token="token-category-1234567890",
            push_enabled=True,
            notify_categories=["uninstall"],
        )
        origin_device = AdminDevice(
            user_id=admin.id,
            device_id="outbox-device-0003",
            label="Origin device",
            status="active",
            public_key_pem="dummy-public-key",
            fcm_token="token-origin-1234567890",
            push_enabled=True,
            notify_categories=["outbox"],
        )
        db.add_all([good_device, category_device, origin_device])
        db.query(AdminPushOutbox).filter(AdminPushOutbox.status == "pending").update(
            {
                AdminPushOutbox.status: "skipped",
                AdminPushOutbox.last_error: "superseded_by_test_isolation",
                AdminPushOutbox.processed_at: datetime.now(timezone.utc),
            },
            synchronize_session=False,
        )
        db.commit()
        db.refresh(good_device)
        db.refresh(category_device)
        db.refresh(origin_device)

        alert = record_admin_alert(
            db,
            category="outbox",
            severity="critical",
            title="Outbox push privacy test",
            message="Secret location and phone details must stay server-side.",
            resource_type="guard_device",
            resource_id="guard-privacy-1",
            details={"origin_admin_device_id": origin_device.id, "phone": "+8801700000000"},
            commit=True,
        )
        rows = (
            db.query(AdminPushOutbox)
            .filter(
                AdminPushOutbox.alert_id == alert.id,
                AdminPushOutbox.admin_user_id == admin.id,
            )
            .all()
        )
        assert len(rows) == 1
        row = rows[0]
        assert row.status == "pending"

        excluded_alert = record_admin_alert(
            db,
            category="outbox",
            severity="warning",
            title="Outbox exclude test",
            exclude_admin_user_ids=[admin.id],
            commit=True,
        )
        assert (
            db.query(AdminPushOutbox)
            .filter(
                AdminPushOutbox.alert_id == excluded_alert.id,
                AdminPushOutbox.admin_user_id == admin.id,
            )
            .count()
            == 0
        )

        captured: dict = {}

        def fake_send(tokens, **kwargs):
            captured["tokens"] = list(tokens)
            captured["kwargs"] = kwargs
            return PushResult(
                sent=len(tokens),
                failed=0,
                invalid_tokens=list(tokens),
                skipped=0,
                reason="",
            )

        with patch(
            "app.services.admin_push.push_service.send_to_tokens",
            side_effect=fake_send,
        ):
            stats = drain_admin_push_outbox(db, force=True)
        assert stats["processed"] >= 1
        assert captured["tokens"] == ["token-good-1234567890"]
        assert captured["kwargs"]["data"] == {
            "type": "admin_alert",
            "alert_id": alert.id,
            "category": "outbox",
            "severity": "critical",
            "resource_type": "guard_device",
            "resource_id": "guard-privacy-1",
        }
        assert "phone" not in captured["kwargs"]["data"]
        assert "Secret location" not in captured["kwargs"]["body"]
        assert captured["kwargs"]["high_priority"] is True

        db.refresh(row)
        assert row.status == "sent"
        assert row.processed_at is not None
        db.refresh(good_device)
        db.refresh(category_device)
        db.refresh(origin_device)
        assert good_device.fcm_token is None
        assert category_device.fcm_token == "token-category-1234567890"
        assert origin_device.fcm_token == "token-origin-1234567890"
    finally:
        db.close()


def test_event_alerts_for_registration_self_delete_and_lockdown_transitions(client: TestClient):
    from app.models.entities import AdminAlert, AdminPushOutbox, User

    register_email = "alert-trigger-register@example.com"
    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": register_email,
            "password": "StrongPassword!2026",
            "full_name": "Alert Trigger Register",
        },
    )
    assert reg.status_code == 201, reg.text
    user_id = reg.json()["user_id"]
    user_headers = _auth_header(reg.json()["access_token"])

    db = SessionLocal()
    try:
        reg_alert = (
            db.query(AdminAlert)
            .filter(
                AdminAlert.category == "user",
                AdminAlert.title == "New Guardian user registered",
                AdminAlert.resource_id == user_id,
            )
            .one()
        )
        assert reg_alert.severity == "info"
        assert (
            db.query(AdminPushOutbox)
            .filter(AdminPushOutbox.alert_id == reg_alert.id)
            .count()
            >= 1
        )
        target = db.get(User, user_id)
        epoch_before_delete = int(target.auth_epoch or 0)
    finally:
        db.close()

    deleted = client.delete("/api/v1/users/me", headers=user_headers)
    assert deleted.status_code == 200, deleted.text
    db = SessionLocal()
    try:
        delete_alert = (
            db.query(AdminAlert)
            .filter(
                AdminAlert.category == "user",
                AdminAlert.title == "Guardian user deleted account",
                AdminAlert.resource_id == user_id,
            )
            .one()
        )
        assert delete_alert.severity == "warning"
        target = db.get(User, user_id)
        assert int(target.auth_epoch or 0) == epoch_before_delete + 1
    finally:
        db.close()

    lockdown_reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "alert-trigger-lockdown@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Alert Trigger Lockdown",
        },
    )
    assert lockdown_reg.status_code == 201, lockdown_reg.text
    lockdown_headers = _auth_header(lockdown_reg.json()["access_token"])
    fingerprint = "alert-trigger-lockdown-device-0001"
    initial = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=lockdown_headers,
        json={
            "device_fingerprint": fingerprint,
            "armed": True,
            "lockdown_active": False,
        },
    )
    assert initial.status_code == 200, initial.text
    guard_device_id = initial.json()["device_id"]

    confirmed = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=lockdown_headers,
        json={
            "device_fingerprint": fingerprint,
            "armed": True,
            "lockdown_active": True,
        },
    )
    assert confirmed.status_code == 200, confirmed.text
    repeat = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=lockdown_headers,
        json={
            "device_fingerprint": fingerprint,
            "armed": True,
            "lockdown_active": True,
        },
    )
    assert repeat.status_code == 200, repeat.text
    ended = client.post(
        "/api/v1/guard/devices/heartbeat",
        headers=lockdown_headers,
        json={
            "device_fingerprint": fingerprint,
            "armed": True,
            "lockdown_active": False,
        },
    )
    assert ended.status_code == 200, ended.text

    db = SessionLocal()
    try:
        lockdown_alerts = (
            db.query(AdminAlert)
            .filter(
                AdminAlert.category == "lockdown",
                AdminAlert.resource_id == guard_device_id,
            )
            .order_by(AdminAlert.created_at.asc())
            .all()
        )
        assert len(lockdown_alerts) == 2
        assert {item.details.get("status") for item in lockdown_alerts} == {
            "confirmed",
            "ended",
        }
        confirmed_alert = next(
            item for item in lockdown_alerts if item.details.get("status") == "confirmed"
        )
        ended_alert = next(
            item for item in lockdown_alerts if item.details.get("status") == "ended"
        )
        assert confirmed_alert.severity == "critical"
        assert ended_alert.severity == "warning"
    finally:
        db.close()


def test_admin_account_governance_protects_admins_and_self(client: TestClient):
    super_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert super_login.status_code == 200, super_login.text
    super_id = super_login.json()["user_id"]
    super_headers = _auth_header(super_login.json()["access_token"])

    regs = {}
    for email, name in (
        ("admin-gov-target@example.com", "Governance Target Admin"),
        ("admin-gov-actor@example.com", "Governance Standard Admin"),
    ):
        reg = client.post(
            "/api/v1/auth/register",
            json={
                "email": email,
                "password": "StrongPassword!2026",
                "full_name": name,
            },
        )
        assert reg.status_code == 201, reg.text
        regs[email] = reg.json()
        promoted = client.patch(
            f"/api/v1/admin/users/{reg.json()['user_id']}/role",
            headers=super_headers,
            json={"role": "admin"},
        )
        assert promoted.status_code == 200, promoted.text
        assert promoted.json()["role"] == "admin"

    target_id = regs["admin-gov-target@example.com"]["user_id"]
    actor_id = regs["admin-gov-actor@example.com"]["user_id"]
    actor_login = client.post(
        "/api/v1/auth/login",
        json={
            "email": "admin-gov-actor@example.com",
            "password": "StrongPassword!2026",
        },
    )
    assert actor_login.status_code == 200, actor_login.text
    actor_headers = _auth_header(actor_login.json()["access_token"])

    assert client.patch(
        f"/api/v1/admin/users/{super_id}/role",
        headers=actor_headers,
        json={"role": "reviewer"},
    ).status_code == 403
    assert client.patch(
        f"/api/v1/admin/users/{target_id}/role",
        headers=actor_headers,
        json={"role": "reviewer"},
    ).status_code == 403
    assert client.patch(
        f"/api/v1/admin/users/{actor_id}/role",
        headers=actor_headers,
        json={"role": "reviewer"},
    ).status_code == 400
    assert client.patch(
        f"/api/v1/admin/users/{actor_id}/role",
        headers=actor_headers,
        json={"role": "admin", "is_active": False},
    ).status_code == 400
    assert client.patch(
        f"/api/v1/admin/users/{super_id}/role",
        headers=super_headers,
        json={"role": "admin"},
    ).status_code == 400

    for protected_id in (super_id, target_id):
        blocked = client.post(
            f"/api/v1/admin/users/{protected_id}/block",
            headers=actor_headers,
            json={"reason": "Not allowed"},
        )
        assert blocked.status_code == 403, blocked.text
        deleted = client.delete(
            f"/api/v1/admin/users/{protected_id}", headers=actor_headers
        )
        assert deleted.status_code == 403, deleted.text

    blocked_admin = client.post(
        f"/api/v1/admin/users/{target_id}/block",
        headers=super_headers,
        json={"reason": "Super admin test block"},
    )
    assert blocked_admin.status_code == 200, blocked_admin.text
    self_unblock = client.post(
        f"/api/v1/admin/users/{target_id}/unblock", headers=actor_headers
    )
    assert self_unblock.status_code == 403, self_unblock.text
    unblocked = client.post(
        f"/api/v1/admin/users/{target_id}/unblock", headers=super_headers
    )
    assert unblocked.status_code == 200, unblocked.text

    soft_deleted = client.delete(
        f"/api/v1/admin/users/{target_id}", headers=super_headers
    )
    assert soft_deleted.status_code == 200, soft_deleted.text
    actor_restore = client.post(
        f"/api/v1/admin/users/{target_id}/restore", headers=actor_headers
    )
    assert actor_restore.status_code == 403, actor_restore.text
    restored = client.post(
        f"/api/v1/admin/users/{target_id}/restore", headers=super_headers
    )
    assert restored.status_code == 200, restored.text


def test_admin_user_detail_sessions_and_login_history(client: TestClient):
    from app.models.entities import AuthSession

    super_login = client.post(
        "/api/v1/auth/login",
        json={"email": "admin@guardianai.app", "password": "GuardianAdmin!2026"},
    )
    assert super_login.status_code == 200, super_login.text
    super_headers = _auth_header(super_login.json()["access_token"])

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "email": "session-target@example.com",
            "password": "StrongPassword!2026",
            "full_name": "Session Target",
        },
    )
    assert reg.status_code == 201, reg.text
    target_id = reg.json()["user_id"]
    target_login = client.post(
        "/api/v1/auth/login",
        json={"email": "session-target@example.com", "password": "StrongPassword!2026"},
    )
    assert target_login.status_code == 200, target_login.text

    now = datetime.now(timezone.utc)
    db = SessionLocal()
    try:
        first_session = AuthSession(
            user_id=target_id,
            refresh_jti=f"test-jti-{uuid.uuid4()}",
            refresh_token_hash=f"test-hash-{uuid.uuid4()}",
            ip="127.0.0.1",
            user_agent="pytest",
            idle_expires_at=now + timedelta(days=1),
            absolute_expires_at=now + timedelta(days=7),
        )
        second_session = AuthSession(
            user_id=target_id,
            refresh_jti=f"test-jti-{uuid.uuid4()}",
            refresh_token_hash=f"test-hash-{uuid.uuid4()}",
            ip="127.0.0.2",
            user_agent="pytest-2",
            idle_expires_at=now + timedelta(days=1),
            absolute_expires_at=now + timedelta(days=7),
        )
        db.add(first_session)
        db.add(second_session)
        db.commit()
        first_session_id = first_session.id
        second_session_id = second_session.id
    finally:
        db.close()

    detail = client.get(f"/api/v1/admin/users/{target_id}", headers=super_headers)
    assert detail.status_code == 200, detail.text
    data = detail.json()
    assert data["email"] == "session-target@example.com"
    assert data["stats"]["active_sessions"] == 2
    assert data["blocked_reason"] is None
    assert isinstance(data["guard_devices"], list)
    assert isinstance(data["admin_devices"], list)

    sessions = client.get(
        f"/api/v1/admin/users/{target_id}/sessions", headers=super_headers
    )
    assert sessions.status_code == 200, sessions.text
    session_ids = {item["id"] for item in sessions.json()["sessions"]}
    assert {first_session_id, second_session_id} <= session_ids

    history = client.get(
        f"/api/v1/admin/users/{target_id}/login-history", headers=super_headers
    )
    assert history.status_code == 200, history.text
    assert any(item["action"] == "auth.login" for item in history.json())

    revoked = client.delete(
        f"/api/v1/admin/users/{target_id}/sessions/{first_session_id}",
        headers=super_headers,
    )
    assert revoked.status_code == 200, revoked.text
    assert revoked.json()["status"] == "revoked"
    again = client.delete(
        f"/api/v1/admin/users/{target_id}/sessions/{first_session_id}",
        headers=super_headers,
    )
    assert again.status_code == 200
    assert again.json()["status"] == "already_revoked"

    revoke_all = client.post(
        f"/api/v1/admin/users/{target_id}/sessions/revoke-all",
        headers=super_headers,
    )
    assert revoke_all.status_code == 200, revoke_all.text
    assert revoke_all.json()["sessions_revoked"] == 1
    assert revoke_all.json()["auth_epoch"] == 1

    db = SessionLocal()
    try:
        stored = db.get(AuthSession, first_session_id)
        assert stored is not None
        assert stored.revoked_reason == "revoked_by_admin"
        remaining = db.get(AuthSession, second_session_id)
        assert remaining is not None
        assert remaining.revoked_at is not None
    finally:
        db.close()

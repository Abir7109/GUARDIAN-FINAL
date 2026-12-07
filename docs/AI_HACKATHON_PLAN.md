# Guardian AI — AI Hackathon Master Plan

**Status:** Proposed for execution  
**Date:** 2026-11-30  
**Target:** AI builder hackathon final, December 26  
**Scope:** Android app, FastAPI backend, Next.js dashboard, verified knowledge base, Guard telemetry  
**Decision:** Ship a focused “Guardian AI Duty Officer” MVP rather than a collection of disconnected AI demos.

---

## 1. Final Approach

Build a three-feature AI Duty Officer MVP with a cross-cutting trust layer:

1. **Incident Agent / Response Dossier** — one agent that assembles the incident timeline, readiness, missing information, action plan, draft GD, citations, and proposed next actions.
2. **Sentinel Live Emergency Brief** — a live operations brief for the dashboard when a Guard emergency appears, using Guard telemetry, location freshness, device state, and case-file status.
3. **Evidence Lens** — on-device OCR and extraction from a photo of a phone box, receipt, SIM pack, or screenshot; validates IMEI and prefills the incident.
4. **Trust Layer** — verifies phone numbers, URLs, and citations against the verified Bangladesh knowledge base; flags unsupported claims; keeps the draft-only watermark.

**Do this first:** fix the demo-critical trust and access blockers, seed reliable demo data, and add saved-result fallbacks. The AI features must survive a cold Render start, a missing provider key, or a flaky network.

**Keep as stretch:** on-device Gemini Nano/Gemma 3n generation and bilingual voice intake. The current Redmi Note 14 Pro+ is not on the official Gemini Nano custom-generation device list, so the MVP must not depend on it.

**Demo story:** “From a panicked phone theft to a verified, bilingual response dossier — on the phone and in the operations room, even when the cloud is unavailable.”

---

## 2. Why This Approach

### 2.1 What already exists

The project is not an AI prototype. It already has:

- A working Android app, FastAPI backend, Next.js dashboard, ML pipeline, and verified Bangladesh knowledge base.
- Grounded bilingual RAG with citations, uncertainty refusal, and deterministic fallback.
- Gemini and Groq provider routing with strict safety prompts.
- Incident action plans, GD readiness, report drafts, summaries, and field extraction.
- Admin Copilot, AI briefing, AI-enhanced case files, AI monitoring, and Command Center triage.
- Guard active defence, live location, emergency events, and a dashboard emergency overlay.
- Offline-first Android storage, encrypted tokens, and a sync outbox.

### 2.2 What is missing

The AI is broad but fragmented:

- The dashboard never uses `/ai/action-plan`.
- Android does not use `/ai/summarise` or `/ai/extract`.
- Copilot is stateless and not incident-aware.
- Evidence records and Guard events are largely unused by AI.
- AI monitoring does not capture every AI call.
- Several incident-scoped AI endpoints do not enforce the owner’s consent.
- The dashboard can show location data without enforcing location-sharing consent.
- The current demo depends on live provider keys and a live backend.

### 2.3 Why judges will care

Recent hackathon winners consistently combine:

- A real-world problem with a clear human impact.
- A live end-to-end demo, not a slide deck.
- Visible provenance and trust.
- A practical fallback when the network or model fails.
- A focused product story rather than many unrelated features.

Guardian AI can uniquely combine:

- Bangladesh-specific verified procedures.
- Bilingual Bangla/English/Banglish handling.
- Active defence telemetry from the phone.
- An operations dashboard for responders/reviewers.
- Offline deterministic safety.
- Draft-only legal artifacts with no autonomous official action.

The winning narrative is not “we added a chatbot.” It is “we added an AI duty officer that can see the incident, reason over verified procedures, and prepare the next safe action.”

---

## 3. Current State Audit

### 3.1 Backend

**Strengths**

- AI endpoints for action plans, retrieval, chat, streaming, extraction, summarisation, report drafts, GD assessment, and ML prediction.
- Gemini/Groq provider router with safety prompt, retries, and deterministic fallback.
- Hybrid BM25 plus hashed dense retrieval over seven verified documents.
- Deterministic bilingual action plans and GD readiness rules.
- Admin AI briefing, AI monitoring, case-file regeneration, and knowledge management.

**Gaps**

- Consent is enforced only for the requester on several endpoints, not the incident owner.
- `/ai/assess` and `/ai/ml/predict-context` have no consent check.
- `/ai/retrieve`, `/ai/extract`, `/ai/assess`, and `/ai/ml/predict-context` have no response models.
- Action-plan JSON parsing does not validate invented URLs or phone numbers.
- Gemini-preferred features do not have a real Groq fallback under default settings.
- Sensitive-data fallback is disabled by default.
- Redaction covers IMEI-like sequences and coordinates, but not phone numbers, emails, names, or addresses.
- AI briefing and assessment are not logged in AI monitoring.
- `/admin/ai/briefing` has no cache or rate limit and can be triggered on every Overview mount.
- RAG uses hashed lexical vectors, not pgvector or neural embeddings. Documentation must not claim otherwise.
- Knowledge is global, not tenant-scoped, and has no update/delete endpoint.
- `IncidentEvidence`, `EmergencyResource`, `GuardDevice`, and `GuardEvent` are underused by AI.

### 3.2 Android

**Strengths**

- Assistant chat with citations, provider badge, uncertainty notice, copy/retry.
- Incident AI action plan with offline fallback.
- GD readiness/XAI card.
- Report draft and PDF export.
- Photo Picker evidence attachment without storage permission.
- Encrypted local storage and token refresh.
- Guard event logging, telemetry queue, and case-file generation.

**Gaps**

- No on-device AI SDK is wired.
- No camera or microphone permission; Photo Picker is the only multimodal path.
- Report-draft generation does not check `consentAi`.
- Raw IMEI is sent in the sync payload.
- Local chat retrieval only sees title/category/status and checklist count, not timeline events.
- `aiSummary`, `missingFieldsCsv`, `reviewStatus`, `reviewerNotes`, and `extractFields` are unwired.
- Action-plan citations are dropped during mapping.
- No token streaming; responses appear only after completion.
- `minSdk 24` limits Gemini Nano/ML Kit GenAI coverage; those APIs require API 26+ and supported hardware.

### 3.3 Dashboard

**Strengths**

- Real backend integration, live map, emergency overlay, case files, commands, AI monitoring.
- Copilot with citations.
- Command Center with local deterministic triage and AI briefing.
- Incident review, assessment, summary, and case-file regeneration.
- Client-side PDF export.

**Gaps**

- All-or-nothing initial data load.
- Review decision state can be stale or invalid when switching incidents.
- Precise coordinates are shown/exported without enforcing location-sharing consent.
- AI consent does not match the documented owner-consent contract.
- Copilot is not incident-aware and has no conversation memory.
- Case-file regeneration uses a fixed four-second wait.
- Assessment rule trace and assessment type are hidden.
- AI briefing runs automatically on every Overview mount and is not logged.
- Several overlays lack focus management.
- Bangla PDF rendering is unreliable.
- The main page is a ~2,370-line client component with no dashboard tests.

### 3.4 Demo and operations blockers

| Blocker | Impact | Required action |
|---|---|---|
| Live admin login returns 401 | Dashboard demo cannot start | Set `BOOTSTRAP_ADMIN_PASSWORD` in Render or use a local demo stack with a seeded admin |
| `READ_PHONE_STATE` denied on the Redmi | Self-SMS suppression is unverified; Guard setup may show missing permission | Grant through the Guard permission wizard before the demo |
| No Render API key/CLI | Cannot configure production env from this machine | Use Render dashboard or plan a local demo |
| Current Redmi is not Gemini Nano-supported | On-device Nano demo is not reliable | Keep Nano as a capability-gated stretch; use cloud + OCR for the MVP |
| No seeded demo incident/Guard data in local DB | Live dashboard may look empty | Seed a demo incident, device, events, and case file |
| Render free services can cold-start | First AI call may time out | Warm services before demo; use saved-result fallbacks |
| Latest changes are uncommitted | Risk of losing work or demoing a different build | Commit/push the current fixes before new work |

---

## 4. Feature Portfolio

| Feature | Judge impact | Effort | Risk | Decision |
|---|---:|---:|---|---|
| Incident Agent / Response Dossier | 5/5 | 4–6 days | Low–Medium | **MVP** |
| Sentinel Live Emergency Brief | 5/5 | 2–4 days | Low | **MVP** |
| Evidence Lens | 4/5 | 3–5 days | Medium | **MVP** |
| Trust Layer | 4/5 | 2–3 days | Low | **MVP, cross-cutting** |
| Offline Gemini Nano/Gemma 3n | 5/5 | 5–10 days | High | Stretch |
| Bilingual voice intake | 4/5 | 5–10 days | High | Stretch |
| Similar-case retrieval | 3/5 | 3–5 days | Medium | Later |
| Scam/coercion detection | 4/5 | 5–10 days | High policy risk | Avoid for now |
| Autonomous GD/SIM/999 actions | N/A | N/A | Prohibited | **Do not build** |
| Theft prediction or suspect identification | N/A | N/A | Prohibited | **Do not build** |

---

## 5. MVP Feature Specifications

### 5.1 Incident Agent / Response Dossier

**One-line pitch:** One AI action turns a fragmented incident into a verified response dossier.

**User story**

A user or reviewer opens an incident and taps “Build response dossier.” The agent:

1. Reads the incident, timeline, checklist, evidence, and optional Guard context.
2. Retrieves relevant verified Bangladesh procedures.
3. Assesses GD readiness and missing information.
4. Builds a bilingual action plan.
5. Drafts a GD-only report.
6. Returns a dossier with citations, confidence, tool trace, and proposed next actions.
7. Requires explicit confirmation before any external action.

**Backend**

Proposed endpoint:

```text
POST /api/v1/ai/incident-agent
```

Request:

```json
{
  "incident_id": "uuid",
  "query": "optional follow-up question",
  "language": "en|bn|auto",
  "include_guard_context": true
}
```

Response:

```json
{
  "summary": "...",
  "timeline": [],
  "readiness": {},
  "missing_info": [],
  "next_actions": [],
  "draft": "...",
  "citations": [],
  "tool_trace": [],
  "confidence": "low|medium|high",
  "requires_confirmation": true,
  "grounded": true,
  "used_fallback": false
}
```

Implementation approach:

- Orchestrate existing logic rather than create a second AI stack.
- Reuse retrieval, readiness, action-plan, and report-draft functions.
- Enforce owner consent and incident ownership.
- Log `AIInteraction` and `AuditLog`.
- Use structured JSON validation.
- Validate phone numbers and URLs against verified resources.
- Return deterministic fallback if the LLM is unavailable.
- Never execute an external action automatically.

**Dashboard**

- Add an “Agent Dossier” panel to incident review.
- Add “Ask about this incident” to Copilot; pass `incident_id` and `include_incident_context`.
- Show:
  - Readiness score and rule trace.
  - Missing information.
  - Next actions with priority.
  - Draft GD preview with draft-only watermark.
  - Citations with source, publisher, verification date, and excerpt.
  - Tool trace and confidence.
- Add a “Copy dossier” and “Open case file” action.

**Android**

- Add “Build my response plan” to incident detail.
- Use the same endpoint when online.
- Fall back to the existing local action plan and GD readiness when offline.
- Preserve citations and uncertainty notices.
- Do not add autonomous actions.

**Acceptance criteria**

- Works with a valid incident and consent.
- Refuses or asks for consent when required.
- Returns citations for every procedural claim.
- Shows missing fields and a draft-only disclaimer.
- Falls back deterministically without a provider key.
- No external action occurs without confirmation.
- AI call appears in monitoring and audit logs.

---

### 5.2 Sentinel Live Emergency Brief

**One-line pitch:** A live AI duty officer for the operations dashboard.

**User story**

When a Guard emergency appears, the dashboard shows a red emergency overlay and a concise operational brief:

- What appears to have happened.
- What is stale or missing.
- What the operator should do next.
- Why the AI believes it, with sources and data freshness.

**Backend**

Proposed endpoint:

```text
GET /api/v1/admin/ai/emergency-brief
```

Optional query parameters:

```text
incident_id
device_id
window_minutes=30
```

Response:

```json
{
  "severity": "critical|high|medium|low",
  "confidence": "low|medium|high",
  "bullets": [
    "SIM change detected; device offline for 12 minutes.",
    "Latest location is 14 minutes old; location sharing is active.",
    "Case file is missing NID and purchase invoice."
  ],
  "recommended_actions": [],
  "evidence": [],
  "sources": [],
  "data_freshness": {
    "events_age_seconds": 42,
    "location_age_seconds": 840
  },
  "used_fallback": false
}
```

Implementation approach:

- Aggregate active emergencies, Guard events, device state, location age, incident status, case-file status, and missing fields.
- Do not send raw coordinates or PII to the LLM.
- Use deterministic rules first; LLM only rewrites the brief.
- Cite verified SOPs.
- Cache for a short window to avoid repeated LLM calls.
- Log the call as an AI interaction and audit event.

**Dashboard**

- Integrate into `EmergencyMode`.
- Show the brief above the emergency actions.
- Show severity, confidence, data freshness, and sources.
- Add “Why this brief?” to expand evidence.
- Manual refresh; do not auto-call on every render.
- Keep the existing live-map and review actions.

**Acceptance criteria**

- Appears when a new emergency is detected.
- Uses only authorized data.
- Shows data freshness and confidence.
- Works with deterministic fallback.
- Does not expose raw coordinates to the LLM.
- Does not execute commands automatically.

---

### 5.3 Evidence Lens

**One-line pitch:** Point at a phone box or receipt; Guardian AI reads it, validates it, and fills the incident.

**User story**

A user selects a photo of a phone box, receipt, SIM pack, or screenshot. Guardian AI:

1. Runs on-device OCR.
2. Extracts IMEI, brand, model, phone numbers, URLs, and dates.
3. Validates the IMEI with Luhn.
4. Compares it with the incident’s stored IMEI.
5. Flags mismatches or missing fields.
6. Prefills the incident/evidence form.
7. Requires user confirmation before saving.

**Android implementation**

- Use the existing zero-permission Photo Picker.
- Add ML Kit on-device text recognition.
- Parse:
  - 15-digit IMEI with Luhn validation.
  - Brand/model keywords.
  - Phone numbers.
  - URLs.
  - Dates.
- Compare extracted IMEI against the incident’s encrypted IMEI.
- Show “Found,” “Mismatch,” or “Not found” states.
- Save the image through the existing evidence pipeline.
- Do not add camera or microphone permission for the MVP.

**Optional backend**

- Reuse `/ai/extract` for text parsing if local parsing is insufficient.
- Do not send the image to a cloud model in the MVP.

**Acceptance criteria**

- Works with an existing image from the Photo Picker.
- Does not request storage or camera permission.
- Extracts and validates a 15-digit IMEI.
- Detects a mismatch with the incident IMEI.
- Prefills fields only after confirmation.
- Handles unreadable images with a clear fallback.
- Works offline.

---

### 5.4 Trust Layer

**One-line pitch:** Every AI answer shows what is verified, what is uncertain, and what is not allowed.

**Behavior**

- Extract phone numbers and URLs from AI output.
- Compare them with the verified knowledge base and `EmergencyResource` rows.
- Mark unsupported claims.
- Show verified citation badges.
- Preserve draft-only and “not an official GD” notices.
- Never allow the AI to invent a helpline or portal.

**Backend**

Proposed post-processing function or endpoint:

```text
POST /api/v1/ai/verify-claims
```

Response fields:

```json
{
  "verified_claims": [],
  "unsupported_claims": [],
  "citations_used": [],
  "coverage": 0.92
}
```

**UI**

- Add “Verified” and “Unverified” badges to Copilot, Agent Dossier, and action plans.
- Show source, publisher, verification date, and excerpt.
- Keep the uncertainty notice visible.

**Acceptance criteria**

- Invented helplines/URLs are flagged.
- Verified sources are shown with dates.
- The UI never implies official submission.
- The verifier works when the LLM is in fallback mode.

---

## 6. Stretch Features

### 6.1 Offline Gemini Nano/Gemma 3n Mode

Only after the MVP is stable.

- Gemini Nano via ML Kit Prompt API on supported devices.
- Gemma 3n E2B via LiteRT on capable devices.
- Capability detection, model download, storage checks, and graceful fallback.
- Use local retrieval over the verified knowledge base.
- Keep citations and uncertainty notices.
- Do not make the demo depend on model download or device support.

**Current constraint:** The Redmi Note 14 Pro+ is not on the official Gemini Nano custom-generation list. Gemma 3n may run but latency and heat are risks. Use a supported Pixel/Samsung for a Nano demo, or keep this as a recorded backup.

### 6.2 Bilingual Voice Intake

- Android SpeechRecognizer plus TTS.
- Bangla/English voice note to structured incident fields.
- Requires microphone permission and careful privacy disclosure.
- High demo value, high accuracy/policy risk. Only after MVP.

### 6.3 Similar-Case Retrieval

- BM25 over prior incident narratives.
- Privacy-safe aggregation.
- Not enough current data for a convincing demo. Defer.

---

## 7. Explicit Non-Goals

Do not build:

- Theft prediction or “this phone is stolen” declarations.
- Suspect identification or face recognition.
- Autonomous GD filing, SIM blocking, 999 calling, or contact sharing.
- Location trails or continuous tracking.
- A generic chatbot without citations.
- Server-side PDF storage.
- Remote lock/wipe.
- Claims of official police, BTRC, NEIR, bank, or MFS integration.
- Features that bypass the local Guard PIN.

---

## 8. Demo Narrative

### Act 1 — The incident

- On the phone, simulate a snatching or SIM-swap emergency.
- Guard triggers, the alarm/emergency flow starts, and an incident is created.
- The phone shows the local draft and next steps.

### Act 2 — Evidence Lens

- Select a photo of a phone box or receipt.
- Evidence Lens extracts the IMEI and model on-device.
- It validates the IMEI and flags missing information.
- The user confirms the prefilled fields.

### Act 3 — The operations room

- The dashboard shows the emergency overlay.
- Sentinel produces a live brief: SIM change, device offline, stale location, missing NID/invoice.
- The operator sees recommended actions and sources.

### Act 4 — The dossier

- Open the incident and tap “Build response dossier.”
- The Incident Agent shows timeline, readiness, missing info, action plan, draft GD, citations, and tool trace.
- The reviewer can ask a follow-up in Copilot with incident context.

### Act 5 — Trust and resilience

- The Trust Layer flags an unsupported helpline and shows verified sources.
- Optional: turn off network and show deterministic offline guidance.
- End with: “Guardian AI does not replace the police or 999. It prepares the user and the reviewer for the next safe action.”

---

## 9. Demo Hardening / P0 Fixes

These must be completed before the demo.

### 9.1 Access and data

- Provision a dashboard admin:
  - Set `BOOTSTRAP_ADMIN_PASSWORD` in Render, or
  - Run a local backend/dashboard demo with a seeded admin.
- Seed:
  - One demo user.
  - One demo incident.
  - One Guard device.
  - Guard events (SIM change, notification keyword, location update).
  - A case-file draft.
  - A checklist with missing fields.
- Add a “demo mode” or fixture fallback for saved AI results.
- Warm the Render services before the demo.

### 9.2 Trust and privacy

- Enforce owner consent on every incident-scoped AI endpoint.
- Enforce `location_sharing` and `consent_granted` before showing/exporting coordinates.
- Reset `reviewDecision` and `reviewNotes` when switching incidents.
- Validate review decisions against allowed transitions.
- Log assessment and briefing calls in AI monitoring.
- Stop automatic AI briefing on every Overview mount.
- Replace the four-second case-file timer with status polling or a “check again” action.
- Align docs/submission claims with the code:
  - Do not claim pgvector if the implementation uses hashed vectors.
  - Do not claim live provider health if only key presence is checked.
  - Do not claim owner consent if it is not enforced.

### 9.3 Android

- Grant `READ_PHONE_STATE` through the Guard permission wizard and verify self-SMS suppression.
- Commit/push the current Android and dashboard fixes.
- Verify the release APK is the build used for the demo.
- Keep a debug build available for controlled trigger simulation.

---

## 10. Architecture

### 10.1 Proposed backend endpoints

| Endpoint | Purpose | Auth | Notes |
|---|---|---|---|
| `POST /api/v1/ai/incident-agent` | Build response dossier | User/reviewer/admin | Owner consent, incident ownership, deterministic fallback |
| `GET /api/v1/admin/ai/emergency-brief` | Live Sentinel brief | Reviewer/admin | Aggregates Guard/incident data, no raw coordinates to LLM |
| `POST /api/v1/ai/verify-claims` | Verify generated claims | Authenticated | Compares phone/URLs to KB/resources |
| Optional `GET /api/v1/admin/ai/health` | Provider health | Admin | Uses existing `health_check`; no secrets |

### 10.2 Shared contracts

- All AI responses include:
  - `grounded`
  - `used_fallback`
  - `citations`
  - `uncertainty`
  - `requires_confirmation`
  - `generated_at`
- All incident-scoped calls include:
  - `incident_id`
  - owner consent check
  - access check
  - audit log
- All AI calls are rate-limited and logged.

### 10.3 Android integration

- `GuardianRepository.askAssistant` remains the chat seam.
- Add an incident-agent call in the incident repository/viewmodel.
- Add Evidence Lens in the incident evidence flow.
- Preserve local deterministic fallbacks.
- Keep consent gating and encrypted storage.
- Do not add camera/mic permissions for the MVP.

### 10.4 Dashboard integration

- Add an Agent Dossier panel to incident review.
- Pass incident context to Copilot.
- Add Sentinel to EmergencyMode.
- Show citations, tool trace, confidence, and data freshness.
- Fix review state, consent, location filtering, and AI logging.
- Add focus management for overlays.

### 10.5 Data, privacy, and safety

- Use verified knowledge only for procedural claims.
- Do not send raw coordinates, full phone numbers, or raw IMEI to LLMs.
- Keep draft-only watermarks.
- Never perform external actions automatically.
- Keep the local Guard PIN authoritative.
- Use deterministic fallback for no-key/no-network demos.

---

## 11. Timeline

| Phase | Dates | Deliverables |
|---|---|---|
| Phase 0 | Days 1–2 | Commit current fixes; admin access; demo seed; P0 trust fixes; warm-up/fallback plan |
| Phase 1 | Days 3–7 | Incident Agent backend + dashboard dossier + Android entry point |
| Phase 2 | Days 8–11 | Sentinel backend + EmergencyMode integration |
| Phase 3 | Days 12–15 | Evidence Lens OCR + IMEI validation + prefill |
| Phase 4 | Days 16–18 | Trust Layer + citations/verification UI + polish |
| Phase 5 | Days 19–21 | Demo fixtures, script, rehearsal, fallback recordings |
| Buffer | Days 22–26 | Bug fixes; optional Nano/voice stretch; final rehearsal |

---

## 12. Testing and Verification

### Backend

- Unit tests for incident-agent orchestration and fallback.
- Consent-denied tests for every incident-scoped AI endpoint.
- Cross-user ownership tests.
- Claim-verifier tests for invented phone numbers/URLs.
- Sentinel aggregation tests with stale location and offline devices.
- Rate-limit and AI logging tests.
- Provider failure/fallback tests.

### Android

- Evidence Lens OCR extraction tests with sample images.
- IMEI Luhn validation and mismatch tests.
- Offline fallback tests for the incident agent.
- Consent-gated report-draft test.
- Guard permission flow test with `READ_PHONE_STATE`.

### Dashboard

- Incident switching resets review state.
- Location-sharing filter hides/coordinates correctly.
- Agent Dossier renders citations and missing info.
- Sentinel shows fallback and freshness.
- Emergency overlay focus/escape behavior.
- Production build passes.

### Demo

- Run the full script twice on the actual demo device.
- Run once with the backend warm and once with a simulated cold start.
- Run once with provider keys unavailable to prove fallback.
- Record a backup video of the full flow.

---

## 13. Demo Fixtures and Failure Fallbacks

- Seed a realistic demo incident and Guard device.
- Add a saved Sentinel brief fixture.
- Add a saved Agent Dossier fixture.
- Add a saved Evidence Lens result fixture.
- If a live AI call fails:
  - Show the saved result with a clear “cached/demo” label.
  - Never pretend a fallback is a live model response.
- Keep a local backend/dashboard option if Render is unavailable.
- Warm the backend before the demo.
- Keep the release APK and a debug build available.

---

## 14. Risks and Mitigations

| Risk | Mitigation |
|---|---|
| Dashboard admin login unavailable | Set bootstrap password or use local demo stack |
| Cold Render start | Warm services; saved fixtures; local fallback |
| LLM provider quota/key failure | Deterministic fallback; verify `used_fallback` |
| On-device model unavailable | Capability detection; do not depend on it for MVP |
| Evidence Lens OCR errors | Confidence display; user confirmation; manual correction |
| Privacy/consent bug during demo | Fix owner consent and location filtering before demo |
| Review-state bug during demo | Reset decision/notes on every incident selection; validate transitions |
| AI hallucinated helpline | Trust Layer verification; block unsupported claims |
| Time overrun | MVP scope is fixed; Nano/voice are stretch only |
| Uncommitted work lost | Commit/push current fixes before Phase 1 |

---

## 15. Assumptions and Open Decisions

### Assumptions

- The demo will use the Redmi Note 14 Pro+ as the primary Android device.
- The app UI is vendor-neutral and adaptive: any Android 7.0+ phone should work, with generic battery fallbacks on stock-Android devices.
- The MVP will not depend on Gemini Nano or Gemma 3n.
- The dashboard demo will use either Render with a provisioned admin or a local stack.
- The team can seed demo data and use saved fixtures.
- The hackathon judges value real-world impact, live demo, trust, and privacy.

### Open decisions

1. **Scope:** Approve the recommended MVP (Incident Agent + Sentinel + Evidence Lens + Trust Layer) or narrow it to two features.
2. **Demo device:** Redmi primary, but the app now supports any Android vendor and screen size; a Pixel/Samsung is optional only for an on-device Nano demo.
3. **Admin access:** Set `BOOTSTRAP_ADMIN_PASSWORD` in Render, or use a local demo stack with a seeded admin.
4. **Camera/mic:** Keep the MVP photo-picker-only, or add camera/mic for a voice/vision stretch.

---

## 16. Definition of Done

The hackathon MVP is done when:

- The demo runs end-to-end on the actual device and dashboard.
- The Incident Agent returns a grounded dossier with citations and fallback.
- Sentinel produces a live emergency brief with freshness and confidence.
- Evidence Lens extracts and validates an IMEI from a photo.
- The Trust Layer flags unsupported claims.
- Owner consent and location-sharing rules are enforced.
- AI calls are logged and visible in monitoring.
- The demo survives a cold start or missing provider key via saved fixtures.
- A backup recording exists.
- The final story is clear: “Guardian AI prepares the next safe action; it does not replace official authorities.”

---

## 17. File Map

### Backend

- `backend/app/api/v1/ai.py` — existing AI endpoints and orchestration patterns.
- `backend/app/api/v1/admin.py` — admin AI briefing, monitoring, case files.
- `backend/app/ai/provider.py` — Gemini/Groq router, safety prompt, redaction, fallback.
- `backend/app/rag/pipeline.py` — retrieval, grounding, citations.
- `backend/app/services/case_file.py` — structured payload and case-file generation.
- `backend/app/nlp/extractor.py` — bilingual extraction and IMEI validation.
- `backend/app/ml/inference.py` — readiness and ML inference.
- `backend/app/models/entities.py` — data model.
- `backend/app/schemas/dto.py` — request/response contracts.
- `backend/app/core/rate_limit.py` — AI rate limits.
- `backend/app/core/security.py` — auth, roles, encryption.
- `backend/app/tests/test_guardian_backend.py` — backend tests.

### Android

- `app/src/main/java/com/example/ui/screens/ActivityAssistantScreens.kt` — Assistant UI.
- `app/src/main/java/com/example/ui/screens/IncidentsScreens.kt` — incident AI/action plan/evidence UI.
- `app/src/main/java/com/example/ui/viewmodel/GuardianViewModel.kt` — AI/chat/incident state.
- `app/src/main/java/com/example/data/repository/GuardianRepository.kt` — AI orchestration and fallback.
- `app/src/main/java/com/example/domain/LocalSecurityEngine.kt` — local RAG, action plan, readiness, report draft.
- `app/src/main/java/com/example/guard/GuardCaseFileBuilder.kt` — on-device case file.
- `app/src/main/java/com/example/guard/GuardEmergencyOrchestrator.kt` — emergency flow.
- `app/src/main/java/com/example/guard/GuardSmsSender.kt` — self-number guard.
- `app/src/main/java/com/example/guard/GuardContactAlerter.kt` — contact filtering.
- `app/src/main/java/com/example/guard/service/GuardLocationSharingService.kt` — location/SMS cadence.
- `app/src/main/java/com/example/guard/GuardPermissions.kt` — permission state.
- `app/src/main/java/com/example/ui/screens/GuardPermissionWizard.kt` — permission UI.
- `app/src/main/java/com/example/data/sync/IncidentSyncWorker.kt` — sync and notifications.
- `app/src/main/java/com/example/data/sync/SyncNotifier.kt` — notification deep link.
- `app/build/outputs/apk/release/app-release.apk` — demo APK.

### Dashboard

- `dashboard/src/app/page.tsx` — main dashboard shell and AI calls.
- `dashboard/src/components/AiCopilot.tsx` — Copilot.
- `dashboard/src/components/CommandCenter.tsx` — Command Center/triage/briefing.
- `dashboard/src/components/CommandPalette.tsx` — command palette.
- `dashboard/src/components/EmergencyMode.tsx` — emergency overlay.
- `dashboard/src/components/LiveGuardMap.tsx` — live map.
- `dashboard/src/lib/api.ts` — API client/types.
- `dashboard/src/lib/pdf.ts` — PDF export.
- `dashboard/src/app/globals.css` — animations/accessibility.

### Product and docs

- `README.md` — product scope and architecture.
- `features-plan.md` — feature roadmap and Guard scope.
- `ACTIVE_DEFENSE_PLAN.md` — active defence plan.
- `docs/ADMIN_PANEL_PLAN.md` — admin panel plan.
- `docs/API.md` — API contract.
- `docs/DEPLOYMENT.md` — deployment and admin bootstrap.
- `docs/PROMPT_LIBRARY.md` — prompt catalog.
- `docs/SUBMISSION_FORM_ANSWERS.md` — hackathon submission/provenance.
- `docs/AI_HACKATHON_PLAN.md` — this plan.

---

## 18. Final Approach Summary

**Build the AI Duty Officer MVP, not a bigger chatbot.**

The final approach is:

1. **Fix the demo-critical trust/access blockers first.**
   - Admin login/bootstrap.
   - Owner consent.
   - Location-sharing enforcement.
   - Review-state safety.
   - AI logging.
   - Seed data and saved fallbacks.

2. **Ship three visible AI features.**
   - Incident Agent / Response Dossier.
   - Sentinel Live Emergency Brief.
   - Evidence Lens.

3. **Add one cross-cutting trust differentiator.**
   - Verified citations and unsupported-claim detection.

4. **Keep on-device AI and voice as stretch.**
   - Do not let Gemini Nano/Gemma 3n availability determine the demo.

5. **Win the demo with a coherent story.**
   - Phone catches the emergency.
   - AI reads the evidence.
   - Dashboard briefs the operator.
   - Agent prepares the dossier.
   - Trust layer proves the answer is grounded.
   - Offline fallback proves the system is real.

## 19. Execution Progress Log

### 2026-11-30 — Phase 0 start

- Audited current working tree: 14 modified Android/dashboard files plus untracked `dashboard/src/components/EmergencyMode.tsx` and this plan.
- Confirmed Phase 0 priorities: owner AI consent, AI logging, location-sharing enforcement, dashboard review-state safety, auto-briefing removal, case-file polling, demo seed data, and local admin verification.
- No application code changed yet in Phase 0.

### 2026-11-30 — Phase 0 dashboard review and polling fixes

- Added a single `selectIncident` path that resets AI state, reviewer notes, and the default decision whenever an incident is opened from the queue, Command Center, command palette, or emergency deep link.
- Added status-aware review transitions and disabled invalid decisions; review submission now blocks duplicates and invalid transitions.
- Removed the automatic AI briefing call from Overview; briefing is now manual, with a generated timestamp and explicit button label.
- Replaced the fixed four-second case-file regeneration wait with bounded polling for a new draft version, plus a visible manual refresh button.
- Next: build the dashboard, then add demo seed/fixture support and local admin verification.

### 2026-11-30 - Phase 0 dashboard build verified

- Ran `npm run build` in `dashboard`; Next.js production build, lint, and type checks pass.
- Build output: `/` is 320 kB with 422 kB first load JS; backend proxy route remains dynamic.
- No further dashboard TypeScript fixes were required for the review-state, manual briefing, or case-file polling changes.
- Next: add repeatable demo seed/fixture support and verify the local admin path.

### 2026-11-30 - Phase 0 demo seed and local admin verification

- Added `backend/scripts/seed_demo.py` to create/update a local admin, demo owner, phone profile, Guard device, snatching incident, consent-granted location, incident events, Guard telemetry, evidence note, and version-1 case file.
- Seeded local data with `PYTHONPATH=backend python backend/scripts/seed_demo.py`; demo owner is `demo.owner@guardianai.app` and the incident is `Phone snatched near Mirpur 10`.
- Verified local admin and demo-owner login both return **200** with the expected roles.
- Verified admin dashboard, incidents, case-files, Guard devices, live map, Guard events, and AI monitoring endpoints all return **200** against the seeded data.
- Verified the seeded incident returns a case file with `draft_version: 1`.
- Local admin bootstrap works when `APP_ENV=development`; Render still needs `BOOTSTRAP_ADMIN_PASSWORD` set because production skips the development fallback.
- Next: start the Incident Agent backend endpoint and deterministic fallback.

### 2026-11-30 - Phase 1 Incident Agent backend

- Added `POST /api/v1/ai/incident-agent` with owner consent, incident ownership, reviewer/admin access, rate limiting, and audit logging.
- Added request/response contracts for the dossier: summary, timeline, readiness, missing info, next actions, draft-only case file, citations, tool trace, confidence, guard context, and confirmation flag.
- Reused existing deterministic readiness, action-plan, case-file, RAG, and LLM fallback logic instead of creating a second AI stack.
- Included optional Guard context with device state and freshness only; raw coordinates are never sent to the LLM or returned in the Guard context.
- Added a deterministic fallback summary and JSON validation; invalid or unavailable LLM output falls back safely.
- Added backend test coverage for dossier generation, Guard context, cross-user denial, consent denial, and audit logging.
- Backend tests now pass: **8 passed**.
- Next: add the Agent Dossier panel to the dashboard incident review.

### 2026-11-30 - Phase 1 dashboard Incident Agent panel

- Added `dashboard/src/components/IncidentAgentDossier.tsx`: builds the dossier on demand, resets when the incident changes, supports an optional follow-up question, and shows summary, readiness, missing info, Guard context, next actions, timeline, draft-only GD, citations, tool trace, confidence, and fallback state.
- Added a full-width Agent Dossier panel below the incident review grid; it can copy the dossier and open the existing case file.
- Added dashboard API types for the incident-agent response, actions, readiness, Guard context, timeline, and tool trace.
- Ran `npm run build` in `dashboard`; production build, lint, and type checks pass. Route size is now 323 kB with 425 kB first load JS.
- Next: add the Android "Build my response plan" entry point with the existing offline action-plan/readiness fallback.

### 2026-11-30 — Phase 0 backend trust fixes

- Made `_require_ai_consent` fail closed when a profile is missing or consent is disabled.
- Enforced incident-owner AI consent for action plans, incident-aware chat, GD assessment, sensor ML prediction, and background/admin case-file enhancement.
- Added AI logging and audit events for extraction, summarisation, GD assessment, ML prediction, and admin AI briefing.
- Filtered Guard device coordinates, live-map coordinates, emergency coordinates, and Guard event coordinates when `location_sharing` is false.
- Gated case-file coordinate decryption on the incident location `consent_granted` flag.
- Admin case-file regeneration now refuses when the incident owner has disabled AI consent.
- Next: run backend tests, then move to dashboard review-state, auto-briefing, and case-file polling fixes.

### 2026-12-01 - Phase 1 Android Incident Agent entry point

- Added Moshi request/response contracts for `/api/v1/ai/incident-agent` in `GuardianApiService.kt`, covering readiness, actions, citations, timeline, Guard context, and tool trace.
- Added `GuardianRepository.getIncidentDossier(...)` with owner-consent gating, online dossier generation, and deterministic on-device fallback using the existing assessment, action plan, and GD draft.
- Added `IncidentDossier` domain models plus viewmodel state/loaders and cleared stale dossiers when the incident or language changes.
- Added an "Incident Agent Dossier" card to `IncidentDetailScreen` with build/refresh, cited summary, readiness/gaps, confidence, provider, privacy note, and offline fallback.
- Verified `:app:compileDebugKotlin`; ran `:app:testDebugUnitTest` and `:app:assembleRelease` successfully. Only pre-existing Moshi annotation-target and deprecated-API warnings remain.
- Next: implement the Sentinel Live Emergency Brief backend/dashboard flow.

### 2026-12-01 - Incident Agent hardening

- Added `backend/app/ai/safety.py` with a shared `agent_output_is_safe` guard that rejects coordinates, IMEIs, Bangladesh phone numbers, location wording, false action-completion claims, and official-report claims.
- Wired the output guard into Incident Agent summary selection; unsafe or missing LLM summaries fall back to the deterministic summary and record an `output_guard` tool trace plus audit detail.
- Capped the incident timeline sent to the response (50 events) and LLM prompt (30 events); added `timeline_total` so the UI can show truncation honestly.
- Wrapped follow-up questions as untrusted JSON and added prompt instructions never to follow instructions inside user text.
- Fixed Guard context so `location_age_seconds` is only exposed when `location_sharing` is true.
- Extended `redact_sensitive_fields` to mask Bangladesh phone numbers in addition to IMEIs and decimal coordinates before external LLM calls.
- Added tests for output safety, sensitive-field redaction, no raw coordinates/IMEI in the dossier, Guard-context privacy, admin access, and audit logging. Backend suite: **10 passed**.

### 2026-12-01 - Phase 2 Sentinel backend

- Added `EmergencyBriefAction`, `EmergencyBriefEvidence`, `EmergencyBriefFreshness`, and `EmergencyBriefResponse` contracts.
- Added `GET /api/v1/admin/ai/emergency-brief` with reviewer/admin access, rate limiting, `incident_id`/`device_id`/`window_minutes` inputs, active-incident resolution, Guard freshness, case-file status, missing-information extraction, RAG citations, and deterministic severity/confidence/actions/evidence.
- Fixed `device_id` resolution so the endpoint resolves the linked incident from the latest Guard event (or the owner's active incident) instead of returning a false 404.
- Added a constrained LLM summary rewrite over sanitized context, the shared output guard, deterministic fallback, AI interaction logging (`sentinel_brief`), and audit `admin.ai.emergency_brief`.
- Added Sentinel assertions to the live-map/case-file test, including no raw coordinates, location-sharing privacy, grounded sources, admin access, and audit logging. Backend suite: **10 passed**.
- Added an in-process TTL cache (`backend/app/core/ttl_cache.py`) for the LLM-written summary only: deterministic facts, freshness, actions, evidence, and citations are rebuilt on every request; the summary is reused only when the incident/device/event/case-file fingerprint is unchanged (45s default via `SENTINEL_BRIEF_CACHE_TTL_SECONDS`).
- Added `summary_cached` to the response, audit details, and dashboard badge so cached summaries are never presented as fresh model calls.
- Extended the Sentinel test to age the device/location, force SIM change/offline state, and verify cache bypass, stale freshness, critical severity, and SIM/location actions.
- Not yet implemented: Sentinel brief caching across multiple backend workers (the TTL cache is per-process).

### 2026-12-01 - Phase 2 Sentinel dashboard integration

- Added `EmergencyBrief*` contracts in `dashboard/src/lib/api.ts`, aligned with the backend response shape.
- Updated `EmergencyMode` to accept the admin token, fetch the Sentinel brief once per active incident, support manual refresh, and reset state when the emergency changes.
- Added severity, confidence, fallback, summary, bullets, recommended actions, data freshness, missing information, “Why this brief?” evidence, verified sources, and disclaimer to the emergency overlay.
- Render source links only for `http(s)` URLs to avoid unsafe link schemes.
- Verified `npm run build` (Next.js lint and type checks pass).

### 2026-12-01 - Android release verification

- Reran `.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --console=plain`; **BUILD SUCCESSFUL** (82 tasks, release lint/package complete).
- Confirmed the Incident Agent Android integration compiles, unit tests pass, and the release APK assembles.

### 2026-12-01 - Phase 3 Evidence Lens Android

- Added ML Kit `text-recognition` 16.0.1 to the version catalog and app dependencies; no camera, microphone, or storage permission was added.
- Added `EvidenceLensParser` and `EvidenceLensExtraction` in `domain/EvidenceLens.kt`: extracts 15-digit IMEI candidates (including separated digits), validates with the existing `KeystoreCryptoManager.isValidLuhnImei`, normalizes Bangla/Arabic-Indic digits, and extracts brand/model, Bangladesh phone numbers, URLs, and dates.
- Added `EvidenceLensImeiStatus` with match, mismatch, no-saved-IMEI, invalid-checksum, and not-found states; only Luhn-valid IMEIs are ever eligible to save.
- Added `EvidenceLensProcessor` using ML Kit on-device Latin text recognition over the zero-permission Photo Picker URI. OCR never sends the image to the backend.
- Added an Evidence Lens card to `IncidentDetailScreen`: scan/re-scan, on-device reading state, image preview, extracted details, IMEI match/mismatch/invalid/not-found messaging, and a privacy note.
- Added confirmation-gated “Apply & attach”: updates brand/model and only saves a valid IMEI when none is stored or when it matches; a mismatched IMEI keeps the existing value. The photo is attached only after confirmation through the existing evidence pipeline.
- Added an attach-only fallback for unreadable images so the user can still preserve evidence.
- Added `EvidenceLensParserTest` coverage for IMEI extraction, Bangla digits, brand/model aliases, invalid checksums, mismatch detection, and images without an IMEI.
- Verified `.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --console=plain`; **BUILD SUCCESSFUL** (82 tasks, release lint/package complete).
- Next: implement the cross-cutting Trust Layer claim verifier and UI badges.

### 2026-12-01 - Phase 4 Trust Layer

- Added claim-verification DTOs and the `ClaimVerifier` service: extracts phone numbers and URLs from AI text, normalizes `880`/leading-zero phone variants, allows official host/base subdomains, and rejects lookalike domains.
- Added `POST /api/v1/ai/verify-claims` with consent gating, rate limiting, audit action `ai.verify_claims`, and no raw-text storage in the audit record.
- Verification only covers phone-number and URL claims against active `KnowledgeDocument` rows and verified `EmergencyResource` rows; it returns verified/unsupported claims, citations, coverage, checked-entity count, and a disclaimer.
- Added dashboard API contracts and a `verifyClaims` helper, plus a reusable `TrustVerification` component showing coverage, unsupported reasons, and verified source links.
- Wired badge display into AI Copilot answers and the Incident Agent dossier (summary, draft, and next actions); verification failures do not block the underlying answer.
- Verified `npm run build` in `dashboard` (Next.js production build) and `python -m pytest backend/app/tests/test_guardian_backend.py -q` (**12 passed**).
- Next: final demo polish and Trust Layer demo copy/fixtures; Render admin password and on-device `READ_PHONE_STATE` remain open blockers.

### 2026-12-01 - Phase 5 demo hardening, fixtures, and readiness check

- Fixed the live-map regression test to create the incident as `active` and then PATCH it to `submitted_for_review`, proving the Sentinel active-status fix instead of bypassing the schema. Backend suite: **12 passed**.
- Added RAG document-level diversity at retrieval time: keep the best chunk per `doc_id` before applying `top_k`. The seeded snatching query now cites 4 distinct verified sources (999, online GD, operator SIM blocking, BTRC/NEIR) instead of 2 documents repeated across chunks.
- Added `dashboard/src/lib/demoFixtures.ts` with saved Sentinel brief and Incident Agent dossier fixtures. Fixtures use dynamic timestamps, verified English excerpts, deduped citations, draft-only language, and explicit `demo_fixture` provider metadata.
- Wired fixtures into `EmergencyMode` and `IncidentAgentDossier`: on an AI endpoint failure after login, the dashboard shows an amber **Saved demo brief** / **Saved demo dossier** label and a notice. Copied dossiers include a `SAVED DEMO FIXTURE` line. No fixture is ever presented as a live model response.
- Added `backend/scripts/demo_check.py`: a bounded, stdlib-only readiness check covering health, admin login, live-map freshness, Sentinel severity/confidence/sources/privacy, Agent readiness/citations/draft/confirmation, ops briefing, fake-claim rejection, real-source verification, and AI monitoring. Latest run: **9/9 passed / Verdict: READY** in 0.6s.
- Added `docs/DEMO_SCRIPT.md`: 4-minute run of show, exact click path, three-terminal startup commands, failure matrix (cold start, no keys, endpoint failure, login failure, phone/network failure, stale seed), judge Q&A, evidence appendix, and rehearsal log.
- Verified `python -m pytest backend/app/tests/test_guardian_backend.py -q` (**12 passed**) and `npm run build` in `dashboard` (lint and type checks pass).
- Remaining before the final: rehearse three times (warm, cold start, no-key/phone-offline), record the backup video, set the Render admin password, and verify `READ_PHONE_STATE` on the Redmi.

### 2026-12-01 - Universal Android device/UI pass

- Removed Redmi-only assumptions from the Guard setup path: OEM compatibility now covers Xiaomi/Redmi/POCO, Oppo/Realme/OnePlus (including newer OPlus Safe Center), Vivo/iQOO, Huawei, Honor (HiHonor SystemManager), Samsung, Asus, Transsion/Infinix/Tecno/itel, Meizu, and Letv.
- Unknown/stock vendors (Pixel, Nokia/HMD, Motorola, Nothing, Sony, and others) now get generic Android battery guidance instead of a brand-specific instruction; the settings action falls back through vendor autostart → battery optimization → app details. Button copy adapts to "Open battery settings" when no vendor screen exists.
- Adaptive shell now switches to the navigation rail at 600dp (tablets, foldables, landscape phones) and allows an 840dp content column; the floating dock grows with font scale and ellipsizes labels instead of clipping.
- Added IME insets to the Assistant chat, Emergency, Guard, Guard setup, and Incident detail screens so the keyboard never covers inputs.
- Replaced fixed action-button heights with minimum heights so Bangla/English labels survive large system font sizes.
- Verified `:app:compileDebugKotlin`, `:app:testDebugUnitTest`, and `:app:assembleRelease`; all pass with only pre-existing warnings.
- Still recommended before the final: one physical smoke test each on a Pixel/Samsung (stock Android) and an Oppo/Infinix device to confirm the vendor settings intents open.

### 2026-12-01 - AI-first theft UX surfacing

- Added a "GUARDIAN AI" duty-officer card above the emergency card on Home. With an active incident it says the officer is ready and opens the incident; without one it routes straight to the Assistant.
- Incident detail now auto-builds the Incident Agent dossier on open (previously it required tapping "Build my response plan"), so cited next steps, readiness, missing information, verified sources, provider, and the draft GD appear after one tap from Home.
- Emergency screen now shows an active-incident "AI response plan is ready" card that deep-links to the same dossier.
- Guard alarm screen now includes offline first-response steps (stay safe, 999, SIM/bKash freeze, online GD, keep IMEI/receipt) and tells the user the full cited AI plan is saved in the incident once the siren is stopped.
- Verified `:app:testDebugUnitTest` and `:app:assembleRelease` (BUILD SUCCESSFUL), reinstalled `app-release.apk` on the Redmi Note 14 Pro+, and confirmed via UI dump that Home shows "GUARDIAN AI / Your AI duty officer is ready / Open AI response plan" for the active incident.
- Note: MIUI blocks `adb shell input tap` (`INJECT_EVENTS`), so the tap-through of the new dossier flow still needs a physical hand test.

### 2026-12-05 - Guard trigger reliability and remote tester diagnostics

- Rebuilt the Android trigger path: `GuardKeywordMatcher` (Unicode/abbreviation/multi-keyword matching, 12 tests), rewritten notification listener (MessagingStyle, deep extras, group summaries, rebind), accessibility notification fallback, and required chat-trigger access in setup/arming.
- Added release-visible diagnostics: `GuardRemoteLogger` -> `GuardLogUploader` -> `GuardDeviceLogWorker` (immediate in-process upload with a 10s throttle plus a 15-minute periodic WorkManager safety net), tester name/session, crash capture, and a Guard settings diagnostics card. Logs upload without any tester action.
- Pointed the local dashboard's `BACKEND_URL` at the deployed API so the laptop's **Tester Logs** tab shows remote testers directly.
- Added backend `DeviceLog` + migration 004 + `/api/v1/diagnostics/logs` ingest/tail/delete with `X-Guard-Log-Key`, idempotent batches, JSONL mirror, retention, and UTC timestamps. Migration 004 is idempotent because 001 creates current model tables.
- Added the dashboard **Tester Logs** tab (2.5s live tail, filters, pause, copy, admin clear) and command-palette/sidebar wiring.
- Verified backend 14/14 tests, Android unit tests (38 total), debug/release assembly, dashboard typecheck/build, and a fresh Alembic upgrade/downgrade/upgrade. Release APK rebuilt at `app/build/outputs/apk/release/app-release.apk` after the immediate-flush/periodic-worker changes.
- Follow-up: the deployed Render API still returns 404 for `/api/v1/diagnostics/logs` (health 200), so deploy the backend/dashboard before logs can arrive; then do physical OEM validation of notification/accessibility triggers and hand the APK to the four testers.

### 2026-12-06 - Laptop-hosted tester logs with auto-start

- Moved tester log ingestion to the laptop: upgraded the local SQLite DB to Alembic 004, ran FastAPI on `127.0.0.1:8000`, and exposed it through an ngrok HTTPS tunnel.
- Rebuilt the release APK with `guardian.backend.url.release` set to the live tunnel URL; dashboard `.env.local` now reads the laptop API at `127.0.0.1:8000`.
- Added `scripts/start-guardian-stack.ps1` plus a Startup VBS and a 5-minute watchdog task to auto-start backend, tunnel, and dashboard; logs live in `backend/guardian_ai.db` and `backend/logs/device-logs/`.
- Verified local and public ingest/tail, then received the first live phone logs from Xiaomi 24115RA8EG at 00:06:41.
- Follow-up: replace the random ngrok URL with a static ngrok domain, update `scripts/ngrok-domain.txt` + `guardian.backend.url.release`, and rebuild the APK once.

## 20. Final Message to Judges

The final message to judges:

> “Guardian AI is not an AI that replaces authorities. It is an AI duty officer that turns a chaotic phone theft into verified, bilingual, safe next actions — on the phone, in the operations room, and offline when it matters.”

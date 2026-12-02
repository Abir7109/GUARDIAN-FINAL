# Guardian AI - 4-Minute Demo Script

**Final message:** "Guardian AI is not an AI that replaces authorities. It is an AI duty officer that turns a chaotic phone theft into verified, bilingual, safe next actions - on the phone, in the operations room, and offline when it matters."

**Demo story:** A phone is snatched near Mirpur 10. Guard catches the SIM change and emergency trigger. The dashboard Sentinel briefs the operator, the Incident Agent prepares an 85/100 response dossier with citations, and the Trust Layer proves every helpline and URL before anyone acts. Nothing is filed automatically.

---

## 1. Demo Assets

| Item | Value |
|---|---|
| Dashboard | `http://localhost:3000` (dev auto-login) |
| Backend | `http://127.0.0.1:8000` |
| Admin | `admin@guardianai.app` / password from `BOOTSTRAP_ADMIN_PASSWORD` |
| Demo owner | `demo.owner@guardianai.app` / password from `DEMO_OWNER_PASSWORD` |
| Demo incident | `9834d472-0adc-4a2c-9301-c5ed5accb743` - "Phone snatched near Mirpur 10" |
| Guard device | `efdeacbe-7332-462f-b2fb-16352c83fe8f` |
| Release APK | `app/build/outputs/apk/release/app-release.apk` |
| Render fallback | `https://guardian-api-edy8.onrender.com` |

The seed is idempotent and refreshes timestamps. Run it immediately before every demo.

---

## 2. Pre-Flight Checklist (T-20 minutes)

- [ ] Close CPU-heavy apps. Plug in the laptop and phone.
- [ ] Run the seed. Confirm "Emergency window: active".
- [ ] Start the backend. Confirm `/health` returns `ok`.
- [ ] Build and start the dashboard. Confirm auto-login lands on Overview.
- [ ] Run `demo_check.py`. Confirm **9/9 checks passed / Verdict: READY**.
- [ ] Open the seeded incident once so every panel is warm.
- [ ] Phone: demo owner logged in, location sharing on, Guard permissions granted, battery > 50%, network up.
- [ ] Backup: screen recording of the full flow, screenshots of Sentinel and the dossier, and the APK.
- [ ] Browser zoom 110-125% so judges can read the evidence.

### Startup commands (three terminals)

```powershell
# Terminal 1 - backend
cd E:\GUARDIAN
$env:PYTHONPATH="backend"
python backend/scripts/seed_demo.py
python -m uvicorn app.main:app --host 127.0.0.1 --port 8000 --app-dir backend

# Terminal 2 - dashboard
cd E:\GUARDIAN\dashboard
npm run build
npm run start

# Terminal 3 - readiness check (after backend is up)
cd E:\GUARDIAN
python backend/scripts/demo_check.py
```

Do not skip `--app-dir backend`. The SQLite path is relative to the repo root.

---

## 3. Run of Show

| Time | Beat | Say | Do |
|---|---|---|---|
| 0:00-0:20 | Hook | "A stolen phone is not just a phone. It is the SIM that receives your OTPs, the bKash wallet, and the identity you use to recover everything else. The first hour decides what happens next." | Stand on the phone screen. No slides. |
| 0:20-1:00 | Phone catches it | "Guardian AI is already on the phone. Guard detected the SIM change and the emergency trigger, locked the device, and prepared a draft case file - without sending the photo or IMEI to the cloud." | Show incident detail. Point at Guard status, Evidence Lens extraction, draft. Scroll to missing NID copy / purchase invoice / police station name. |
| 1:00-1:50 | Sentinel briefs the room | "The operations room does not get a raw alert. It gets a brief it can act on." | Dashboard Overview shows the live emergency. Sentinel overlay opens. Read severity, confidence, freshness. Open "Why this brief?" Show evidence and verified sources. Note that no raw coordinates are shown. |
| 1:50-2:45 | Incident Agent | "Now the Agent turns the incident into a response dossier a human can review." | Incident Review -> seeded incident -> Build response dossier. Point at 85/100 readiness, the 4-event timeline, missing information, and the action plan. Show the DRAFT ONLY label and the citations. |
| 2:45-3:20 | Trust Layer | "Every helpline and URL is checked against verified Bangladesh sources. If the model invents a number, we show it as unsupported instead of letting someone call it." | Point at the verified/unsupported badges on the dossier. Optional: ask Copilot "What should I verify before approving a case file?" and show the cited answer. |
| 3:20-4:00 | Responsible AI + close | "No auto-filing. No auto-sharing location. Every action needs confirmation. The AI prepares the next safe action; it does not replace 999 or the police." | Return to Overview. Deliver the final message. Invite questions. |

### Exact click path

1. Dashboard opens on **Overview**: live emergency card is visible.
2. Sentinel overlay: severity `critical`, confidence `high`, freshness in minutes, recommended actions.
3. Click **Why this brief?** to reveal evidence, freshness, and sources.
4. Left nav -> **Incident Review** -> "Phone snatched near Mirpur 10".
5. Click **Build response dossier**. Wait for "Dossier built with...".
6. Scroll the dossier: summary, readiness, timeline, next actions, draft, citations, trust badges.
7. Optional: **Case Files** -> regenerate preview, or **AI Command Center** -> manual ops briefing.
8. Optional: **AI & ML Monitor** -> request count, fallback rate, latency.

---

## 4. Failure Fallbacks

| Failure | Immediate action | What to say |
|---|---|---|
| Backend cold or slow | Wait 20-30 seconds; refresh. If still down, switch `BACKEND_URL` to the Render URL and restart the dashboard. | "The production service is warming up; the dashboard is built to survive this." |
| LLM key missing or quota hit | Nothing to fix. The deterministic fallback is the expected path. | "No key, no problem: the same evidence becomes a deterministic brief. The badge tells you it is a fallback, not a model call." |
| AI endpoint fails after login | The Sentinel panel shows **Saved demo brief**; the dossier shows **Saved demo dossier**. | "This is a saved demo fixture, clearly labeled. We never pass off a cached result as a live model response." |
| Dashboard login fails | Use the local demo stack and the seeded admin account with the password you set in `BOOTSTRAP_ADMIN_PASSWORD`. | "We run the dashboard locally so the demo does not depend on venue Wi-Fi." |
| Phone fails or network drops | Switch to the dashboard-only path; show the recorded phone clip, then the dashboard. | "The phone flow is recorded as a backup; the backend does not depend on the phone being online." |
| Seeded data looks empty or stale | Re-run `seed_demo.py`, then `demo_check.py`. | "The seed is one command and refreshes every timestamp." |
| Sentinel severity is not critical | Check that the seed ran and the latest Guard signal is under 30 minutes old. | "Freshness is part of the model; stale signals are downgraded on purpose." |
| Judge asks for a fake-claim demo | Run `demo_check.py` and show the `Trust layer blocks fakes` PASS line. | "Our check injects a fake 01399999999 number and a fake URL; both are rejected." |

### Optional live fallback demonstration

Rehearse this once; do not improvise it:

1. Load the dashboard and open the incident.
2. DevTools -> Network -> **Offline**.
3. Click **Build response dossier** / refresh the Sentinel brief.
4. Point at the amber **Saved demo dossier** / **Saved demo brief** badge and the notice.
5. Set Network back to **Online** before continuing.

Never demonstrate a full backend outage after login; the dashboard needs the backend to authenticate. Use the recorded video for that case.

---

## 5. Judge Q&A

**What is the AI here, not just CRUD?**
- Hybrid RAG (BM25 + hashed dense embeddings + reciprocal-rank fusion) over 7 verified Bangladesh sources.
- A deterministic readiness engine with a visible rule trace (85/100).
- Sentinel severity/confidence/freshness reasoning plus constrained LLM summaries.
- A claim verifier that checks phone numbers and URLs against the knowledge base.
- ML activity/anomaly models in the AI & ML Monitor.
- Every AI call is logged with provider, latency, tokens, and fallback status.

**What happens when the model is wrong or unavailable?**
- Deterministic fallbacks for the brief, dossier, action plan, and draft.
- The UI labels fallback and saved-fixture results; it never calls them live model output.
- The claim verifier marks unsupported entities and never blocks the safe deterministic actions.

**Is this safe? Does it replace the police?**
- No auto-filing, no auto-sharing location, no automatic external action.
- Draft-only case file with a visible `DRAFT ONLY` label.
- Owner consent is required for incident-scoped AI.
- Raw coordinates are hidden unless location sharing and consent are both true.
- 999 and the police GD remain the official path; Guardian prepares the victim.

**Why Bangladesh?**
- The workflow matches local reality: 999, online GD at `gd.police.gov.bd`, BTRC/NEIR IMEI checks, operator 121 shortcodes, and bKash/Nagad/Rocket helplines.
- Sources are verified and dated; the Trust Layer checks the exact number or URL.

**What is the business model?**
- B2B2C: telco/insurer/device-retailer distribution, plus a reviewer seat for incident-response teams.
- The same dossier reduces repeat calls and speeds up GD preparation.

**What did you build vs. use?**
- Built: Guard telemetry, Evidence Lens on-device OCR/IMEI validation, Sentinel, Incident Agent, RAG pipeline, trust verifier, dashboard, deterministic fallbacks.
- Used: FastAPI, SQLite/Postgres, Next.js, scikit-learn, ML Kit, and optional Groq/Gemini providers.

**How do we know it works?**
- Backend suite: **12 passed**.
- Dashboard production build: passes lint and type checks.
- Readiness check: **9/9** including fake-claim rejection and real-source verification.
- Trust evaluation: fake `01399999999` and `fake-guardian-help.example.com` are flagged; 999 and `gd.police.gov.bd` verify.

**What is next?**
- Render production admin password and on-device `READ_PHONE_STATE` verification.
- Bangla voice intake.
- Reviewer feedback loop and outcome tracking.

---

## 6. Evidence Appendix

Keep these outputs ready to show if a judge asks for proof.

```powershell
# 1. Backend regression suite
cd E:\GUARDIAN
python -m pytest backend/app/tests/test_guardian_backend.py -q
# expected: 12 passed

# 2. Dashboard production build
cd E:\GUARDIAN\dashboard
npm run build
# expected: Compiled successfully; lint and type checks pass

# 3. End-to-end demo readiness (backend running)
cd E:\GUARDIAN
python backend/scripts/demo_check.py
# expected: 9/9 checks passed; Verdict: READY
```

Latest verified result (2026-12-01):

```text
[PASS] Backend health
[PASS] Admin login
[PASS] Live-map emergency: 1 emergency case(s), latest age=2.0m
[PASS] Sentinel emergency brief: critical/high, bullets=5, sources=3, raw_coords=no
[PASS] Incident-agent dossier: readiness=85 (high), citations=4, timeline=4
[PASS] Ops briefing: chars=309, provider=deterministic_fallback
[PASS] Trust layer blocks fakes: unsupported=1
[PASS] Trust layer verifies real sources: verified=1
[PASS] AI monitoring
9/9 checks passed in 0.6s
Verdict: READY
```

---

## 7. Rehearsal Log

Run the full flow at least three times before December 26:

- [ ] Run 1 - warm backend, warm dashboard, normal network.
- [ ] Run 2 - cold start: restart backend and dashboard, then run the full flow.
- [ ] Run 3 - no provider keys (deterministic fallback) and phone offline.
- [ ] Record the backup video in the same resolution and browser zoom as the live demo.
- [ ] Time each run. Target: 3:45, hard stop 4:15.

Notes:

- Date:
- Run time:
- What broke:
- Fix/owner:

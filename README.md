<p align="center">
  <img src="docs/assets/guardian-logo.jpeg" alt="Guardian AI logo - a ghost sheriff wearing a star badge" width="170" />
</p>

<h1 align="center">Guardian AI</h1>

<p align="center">
  <a href="https://github.com/Abir7109/GUARDIAN-FINAL"><img alt="Repository" src="https://img.shields.io/badge/GitHub-GUARDIAN--FINAL-181717?logo=github&logoColor=white" /></a>
  <a href="LICENSE"><img alt="License: All Rights Reserved" src="https://img.shields.io/badge/License-All%20Rights%20Reserved-red" /></a>
  <img alt="Android 7.0+" src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white" />
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white" />
  <img alt="FastAPI" src="https://img.shields.io/badge/FastAPI-1.0-009688?logo=fastapi&logoColor=white" />
  <img alt="Next.js" src="https://img.shields.io/badge/Next.js-15-000000?logo=nextdotjs&logoColor=white" />
  <img alt="Python" src="https://img.shields.io/badge/Python-3.11%2B-3776AB?logo=python&logoColor=white" />
  <img alt="PostgreSQL" src="https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white" />
  <img alt="Docker" src="https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white" />
  <img alt="TextBee SMS" src="https://img.shields.io/badge/SMS-TextBee-1F9D55" />
  <img alt="Groq and Gemini" src="https://img.shields.io/badge/AI-Groq%20%2B%20Gemini-F55036" />
  <img alt="Leaflet maps" src="https://img.shields.io/badge/Maps-Leaflet-199900?logo=leaflet&logoColor=white" />
</p>

<p align="center">
  <strong>An offline-first AI duty officer that turns a chaotic phone theft into verified, bilingual, safe next actions.</strong><br />
  Android app + FastAPI backend + Next.js operations dashboard + grounded RAG + on-device ML, built for Bangladesh.<br />
  Created by <strong>ABIR</strong> and <strong>Nishat</strong>.<br />
  <sub>Copyright &copy; 2026 RM Abir (ABIR), Nishat, and Shan. All rights reserved. <a href="LICENSE">Proprietary license</a>.</sub>
</p>

> [!IMPORTANT]
> **Guardian AI is an independent response companion and evidence-preparation tool.**
> It does **not** replace Bangladesh Police, the National Emergency Service **999**, the Online GD portal, or BTRC/NEIR. It never files a General Diary automatically, never shares your location without consent, and never performs an external action without your confirmation.

---

## Contents

- [Why Guardian AI](#why-guardian-ai)
- [What is inside](#what-is-inside)
- [App screenshots](#app-screenshots)
- [Feature tour](#feature-tour)
- [Admin panel deep dive](#admin-panel-deep-dive)
  - [AI Autopilot](#ai-autopilot)
  - [Graphs and operational telemetry](#graphs-and-operational-telemetry)
  - [The live Guard map](#the-live-guard-map)
  - [Full-screen Lockdown Command Center](#full-screen-lockdown-command-center)
  - [TextBee: AI-controlled SMS escalation](#textbee-ai-controlled-sms-escalation)
  - [Token budgets and optimization](#token-budgets-and-optimization)
- [Architecture](#architecture)
- [User guide: Android app](#user-guide-android-app)
- [User guide: admin dashboard](#user-guide-admin-dashboard)
- [Run it locally](#run-it-locally)
- [Configuration](#configuration)
- [Demo data and verification](#demo-data-and-verification)
- [Project structure](#project-structure)
- [Security, privacy and responsible AI](#security-privacy-and-responsible-ai)
- [Verified knowledge base](#verified-knowledge-base)
- [Machine learning](#machine-learning)
- [Limitations and roadmap](#limitations-and-roadmap)
- [Documentation](#documentation)
- [FAQ](#faq)
- [Terms and Conditions](#terms-and-conditions)
- [Privacy Policy](#privacy-policy)
- [License](#license)
- [Tools and AI stack](#tools-and-ai-stack)

---

## Why Guardian AI

A stolen phone is not just a phone. It is the SIM that receives your OTPs, the mobile wallet that holds your balance, the email account that resets everything else, and the identity you use to recover it all. The first hour is a race against the attacker.

Most people do not know what to do first, which helpline to call, what a police General Diary needs, or which online portal is real. Existing advice is scattered across operator pages, bank notices, and social media posts. In a panic, that gap becomes dangerous.

Guardian AI closes the gap:

- **It acts on the phone**, where the theft is detected and where the victim is.
- **It prepares a response dossier**, not just an alert, for the person helping.
- **It verifies before it advises**, so a fabricated helpline or URL is flagged instead of followed.
- **It works offline**, because a stolen phone often means a lost network, a dead battery, or a locked screen.
- **It is bilingual**, because the first language of the response should be the victim's language.

### The promise

> Guardian AI is not an AI that replaces authorities. It is an AI duty officer that turns a chaotic phone theft into verified, bilingual, safe next actions - on the phone, in the operations room, and offline when it matters.

---

## What is inside

| Component | Path | Stack | Role |
|---|---|---|---|
| **Android app** | `app/` | Kotlin, Jetpack Compose, Material 3, Room, WorkManager, DataStore, Retrofit/OkHttp, ML Kit | On-device theft response, Guard alarm, Evidence Lens, bilingual Assistant, draft GD |
| **Backend API** | `backend/` | Python 3.11+, FastAPI, SQLAlchemy 2, Alembic, Pydantic v2, JWT/RBAC, Fernet | Auth, incidents, Guard telemetry, case files, AI orchestration, trust verification, audit |
| **Admin dashboard** | `dashboard/` | Next.js 15, React 19, TypeScript, Tailwind CSS, Leaflet, Recharts, jsPDF | Operations overview, AI Autopilot, lockdown command center, incident review, live map, graphs, case files, users, AI monitoring |
| **AI and RAG** | `backend/app/ai/`, `backend/app/rag/` | Groq, Gemini, deterministic fallback, BM25 + hashed dense vectors | Grounded briefs, dossiers, action plans, bilingual Q&A, claim verification |
| **SMS escalation** | `backend/app/services/emergency_contact.py` | **TextBee** gateway (SMS), optional Twilio voice | Consent-gated emergency-contact alerts with expiring draft links |
| **ML pipeline** | `ml/` | scikit-learn, NumPy, pandas, joblib | Device activity classification, motion anomaly detection, XAI |
| **Knowledge base** | `knowledge_base/` | Curated JSON + processed documents | Seven verified Bangladesh and global sources |
| **Deployment** | `docker-compose.yml`, `render.yaml`, `infrastructure/` | Docker, Render Blueprint | Reproducible local and hosted deployment |

### At a glance

| | |
|---|---|
| **Platforms** | Android 7.0+ (API 24), responsive web dashboard |
| **Languages** | English and বাংলা (Bangla), including Banglish-friendly input |
| **Offline behaviour** | Core reporting, Guard alarm, first-response steps, draft GD, deterministic AI fallbacks |
| **AI providers** | Groq `openai/gpt-oss-120b` (primary) and Gemini `gemini-3.5-flash-lite` (fallback), plus a deterministic grounded fallback |
| **AI Autopilot** | Manually armed, event-driven, free-tier-only; 120K tokens and 60 LLM calls per day by default |
| **SMS provider** | **TextBee** Android-SIM gateway for emergency-contact SMS |
| **Retrieval** | Hybrid BM25 + 128-dimensional hashed embeddings + reciprocal-rank fusion over verified sources |
| **Database** | SQLite for local development, PostgreSQL 16 + pgvector for production |
| **Deployment** | Docker Compose, Render Blueprint, signed Android release APK |
| **Current release** | `com.aistudio.guardianai.bdrxmk` v1.6.4 (versionCode 13) |

---

## App screenshots

Real screenshots from the signed **v1.2.0 APK** (`apk/GuardianAI-v1.2.0.apk`), captured on a physical Android device.

<table>
  <tr>
    <td align="center" width="20%">
      <img src="docs/assets/screenshots/splash-screen.jpeg" alt="Guardian AI splash screen with the ghost-sheriff logo" width="100%" /><br />
      <sub><b>Splash</b><br />Branded cold start with the 999 disclaimer</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/screenshots/homescreen.jpeg" alt="Guardian AI home screen with the Guard toggle and AI Duty Officer card" width="100%" /><br />
      <sub><b>Home</b><br />Guard arm state and the AI Duty Officer card</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/screenshots/ai-assistant.jpeg" alt="Guardian AI bilingual assistant grounded in incident context" width="100%" /><br />
      <sub><b>AI Assistant</b><br />Bilingual, RAG-grounded answers with model and source labels</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/screenshots/activities.jpeg" alt="Guardian AI activity and sync timeline" width="100%" /><br />
      <sub><b>Activity &amp; Sync</b><br />Offline outbox, chronological event log, intruder-photo captures</sub>
    </td>
    <td align="center" width="20%">
      <img src="docs/assets/screenshots/settings.jpeg" alt="Guardian AI profile, device vault, and protection hub" width="100%" /><br />
      <sub><b>Profile &amp; Vault</b><br />Keystore-encrypted IMEI vault, language switch, protection hub</sub>
    </td>
  </tr>
</table>

---

## Feature tour

### 1. Guard: the phone protects itself

Guard is the on-device early-warning layer. When armed, it watches for signals that commonly accompany a snatch or an unauthorized SIM swap:

- SIM state changes against a persisted baseline.
- Notification keywords configured by the owner.
- A remote SMS command phrase.
- Proximity, charger, and USB events while the screen is locked.
- An explicit emergency trigger from the app or a trusted contact.

When a trigger fires, Guardian AI can raise a full-screen alarm, require a PIN to dismiss it, lock out repeated attempts, and keep the alarm alive across task removal and reboot where the platform permits it. While the alarm is active, Guard also re-wakes the alarm screen after a power-button screen-off, dismisses detectable power menus, shows a fake shutdown screen during detected power-off attempts, and restores a recent alarm after reboot. The alarm screen includes a bilingual **First Response** card with the five actions that matter most while the siren is running.

The siren is routed to the built-in speaker, and volume keys are consumed through the accessibility service. As a fallback, Guard keeps the alarm and music streams at maximum every 10 ms and registers a remote `MediaSession` volume provider; on ROMs that route volume keys through the active media session, those adjustments are discarded. The original volumes are restored when the alarm stops.

> Guard is a deterrent and a response aid. It is not a guarantee against a determined attacker, and Android OEM battery policies can affect background reliability. Android does not let a normal app absolutely block the hardware power key; the fake shutdown screen is a decoy, not a hardware block. Android also permits only one accessibility service at a time to filter hardware keys, and some OEMs handle volume keys below the app layer, so volume-key blocking can vary by ROM. A device that actually powers off can still be restarted, at which point Guard restores a recent alarm. Full global-action and volume-policy suppression requires device-owner or kiosk provisioning.

### 2. Emergency reporting without panic

The Emergency tab turns a victim's account into a structured incident in under a minute:

- Choose a category such as snatching, theft, lost phone, or suspicious activity.
- Add the device model, last known location, and optional consent-based GPS.
- Record the incident locally first, then sync through a durable outbox.
- Immediately generate a prefilled **DRAFT ONLY** General Diary.
- Keep working if the network drops; the outbox retries later.

### 3. The AI Incident Agent

Every incident can carry a response dossier built from the incident record and verified knowledge:

- **Readiness score** with a visible rule trace (for example, 85/100) instead of an unexplained number.
- **Timeline** of the incident, Guard signals, evidence, and case-file events.
- **Missing information** such as NID copy, purchase invoice, or police station name.
- **Prioritized action plan** for SIM blocking, MFS suspension, device lock, and account recovery.
- **Draft case file** with a permanent `DRAFT ONLY` watermark.
- **Citations and trust badges** for every helpline and URL that can be checked.
- **Deterministic fallback** when no LLM is configured, so the dossier never disappears.

On the phone, the Home screen surfaces an **AI Duty Officer** card. If an incident is active, it opens the dossier; otherwise it opens the Assistant. The dossier is built automatically when the incident detail screen opens.

### 4. Evidence Lens

Evidence Lens uses Android's zero-permission Photo Picker and on-device ML Kit OCR:

- Extract IMEI candidates from a photo of a receipt, box, or settings screen.
- Validate the 15-digit IMEI with the Luhn checksum.
- Match extracted values against the incident's stored IMEI.
- Attach the evidence note without requesting storage access.
- Keep the photo and raw identifiers on the device unless the owner explicitly syncs.

### 5. Bilingual, grounded Assistant

The Assistant is a first-class tab, not a chat bolted onto a form:

- Ask in English or Bangla about SIM blocking, MFS freezes, Online GD, IMEI checks, or device lock.
- Answers are grounded in the verified knowledge base and carry source citations.
- Incident-aware mode uses the current incident context.
- Out-of-scope questions receive an explicit uncertainty refusal instead of an invented procedure.
- The same deterministic fallback keeps the Assistant useful with no cloud key.

### 6. Trust Layer

The Trust Layer checks the exact phone number or URL in a generated answer against the verified knowledge base:

- A real source such as **999** or **gd.police.gov.bd** is marked as verified.
- A fabricated helpline or lookalike URL is marked as unsupported.
- Unsupported claims never silently become instructions.
- The dashboard shows the same badges next to the dossier, so a reviewer sees what was checked.

### 7. Case files that stay drafts

Guardian AI prepares the victim; it does not impersonate the police:

- Every generated case file is watermarked `DRAFT ONLY - NOT AN OFFICIALLY SUBMITTED GENERAL DIARY`.
- The app shows the filing checklist: NID, purchase invoice, IMEI, receipt, police station.
- The dashboard can copy the GD, download a client-side PDF, or open the official Online GD portal.
- Nothing is filed, signed, or sent to an authority automatically.

### 8. Operations dashboard

The Next.js dashboard is the reviewer's workspace:

| Area | What it is for |
|---|---|
| **Overview** | Live emergency state, fleet health, review funnel, incident and AI graphs |
| **AI Command Center** | Operations briefing, triage queue, incident dossiers, grounded Copilot |
| **AI Autopilot** | Manual hand-over to an autonomous, budget-capped duty officer with a live HUD |
| **Lockdown Command Center** | Full-screen emergency console for an active lockdown or critical event |
| **Incident Review** | Incident queue, response dossier, timeline, readiness, citations |
| **Guard Devices** | Device status, arm state, telemetry, remote commands with a recorded reason |
| **Live Guard Map** | Consent-based emergency locations and a connected device/emergency map |
| **Case Files** | Review, copy, download PDF, and open the official Online GD portal |
| **Users** | Account and role administration |
| **App Control** | APK releases, remote config, notifications, block/unblock, usage analytics |
| **Tester Logs** | Live device log stream for field testing |
| **Knowledge** | Verified source inventory and retrieval health |
| **AI & ML Monitor** | Request count, fallback rate, latency, token usage, model status |
| **Audit** | Administrative and AI interaction history |

The next section explains how these pieces work together, including the AI Autopilot, its graphs and live map, the lockdown flow, and the TextBee SMS escalation.

### 9. Explainable ML, not a theft detector

The ML pipeline classifies **device motion context** and detects **motion anomalies**. It does not label a person as a thief, identify a suspect, or claim that a phone was stolen. Metrics and limitations are documented in `ml/reports/model_card.md`.

---

## Admin panel deep dive

The admin panel is a Next.js single-page operations console (`dashboard/src/app/page.tsx`) backed by FastAPI admin routers under `/api/v1/admin`. It is built around three promises: every action has a recorded reason, every AI output is labelled, and every emergency is one screen away.

### What the admin can do

| Area | Key capabilities |
|---|---|
| **Overview** | Live emergency card, fleet posture, review funnel, incident volume, category mix, AI health, Guard event pulse, case-file pipeline, command outcomes, system health |
| **AI Command Center** | Rate-limited operations briefing, rule-based + AI triage queue (`critical`, `high`, `medium`, `low`), filters for review/missing GD, incident Agent dossiers, grounded Copilot with citations and Trust Layer badges |
| **AI Autopilot** | Manual arm/disarm, autonomy mode, auto GD drafts, auto check-ins, admin notifications, consent-gated emergency-contact escalation, budget and model settings, live HUD and activity rail, handover summary |
| **Lockdown Command Center** | Full-screen takeover when emergency exists; live Sentinel brief, device health, map mini-view, command timeline, typed release confirmation, emergency-contact escalation status |
| **Incidents** | Queue, review workflow, evidence, timeline, readiness score with rule trace, missing information, draft case files |
| **Guard fleet** | Online/offline/lockdown filters, battery, network, SIM, arm state, last seen, telemetry, command history, admin cancellation of pending/delivered commands, device delete with owner purge |
| **Live Guard Map** | Consent-based device points, emergency overlays, auto-fit, popups with device state and links to case files |
| **Tester Logs** | 2.5-second polling log tail with level/tester/device/tag filters, pause, copy, admin clear, 14-day retention |
| **App Control** | Publish APK releases (version code, APK URL, SHA-256, release notes), remote config, push notification composer, block/unblock with audit reason, app-open/session/screen/login analytics |
| **Users & roles** | `admin`, `reviewer`, `user` RBAC, role changes, block/unblock, permanent delete |
| **Knowledge** | Ingest, enable/disable, and re-index verified RAG sources |
| **AI & ML Monitor** | Requests, fallback rate, latency, tokens, provider/model status, ML model status, feature and provider breakdowns, recent interactions |
| **Audit** | Reason-gated history of admin, Guard, and AI actions |

Roles are enforced server-side: reviewers can review incidents and queue only `request_checkin`, while `sync_now`, `request_location_ping`, `engage_lockdown`, `end_lockdown`, `stop_siren`, and command cancellation are admin-only and audited.

### AI Autopilot

The Autopilot is a manually armed, server-side AI duty officer. Admins hand over control from the header (“Hand over to AI”) or the Command Center panel; the state is persisted in `AutopilotConfig`, so the engine keeps working after the dashboard tab is closed. Arming is deliberately manual only. While armed, the dashboard shows a takeover HUD, a live activity rail, and auto-cycles real tabs every 15 seconds (pausing when an admin interacts). “Resume control” disarms it and generates a handover summary.

**What it is allowed to do**

- Watch new `GuardEvent`s, lockdowns, active incidents, stale devices, and incidents without a GD draft.
- Notify admins.
- Queue an audited `request_checkin` Guard command.
- Draft a GD case file (`source="backend_ai"`, `is_official_gd=False`, always `DRAFT ONLY`).
- Escalate to the consented primary emergency contact through **TextBee** SMS, but only when a backend-AI draft exists and the config/caps allow it.
- Produce an activity feed with per-action token counts and a handover summary.

**What it can never do:** approve or close incidents, delete devices, change roles, queue location pings, file an official GD, or act while `observe` mode is selected.

```mermaid
flowchart TD
  T["Every 60 s: cheap DB scan<br/>(event-driven, no LLM)"] --> D{"New critical events,<br/>lockdowns, active incidents,<br/>or stale devices?"}
  D -- "No" --> Z["Update last_tick_at<br/>0 tokens, 0 calls"]
  D -- "Yes" --> R["Rules-first triage<br/>critical / warning / draft candidate"]
  R --> B{"Budget OK?<br/>calls < 60/day<br/>tokens < 120K/day<br/>90 s min interval"}
  B -- "No" --> F["Deterministic fallback<br/>0 tokens, still safe"]
  B -- "Yes" --> L["One compact LLM triage call<br/>max_tokens 350"]
  L --> A["Action ladder (each step audited)"]
  A --> N["1. Notify admins"]
  A --> C["2. Queue check-in command"]
  A --> G["3. Draft GD case file"]
  A --> S{"4. Auto emergency contact<br/>enabled, consent + AI draft?"}
  S -- "Yes" --> X["TextBee SMS to primary contact"]
  S -- "No" --> H["Record activity only"]
```

**Safety and audit rails**

- Hourly action cap (6 by default) and per-device cooldown (10 minutes).
- A mid-tick disarm is re-checked before every pending action.
- Provider 429 sets a cooldown using `Retry-After`; the router makes one fallback attempt at most and then goes deterministic.
- Every AI call is recorded in `AIInteraction` with the `autopilot_` feature prefix; every activity row stores tokens used.
- Paid fallback and autopilot location pings are locked off by the API even if a client tries to enable them.

### Graphs and operational telemetry

The Overview tab is not decoration: it is the reviewer's picture of the whole response. The dashboard uses **Recharts** (`OverviewDashboard.tsx`) and renders:

| Graph | Type | What it answers |
|---|---|---|
| **Incident volume** | Area chart | Are reports rising or falling day by day? |
| **Review queue** | Donut chart | How much human review is waiting? |
| **Fleet posture** | Donut chart | How many devices are armed, online, or in lockdown? |
| **Category mix** | Bar chart | Which theft/snatching categories dominate? |
| **AI health** | Radial bar | How healthy is live AI output? |
| **Guard event pulse** | Stacked bar chart | What Guard severities fired over time? |
| **Review funnel** | Funnel progress bars | Where incidents stall between report and GD |
| **Case-file pipeline** | Stacked pipeline bar | How many drafts are pending, ready, or synced? |
| **Command outcomes** | Outcome meters | Are remote commands acknowledged or failing? |
| **Guard fleet / System health** | Telemetry panels | Battery, connectivity, API and AI provider state |

The **AI & ML Monitor** adds KPI cards for total AI requests, fallback rate, average latency, and total tokens, plus provider cards (Groq/Gemini, model names, configured or missing), ML model status, feature/provider breakdown bars, and the latest 20 AI interactions with per-call token counts. **App Control** adds usage panels for app opens, sessions, screens, logins, and logouts.

All graphs are deterministic projections of database state (`/admin/dashboard`, `/admin/usage/overview`, `/admin/ai-monitoring`, Guard events, audit logs), so a reviewer can drill from a graph into the underlying incident, device, or AI interaction. The AI writes the narrative (brief, triage, dossier); it does not invent the numbers.

### The live Guard map

The map is a **Leaflet** view over OpenStreetMap tiles (`LiveGuardMap.tsx`), fed by `GET /api/v1/admin/guard/live-map`:

- Devices appear as colour-coded markers: emergency, armed/online, and offline states.
- Online means seen within 10 minutes. An emergency is an incident with a Guard event in the last 30 minutes.
- Coordinates are shown **only when the owner enabled location sharing**. The map displays the latest point, not a movement history.
- Popups show label, battery, network, SIM, arm state, and location age, with a direct link to the case file.
- The view auto-fits once, then refreshes every 12 seconds while the tab is visible.
- The **Lockdown Command Center** embeds a single-marker mini-map and an “open live map” action, so an admin can move from the emergency card to the full map without losing context.
- The same device identity connects Overview, Guard fleet, Live Map, Incident Review, Case Files, Tester Logs, and Audit. That is the “connecting map”: one device/incident context across every panel.

> The map is a response aid. It is consent-based, latest-point only, and never a silent surveillance trail.

### Full-screen Lockdown Command Center

When a live emergency exists, the dashboard can take over the whole screen with `EmergencyMode.tsx` (2,000+ lines of purpose-built console):

- Sentinel live brief with recommended actions, evidence, and a saved-fixture fallback if the backend is unreachable.
- Emergency queue, device state, battery/network/SIM, location freshness, and command timeline.
- Admin actions: `request_checkin`, `request_location_ping`, `sync_now`, `stop_siren`, `end_lockdown`.
- Lockdown release requires the typed phrase: **“I verified the owner or emergency contact and authorise this release.”**
- Releasing a lockdown does **not** disarm Guard.
- Emergency-contact escalation status, masked recipient, SMS provider status, and error details are shown inline.
- Every command carries a reason and is audited; commands are pushed by FCM when a token exists and otherwise wait for the next telemetry poll (up to the configured poll interval).

Device delivery is deliberately boring and reliable:

1. Admin queues a `GuardCommand` with a reason, expiry, and requester.
2. Backend writes an audit row and sends a high-priority FCM data message (`type=guard_command`, `action=sync`).
3. FCM is only a wake-up. The device also polls `GET /api/v1/guard/commands/pending` as the source of truth.
4. `GuardRemoteCommandPolicy` accepts or rejects the command; `engage_lockdown` starts the alarm, siren, full-screen lockdown UI, and telemetry.
5. The device acknowledges with `acknowledged`, `failed`, or `rejected`, and the dashboard updates.

### TextBee: AI-controlled SMS escalation

**TextBee** is the SMS gateway used to reach emergency contacts. It is configured server-side (`EMERGENCY_PROVIDER=textbee`) and is intentionally not called from the browser or from the stolen device:

```dotenv
EMERGENCY_PROVIDER=textbee
TEXTBEE_API_KEY=...
TEXTBEE_DEVICE_ID=...
TEXTBEE_BASE_URL=https://api.textbee.dev
```

The backend posts to `{TEXTBEE_BASE_URL}/api/v1/gateway/send-sms` with the `x-api-key` header and a JSON body containing `recipients`, `message`, and `deviceId`. TextBee forwards the SMS through an Android SIM gateway. TextBee is SMS-only here; the adapter reports voice as unsupported instead of pretending a call happened. Twilio remains an optional voice+SMS alternative.

**How the AI controls the SMS process**

The Autopilot does not spray messages. Escalation is a gated chain:

1. The owner must have saved a **primary emergency contact** with explicit `emergency_consent`; the phone is encrypted at rest and decrypted only server-side.
2. A **backend-AI case-file draft must already exist** (`source="backend_ai"`, not an official GD).
3. The escalation toggle, hourly action cap, and per-incident/per-contact dedupe must all allow it.
4. The send is recorded in the Autopilot activity feed with tokens used and status.
5. The SMS body is a deterministic bilingual template (incident reference, “this is not an official GD”, 999/nearest Thana guidance, expiring link). No LLM tokens are spent composing the SMS itself; the AI’s output is the linked draft.
6. The link is a SHA-256-hashed, 72-hour token to `GET /api/v1/e/{token}`, where the contact can read and download the AI-drafted case file.
7. Delivery status progresses through `pending` → `calling` → `draft_ready` / `call_failed` → `ready` / `sms_sent` / `sms_failed`, and the dashboard shows it.
8. Admins can separately request a reveal of the full contact number for a **manual** call; that reveal is audited and never dials automatically.

```mermaid
sequenceDiagram
  autonumber
  participant A as Admin dashboard
  participant B as FastAPI backend
  participant E as AI Autopilot
  participant G as Guard device
  participant T as TextBee gateway
  participant C as Emergency contact
  A->>B: POST /admin/guard/commands (engage_lockdown + reason)
  B->>B: Audit, queue GuardCommand, send FCM wake-up
  B-->>G: FCM (fallback: next telemetry poll)
  G->>B: GET /guard/commands/pending
  B-->>G: engage_lockdown
  G->>G: Alarm + siren + full-screen lockdown
  G->>B: Ack + telemetry
  E->>B: Detect critical event / lockdown
  E->>E: Rules triage (LLM only if ambiguous and budget allows)
  E->>B: Create DRAFT-ONLY AI case file
  E->>B: Escalate (consent + AI draft + caps passed)
  B->>T: POST /gateway/send-sms (template + expiring link)
  T-->>C: SMS via Android SIM gateway
  C->>B: Open /api/v1/e/{token}
  B-->>C: AI draft case file + PDF
```

That is the key separation: **the AI decides when and whether an SMS may be sent, and the AI draft is what the SMS points to; the delivery itself is a deterministic, auditable TextBee transaction.** The stolen phone never broadcasts the contact list, and the SMS is not sent by an unverified device.

### Token budgets and optimization

Autopilot is designed for **free LLM tiers only**. The defaults in `AutopilotConfig` are hard operational rails, not suggestions:

| Guard | Default | Why it exists |
|---|---:|---|
| Daily token budget | **120,000** | Leaves free-quota headroom for admin chat and dossiers |
| Daily call budget | **60** | Prevents RPD burn on Gemini/Groq free tiers |
| Minimum LLM interval | **90 s** | Debounces bursts; most ticks make zero calls |
| Max actions per hour | **6** | Bounds side effects, not just spend |
| Per-device cooldown | **10 min** | Stops one noisy device from consuming the budget |
| Offline threshold | **30 min** | Defines when a device is stale |
| Paid fallback | **locked `false`** | No surprise bills, ever |
| Autonomy | **`draft`** or `observe` | The AI never exceeds a human reviewer’s authority |

The optimization strategy is layered:

1. **Event-driven scanning.** Every tick is a cheap database query. No delta means 0 calls and 0 tokens.
2. **Deterministic first.** Rules classify severity; the LLM is used only for ambiguous batches and can always be skipped.
3. **Model tiering.** The cheap free model (`gemini-3.5-flash-lite`) handles triage and drafts; Groq `gpt-oss-20b` is allowed only as a non-sensitive fallback.
4. **Prompt compression.** The triage digest is capped at 10 events and 5 devices, note text is truncated to 240 characters, and outputs are capped at 350 tokens (triage) and 250 tokens (handover). The Sentinel evidence excerpt is capped at 240 characters.
5. **Dedupe.** A persisted event cursor plus activity keys guarantee one action per event.
6. **Budget guard.** Daily calls/tokens, the 90-second interval, hourly action cap, and per-device cooldown are checked before every call.
7. **Cache and reuse.** The fleet digest is reused within a tick; Sentinel emergency briefs use a 45-second TTL cache keyed by a fact fingerprint (ages excluded, so freshness changes still invalidate correctly).
8. **Hard fallback.** On a missing key, 429, provider error, or exhausted budget, the Autopilot continues with rules, deterministic GD drafts, and Guard commands at **zero tokens**.
9. **Careful 429 handling.** The cooled provider is skipped, one fallback is attempted, and retries never loop.
10. **Observability.** Every call is stored with provider, model, latency, prompt/completion tokens, and fallback flag; the HUD, panel, and AI Monitor expose usage against the caps.

A quiet day costs nothing. A typical 8-hour absence was budgeted at roughly 89 calls and ~24K output tokens, around 18% of Gemini Flash-Lite’s free daily requests, and the defaults still cap it below that. If the budget runs out, the Autopilot does not go dark; it downgrades to deterministic mode and keeps protecting devices.

---

## Architecture

```mermaid
flowchart LR
  subgraph Phone["Android app - Kotlin + Compose"]
    A["Guard sensors and emergency trigger"] --> B["Local incident and DRAFT GD"]
    B --> C["Evidence Lens - on-device OCR"]
    C --> D["Durable outbox sync"]
    B --> E["Bilingual Assistant"]
    E --> F["On-device fallback plan"]
  end

  subgraph API["FastAPI backend"]
    G["JWT auth and RBAC"] --> H["Incident, Guard, Case File APIs"]
    H --> I["Sentinel brief"]
    H --> J["Incident Agent dossier"]
    H --> V["AI Autopilot engine"]
    V --> W["Audited Guard command queue"]
    W --> X["FCM wake-up or poll"]
    V --> J
    V --> Y["TextBee SMS escalation"]
    Y --> Z["Emergency contact expiring link"]
    J --> K["Hybrid RAG"]
    J --> L["Trust Layer"]
    J --> M["LLM router"]
    M --> N["Groq primary"]
    M --> O["Gemini fallback"]
    M --> P["Deterministic fallback"]
    K --> Q[("Verified knowledge base")]
  end

  subgraph Web["Next.js operations dashboard"]
    R["Overview and Command Center"]
    S["Incident Review and dossier"]
    T["Live Guard map"]
    U["Case Files, users, audit"]
    AA["Autopilot HUD and Lockdown Command Center"]
  end

  D --> H
  I --> R
  J --> S
  H --> T
  H --> U
  V --> AA
  W --> X
```

### Request path

1. The Android app records an incident locally and writes a sync event to its outbox.
2. When online and consented, the backend receives the incident, device metadata, and draft case file.
3. The Sentinel brief is derived from fresh Guard signals and incident severity.
4. The Incident Agent combines the incident, timeline, readiness rules, and retrieved knowledge.
5. The LLM router uses Groq first, Gemini second, and a deterministic grounded fallback when neither is available.
6. The Trust Layer checks phone numbers and URLs before they are presented as verified.
7. The dashboard renders the brief and dossier with citations, fallback labels, and audit logging.

### Backend surface

- `auth` - registration, login, refresh, logout, session handling
- `users` - profile, device vault, trusted contacts, consent
- `incidents` - incident lifecycle, evidence, timeline, drafts, sync
- `protection` - checklists, emergency resources, readiness
- `guard` - device registration, telemetry, live location, commands
- `ai` - assistant, action plan, dossier, Sentinel, trust verification, monitoring
- `admin` - operations, users, knowledge, AI logs, audit, Guard fleet, lockdown commands, AI Autopilot, TextBee escalation status, app releases, usage analytics

All routers are mounted under `/api/v1`. Interactive API documentation is available at `/docs` when the backend is running.

---

## User guide: Android app

### Before you start

- Android 7.0 (API 24) or newer.
- A physical device is recommended for Guard testing; the emulator is fine for the UI.
- For the backend, use the hosted demo URL or run it locally.
- The release APK points at HTTPS by default. Debug builds allow cleartext to `10.0.2.2`, `localhost`, `127.0.0.1`, and a configured LAN address.

### 1. Install and open

```powershell
git clone https://github.com/Abir7109/GUARDIAN-FINAL.git
cd GUARDIAN
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Or build a release APK:

```powershell
.\gradlew.bat :app:assembleRelease
adb install -r app\build\outputs\apk\release\app-release.apk
```

Ready-to-install builds are kept in `apk/`.

Release signing reads `guardian.keystore.*` from `local.properties`. The keystore and `local.properties` are gitignored and must never be committed.

### 2. Onboarding

1. Choose **English** or **বাংলা**.
2. Complete the three onboarding slides.
3. Sign in, create an account, or continue in **Offline-First Mode**.
4. Offline mode keeps incidents and drafts on the device; online mode adds sync, the dashboard, and incident-scoped AI.

### 3. Set up Guard

Open **Guard** and complete the two-stage setup:

1. **ACCESS** - grant the permission categories the device needs:
   - essential: notifications, SMS, phone state
   - background: location and foreground service
   - fullscreen: alarm over the lock screen
   - overlay: alarm and emergency UI above other apps
2. **PIN** - choose a PIN that dismisses the alarm. The PIN is stored securely and is never shown in plaintext.

Follow the OEM guidance for Xiaomi/MIUI, Oppo/ColorOS, vivo/Funtouch, and similar skins: enable autostart, disable battery optimization for Guardian AI, and allow background activity. Without those settings, Android may stop Guard when the screen sleeps.

### 4. Arm Guard

1. Confirm the Guard status card says **Armed**.
2. Before arming, explicitly confirm the Guard location-sharing disclosure. While Guard is armed, location updates every 3 minutes (every 10 seconds for up to 5 minutes during an emergency) and cannot be disabled until Guard is disarmed.
3. Test the alarm with the preview button before relying on it.
4. Verify that the emergency contact can receive an alert.

> Guard cannot be armed without explicit location-sharing acknowledgement. The server also enforces the same consent flag. Withdrawal is available in Profile only after disarming Guard, and it strips queued Guard coordinates and location-bearing retry SMS on the device.

### 5. Trigger and respond

Guard can be triggered by a SIM change, a configured notification keyword, an SMS command, or the in-app emergency action. When the alarm opens:

1. Read the **First Response** card.
2. Enter the PIN to dismiss the alarm if this is a false alarm.
3. If the phone was actually taken, move to a safe place and use another device to call **999** if there is immediate danger.
4. Follow the on-screen steps: block the SIM, suspend MFS wallets, lock the device, and prepare the GD.
5. Open the incident from Home or the Emergency tab to see the full AI response plan.

### 6. Report a theft

1. Open the **Emergency** tab.
2. Choose the category that matches what happened.
3. Add the device model and any known details.
4. Enable location consent only if you want to attach coordinates.
5. Confirm the report.
6. Guardian AI saves the incident locally and creates a `DRAFT ONLY` GD immediately.
7. When online, the outbox syncs the incident and draft to the dashboard.

### 7. Use the AI response plan

- On **Home**, tap the **AI Duty Officer** card.
- On an active incident, the card opens the dossier directly.
- If there is no active incident, the card opens the Assistant.
- The dossier shows readiness, timeline, missing information, next actions, citations, and the draft.
- A fallback badge means the result came from the deterministic engine, not a live model call. That is expected and safe.

### 8. Attach evidence

1. Open the incident detail.
2. Choose **Add evidence** and pick a photo with the Android Photo Picker.
3. Evidence Lens extracts IMEI candidates on-device.
4. A valid IMEI is Luhn-checked and compared with the incident's IMEI.
5. Save the evidence note. No storage permission is requested.

### 9. Prepare the GD

1. Open the draft case file from the incident.
2. Review the `DRAFT ONLY` notice and the missing-fields checklist.
3. Copy the text or export a PDF.
4. Open the official Online GD portal only when you are ready to file.
5. Bring the NID, purchase invoice, IMEI, and receipt to the police station if required.

### 10. Ask the Assistant

1. Open the **Assistant** tab.
2. Ask in English or Bangla, for example:
   - "How do I block my SIM?"
   - "সিম কীভাবে ব্লক করব?"
   - "What do I need for Online GD?"
   - "My bKash account is linked to the stolen SIM."
3. Read the cited answer and check the verified/unsupported badges.
4. If the Assistant refuses an out-of-scope question, treat that as a safety feature, not a failure.

### The first-hour checklist

- Move to safety and call **999** if there is immediate danger.
- Block the SIM with the operator.
- Freeze bKash, Nagad, and Rocket.
- Lock the device with Google Find Hub or Apple Find My.
- Change the Google/Apple account password and revoke sessions.
- Log out of social and messaging accounts.
- Prepare the GD with NID, invoice, IMEI, and receipt.
- Keep the incident updated in Guardian AI so the reviewer sees the latest state.

---

## User guide: admin dashboard

### Start the stack

The fastest path is Docker Compose:

```bash
cp backend/.env.example backend/.env
# Set JWT_SECRET, FIELD_ENCRYPTION_KEY, and BOOTSTRAP_ADMIN_PASSWORD in backend/.env
docker compose up --build -d
```

Open:

- Dashboard: `http://localhost:3000`
- Backend health: `http://localhost:8000/health`
- API docs: `http://localhost:8000/docs`

### Sign in

Use the bootstrap admin email and the password you set in `BOOTSTRAP_ADMIN_PASSWORD`. In development, the seed script can create a documented demo admin; never use the development defaults in a public deployment.

### Review an incident

1. Open **Overview** and check the live emergency card.
2. Read the Sentinel brief: severity, confidence, freshness, and recommended actions.
3. Open **Why this brief?** to see the evidence and sources behind it.
4. Go to **Incident Review** and select the incident.
5. Choose **Build response dossier**.
6. Review the summary, readiness score, timeline, missing information, action plan, draft, citations, and trust badges.
7. Use **Case Files** to copy the GD, download a PDF, or open the official Online GD portal.
8. Record the outcome in the audit trail.

### Guard devices

- Inspect arm state, battery, connectivity, and latest telemetry.
- Request a location ping only with a recorded reason.
- Admins can cancel a command while it is pending or delivered.
- Remember that remote commands are reviewed actions, not silent surveillance.

### Run a lockdown

1. Open **Overview** or the **Lockdown Command Center** when a live emergency is present.
2. Confirm the device, owner, incident, and location freshness.
3. Queue `engage_lockdown` with a written reason. The command is FCM-woken and also delivered on the next telemetry poll.
4. Watch the command timeline for `acknowledged`, `failed`, or `rejected`.
5. Use `stop_siren` or `end_lockdown` only after the situation is verified. Releasing a lockdown requires the typed confirmation phrase and does not disarm Guard.

### Hand over to AI Autopilot

1. Open **AI Command Center** and review the Autopilot panel.
2. Choose `observe` (recommendations only) or `draft` (drafts, check-ins, notifications, consent-gated SMS).
3. Set budgets and limits, or keep the free-tier defaults (120K tokens/day, 60 calls/day, 90-second minimum interval, 6 actions/hour).
4. Press **Hand over to AI**. The HUD and activity rail appear; tabs auto-cycle until you interact.
5. Press **Resume control** to disarm and receive a handover summary.

### Test the TextBee escalation (sandbox only)

1. Save a primary emergency contact with consent from the Android app.
2. Generate a backend-AI draft for an active incident.
3. Enable `auto_emergency_contact` in the Autopilot panel, with a verified TextBee API key and device ID in `backend/.env`.
4. Trigger a sandbox incident and confirm the activity feed records the escalation and the SMS status.
5. Never test with a real victim's contact unless they have consented to the test.

### AI and ML monitoring

- **AI & ML Monitor** shows request counts, fallback rate, latency, and token usage.
- **Knowledge** shows the verified source inventory and retrieval health.
- **Audit** shows administrative and AI interaction history.
- Fallback and saved-fixture results are labelled; the UI never presents them as live model output.

### Hosted demo

The repository includes a Render Blueprint for a hosted deployment. A previously deployed demo is available at:

- Dashboard: `https://guardian-dashboard-e7b6.onrender.com`
- Backend health: `https://guardian-api-edy8.onrender.com/health`
- API docs: `https://guardian-api-edy8.onrender.com/docs`

Render free services sleep after inactivity, so the first request can take 30-60 seconds. The Android release client uses longer timeouts to tolerate cold starts. Do not use the hosted demo for real incidents.

---

## Run it locally

### Prerequisites

| Tool | Version |
|---|---|
| JDK | 17 |
| Android Studio / Android SDK | API 36 compile, API 24 minimum |
| Python | 3.11+ |
| Node.js | 20+ |
| Docker Desktop | Optional but recommended for PostgreSQL, Redis, and the full stack |

### Option A: Docker Compose

```bash
cp backend/.env.example backend/.env
```

Set at least:

```dotenv
APP_ENV=development
JWT_SECRET=replace-with-a-random-32-plus-character-secret
FIELD_ENCRYPTION_KEY=replace-with-a-generated-fernet-key
BOOTSTRAP_ADMIN_EMAIL=admin@example.com
BOOTSTRAP_ADMIN_PASSWORD=replace-with-a-strong-password
```

Generate the Fernet key:

```bash
python -c "from cryptography.fernet import Fernet; print(Fernet.generate_key().decode())"
```

Start:

```bash
docker compose up --build -d
docker compose logs -f backend
```

### Option B: Backend manually

```powershell
python -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install -r backend\requirements.txt
Copy-Item backend\.env.example backend\.env
alembic -c backend\alembic.ini upgrade head
$env:PYTHONPATH="backend"
python -m uvicorn app.main:app --host 127.0.0.1 --port 8000 --reload
```

On macOS/Linux:

```bash
python3 -m venv .venv
source .venv/bin/activate
pip install -r backend/requirements.txt
cp backend/.env.example backend/.env
alembic -c backend/alembic.ini upgrade head
PYTHONPATH=backend uvicorn app.main:app --host 127.0.0.1 --port 8000 --reload
```

### Option C: Dashboard manually

```bash
npm --prefix dashboard install
npm --prefix dashboard run dev
```

Create `dashboard/.env.local`:

```dotenv
NEXT_PUBLIC_API_URL=http://localhost:8000/api/v1
BACKEND_URL=http://127.0.0.1:8000/api/v1
```

For local-only auto-login, you may add `NEXT_PUBLIC_DEV_AUTO_LOGIN=true` plus a development email and password. Never set these in production. `.env.local` is gitignored.

Production build:

```bash
npm --prefix dashboard run build
npm --prefix dashboard run start
```

### Option D: Android against a local backend

For the emulator, the debug default is `http://10.0.2.2:8000`. For a physical device on the same Wi-Fi, set the LAN address in `local.properties`:

```properties
guardian.backend.url.debug=http://192.168.1.10:8000
```

For release builds, use an HTTPS URL:

```properties
guardian.backend.url.release=https://your-api.example.com
```

Then rebuild and install.

### Build and test commands

```powershell
.\gradlew.bat :app:compileDebugKotlin --console=plain
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleRelease
```

```bash
python -m pytest backend/app/tests/test_guardian_backend.py -q
npm --prefix dashboard run build
```

The backend regression suite passes, the dashboard production build passes its lint and type checks, and the Android release build succeeds with R8 shrinking and resource shrinking. The readiness check (`backend/scripts/demo_check.py`) reports **9/9 checks passed**.

---

## Configuration

### Backend environment

| Variable | Required | Purpose |
|---|---|---|
| `APP_ENV` | Yes | `development`, `test`, or `production`. Production refuses insecure defaults. |
| `DATABASE_URL` | Yes | SQLite for local work; PostgreSQL for production. |
| `REDIS_URL` | Optional | Rate limiting and cache backend; in-memory fallbacks exist. |
| `JWT_SECRET` | Production | HS256 signing secret, at least 32 random characters. |
| `FIELD_ENCRYPTION_KEY` | Production | Fernet key for server-side IMEI and trusted-contact encryption. |
| `BOOTSTRAP_ADMIN_EMAIL` | Optional | Email for the first admin account. |
| `BOOTSTRAP_ADMIN_PASSWORD` | Production | Password for the first admin. Required in production. |
| `GROQ_API_KEY` | Optional | Primary LLM provider. |
| `GEMINI_API_KEY` | Optional | Secondary LLM provider. |
| `EMERGENCY_PROVIDER` | Optional | `textbee` (default), `twilio`, or `mock`. |
| `TEXTBEE_API_KEY` | For SMS | TextBee API key. Without it, escalation fails visibly rather than faking success. |
| `TEXTBEE_DEVICE_ID` | For SMS | TextBee Android gateway device ID. |
| `TEXTBEE_BASE_URL` | Optional | Defaults to `https://api.textbee.dev`. |
| `PUBLIC_BASE_URL` | For SMS links | Public backend origin used to build the expiring emergency link. |
| `EMERGENCY_LINK_TTL_HOURS` | Optional | Emergency draft link lifetime, default 72 hours. |
| `AUTOPILOT_DAILY_TOKEN_BUDGET` | Optional | Initial autopilot token cap, default 120,000. |
| `AUTOPILOT_DAILY_CALL_BUDGET` | Optional | Initial autopilot call cap, default 60. |
| `AUTOPILOT_PROVIDER` / `AUTOPILOT_MODEL` | Optional | Initial autopilot model seed; change later via the admin API. |
| `ALLOWED_ORIGINS` | Optional | Comma-separated CORS origins for the dashboard. |
| `ACCESS_TOKEN_EXPIRE_MINUTES` | Optional | JWT access-token lifetime. |

If no LLM key is configured, Guardian AI uses the deterministic grounded fallback. This is a supported mode, not an error. Autopilot settings are seeded from environment variables only on first creation; afterwards the admin API is the source of truth.

### Dashboard environment

| Variable | Purpose |
|---|---|
| `NEXT_PUBLIC_API_URL` | Browser-visible API base URL. |
| `BACKEND_URL` | Server-side proxy target for `/api/backend/*`. |
| `NEXT_PUBLIC_DEV_AUTO_LOGIN` | Local development only. |
| `NEXT_PUBLIC_DEV_ADMIN_EMAIL` | Local development only. |
| `NEXT_PUBLIC_DEV_ADMIN_PASSWORD` | Local development only; never use in production. |

### Android build properties

| Property | Purpose |
|---|---|
| `guardian.backend.url.debug` | Debug backend URL. |
| `guardian.backend.url.release` | Release backend URL; use HTTPS. |
| `guardian.keystore.path` | Path to the upload keystore. Gitignored. |
| `guardian.keystore.storePassword` | Keystore password. Never commit. |
| `guardian.keystore.keyAlias` | Upload key alias. |
| `guardian.keystore.keyPassword` | Key password. Never commit. |

### Production checklist

- Set `APP_ENV=production`.
- Set a unique `JWT_SECRET` of 32+ characters.
- Set a valid `FIELD_ENCRYPTION_KEY`.
- Use PostgreSQL, not SQLite.
- Set `BOOTSTRAP_ADMIN_PASSWORD` before the first startup.
- Remove all `NEXT_PUBLIC_DEV_*` variables from the dashboard deployment.
- Keep `backend/.env`, `dashboard/.env.local`, `local.properties`, and keystores out of Git.
- Point the Android release build at HTTPS.

---

## Demo data and verification

The repository includes a deterministic demo seed and a readiness checker:

```powershell
$env:PYTHONPATH="backend"
$env:DEMO_OWNER_PASSWORD="choose-a-local-demo-password"
$env:BOOTSTRAP_ADMIN_PASSWORD="choose-a-local-admin-password"
python backend\scripts\seed_demo.py
```

With the backend running:

```powershell
python backend\scripts\demo_check.py
```

The seed is idempotent and refreshes timestamps so the live-map and Sentinel windows stay active. It creates a demo owner, a Guard device, a snatching incident near Mirpur 10, Guard telemetry, a case-file draft, and supporting events.

The readiness check verifies:

- backend health
- admin login
- live-map emergency freshness
- Sentinel brief and sources
- incident-agent dossier readiness and citations
- operations briefing
- Trust Layer rejection of a fake helpline
- Trust Layer verification of a real source
- AI monitoring

The documented result in `docs/DEMO_SCRIPT.md` is **9/9 checks passed**. Re-run the seed immediately before a live demo; stale Guard signals are intentionally downgraded.

---

## Project structure

```text
GUARDIAN/
├── app/                         Android app (Kotlin + Jetpack Compose)
│   ├── src/main/java/com/example/
│   │   ├── data/                API, local storage, repository, sync outbox
│   │   ├── domain/              Incident, dossier, Evidence Lens models
│   │   ├── guard/               Guard service, sensors, SMS, commands, OEM compat
│   │   └── ui/                  Screens, navigation, theme, view models
│   └── src/test/                JVM and Compose tests
├── backend/
│   ├── app/
│   │   ├── ai/                  Provider router, safety, trust verification
│   │   ├── api/v1/              Auth, users, incidents, protection, Guard, AI, admin
│   │   ├── core/                Config, database, security, rate limits, cache
│   │   ├── models/              SQLAlchemy entities
│   │   ├── rag/                 Hybrid retrieval pipeline
│   │   ├── schemas/             Pydantic DTOs
│   │   ├── services/            Case files, seeding, Guard logic
│   │   └── tests/               Backend regression suite
│   ├── alembic/                 Database migrations
│   └── scripts/                 Demo seed and readiness check
├── dashboard/
│   ├── src/app/                 Next.js app router and global styles
│   ├── src/components/          Overview, Command Center, Sentinel, dossier, map, trust
│   └── src/lib/                 API client, navigation, fixtures, utilities
├── ml/                          Training, evaluation, models, reports
├── knowledge_base/              Verified sources and processed documents
├── docs/                        Architecture, API, deployment, demo, prompt library
│   └── assets/                  Logo and README banner
├── infrastructure/docker/       Backend and dashboard Dockerfiles
├── docker-compose.yml           PostgreSQL + Redis + backend + dashboard
├── render.yaml                  Render Blueprint
└── README.md
```

---

## Security, privacy and responsible AI

Guardian AI is built for a hackathon evaluation and for real response work, so security and privacy are treated as product features, not paperwork. The full legal text is in [Terms and Conditions](#terms-and-conditions) and [Privacy Policy](#privacy-policy).

### Our data commitments

- **We do not sell, rent, or trade personal data.** There is no advertising, profiling, or data brokerage in the Service.
- **We do not use your personal data to train our own models.** The ML pipeline uses the public UCI HAR dataset, never user incidents.
- **We do not use Guardian AI for surveillance.** Location and emergency contacts require consent, contact numbers are masked, and the map shows the latest point, not a movement trail.
- **We collect the minimum the response needs.** AI monitoring stores token/latency metadata, not full prompts or answers; the optional tester logger is disabled by default.
- **You stay in control.** You can export your data, update consent, revoke contact sharing, disable AI processing, and delete your account.

### Security posture at a glance

| Control | Implementation |
|---|---|
| **Encryption in transit** | HTTPS/TLS for the API, dashboard, and release Android build; the release build refuses a non-HTTPS backend URL |
| **Encryption at rest** | Android Keystore AES-256-GCM for IMEI, contact phones, and tokens; server-side Fernet for IMEI, contact phones, and incident coordinates; bcrypt (12 rounds) for passwords |
| **Authentication** | JWT access tokens (60 min) and refresh tokens (14 days); Android tokens encrypted in DataStore; dashboard tokens held in `sessionStorage` and cleared when the tab closes |
| **Authorization** | Server-side RBAC (`admin`, `reviewer`, `user`); admin-only remote sync, lockdown, siren, location-ping, and cancellation actions; reason required and audited |
| **Consent gates** | Guard location requires explicit acknowledgement before arming and cannot be disabled while armed; incident GPS, emergency contact, AI processing, and notifications are user-controlled |
| **Data minimization** | Masked contacts and IMEI last-4 in lists; AI interaction ledger stores metadata only; 24-hour photo links, 72-hour emergency links, 14-day logs |
| **AI privacy** | IMEI, Bangladesh phone numbers, and precise coordinates are redacted before external LLM calls; sensitive payloads do not fall back to a second provider unless explicitly allowed |
| **Application hardening** | Pydantic validation, CORS allowlist, rate limiting on auth and AI endpoints, production config validation, fail-closed encryption, secrets excluded from Git |
| **Accountability** | Audit logs for admin, Guard, and AI actions; AI & ML Monitor; expandable activity history; DRAFT-ONLY watermarks |

### On the device

- Raw IMEIs and trusted-contact numbers are encrypted with Android Keystore AES-256-GCM and masked in the UI.
- Access and refresh tokens are encrypted before being written to DataStore; legacy plaintext values are migrated on startup.
- Encryption fails closed if the Keystore is unavailable.
- Evidence uses the Android Photo Picker, so no broad storage permission is requested.
- Location is used only for Guard and incident consent flows; the dashboard shows the latest point, not a movement history.
- Dialing 999, opening external portals, and sharing with trusted contacts require explicit confirmation.

### On the server

- JWT authentication with role-based access control.
- Fernet field encryption for IMEI, trusted-contact phone numbers, and incident coordinates.
- PII redaction before prompts leave for an external LLM.
- Production configuration validation rejects the default JWT secret, weak secrets, SQLite, and a missing Fernet key.
- Rate limiting on auth and AI endpoints.
- TTL caching for Sentinel briefs.
- Audit logs for administrative and AI interactions.
- AI output safety checks before a response is returned.

### Responsible AI

- The system never declares a phone stolen, identifies a suspect, or accuses a person.
- ML outputs describe motion context and anomalies only.
- The model is told to refuse when verified evidence is absent.
- Every generated case file is a draft with a visible watermark and missing-field checklist.
- Fallback and saved-fixture results are labelled; they are never presented as live model output.
- The Trust Layer marks unsupported phone numbers and URLs instead of letting them become instructions.
- 999 and the police GD remain the official path. Guardian AI prepares the victim; it does not replace the authorities.

### Secrets and repository hygiene

The following are intentionally excluded from Git:

- `backend/.env`, `dashboard/.env.local`, `.env`
- `local.properties`
- `*.jks`, `*.keystore`
- build outputs, `.gradle`, `.idea`, `.kotlin`
- `node_modules`, `dashboard/.next`
- SQLite databases and ML raw datasets

Development seed scripts contain documented demo defaults for local use. Set strong `BOOTSTRAP_ADMIN_PASSWORD` and `DEMO_OWNER_PASSWORD` values before any shared or public deployment. Never reuse demo credentials in production.

---

## Verified knowledge base

The Trust Layer and RAG pipeline are grounded in seven sources verified on **2026-11-16**:

| Source | Publisher | URL |
|---|---|---|
| Online GD lost and theft filing guide | Bangladesh Police | [gd.police.gov.bd](https://gd.police.gov.bd/) |
| National Emergency Service 999 | Bangladesh Police / NHD | [nhd.gov.bd/999](https://nhd.gov.bd/999) |
| IMEI verification and handset registration | BTRC / NEIR | [btrc.gov.bd](https://www.btrc.gov.bd/) |
| Android Find Hub lock and erase | Google | [google.com/android/find](https://www.google.com/android/find/) |
| Apple Find My and Lost Mode | Apple | [support.apple.com](https://support.apple.com/en-us/101593) |
| SIM blocking and replacement | GP / Robi / Banglalink / Teletalk | [grameenphone.com](https://www.grameenphone.com/personal/customer-service) |
| MFS account suspension | bKash / Nagad / Rocket | [bkash.com](https://www.bkash.com/en/help) |

Each document carries a publisher, retrieval date, last-verified date, language, jurisdiction, version, and trust level. Source metadata lives in `knowledge_base/metadata/sources.json`.

Helplines and portal requirements can change. Re-verify a source before relying on it in a real emergency.

---

## Machine learning

The ML pipeline is deliberately narrow and honest about its scope.

### Task A: device activity and context

- Dataset: UCI Human Activity Recognition Using Smartphones (10,299 windows, 30 participants, 561 features).
- Split: participant-aware, 21 train / 9 held-out test subjects.
- Model: `LinearSVC`.
- Result: **96.03% held-out accuracy**, **0.9608 macro F1**.
- Baselines: logistic regression, random forest, decision tree.

### Task B: motion anomaly detection

- Model: `OneClassSVM` trained on stationary baseline data.
- Result: **1.0000 ROC-AUC**, **0.9655 F1** on the reported evaluation.
- Purpose: flag sudden non-stationary motion, not identify theft.

### Explainability

Permutation importance exposes the sensor features that influenced a prediction. The reports and model card are in:

- `ml/reports/evaluation_report.md`
- `ml/reports/model_card.md`

### Important limitation

The UCI HAR dataset contains **no phone-theft labels**. The models classify activity context and motion anomalies. They must never be presented as a theft detector, a suspect identifier, or evidence that a crime occurred.

---

## Limitations and roadmap

### Known limitations

- Guard reliability depends on Android OEM battery policy and the permissions the owner grants.
- Hardware volume suppression depends on the accessibility service retaining key-filter access; another accessibility service with key filtering or an OEM routing the keys below the app layer can override it. The 10 ms volume cap and `MediaSession` fallback reduce this, but device-owner provisioning is the only absolute block.
- SMS and notification triggers require the relevant permissions and a working default messaging setup.
- GPS accuracy varies; the dashboard shows the latest point, not a guaranteed live trail.
- The LLM can still be wrong. Citations, fallback labels, and the Trust Layer reduce the risk; they do not eliminate it.
- The knowledge base is Bangladesh-focused and was verified on a specific date.
- The ML models are trained on public activity data, not real theft data.
- Render free services sleep after inactivity, so the hosted demo can be slow on the first request.
- Guardian AI does not integrate with police or BTRC systems and does not file a GD.

### Roadmap

- On-device Bangla voice intake.
- Stronger `READ_PHONE_STATE` and SIM-change verification on newer Android versions.
- Reviewer feedback loop and outcome tracking.
- More verified local sources and scheduled freshness checks.
- Optional evidence integrity hashing and chain-of-custody notes.
- Production hardening for multi-tenant deployments and key rotation.

---

## Documentation

| Document | Contents |
|---|---|
| [`docs/AI_HACKATHON_PLAN.md`](docs/AI_HACKATHON_PLAN.md) | Master build plan, AI design decisions, verification log |
| [`docs/API.md`](docs/API.md) | API surface and request/response notes |
| [`docs/DEPLOYMENT.md`](docs/DEPLOYMENT.md) | Environment variables, Docker, Render, Android release |
| [`docs/DEMO_SCRIPT.md`](docs/DEMO_SCRIPT.md) | Four-minute demo run of show and judge Q&A |
| [`docs/PROMPT_LIBRARY.md`](docs/PROMPT_LIBRARY.md) | Prompt and evaluation patterns |
| [`docs/ADMIN_PANEL_PLAN.md`](docs/ADMIN_PANEL_PLAN.md) | Dashboard design and operations plan |
| [`docs/SUBMISSION_FORM_ANSWERS.md`](docs/SUBMISSION_FORM_ANSWERS.md) | Data provenance, tooling, and responsible AI answers |
| [`ACTIVE_DEFENSE_PLAN.md`](ACTIVE_DEFENSE_PLAN.md) | Guard alarm and active-defense design |
| [`features-plan.md`](features-plan.md) | Feature inventory and delivery notes |

---

## FAQ

### Is Guardian AI an official police or government app?

No. It is an independent response companion. It prepares a draft and helps the victim take safe next actions. It does not file a GD, dispatch police, or replace 999.

### Does the AI decide whether my phone was stolen?

No. The AI summarizes evidence, retrieves verified procedures, and prepares a draft. It never declares a theft or identifies a suspect. The owner and the authorities make those decisions.

### What happens if the AI provider is down?

The deterministic grounded fallback produces the brief, dossier, action plan, and draft from the incident and verified knowledge. The UI labels the fallback so no one mistakes it for a live model response.

### Does it work without internet?

Core reporting, the Guard alarm, the first-response card, the draft GD, and the deterministic plan work offline. Cloud AI, dashboard sync, and the live map need connectivity.

### Does it share my location?

Only with explicit acknowledgement before arming Guard. While Guard is armed, location updates every 3 minutes (every 10 seconds for up to 5 minutes during an emergency) and can only be stopped by disarming Guard. The dashboard shows the latest point, not a continuous movement history.

### Can I use it outside Bangladesh?

The workflow and knowledge base are tuned for Bangladesh: 999, Online GD, BTRC/NEIR, local operators, and local MFS providers. The app can run elsewhere, but the guidance may not match local procedures.

### Why is the case file marked DRAFT ONLY?

Because Guardian AI must never impersonate an official filing. The draft helps the victim prepare the facts, checklist, and wording before visiting the police or the official portal.

### How do I reset the local demo data?

Re-run `backend/scripts/seed_demo.py`. It is idempotent and refreshes timestamps. For a clean database, remove the local SQLite file and run the migrations and seed again.

---

## Terms and Conditions

**Effective date:** 18 December 2026

**Who we are.** Guardian AI is an independent project created by **ABIR** and **Nishat** (the "Guardian AI team", "we", "us", or "our"). These Terms govern the Guardian AI Android app, the FastAPI backend, the Next.js admin dashboard, the hosted demo, emergency links, and the project repository (together, the "Service").

**Acceptance.** By installing, accessing, or using the Service, you agree to these Terms. If you do not agree, do not use the Service.

### 1. What Guardian AI is — and what it is not

Guardian AI is an AI-assisted response companion for mobile phone theft, loss, SIM compromise, and suspicious activity. It includes a Guard alarm, evidence tools, bilingual guidance, draft case files, an admin operations dashboard, and consent-based emergency-contact SMS.

Guardian AI is **not**:

- an emergency service, police force, government agency, telecom regulator, bank, or mobile operator;
- a replacement for **999**, the Bangladesh Police, the Online GD portal, BTRC/NEIR, your operator, your bank, or your own judgment;
- legal, financial, medical, or professional advice; or
- a tool for tracking a person, monitoring an adult without their knowledge, or conducting surveillance.

If there is immediate danger, call **999** or your local emergency number first.

### 2. No automated official actions

Guardian AI never files a General Diary, submits a police report, signs a document, calls an authority, blocks a SIM, freezes a wallet, or takes any official action for you. Every case file is a draft marked **DRAFT ONLY**. Every external action requires a human decision. AI output is a preparation aid, not a legal filing.

### 3. Eligibility, accounts, and authority

- You must be at least 13 years old. If you are under 18, use the Service only with the consent and supervision of a parent or legal guardian.
- Provide accurate account information and keep your credentials confidential.
- You are responsible for activity under your account and for the devices you register.
- Register only a device that you own or have lawful authority to protect.
- Save an emergency contact only if that person has agreed to share their name and phone number for emergency SMS alerts.

### 4. Acceptable use

You agree not to:

- use the Service to stalk, harass, threaten, monitor, or track any person without lawful consent;
- register a device you do not own or control, or use Guard covertly on someone else's phone;
- send false emergencies, trigger false lockdowns, or abuse the emergency-contact SMS feature;
- access another user's account, data, devices, or the admin console without authorization;
- probe, scan, or bypass authentication, authorization, rate limits, or other security controls, except through an authorized security-research channel;
- upload malware, unlawful content, or content that infringes another person's rights;
- impersonate police, a government agency, an operator, a bank, or any other person; or
- use the Service in violation of the laws of Bangladesh or any jurisdiction that applies to you.

We may suspend or terminate access for violations, security risk, or abuse.

### 5. Location, emergency contacts, and SMS

- Guard location sharing requires explicit acknowledgement before arming and cannot be disabled while Guard remains armed; disarm Guard to withdraw it. Incident GPS is optional. The map shows the latest consent-based point, not a continuous trail.
- Emergency-contact SMS is sent only when a primary contact has been saved with consent, a backend-AI draft exists, and the configured safety gates allow it. The contact receives a link to a draft case file that expires (default 72 hours).
- SMS delivery depends on the carrier, the TextBee gateway, and network conditions. We do not guarantee delivery, timing, or receipt.
- You are responsible for obtaining the emergency contact's consent and for removing them if they withdraw it.
- Never enter an emergency contact who has not agreed to receive sensitive SMS alerts.

### 6. AI limitations

AI output can be incomplete, outdated, or wrong. Retrieval, citations, trust badges, deterministic fallbacks, and human review reduce risk but do not eliminate it. The Service never declares that a theft occurred, identifies a suspect, or accuses a person. You remain responsible for verifying facts and for every decision you take.

### 7. Third-party services

The Service relies on third parties including Groq, Google Gemini, TextBee, Firebase Cloud Messaging, Render, OpenStreetMap, and GitHub. Their availability, terms, and privacy practices apply to their portions of the Service. We are not responsible for third-party outages, delays, content, or data practices.

### 8. Demo, hackathon, and evaluation use

The hosted demo is an evaluation environment. It may be reset, suspended, rate-limited, or deleted at any time and must not be used for a real emergency. Guardian AI is participating in an international AI builders hackathon; evaluation access does not create a production service-level agreement. For real use, deploy your own instance, configure your own secrets, verify local procedures, and comply with local law.

### 9. Intellectual property

The Guardian AI name, logo, mascot, designs, original documentation, prompts, models, and original code are the property of RM Abir (ABIR), Nishat, and Shan. The Project is proprietary software under the [Guardian AI Proprietary License](LICENSE); no open-source license or right to copy, modify, distribute, sell, or create derivative works is granted. Viewing, cloning, downloading, or forking the public repository does not waive any rights. Third-party libraries, models, datasets, map tiles, and services remain the property of their respective owners and are used under their licenses. Do not remove attribution or copyright notices or represent the Project as your own.

### 10. Privacy

Our [Privacy Policy](#privacy-policy) explains what we collect, why, how long we keep it, and how to exercise your rights. It is part of these Terms.

### 11. Disclaimers

THE SERVICE IS PROVIDED "AS IS" AND "AS AVAILABLE", WITHOUT WARRANTIES OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING FITNESS FOR A PARTICULAR PURPOSE, ACCURACY, RELIABILITY, AVAILABILITY, OR NON-INFRINGEMENT. We do not warrant that the Service will detect every theft, prevent every loss, deliver every alert, or produce a correct draft.

### 12. Limitation of liability

TO THE MAXIMUM EXTENT PERMITTED BY LAW, THE GUARDIAN AI TEAM WILL NOT BE LIABLE FOR ANY INDIRECT, INCIDENTAL, SPECIAL, CONSEQUENTIAL, OR PUNITIVE DAMAGES, OR FOR ANY LOSS OF DATA, DEVICE, MONEY, PROFITS, OR OPPORTUNITY, ARISING FROM OR RELATING TO THE SERVICE. OUR TOTAL LIABILITY FOR ALL CLAIMS WILL NOT EXCEED THE AMOUNT YOU PAID US TO USE THE SERVICE, IF ANY (THE HOSTED DEMO IS FREE). NOTHING IN THESE TERMS LIMITS RIGHTS THAT CANNOT BE LIMITED BY LAW.

### 13. Indemnity

You agree to indemnify and hold harmless ABIR, Nishat, and project contributors from claims, damages, liabilities, and expenses arising from your misuse of the Service, your violation of these Terms, or your infringement of another person's rights.

### 14. Changes, suspension, and termination

We may update these Terms, change features, or suspend the Service. Material changes will be reflected by the effective date. Continued use after a change means acceptance. You may stop using the Service at any time and may request account deletion in the app or by contacting us.

### 15. Governing law and disputes

These Terms are governed by the laws of the People's Republic of Bangladesh, without regard to conflict-of-law rules. Courts in Dhaka, Bangladesh have jurisdiction, unless mandatory local consumer law gives you another forum. Before formal action, contact us through the repository so we can try to resolve the issue.

### 16. Contact

Open an issue at [github.com/Abir7109/GUARDIAN-FINAL/issues](https://github.com/Abir7109/GUARDIAN-FINAL/issues). For security reports, use GitHub Security Advisories or contact the maintainers privately; do not publish exploit details.

---

## Privacy Policy

**Effective date:** 15 December 2026

**Data controller.** The Guardian AI project team — **ABIR** and **Nishat** — reachable through the project repository.

**Scope.** This Policy covers the Android app, the backend API, the admin dashboard, the hosted demo, emergency links, and the TextBee SMS escalation flow.

### 1. Our commitments

- We collect only what the response workflow needs.
- **We do not sell, rent, trade, or use your data for advertising.**
- **We do not use your personal data to train our own models.**
- **We do not use Guardian AI for stalking, surveillance, harassment, or any unlawful purpose.**
- Guard location and emergency-contact sharing require consent; Guard location withdrawal requires disarming Guard first. Incident GPS remains optional.
- We minimize what leaves the device and mask identifiers before AI calls.
- Guardian AI is designed to help a device owner respond to a theft, not to monitor people.

### 2. Data we collect

| Category | Examples | Why we need it | How it is handled |
|---|---|---|---|
| **Account and profile** | Email, optional phone, password hash, full name, language, district, role | Create and secure the account, localize the app, enforce roles | Passwords stored only as bcrypt hashes (12 rounds); never in plaintext |
| **Consent and preferences** | Guard location consent, incident GPS, AI processing, push, sync alerts | Honor your choices | Editable in profile/settings; Guard location withdrawal requires disarming Guard first |
| **Incidents and case files** | Category, title, description, occurred time, status, timeline events, AI summary, review notes, draft GD, missing fields | Document the incident and prepare the response dossier | Draft-only watermark; no official filing |
| **Device vault** | Brand, model, OS, IMEI, last 4 digits, SIM operator | Identify the device and prepare GD/IMEI guidance | IMEI encrypted with Fernet server-side and Android Keystore on-device; masked in UI |
| **Evidence** | File name, MIME type, SHA-256, notes, OCR result | Support the incident record | Photo Picker; photos stay on-device unless you explicitly sync |
| **Location** | Incident coordinates, Guard device last known point, Guard event coordinates when sharing is on | Show the latest emergency point and response context | Location is consent-gated; incident coordinates encrypted; map shows latest point only |
| **Emergency contacts** | Name, relationship, masked phone, encrypted phone, language, primary/emergency/SMS consent, verification | Send a consented emergency SMS with an expiring draft link | Encrypted at rest; masked in the UI; full reveal is audited and admin-only |
| **Guard telemetry** | Device fingerprint, label, manufacturer, model, Android/app version, security patch, permission states, arm/lockdown state, SIM state, battery, network type, last IP, last seen, FCM token | Operate Guard, show fleet status, deliver commands | Only for a registered device; location only when sharing is enabled |
| **Guard events and commands** | Event type, severity, note, command type, reason, status, timestamps, result/error | Trigger the alarm, audit remote actions, reconstruct the timeline | Reason required; commands audited; critical commands admin-only |
| **Intruder photos** | Front/rear captures, SHA-256, capture time, private link | Help the owner identify misuse | Only when the feature is enabled; 2 MB per image; 24-hour private link; device copies pruned after 3 days |
| **Optional tester diagnostics** | Device/tester/session IDs, app/Android version, level, tag, message, metadata | Debug field tests | **Disabled by default in production**; if enabled, retained 14 days and clearable by admins |
| **AI interaction metadata** | Feature, provider, model, fallback flag, latency, prompt/completion tokens, status, linked user/incident ID | Monitor quality, cost, safety, and fallback rate | The AI ledger stores metadata only, not raw prompt or answer text |
| **App activity analytics** | App open, session end, screen view, login, logout, duration, metadata, device fingerprint | Understand reliability and usage | Operational analytics; no screen content |
| **Audit logs** | Actor/attempted email, role, action, resource, IP address and forwarding source, user-agent, request path, details, timestamp | Security, accountability, and abuse prevention | Sign-in attempts, failed passwords, admin panel visits, and admin/AI actions are recorded; passwords and tokens are never logged |
| **Notifications** | Title, body, kind, target device, read state | Deliver in-app and push notifications | Visible to the intended account and authorized admins |
| **Emergency alert records** | Masked recipient, provider, status, SMS/call IDs, link hash, expiry, download count, error codes | Operate and audit SMS escalation | Recipient number masked in normal views |
| **Session data** | Access token, refresh token, role | Keep you signed in securely | Dashboard uses `sessionStorage` (cleared when the tab closes); Android encrypts tokens in DataStore; access token 60 minutes, refresh 14 days |

### 3. What we do not collect or do

- We do **not** sell, rent, or trade personal data.
- We do **not** collect advertising identifiers or build advertising profiles.
- We do **not** read your full SMS inbox or notification history for analytics. Guard processes incoming SMS commands and notification keywords **locally** to detect a trigger; only the resulting trigger event (and diagnostic logs, if the optional logger is enabled) leaves the device.
- We do **not** provide a continuous location trail in the dashboard. The map shows the latest consent-based point; recent Guard events may carry coordinates when sharing is enabled and are used for response context.
- We do **not** store full AI prompts or answers in the AI metrics ledger. Generated drafts are stored as part of your case file because that is the product feature.
- We do **not** use your incidents, contacts, or case files to train our own models.
- We do **not** collect contacts you did not add, and we do not upload your contact list.
- We do **not** keep passwords in plaintext.

### 4. How we use data, and our legal bases

We use data to:

- provide accounts, incidents, Guard protection, drafts, maps, notifications, and admin operations;
- detect an emergency trigger, raise the alarm/lockdown, and deliver an audited command;
- prepare grounded AI briefs, dossiers, and DRAFT-ONLY case files;
- send a consented emergency SMS with an expiring link;
- verify claims, redact identifiers, and enforce safety rules;
- monitor latency, fallback rates, token budgets, and service health;
- investigate abuse, secure the Service, and maintain audit records; and
- comply with applicable law.

Where required by law, our legal bases are: **contract** (core service), **consent** (location, emergency contacts/SMS, optional diagnostics, and AI processing where required), **legitimate interests** (security, abuse prevention, reliability, aggregated analytics), and **legal obligation** (lawful requests and record-keeping).

### 5. AI processing and providers

Guardian AI uses Groq and Google Gemini as runtime LLM providers, with a deterministic `rule-grounded-v1` fallback. Before any external AI call, we redact 15-digit IMEIs, Bangladesh phone numbers, and precise latitude/longitude decimals. Sensitive incident payloads are not routed to a secondary provider unless `LLM_ALLOW_SENSITIVE_FALLBACK=true` is explicitly configured.

Some **free-tier** AI providers may use prompts to improve their services under their own terms. We therefore minimize and redact what we send, and we recommend a paid or enterprise plan with stricter data terms for production deployments. Do not submit unnecessary sensitive information to any AI feature.

AI is advisory. It does not approve, close, or file anything, and it never declares a theft or names a suspect. Every case file remains a draft for human review.

### 6. Sharing and subprocessors

We share data only as needed to run the Service:

| Recipient | Purpose | Data involved |
|---|---|---|
| **Groq** | Primary LLM inference | Redacted prompt/context, token metadata |
| **Google Gemini** | Fallback LLM inference | Redacted prompt/context, token metadata |
| **TextBee** | SMS gateway for emergency contacts | Recipient phone number, deterministic SMS body, delivery metadata |
| **Firebase Cloud Messaging** | Wake a device for a pending command | Device push token, command wake-up payload |
| **Render** | Backend and dashboard hosting | Service data in transit and at rest |
| **OpenStreetMap** | Map tiles | IP address and viewed map area |
| **GitHub** | Source code, releases, issues | Content you choose to post |
| **Twilio (optional)** | Voice/SMS alternative | Phone number, message/call metadata |
| **Authorized admins/reviewers** | Incident review, fleet operations, safety | Role-limited access, audited actions |
| **Authorities** | Legal requests or immediate safety | Only as required by law or to prevent serious harm |

We do **not** sell data. We disclose data to authorities only where legally required, where necessary to protect a person from serious harm, or to defend legal claims.

### 7. International transfers

Our providers may process data outside Bangladesh, including in Singapore (Render hosting), the United States, and other locations where our AI, SMS, push, and map providers operate. We use HTTPS/TLS, data minimization, identifier redaction, and provider terms to protect transfers. By using the Service, you understand that your data may be processed in these locations.

### 8. Retention

| Data | Retention |
|---|---|
| Account and profile | Until you delete your account; soft-deleted immediately and purged by an administrator on request |
| Incidents, devices, case files, contacts | Until you delete them or an administrator purges them |
| Guard telemetry, events, commands | Operational lifetime of the device/account, plus audit retention |
| Device/tester logs | 14 days by default; admins can clear them |
| Intruder photo links | 24 hours; expired sessions are removed during cleanup; device copies are pruned after 3 days |
| Emergency contact links | 72 hours by default (configurable 1–168 hours); alert metadata is retained for audit until deletion |
| AI interaction metadata | Retained for monitoring and audit; no raw prompt/answer text |
| Audit logs | Retained for security and accountability, including sign-in and admin-panel IP/user-agent records |
| Dashboard session | `sessionStorage` until the tab closes; access token 60 minutes; refresh token 14 days |
| Sentinel brief cache | 45-second in-memory TTL |
| Backups | Residual copies may persist for a limited period where backup infrastructure is used |

### 9. Security

We maintain layered controls:

- **Transport security:** HTTPS/TLS for API, dashboard, and release Android builds. The release build refuses a non-HTTPS backend URL.
- **Password security:** bcrypt hashing with 12 rounds; plaintext passwords are never stored.
- **Token security:** JWT access tokens (60 minutes) and refresh tokens (14 days); Android tokens encrypted in DataStore; dashboard tokens in `sessionStorage`.
- **Field encryption:** Fernet encryption for IMEI, trusted-contact phone numbers, and incident coordinates; Android Keystore AES-256-GCM for on-device IMEI, contact phones, and tokens.
- **Access control:** server-side RBAC, admin-only remote sync/lockdown/siren/location-ping and cancellation actions, required reasons, masked contact numbers, and audited reveals.
- **Consent controls:** Guard location requires explicit acknowledgement before arming and cannot be withdrawn while armed; incident GPS, emergency-contact consent/SMS consent, AI-processing consent, and revocable contact shares remain separate choices.
- **AI privacy:** PII redaction before external calls, a sensitive-payload fallback guard, output safety checks, and a deterministic fallback.
- **Minimization and expiry:** metadata-only AI ledger, 24-hour photo links, 72-hour emergency links, 14-day logs, and short-lived caches.
- **Application hardening:** Pydantic validation, CORS allowlist, rate limiting on auth and AI endpoints, production configuration validation, fail-closed encryption, and secrets excluded from Git.
- **Security logging:** sign-in successes, failed password attempts, blocked sign-ins, admin-panel visits, and other audited actions record the timestamp, account or attempted email, role, IP address and forwarding source, user-agent, and request path. Passwords and authorization tokens are never logged. Audit records are readable only by authorized admins/reviewers.
- **Accountability:** audit logs, AI/ML monitoring, Guard event history, and DRAFT-ONLY watermarks.

No system is perfectly secure. If you discover a vulnerability, report it privately through GitHub Security Advisories or the maintainers. Do not test against other people's accounts or devices.

### 10. Your rights and choices

Depending on your jurisdiction, you may have the right to:

- **Access and export** your data. The API exposes `GET /users/me/export` for account, device, and incident data.
- **Correct** your profile through the app or `PATCH /users/me`.
- **Delete** your account through `DELETE /users/me` (soft delete) or by contacting us for administrator purge.
- **Withdraw consent** for Guard location after disarming Guard, and for incident GPS, AI processing, notifications, or emergency-contact sharing.
- **Revoke** a contact share at any time.
- **Object to or restrict** certain processing.
- **Port** your data using the export.
- **Complain** to your local data-protection authority. Please contact us first so we can try to resolve it.

We may need to verify your identity before acting on a request. Emergency contacts who are not account holders can ask the device owner to remove or revoke their details, or contact us through the repository.

### 11. Children

The Service is not directed to children under 13. If you are 13–17, use it only with parent or guardian consent and supervision. If we learn that we collected data from a child under 13, we will delete it.

### 12. Cookies and local storage

The dashboard does not use advertising cookies. It uses `sessionStorage` for session tokens and `localStorage` for the theme preference. Map tiles load from OpenStreetMap, which receives your IP address and the map area you view. The Android app uses local storage and encrypted DataStore for app state and tokens.

### 13. Changes to this Policy

We may update this Policy as the project evolves. The effective date at the top will change, and material changes will be reflected in the repository and release notes. Continued use after an update means acceptance.

### 14. Contact

Open an issue at [github.com/Abir7109/GUARDIAN-FINAL/issues](https://github.com/Abir7109/GUARDIAN-FINAL/issues). For security or privacy reports, use GitHub Security Advisories or contact the maintainers privately.

---

## License

**Copyright &copy; 2026 RM Abir (ABIR), Nishat, and Shan. All rights reserved.**

Guardian AI is **proprietary software**, not open source. The source code, Android app, backend API, dashboard, machine-learning pipeline, prompts, documentation, designs, screenshots, name, logo, mascot, and other original materials in this repository are the property of RM Abir (ABIR), Nishat, and Shan.

No permission is granted to copy, reproduce, modify, distribute, publish, sublicense, sell, create derivative works from, train models on, or commercially use any part of this project without prior written permission from the copyright holders. Viewing, cloning, downloading, or forking the public repository does not grant a license or waive any rights. The full terms are in [`LICENSE`](LICENSE).

Third-party libraries, models, datasets, map tiles, and services remain under their own licenses and terms. For permission requests, licensing inquiries, or infringement reports, contact [rahikulmakhtum147@gmail.com](mailto:rahikulmakhtum147@gmail.com), visit [RM Abir's portfolio](https://rmabir71.vercel.app/), or open a private security/licensing inquiry through [GitHub](https://github.com/Abir7109).

---

## Tools and AI stack

### What the product is built with

| Layer | Tools and services |
|---|---|
| **Android** | Kotlin, Jetpack Compose, Material 3, Room, WorkManager, DataStore, Retrofit/OkHttp/Moshi, Firebase Cloud Messaging, CameraX, ML Kit OCR, Android Keystore AES-256-GCM |
| **Backend** | Python 3.11+, FastAPI, Uvicorn, SQLAlchemy 2, Alembic, Pydantic v2, JWT + RBAC, Fernet field encryption, httpx, reportlab, pytest |
| **Dashboard** | Next.js 15 (App Router), React 19, TypeScript, Tailwind CSS, Recharts, Leaflet + OpenStreetMap, lucide-react, jsPDF |
| **Data** | PostgreSQL 16 + pgvector, Redis 7, SQLite for local development |
| **Runtime AI** | Groq `openai/gpt-oss-120b`, Google Gemini `gemini-3.5-flash-lite`, hybrid BM25 + 128-d hashed-vector RAG, deterministic `rule-grounded-v1` fallback |
| **ML** | scikit-learn (`LinearSVC`, `OneClassSVM`), NumPy, pandas, joblib, permutation-importance XAI |
| **SMS escalation** | **TextBee** Android-SIM SMS gateway (`/api/v1/gateway/send-sms`), optional Twilio voice |
| **Push and delivery** | Firebase Cloud Messaging HTTP v1 (manual `google-auth` + `requests` implementation), polled command inbox as fallback |
| **Deployment** | Docker Compose, Render Blueprint, signed APK builds in `apk/`, GitHub Releases |
| **Testing** | pytest, JUnit 4, Robolectric, TypeScript `tsc --noEmit`, `next build` |

### AI tools used to create Guardian AI

These are the AI-assisted development tools recorded in the project documentation (`docs/SUBMISSION_FORM_ANSWERS.md`, `docs/PROMPT_LIBRARY.md`, `PLAN_INTRUDER_PHOTOS.md`, and build config):

- **Google AI Studio** — prompt engineering, system-instruction testing, Gemini API tuning, and structured JSON prompt iteration.
- **opencode** — terminal AI coding agent used for implementation work, including the intruder-photo plan and repo-wide changes (`PLAN_INTRUDER_PHOTOS.md` records it as owner).
- **Cursor / VS Code with AI assistance** — day-to-day editing of the FastAPI backend, Next.js dashboard, Docker setup, and ML scripts.
- **Android Studio Ladybug / Meerkat** — Android, Kotlin, Jetpack Compose, and Robolectric work.
- **StitchMCP** — UI design and screen-generation MCP server used to prototype and validate Compose and Next.js layouts against the obsidian/lime design language.
- **Chrome DevTools MCP Server** — browser testing, accessibility checks (contrast and touch targets), and Core Web Vitals diagnosis on the Next.js dashboard.
- **Filesystem & Codebase Tooling MCP Server** — structured repository inspection, test execution, and migration orchestration with access scoped to the workspace and localhost.

The runtime AI (Groq, Gemini, scikit-learn, RAG) is separate from the development assistants: the shipped product never depends on the assistants used to write it.

### How token use was managed during development

- **Durable context files instead of repeated context.** `metadata.json`, `docs/API.md`, `docs/PROMPT_LIBRARY.md`, `AI_AUTOPILOT_PLAN.md`, `features-plan.md`, and `knowledge_base/metadata/sources.json` act as persistent project memory. AI assistants could resume from the plan and contracts instead of re-deriving the architecture on every prompt.
- **Plan-first, verify-later workflow.** Large features were written as plans with acceptance checklists (`AI_AUTOPILOT_PLAN.md`, `ACTIVE_DEFENSE_PLAN.md`, `PLAN_INTRUDER_PHOTOS.md`). The plan doubles as a handoff document, so follow-up prompts stay short and targeted.
- **Reusable prompt library.** System safety prompts, RAG prompts, GD-draft prompts, and evaluation prompts live in `docs/PROMPT_LIBRARY.md` and `backend/app/ai/`, so they are tuned once and reused.
- **Scoped MCP tooling.** StitchMCP, Chrome DevTools MCP, and the Filesystem server were restricted to the workspace and localhost, which keeps tool output focused and avoids broad, expensive repo scans and unnecessary network context.
- **Small-model-first production defaults.** Gemini Flash-Lite and Groq `gpt-oss`-class free models are the defaults; expensive models were not used as the routine path, and paid fallback is explicitly disabled.

### How token use is optimized in the AI Autopilot

The Autopilot is the strongest expression of the same discipline. Idle ticks cost **zero tokens**; LLM calls are debounced to a 90-second minimum; a daily budget of **120K tokens / 60 calls** is enforced from an `AIInteraction` ledger; prompts are compressed into compact JSON digests with explicit output caps; event cursors dedupe work; and the deterministic fallback keeps the duty officer functional at **zero token cost** when the free tier is exhausted. The HUD and AI & ML Monitor expose tokens per action and usage against the caps, so cost is observable instead of guessed. See [Token budgets and optimization](#token-budgets-and-optimization) for the full mechanism.

---

## Credits

**Created by ABIR and Nishat**, co-creators of Guardian AI.

Guardian AI combines an Android app, a FastAPI backend, a Next.js operations dashboard, a grounded RAG pipeline, and a scikit-learn ML pipeline. It was built by ABIR and Nishat as an international AI builders hackathon project for the Bangladesh phone-theft response context.

**Copyright &copy; 2026 RM Abir (ABIR), Nishat, and Shan. All rights reserved.** See [`LICENSE`](LICENSE).

> **Guardian AI prepares the next safe action. It does not replace 999, the police, or your own judgment.**

# Guardian AI Admin Panel — Full Implementation Plan and Change Log

Status: IN PROGRESS
Created: 2026-11-27
Owner: Guardian AI engineering

This document is the working plan and the authoritative change log for the
admin-panel expansion. Every completed change must be recorded in the
"Implementation Log" section with exact files, behavior, tests, and any
limitations.

## 1. Objective

Build the Guardian AI admin panel end-to-end around:

1. A live map of all Guard devices.
2. Mandatory location pings every 3 minutes while Guard is armed.
3. Emergency visibility in the admin panel, including a global banner.
4. Automatic AI case files generated on-device at trigger time and enhanced by
   the backend AI after sync.
5. Structured case-file viewing and downloadable PDF in the dashboard.
6. An audited Guard command center:
   - reviewer/admin check-in requests;
   - admin-only location ping requests;
   - required reason;
   - command history;
   - cancellation of pending commands.

Existing tabs and workflows remain: Overview, Incident Review, Users & Roles,
Knowledge Base, AI & ML Monitor, Audit Logs.

Out of scope for this iteration:

- Remote lock/wipe or other privileged remote actions.
- Location history/trails. Only the latest location is stored.
- Live video/audio streaming.
- Server-side PDF storage.
- SMS gateway changes.

## 2. Locked Product Decisions

- Guard command center is implemented end-to-end first, then expanded by the
  live map, emergency feed, and case files.
- `request_checkin`: reviewer or admin.
- `request_location_ping`: admin only.
- Routine location sharing is mandatory every 3 minutes while armed. This
  supersedes the earlier opt-in-only decision for routine map sharing.
- The 3-minute sharing requirement must be disclosed during Guard setup.
- Devices without location permission can still arm but are marked
  "location off" and excluded from the map. They must not be silently tracked.
- Emergency location updates run every 10 seconds during an active Guard
  response, then stop with the existing 5-minute location-sharing window.
- Case files are generated on-device immediately at trigger time and synced to
  the backend. The backend automatically creates an AI-enhanced version when
  sync completes. If no LLM key is available, the deterministic draft remains.
- Case files are always marked `DRAFT ONLY — NOT AN OFFICIALLY SUBMITTED
  GENERAL DIARY`.
- PDF is generated client-side in the dashboard with `jspdf`; no server-side
  PDF storage.
- Map stack is Leaflet + OpenStreetMap, with attribution.
- Reviewer and admin can view the live map and case files. Only admin can queue
  location pings.
- `request_location_ping` is accepted while armed without a local PIN because
  routine location sharing is already mandatory while armed. All other
  privileged commands remain rejected unless local Guard PIN authorization is
  added later.
- Latest location only; no movement trail.
- Case file is generated for every Guard trigger that creates or links an
  incident, not for every warning event.

## 3. Current Baseline

Before this work:

- Backend tests: 5 passed.
- Android unit tests: 16/16 passed.
- Dashboard production build: passed.
- Guard is disarmed on the Samsung test device.
- Only Samsung `RFCX20WT3CL` is connected; Realme is disconnected.
- No release keystore exists.
- Existing admin dashboard is a single client component with tabs:
  overview, incidents, guard, users, knowledge, monitoring, audit.
- Existing backend admin APIs cover dashboard, Guard devices/events/commands,
  incidents review, users/roles, knowledge, audit, and AI monitoring.
- `GuardDevice` has no latest-location fields.
- `GuardHeartbeatRequest` has no location-sharing flag.
- `GuardTelemetryWorker` handles only `request_checkin` and rejects location
  pings.
- `GuardProtectionService` runs as `specialUse` only.
- `GuardLocationSharingService` sends SMS every 10 seconds and requires a valid
  sender; it does not upload to the backend.
- `ReportDraft` exists and `/ai/report-draft` exists, but case-file generation is
  manual and there is no admin case-file API/UI.
- Incident sync outbox payload omits latitude/longitude even though the local
  incident stores them.
- No Leaflet or jsPDF dependency exists in the dashboard.
- Only migration `001_initial_schema.py` exists.

## 4. Architecture and Data Flow

### 4.1 Armed periodic location

1. User arms Guard.
2. `GuardProtectionService` starts and loads Guard settings.
3. Every 180 seconds, while armed and not in emergency mode:
   - capture a balanced-accuracy location;
   - upload to `POST /api/v1/guard/location`;
   - backend updates `GuardDevice` latest-location fields.
4. When disarmed, the service stops and pings stop.
5. Heartbeats include `location_sharing=true/false` so the admin can distinguish
   "armed with location" from "armed without location permission".

### 4.2 Emergency flow

1. Guard trigger fires (SMS, notification, SIM, etc.).
2. `GuardEmergencyOrchestrator` creates or reuses a local incident.
3. The incident is linked to the trigger source, sender, device, and location.
4. `GuardLocationSharingService` starts even when there is no valid SMS sender.
5. Every 10 seconds, while the emergency window is active:
   - capture a high-accuracy location;
   - upload to `POST /api/v1/guard/location` with source `emergency`;
   - send the existing SMS reply if a valid sender exists;
   - if upload fails, queue a `location_update` GuardEvent with lat/lng.
6. A local case-file draft is generated and stored in
   `IncidentEntity.reportDraftText`.
7. An `incident_case_file` outbox item is enqueued.
8. Existing incident/event/checklist outbox items sync as before.

### 4.3 Case-file sync and AI enhancement

1. Device syncs `incident_case_file` to `/sync/outbox`.
2. Backend creates a `ReportDraft` with:
   - `is_official_gd=false`;
   - structured payload from canonical incident data;
   - the on-device draft text;
   - source metadata `on_device`.
3. Backend enqueues a background AI enhancement task.
4. The task builds an AI-enhanced draft using only confirmed fields, stores a new
   `ReportDraft` version with source `backend_ai`, logs AI usage and audit.
5. If the LLM is unavailable, the deterministic draft is stored and the
   on-device draft remains the latest usable version.

### 4.4 Admin live map and emergency feed

1. Dashboard polls `GET /api/v1/admin/guard/live-map` every 10 seconds while
   authenticated.
2. Response includes all Guard devices and recent active emergencies.
3. Map shows latest locations, online/offline state, armed/lockdown state,
   battery, last-seen age, location age, and case-file status.
4. Emergency banner appears when active emergencies exist.
5. Emergency markers are visually distinct and link to the case file.

### 4.5 Command center

1. Admin/reviewer opens the Guard tab.
2. Command composer requires device, command, reason, and expiry.
3. Backend stores reason in `payload_json`, audit details, and command history.
4. Device polls pending commands on its existing telemetry worker cadence.
5. Check-in is acknowledged by enqueueing local sync.
6. Location ping captures and uploads a location, then acknowledges success or
   failure.
7. Admin can cancel a pending/delivered command; cancellation is audited.

## 5. Phase 1 — Backend

### 5.1 Models and migration

Files:

- `backend/app/models/entities.py`
- `backend/migrations/versions/002_guard_live_location.py`

Tasks:

- Add to `GuardDevice`:
  - `last_latitude`
  - `last_longitude`
  - `last_location_accuracy`
  - `last_location_at`
  - `last_location_source`
  - `location_sharing`
- Add migration `002_guard_live_location` with `down_revision =
  "001_initial_schema"`.
- Add columns in upgrade and remove them in downgrade.
- Keep fresh-database compatibility via `Base.metadata.create_all`.

### 5.2 DTOs

Files:

- `backend/app/schemas/dto.py`

Tasks:

- Add `location_sharing: bool = False` to `GuardHeartbeatRequest`.
- Add `GuardLocationPingRequest`.
- Add `AdminGuardCommandCreate.reason` and `expires_in_minutes`.
- Add `incident_case_file` to `SyncOutboxItem.entity_type`.
- Add optional `latitude`/`longitude` to `IncidentResponse` if safe to expose
  to the owning user; admin case-file response always exposes decrypted
  coordinates.

### 5.3 Guard APIs

Files:

- `backend/app/api/v1/guard.py`

Tasks:

- Add `POST /guard/location`.
- Update heartbeat to persist `location_sharing`.
- Update event ingestion to update device latest location from event lat/lng.
- Reject invalid coordinates and cross-account devices.
- Keep response shapes backward-compatible.

### 5.4 Admin APIs

Files:

- `backend/app/api/v1/admin.py`

Tasks:

- Extend `/admin/guard/devices` with location fields.
- Add `GET /admin/guard/live-map`.
- Add `GET /admin/case-files`.
- Add `GET /admin/incidents/{incident_id}/case-file`.
- Add optional admin-only `POST /admin/case-files/{incident_id}/regenerate`.
- Add command reason/expiry/role enforcement.
- Add `POST /admin/guard/commands/{command_id}/cancel`.
- Extend command listing with reason, requester, delivery/ack timestamps, and
  filters.

### 5.5 Case-file service and sync

Files:

- `backend/app/services/case_file.py` (new)
- `backend/app/api/v1/incidents.py`
- `backend/app/api/v1/ai.py` (refactor shared payload builder where practical)

Tasks:

- Build canonical structured case-file payload.
- Build deterministic draft.
- Enhance with `LLMRouter` in a background task.
- Store `ReportDraft` versions.
- Log `AIInteraction` and audit events.
- Handle `incident_case_file` outbox items idempotently.
- Skip duplicate backend AI enhancement.
- Add timeline event for case-file generation/enhancement.

### 5.6 Incident location sync fix

Files:

- `backend/app/api/v1/incidents.py`
- `app/src/main/java/com/example/data/repository/GuardianRepository.kt`

Tasks:

- Include lat/lng/accuracy/consent in incident outbox payloads.
- Persist encrypted coordinates in `IncidentLocation` during sync.
- Decrypt coordinates for admin case-file responses.
- Keep owner-facing behavior privacy-safe.

### 5.7 Backend tests

Files:

- `backend/app/tests/test_guardian_backend.py`

Tasks:

- Heartbeat + location ping + live-map.
- Event coordinate update.
- Reviewer cannot queue location ping; admin can.
- Command reason validation and cancel.
- Case-file sync and admin endpoints.
- Coordinate sync.
- AI fallback without keys.

## 6. Phase 2 — Android

### 6.1 Periodic pings

Files:

- `app/src/main/java/com/example/guard/service/GuardProtectionService.kt`
- `app/src/main/java/com/example/guard/GuardLocationHelper.kt`
- `app/src/main/AndroidManifest.xml`

Tasks:

- Add 3-minute loop while armed.
- Skip periodic ping while lockdown/emergency sharing is active.
- Add balanced/high accuracy modes.
- Update foreground-service type to `specialUse|location`.
- Update notification copy.
- Stop loop on disarm.

### 6.2 Location upload

Files:

- `app/src/main/java/com/example/guard/GuardLocationUploader.kt` (new)
- `app/src/main/java/com/example/data/remote/GuardianApiService.kt`
- `app/src/main/java/com/example/guard/GuardTelemetryWorker.kt`

Tasks:

- Add upload DTOs and endpoint call.
- Read access token from preferences.
- Skip offline-only sessions.
- Add `location_sharing` to heartbeat.
- Queue failed uploads as GuardEvents.

### 6.3 Emergency sharing

Files:

- `app/src/main/java/com/example/guard/GuardEmergencyOrchestrator.kt`
- `app/src/main/java/com/example/guard/service/GuardLocationSharingService.kt`
- `app/src/main/java/com/example/guard/GuardServiceController.kt`

Tasks:

- Start location sharing for every trigger with location.
- Allow backend-only mode without sender.
- Upload every 10 seconds.
- Keep SMS behavior when sender exists.
- Stop after existing 5-minute window.

### 6.4 On-device case file

Files:

- `app/src/main/java/com/example/guard/GuardCaseFileBuilder.kt` (new)
- `app/src/main/java/com/example/data/repository/GuardianRepository.kt`
- `app/src/main/java/com/example/guard/GuardEmergencyOrchestrator.kt`

Tasks:

- Build structured DRAFT ONLY case file with incident, trigger, device, masked
  IMEI, location, narrative, timeline, completed actions, missing fields.
- Store in `IncidentEntity.reportDraftText`.
- Add timeline event.
- Enqueue `incident_case_file` outbox item.
- Call at the end of emergency response.

### 6.5 Remote command policy

Files:

- `app/src/main/java/com/example/guard/GuardRemoteCommandPolicy.kt` (new)
- `app/src/main/java/com/example/guard/GuardTelemetryWorker.kt`
- `app/src/test/java/com/example/GuardCoreTest.kt`

Tasks:

- Allow check-in.
- Allow location ping only when armed, permission granted, and location enabled.
- Reject all other commands pending local PIN.
- Capture/upload location and ack success/failure.

### 6.6 Setup disclosure

Files:

- `app/src/main/java/com/example/ui/screens/GuardPermissionWizard.kt`
- `app/src/main/java/com/example/ui/screens/GuardScreens.kt`
- `app/src/main/java/com/example/ui/screens/GuardCopy.kt` if copy lives there.

Tasks:

- State mandatory 3-minute location sharing while armed.
- State emergency 10-second updates.
- State map visibility requirement.
- Do not add an opt-out while armed.

### 6.7 Android tests

- `GuardCaseFileBuilderTest` in `GuardCoreTest`.
- `GuardRemoteCommandPolicyTest`.
- Verify no raw IMEI/phone in draft.
- Build debug APK.

## 7. Phase 3 — Dashboard

### 7.1 Dependencies and API types

Files:

- `dashboard/package.json`
- `dashboard/src/lib/api.ts`

Tasks:

- Add `leaflet`, `@types/leaflet`, `jspdf`.
- Add live-map, emergency, case-file, command types.
- Add role storage/state.

### 7.2 Live map

Files:

- `dashboard/src/components/LiveGuardMap.tsx` (new)
- `dashboard/src/app/page.tsx`
- `dashboard/src/app/globals.css`

Tasks:

- Leaflet map with OSM tiles and attribution.
- Markers for armed/online, offline, emergency, no-location.
- Sidebar list sorted by emergency, online, offline.
- Popup details and case-file link.
- Preserve view across polls.
- Empty state.

### 7.3 Emergency banner

Files:

- `dashboard/src/app/page.tsx`

Tasks:

- Global sticky banner when active emergencies exist.
- Poll every 10–15 seconds.
- Pause when tab hidden.
- Link to live map.

### 7.4 Case Files tab

Files:

- `dashboard/src/app/page.tsx`
- `dashboard/src/components/CaseFileDetail.tsx` (new if useful)
- `dashboard/src/lib/pdf.ts` (new)

Tasks:

- List case files.
- Detail view with structured fields, timeline, missing information, full draft.
- Pending state.
- PDF download.
- Link from map and incident review.
- Admin-only regenerate action if endpoint added.

### 7.5 Command center

Files:

- `dashboard/src/app/page.tsx`

Tasks:

- Command composer with reason and expiry.
- Confirmation modal.
- Queued-until-next-sync warning.
- Command history table.
- Cancel pending action.
- Hide location ping for reviewers.

### 7.6 Dashboard build

- `npm --prefix dashboard run build`
- Manual browser verification.

## 8. Phase 4 — Documentation and Verification

Files:

- `docs/API.md`
- `features-plan.md`
- `ACTIVE_DEFENSE_PLAN.md`
- `README.md`
- This plan/change log.

Tasks:

- Document new endpoints and payloads.
- Document Android behavior and privacy disclosure.
- Document migration and dashboard dependencies.
- Record tests, builds, and manual results.
- Record limitations and follow-ups.

## 9. Acceptance Criteria

- Armed devices appear on the map and update every 3 minutes.
- Emergencies appear in the banner and map, with 10-second updates.
- Every Guard-triggered incident gets an on-device case file automatically.
- Backend AI enhancement is stored and visible in the admin panel.
- Admin can download a case-file PDF.
- Reviewer can request check-in; only admin can request location ping.
- Every command has a reason and is audited.
- Pending commands can be cancelled.
- No full phone number, IMEI, PIN, or precise coordinates in docs/logs.
- Backend tests, Android tests, and dashboard build pass.

## 10. Risks and Limitations

- 3-minute location pings increase battery usage; balanced accuracy is used.
- OEM background restrictions may delay pings; existing battery-optimization
  guidance still applies.
- 3-minute pings are not real-time; emergency mode is the real-time path.
- OSM tiles require internet and are subject to OSM usage policy; production
  scale should use a dedicated tile provider.
- AI case files are drafts only and must never be presented as official GD.
- Background AI enhancement may fail without LLM keys; deterministic fallback
  remains available.
- Command delivery can take up to the telemetry worker interval.
- No release/R8 verification is possible without a release keystore.
- Multi-OEM behavior remains unverified beyond Samsung.

## 11. Implementation Log

Record every completed change below. Add exact files, endpoints, schema fields,
tests, commands, and limitations. Do not remove earlier entries.

### 2026-11-27 — Planning baseline

- Confirmed baseline:
  - backend tests: 5 passed;
  - Android unit tests: 16/16 passed;
  - dashboard build: passed.
- Installed `pytest` into the available Python 3.14 environment because the
  baseline backend test command failed with "No module named pytest".
- Created this plan/change-log document.

### 2026-11-27 — Backend Guard location, case files, command center

- Schema (`backend/app/models/entities.py`, `backend/migrations/versions/002_guard_live_location.py`):
  - `GuardDevice` gained `last_latitude`, `last_longitude`, `last_location_accuracy`,
    `last_location_at`, `last_location_source`, `location_sharing`.
  - `ReportDraft` gained `source` (`on_device`/`backend_ai`/`manual`).
  - `SyncOutboxItem.entity_type` now documents/accepts `incident_case_file`.
- DTOs (`backend/app/schemas/dto.py`):
  - `GuardHeartbeatRequest.location_sharing`, `GuardLocationPingRequest`
    (`source` in `routine`/`emergency`/`command`/`event`).
  - `AdminGuardCommandCreate.reason` (3–500) and `expires_in_minutes` (1–1440).
- Guard telemetry (`backend/app/api/v1/guard.py`):
  - `POST /api/v1/guard/location` is the only path that sets
    `device.location_sharing = true`.
  - Heartbeat and event ingestion update latest location when coordinates are
    present but do not set `location_sharing`.
- Case-file service (`backend/app/services/case_file.py`):
  - Canonical `build_structured_payload` / `build_deterministic_draft` shared by
    sync, AI, and the dashboard; masked IMEI only; no raw coordinates in the
    AI prompt.
  - `store_on_device_case_file` (idempotent by incident + text),
    `latest_case_file`, `case_file_status`, `decrypt_incident_coordinates`.
  - `enhance_case_file(..., force=False)` runs in its own session as a
    background task; forced regeneration bypasses the current-AI check.
  - Sync handling for `incident_case_file` schedules AI enhancement.
- Incidents (`backend/app/api/v1/incidents.py`): coordinate encryption on
  create/update and case-file sync handling.
- AI (`backend/app/api/v1/ai.py`): `/ai/report-draft` now reuses the shared
  structured payload + deterministic draft builders; draft source `manual`.
- Admin APIs (`backend/app/api/v1/admin.py`):
  - `GET /admin/guard/devices` adds latest-location fields and
    `location_age_seconds`.
  - `GET /admin/guard/live-map` returns all devices plus 30-minute active
    emergencies (deduplicated by incident, linked device events, coordinates
    with device fallback, `case_file_status`).
  - `GET /admin/case-files` returns the latest draft per incident with
    `source`/`status` filters, preview, missing info, owner, timestamps.
  - `GET /admin/incidents/{incident_id}/case-file` returns payload, draft
    metadata/text, decrypted consented coordinates, timeline, owner, disclaimer.
  - `POST /admin/case-files/{incident_id}/regenerate` is admin-only (202,
    forced background enhancement, audited).
  - `POST /admin/guard/commands` requires a reason, stores it in
    `payload_json`/audit/history, and rejects reviewer location pings with 403.
  - `POST /admin/guard/commands/{command_id}/cancel` cancels pending/delivered
    commands only (409 otherwise) and audits the cancellation.
  - `GET /admin/guard/commands` supports `status`/`command` filters and returns
    reason, payload, requester, delivery/ack/expiry timestamps.
- Tests (`backend/app/tests/test_guardian_backend.py`):
  - Added live-map/location/case-file flow and command-center permission/cancel
    tests. `python -m pytest backend/app/tests/test_guardian_backend.py -q`
    → **7 passed** (only sklearn version warnings).

### 2026-11-27 — Android Guard sharing, case files, remote commands

- API/DAO: `GuardianApiService` heartbeat `location_sharing`,
  `GuardLocationPingReq`, `POST api/v1/guard/location`; `Daos.getEventsForIncident`;
  `GuardConstants.ROUTINE_LOCATION_INTERVAL_MS = 180_000L`.
- New files:
  - `GuardCaseFileBuilder.kt` — deterministic DRAFT ONLY text, masked IMEI,
    last-10 timeline, missing-information detection.
  - `GuardRemoteCommandPolicy.kt` — check-in/location-ping/reject decisions;
    location ping requires armed + permission + location enabled.
  - `GuardLocationUploader.kt` — bearer-token location upload with source.
- `GuardianRepository`:
  - Adds consented lat/lng to incident upsert payloads (create + re-enqueue).
  - `generateGuardCaseFile` stores `reportDraftText`, inserts a local
    `case_file_generated` timeline event, enqueues `incident_case_file`, and
    triggers `IncidentSyncWorker`.
- `IncidentSyncWorker`: recursive JSONArray/JSONObject conversion for Moshi.
- `GuardTelemetryWorker`: heartbeat reports location-sharing state; commands use
  the policy, upload location pings, and acknowledge success/failure.
- `GuardProtectionService`: routine location loop (5s initial delay, then every
  3 minutes while armed + permission + location enabled) and dynamic FGS type
  including `FOREGROUND_SERVICE_TYPE_LOCATION`; manifest
  `foregroundServiceType="location|specialUse"`.
- `GuardLocationSharingService`: sender optional (backend-only mode), uploads
  emergency location every 10s and sends SMS when a sender exists.
- `GuardEmergencyOrchestrator`: starts location sharing whenever an incident
  exists and generates the on-device case file in a guarded try/catch.
- Setup disclosure: `GuardCopy.locationSharingDisclosure`; wizard step
  `disclosure` rendered after the rationale; corrected Bangla precise-location
  title to "সঠিক লোকেশন".
- Tests (`app/src/test/java/com/example/GuardCoreTest.kt`): added remote-command
  policy and on-device case-file masking/missing-information tests.
  `.\gradlew.bat :app:testDebugUnitTest --console=plain`
  → **BUILD SUCCESSFUL** (18 unit tests).

### 2026-11-27 — Dashboard live map, emergency banner, case files, command center

- Dependencies (`dashboard/package.json`): `leaflet ^1.9.4`, `jspdf ^4.2.1`,
  dev `@types/leaflet ^1.9.23`.
- Types (`dashboard/src/lib/api.ts`): Guard location fields, `LiveMapDevice`,
  `LiveMapEmergency`, `LiveMapResponse`, `CaseFileListItem`,
  `CaseFileDetail`, `GuardCommand`, `GuardCommandCreateResponse`.
- New `dashboard/src/components/LiveGuardMap.tsx`:
  - Leaflet + OSM tiles with attribution, dynamically imported client-side.
  - Markers for armed/online, online, offline, emergency, and no-location.
  - Sidebar sorted emergency → online → offline; popups include case-file links.
  - View is fitted once and preserved across 12-second polls; empty overlay.
- New `dashboard/src/lib/pdf.ts`: client-side jsPDF case-file PDF with
  disclaimer, incident/device/location fields, coordinates, actions, missing
  information, timeline, full draft, AI/source metadata, and page footers.
- `dashboard/src/app/page.tsx`:
  - New tabs: **Live Map** and **Case Files**; role stored in sessionStorage.
  - Global sticky emergency banner (12s polling, pauses when the tab is hidden,
    links to the map and case file).
  - Case-file list with incident-status filter; detail view with structured
    fields, pending state, timeline, missing info, full draft, PDF download,
    and admin-only regenerate.
  - Links from map emergencies and the incident review panel.
  - Guard command center: composer (device, command, reason, expiry), reviewer
    location-ping hidden, confirmation modal, queued-until-next-sync warning,
    filterable history table, and cancel for pending/delivered commands.
- Styling (`dashboard/src/app/globals.css`): dark Leaflet container/popup and
  attribution styles.
- Verification: `npx tsc --noEmit` clean;
  `npm --prefix dashboard run build` → **compiled successfully** (route `/`
  144 kB, 247 kB first load).

### 2026-11-27 — Documentation and verification

- Updated `docs/API.md` with Guard telemetry, admin live-map/case-file APIs,
  command-center permissions/reason/cancel rules, and the
  `incident_case_file` sync entity.
- Updated `README.md` with the Leaflet/jsPDF dashboard stack, Guard location
  behavior, draft-only case files, and command-center privacy notes.
- Verification commands:
  - `python -m pytest backend/app/tests/test_guardian_backend.py -q` → 7 passed.
  - `.\gradlew.bat :app:testDebugUnitTest --console=plain` → BUILD SUCCESSFUL.
  - `npm --prefix dashboard run build` → passed.
- Remaining follow-ups:
  - Manual browser verification of the live map, banner, case files, PDF, and
    command center against a running backend.
  - Multi-OEM/background-restriction validation for 3-minute pings.
  - Production tile provider and release/R8 verification.

### 2026-11-28 — Full dashboard visual redesign, AI briefing, and AI Copilot

This entry records the complete admin-dashboard redesign and AI wiring work
requested after the functional admin-panel implementation. The old UI was
backed up before any redesign changes.

#### Objectives and constraints

- Replace the previous lime/dark dashboard with a cohesive emerald/cyan
  operations-console design.
- Reduce explanatory text and make operational data visual and scannable.
- Keep the sidebar fixed while the main content scrolls.
- Make the AI layer genuinely useful inside the panel:
  - live AI operations briefing;
  - grounded AI Copilot chat with citations;
  - per-incident AI readiness assessment;
  - per-incident AI summary generation;
  - richer AI monitoring data.
- Do not regress existing review, Guard command, live-map, case-file, user,
  knowledge, audit, or AI-monitoring behavior.

#### Backup and rollback

- Backup commit: `da783bb` (`feat: add fleet, review funnel and incident visuals to overview`).
- Git tag: `ui-backup-pre-redesign` → `da783bb`.
- Git branch: `backup/ui-pre-redesign` → `da783bb`.
- Both tag and branch were pushed to the deployment remote and to `origin`.
- An offline archive was kept locally for rollback (not committed).
- To restore the old UI:
  - `git checkout ui-backup-pre-redesign`, or
  - `git checkout backup/ui-pre-redesign`, or
  - extract the archive above.

#### Design system

- `dashboard/src/app/globals.css` gained a shared emerald/cyan token set and
  component classes:
  - tokens: `--bg: #070b14`, `--surface`, `--accent: #34d399`,
    `--accent-2: #22d3ee`;
  - layout: `.dashboard-bg`, `.app-shell`, `.sidebar-panel`, `.ambient-grid`;
  - surfaces: `.panel`, `.panel-soft`, `.stat-card`;
  - controls: `.field`, `.btn-primary`, `.btn-ghost`;
  - accents: `.badge`, `.ai-glow`, `.text-gradient`;
  - motion: `animate-fade-up`, `bar-grow`, keyframes, reduced-motion rules.
- The dashboard shell and remaining tabs were migrated from the old
  `#B6FF55`/`#171717` palette to the new slate/emerald palette.
- Login screen inputs/buttons now use `.field` and `.btn-primary`.

#### Shell and navigation

- Sidebar is fixed on desktop:
  `md:fixed md:inset-y-0 md:left-0 md:z-30 md:flex md:h-screen md:overflow-y-auto`.
- Main content offset: `md:py-8 md:pl-72 md:pr-8`.
- Navigation is grouped into **Operations** (Overview, Incident Review, Guard
  Devices, Live Map, Case Files) and **Governance** (Users & Roles, Knowledge
  Base, AI & ML Monitor, Audit Logs).
- Brand mark uses the emerald→cyan gradient; active nav items use an emerald
  indicator and gradient highlight.
- Header shows an “AI copilot ready” badge, backend connection state, and a
  shared refresh action.

#### Overview dashboard

`dashboard/src/components/OverviewDashboard.tsx` was rewritten around live
data and visual hierarchy:

- AI operations briefing hero:
  - fetches `GET /admin/ai/briefing` with the admin token;
  - shows provider/fallback status, active-emergency state, database state,
    provider readiness, today’s incident count;
  - integrity radial gauge, fleet-online ratio, AI fallback rate, critical
    signal count;
  - quick actions to live map, review queue, and briefing refresh.
- Four KPI stat cards with sparklines/progress: total incidents, awaiting
  review, Guard online, AI requests.
- Charts and operational panels:
  - Incident volume with 7/14/30-day range selector;
  - Review queue donut with zero-state gray ring;
  - Fleet posture;
  - Category mix;
  - AI health radial;
  - Guard event pulse by severity;
  - Review funnel;
  - Case-file pipeline;
  - Command outcomes;
  - Guard fleet device cards;
  - Recent incidents;
  - Live activity feed;
  - System health.
- All panels use shared `Panel`/`StatusPill`/`StatCard`/`Donut`/`Sparkline`
  primitives and responsive `xl` grids.
- Empty states are explicit; charts do not render misleading zero-value
  visuals.

#### AI Copilot

New `dashboard/src/components/AiCopilot.tsx`:

- Floating “Ask Guardian AI” button opens a right-side drawer.
- Uses `POST /ai/chat` with `{ query, language: "auto" }`.
- Renders:
  - grounded answers;
  - provider/model and fallback badges;
  - citation links with title, publisher, verification date, and source URL;
  - uncertainty notices;
  - suggested prompts when the conversation is empty.
- Error handling shows a readable assistant message instead of failing
  silently.
- Copy explicitly states that answers are limited to verified sources and that
  Guardian AI never files reports or blocks SIMs automatically.
- Mounted globally in `dashboard/src/app/page.tsx` with the admin token.

#### Incident review AI actions

`dashboard/src/app/page.tsx` now provides:

- **Assess readiness** → `GET /ai/assess/{incident_id}`:
  - GD readiness score with progress bar;
  - observed signals;
  - missing-information list;
  - recommended next action;
  - uncertainty notice.
- **Generate summary** → `POST /ai/summarise?incident_id={incident_id}`:
  - updates the selected incident and the incident list with the returned
    summary;
  - shows whether the response came from a provider or deterministic fallback.
- AI state resets when a different incident is selected.
- Existing review decision, notes, and case-file flow remain unchanged.

#### AI & ML monitoring tab

`dashboard/src/app/page.tsx` monitoring tab was upgraded from plain text to an
AI observability view:

- KPI cards: AI requests, fallback rate, average latency, tokens used.
- LLM provider panel with primary/fallback model names, configured/no-key
  badges, request and fallback totals.
- ML inference panel with model version, activity classifier, anomaly detector,
  loaded state, and logged inference count.
- Feature-breakdown bars sourced from `feature_breakdown`.
- Provider-breakdown list sourced from `provider_breakdown`.
- Recent AI interactions table (latest 20) with feature, provider, model,
  latency, tokens, success/fallback status, and timestamp.
- Empty states explain that Copilot or incident assessments generate telemetry.

#### Backend AI changes

`backend/app/api/v1/admin.py`:

- Imports and instantiates `LLMRouter`.
- Extends `GET /admin/ai-monitoring` with:
  - `feature_breakdown`;
  - `provider_breakdown`;
  - `recent_interactions` (latest 20 AI interactions with feature, provider,
    model, fallback, latency, tokens, status, timestamp).
- Adds `GET /admin/ai/briefing`:
  - returns `briefing`, `provider_used`, `model_used`, `used_fallback`,
    `generated_at`, and `stats`;
  - stats include total/active/awaiting incidents, online/total devices,
    lockdowns, critical events in 24h, top category, AI requests, and
    fallbacks;
  - uses the configured LLM with a deterministic fallback when no provider key
    is available.

`backend/app/api/v1/ai.py`:

- Reviewers and admins may include any incident’s context in `/ai/chat`:
  `if not inc or (inc.user_id != user.id and user.role not in {"reviewer","admin"})`.
- Owners still cannot access another user’s incident context.

`dashboard/src/lib/api.ts`:

- Added `AIInteraction`, `AIBriefing`, `AICitation`, `AIChatResponse`, and
  `AIAssessment` types.
- `AIMonitoring` now includes optional `feature_breakdown`,
  `provider_breakdown`, and `recent_interactions`.

#### Verification

- Dashboard production build:
  - command: `npm run build` (workdir `dashboard`);
  - result: compiled successfully, types valid;
  - route `/` 308 kB, first load 411 kB.
- Backend tests:
  - command: `python -m pytest backend/app/tests -q` (workdir repo root);
  - result: **7 passed** (only scikit-learn pickle version warnings).
  - Note: running pytest from `backend/` fails because the configured SQLite
    path is relative to the repo root; run from `E:\GUARDIAN`.
- Local API checks against `http://127.0.0.1:8000`:
  - `/health` → 200;
  - admin login → token;
  - `GET /api/v1/admin/ai/briefing` → 200 with deterministic fallback summary
    and stats;
  - `GET /api/v1/admin/ai-monitoring` → includes `feature_breakdown`,
    `provider_breakdown`, `recent_interactions`;
  - `POST /api/v1/ai/chat` → grounded answer with three citations and
    uncertainty notice.
- Local dashboard production server:
  - `npm run start` on `http://localhost:3000` → 200.

#### Git and deployment

- UI commits:
  - `fc67a12` — redesign admin overview with live charts and KPIs;
  - `fc5de70` — pin admin sidebar and streamline overview copy;
  - `da783bb` — add fleet, review funnel, and incident visuals;
  - `8f461ba` — redesign dashboard UI and wire AI copilot and briefing.
- `8f461ba` contains 7 files changed, 1,357 insertions, 614 deletions.
- Pushed to the deployment remote and `origin` `main`.
- Backup branch/tag also pushed to both remotes.
- Render dashboard deploy verified: live page chunk contains the new
  “Ask Guardian AI” UI.
- Render backend deploy was still pending at the time of this entry; live
  `/admin/ai/briefing` returns 404 until the backend service finishes
  redeploying.

#### Known limitations and follow-ups

- Render backend redeploy must finish before the live dashboard can load the
  AI briefing; until then the overview shows its briefing error/fallback state.
- The local development database was empty during verification, so all stats
  and charts showed zero-state behavior. Re-test with seeded incidents/devices
  for visual QA.
- No LLM API keys were configured locally; AI responses used the deterministic
  fallback. Configure `GROQ_API_KEY`/`GEMINI_API_KEY` to verify live provider
  output and provider badges.
- No automated UI tests or screenshot-based visual regression tests were added.
- Manual browser verification of the new shell, AI drawer, incident AI actions,
  and all restyled tabs against seeded data remains a follow-up.
- The AI Copilot is intentionally read-only: it does not file reports, queue
  commands, or change incident state.

### 2026-11-28 — Emergency GD pipeline, Assistant tab, action plans

- Emergency creation now immediately builds the prefilled `[DRAFT ONLY]` GD
  on-device, enqueues `incident_case_file`, and performs a direct outbox push
  when online. The incident, device name, and draft reach the admin case-file
  queue without waiting for the periodic worker.
- `GET /admin/incidents` now returns `device_name`, `case_file_status`, and
  `has_case_file`; case-file list/detail responses include `device_name` and
  `imei_masked`.
- Dashboard case files add **Copy GD**, **Online GD** (`gd.police.gov.bd`), and
  a police filing pack (draft, NID, invoice, IMEI, receipt) so reviewers can
  support filing at the nearest station without claiming the GD is submitted.
- Android removes the Incident Records tab and makes **Assistant** a first-class
  tab (Home, Assistant, Emergency, Activity, Profile). Incidents remain
  reachable from Home/Activity and the Emergency flow.
- Incident Detail adds an incident-aware **AI Action Plan** with critical
  SIM/MFS/999 steps, timeframes, completed flags, citations, and an offline
  deterministic fallback. Backend endpoint: `POST /ai/action-plan`.
- "Alert Trusted Contact" now opens an `smsto:` intent with the message
  prefilled (share-sheet fallback); the Home sync pill is tappable.
- The Profile privacy toggle now controls a real low-priority "Guardian sync
  complete" notification after queued outbox records sync (respects
  POST_NOTIFICATIONS on Android 13+).
- Verified: backend `7 passed`, Android `:app:testDebugUnitTest` BUILD
  SUCCESSFUL, dashboard `next build` successful.


### 2026-11-29 - AI Command Center and global command palette

- Added a new **AI Command Center** tab that turns the dashboard from a set of
  records into an operations console:
  - risk-ranked triage queue using incident status, category, age, GD
    readiness, missing fields, and AI summary presence;
  - fleet risk radar for armed-offline devices, lockdown, stale location,
    low battery, pending commands, and disabled defence settings;
  - operational readiness score, SLA aging buckets, live emergency strip, and
    deterministic AI ops insights;
  - AI operations briefing via `GET /admin/ai/briefing` with an always-available
    deterministic fallback when the backend is stale or offline.
- Added a global **command palette** (`Ctrl+K` / `Cmd+K`) that searches
  incidents, devices, users, case files, navigation tabs, and quick actions.
  Results open the relevant review or case-file view directly.
- The 12-second background poll now refreshes incidents, case files, guard
  devices, live map, and guard commands together so the Command Center stays
  current without a full page reload.
- Verified with `npm run build` in `dashboard`: compiled successfully, types
  valid; route `/` approximately 318 kB, first load approximately 420 kB.

### 2026-12-05 - Trigger reliability fix and tester diagnostics

#### Android trigger reliability
- Replaced the brittle inline keyword check with `GuardKeywordMatcher`: Unicode
  NFKC normalization, zero-width removal, punctuation/whitespace tolerance,
  common abbreviation expansion (`u`, `r`, `ur`, `wru`, `wryd`), "where you" ->
  "where are you", word-boundary and compact matching, and comma/semicolon/
  newline-separated multi-keyword support. Added 12 unit tests.
- `GuardTriggerManager` now logs every SMS/chat decision (armed/disarmed,
  matched/no-match, cooldown, pipeline failure) through `GuardRemoteLogger`; the
  alarm pipeline is wrapped so a failure is visible instead of silent.
- `GuardNotificationListenerService` rewritten: MessagingStyle + recursive
  extras extraction, group-summary processing, sender/reply-action detection,
  dedupe, and `onListenerConnected`/`onListenerDisconnected` rebind requests.
- Added an accessibility notification fallback
  (`TYPE_NOTIFICATION_STATE_CHANGED`) so WhatsApp/Telegram keywords still work
  when the notification listener cannot be enabled.
- Chat trigger access is now required to finish setup/arm:
  `GuardPermissions.messagingTriggerReady` accepts either the listener or the
  accessibility fallback; the permission wizard, home warning card, and Guard
  settings reflect the state.
- `GuardProtectionService` checks trigger access every 30 seconds while armed,
  posts a persistent warning notification when both channels are off, and
  cancels it when access returns.

#### Tester diagnostics pipeline
- New `GuardRemoteLogger` (bounded NDJSON queue, human-readable mirror, crash
  handler, session id, tester name), `GuardLogUploader` (120-entry batches,
  IO dispatcher), and `GuardDeviceLogWorker` (WorkManager, network constraint,
  exponential backoff, 10s upload throttle). Every log batch also triggers an
  immediate in-process flush (10s throttle) so logs arrive while the tester is
  using the app; a 15-minute periodic worker is the offline/OEM safety net.
- Backend `DeviceLog` model, `004_device_diagnostics` migration, and
  `/api/v1/diagnostics/logs` ingest/tail/delete endpoints keyed by
  `X-Guard-Log-Key` (`GUARD_LOG_INGEST_KEY`). Ingest is idempotent per device +
  `client_log_id`; logs also stream to daily JSONL files under `DEVICE_LOG_DIR`
  with `DEVICE_LOG_RETENTION_DAYS` pruning.
- Fixed SQLite naive-datetime serialization so `occurred_at`/`received_at` are
  returned as UTC (`Z`/`+00:00`) and the dashboard `after` cursor works.
- Made migration 004 idempotent: migration 001 runs
  `Base.metadata.create_all()` with the current models, so fresh databases
  already contain `device_logs`; 004 now creates only missing tables/indexes.
  Verified fresh `upgrade head`, `downgrade 003`, and re-`upgrade`.
- Added a **Tester Logs** dashboard tab: 2.5s polling with a `received_at`
  cursor, level/tester/device/tag filters, pause/resume, copy visible logs,
  admin clear, metadata expansion, and level counters. Wired into the sidebar
  and command palette.
- Pointed `dashboard/.env.local` `BACKEND_URL` at the deployed Render API so a
  dashboard running on the laptop reads the same backend the release APK
  uploads to (switch back to `http://127.0.0.1:8000/api/v1` for local backend
  development). No tester action is required to deliver logs.

#### Verification
- Backend: `python -m pytest backend/app/tests/test_guardian_backend.py -q`
  -> 14 passed (includes diagnostics ingest, auth, filtering, UTC cursor).
- Android: `:app:testDebugUnitTest --offline` -> 38 tests passed
  (GuardKeywordMatcherTest 12, GuardCoreTest 14, EvidenceLensParserTest 5,
  ExampleRobolectricTest 6, ExampleUnitTest 1); `:app:assembleDebug --offline`
  and `:app:assembleRelease --offline` successful; release APK rebuilt at
  `app/build/outputs/apk/release/app-release.apk` (45,976,035 bytes,
  12/5/2026 11:40:15 PM) after the immediate-flush/periodic-worker changes.
- Dashboard: `npx tsc --noEmit` and `npm run build` successful.
- Docs updated: `docs/API.md` diagnostics section; `docs/DEPLOYMENT.md` ingest
  key, log directory/retention, migration 004, and Android log key.
  `.gitignore` covers `backend/logs/` and `backend/test_device_logs/`.

#### Follow-ups
- Validate notification-listener/accessibility behavior on each tester OEM
  (Xiaomi, Oppo, Infinix, etc.); some ROMs require restricted-settings approval
  or aggressive battery settings.
- Deploy the backend/dashboard and distribute the rebuilt APK. As of the final
  check, the deployed Render API answers `/health` with 200 but
  `/api/v1/diagnostics/logs` with 404, so the backend changes must be deployed
  before tester logs can arrive; `dashboard/.env.local` already targets Render
  and the dashboard dev server must be restarted to pick it up. Render's
  `/tmp/guardian-device-logs` is ephemeral; the database remains the durable
  store.

### 2026-12-06 - Laptop-hosted tester log stack and auto-start

#### Deployment decision
- Switched from the Render-relay plan to a laptop-hosted backend so tester logs
  land directly on the team laptop. The 2026-12-05 diagnostics work was
  committed as `6a58c88` and pushed to the `render` remote (triggering a Render
  auto-deploy) before the pivot; the laptop path is now the active setup.

#### Local backend and storage
- Ran `python -m alembic -c backend/alembic.ini upgrade head` against the
  existing `backend/guardian_ai.db`; `device_logs` was created and Alembic is at
  `004_device_diagnostics`.
- Backend runs from the repo root as
  `python -m uvicorn app.main:app --host 127.0.0.1 --port 8000` with
  `PYTHONPATH=backend`, so the SQLite DB (`backend/guardian_ai.db`) and the
  JSONL mirror (`backend/logs/device-logs/`) stay on the laptop.
- Verified the dev admin (`admin@guardianai.app` / `GuardianAdmin!2026`) and the
  local API: ingest accepted a test batch, returned `stored_file`, and the admin
  tail endpoint returned the row.

#### Public phone -> laptop path
- Started ngrok 3.39.1 against port 8000 and validated the public URL
  `https://sulfonyl-preeruptively-uriah.ngrok-free.dev` with `/health` (200) and
  a diagnostics POST (accepted; duplicate detection also worked).
- Set `guardian.backend.url.release` in `local.properties` to the ngrok URL and
  rebuilt `:app:assembleRelease --offline`; generated BuildConfig verified
  `BACKEND_BASE_URL` = the tunnel URL and `GUARD_LOG_KEY` =
  `guardian-tester-logs`. APK:
  `app/build/outputs/apk/release/app-release.apk` (45,976,035 bytes,
  12/6/2026 12:04:07 AM).
- Dashboard `.env.local` now points `BACKEND_URL` at
  `http://127.0.0.1:8000/api/v1`; `npm run start` serves the dashboard on
  `http://127.0.0.1:3000` with the **Tester Logs** tab.

#### Auto-start and recovery
- Added `scripts/start-guardian-stack.ps1`: idempotent port checks; starts the
  backend on 8000, ngrok (local API on 4040), and the dashboard on 3000; appends
  status to `backend/logs/stack.log` and keeps process logs under
  `backend/logs/`.
- Registered logon startup via
  `%APPDATA%\Microsoft\Windows\Start Menu\Programs\Startup\GuardianLocalStack.vbs`
  (hidden PowerShell launch) plus a 5-minute watchdog scheduled task named
  `Guardian Local Stack`, so a crashed service is restarted without a reboot.
- `scripts/ngrok-domain.txt` holds the optional static ngrok domain
  (gitignored); when empty the agent requests a random URL.

#### Verification
- Simulated a phone POST through the public tunnel: accepted, and duplicate
  detection returned `duplicates: 1` on the retry.
- First real tester device appeared: **Xiaomi 24115RA8EG** uploaded
  "Diagnostics logger started" and "Guardian application started" at 00:06:41
  local time; rows were visible in `backend/guardian_ai.db` and
  `backend/logs/device-logs/device-logs-2026-12-05.jsonl`.

#### Follow-ups
- The random ngrok URL changes when the tunnel restarts; claim a free static
  domain (dashboard.ngrok.com/domains), put it in `scripts/ngrok-domain.txt`,
  set `guardian.backend.url.release` to the same URL, and rebuild the release
  APK once so laptop restarts stay transparent.
- Keep the laptop awake/online during tester sessions; queued app logs upload
  automatically when the tunnel returns.
- Set a tester name in the app so entries are attributable, and continue OEM
  trigger validation.

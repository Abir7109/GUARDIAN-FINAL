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

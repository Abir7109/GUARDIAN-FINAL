# Guardian AI — REST API Reference

Base URL: `http://localhost:8000` (`http://10.0.2.2:8000` from Android Emulator)  
Authentication: `Authorization: Bearer <access_token>` (JWT HS256)

---

## 1. Health
- `GET /health` — Service health status (`status`, `service`).

## 2. Authentication (`/api/v1/auth`)
- `POST /api/v1/auth/register` — Register user (`email`, `password` >= 8 chars, `full_name`, `phone`, `preferred_language`). Returns `access_token`, `refresh_token`, `role`.
- `POST /api/v1/auth/login` — Authenticate user and receive JWT tokens.
- `POST /api/v1/auth/refresh` — Exchange a valid `refresh_token` for a fresh `access_token` **and a rotated `refresh_token`**. Access tokens expire after 60 minutes (`access_token_expire_minutes`), refresh tokens after 14 days (`refresh_token_expire_days`).
- Login/register are IP-rate-limited to 25 requests/minute and return `429` with a `Retry-After` header when exceeded.

Client token handling:
- Dashboard: tokens live in `sessionStorage` (`guardian_admin_token` / `guardian_admin_refresh`); `apiFetch` retries a request once on `401` after `POST /auth/refresh` and broadcasts a `guardian:token-refreshed` event so the UI updates.
- Android: access/refresh tokens are encrypted with an Android Keystore AES-256-GCM key before being written to DataStore, and legacy plaintext values are migrated on startup. An OkHttp `Authenticator` transparently refreshes on `401`. If the Keystore is unavailable, token storage fails closed (no plaintext fallback).

## 3. Users, Devices & Privacy (`/api/v1/users`)
- `GET /api/v1/users/me` / `PATCH /api/v1/users/me` — Retrieve/update profile, language (`en`/`bn`), `consent_location_capture`, `consent_ai_processing`, and sync preferences. Setting `consent_location_capture=false` revokes Guard location access, clears stored device/event coordinates, and cancels pending or delivered location-ping commands.
- `GET /api/v1/users/me/export` — Export user devices (`imei_last4` only) and incidents JSON.
- `DELETE /api/v1/users/me` — Soft-delete authenticated user account.
- `GET /api/v1/devices` / `POST /api/v1/devices` — Manage registered devices (`imei` encrypted server-side via Fernet; responses mask raw IMEI).

## 4. Incidents & Offline Sync (`/api/v1`)
- `GET /api/v1/incidents` — List authenticated user's incidents (`status`, `category` optional filters).
- `POST /api/v1/incidents` — Create incident (masks IMEI, writes initial `incident_events` audit entry). `client_incident_id` is idempotent **per user**: replaying the same value for the same account returns the existing incident (including under concurrent retries); another account may reuse the same value.
- `GET /api/v1/incidents/{id}` — Full incident detail + timeline events + masked IMEI + review notes.
- `PATCH /api/v1/incidents/{id}` — Update description, location label, device metadata, or status (enforces `VALID_INCIDENT_TRANSITIONS`; invalid transitions return `400`).
- `POST /api/v1/incidents/{id}/events` — Append chronological timeline observation. `client_event_id` is idempotent **per incident**; replays return the existing event.
- `POST /api/v1/sync/outbox` — Idempotent offline-first WorkManager outbox batch sync. `client_event_id` is unique **per user**, and each item runs in its own savepoint so one malformed item does not abort the batch. Supported `entity_type`s include `incident_upsert`, `incident_event`, and `incident_case_file` (on-device draft text; backend stores it and schedules AI enhancement). Emergency creation enqueues the prefilled GD immediately after the incident upsert, so the admin case-file queue receives the draft and device name as soon as connectivity allows.

## 5. Protection Checklist, Trusted Contacts & Resources (`/api/v1`)
- `GET /api/v1/protection/checklist` — Retrieve 9 ordered Bangladesh containment steps (auto-seeded).
- `PATCH /api/v1/protection/checklist/{item_id}` — Toggle completion, timestamp, and reference notes.
- `GET /api/v1/contacts` / `POST /api/v1/contacts` / `DELETE /api/v1/contacts/{id}` — Manage encrypted trusted contacts (`phone_masked` returned).
- `POST /api/v1/contacts/share` — Log consent-confirmed alert share with a trusted contact.
- `POST /api/v1/contacts/share/{share_id}/revoke` — Revoke contact sharing access.
- `GET /api/v1/resources` — Verified Bangladesh helplines & portals directory with `verification_date`.

## 6. AI, RAG, NLP & ML Inference (`/api/v1/ai`)
All AI endpoints require `consent_ai_processing = true` on the account (or, for incident-scoped calls, on the incident owner's profile) and return `403` when consent is disabled. They are rate-limited **per user** to 30 requests/minute and return `429` with a `Retry-After` header when exceeded.
- `POST /api/v1/ai/retrieve` — Hybrid BM25 + Dense Vector RRF retrieval with strict grounding threshold.
- `POST /api/v1/ai/chat` — Bilingual RAG + LLM security assistant (`query`, `language`, optional `incident_id`). Returns `answer`, `grounded`, `citations[]`, `provider_used`, `uncertainty_notice`. Refuses out-of-scope queries; deleted incidents are rejected. Incident context now includes owner-confirmed narrative excerpt, location, device, completed checklist actions, timeline count, and missing fields.
- `POST /api/v1/ai/chat/stream` — SSE-shaped stream wrapper around `/ai/chat`; uses the same consent and per-user rate limit.
- `POST /api/v1/ai/action-plan` — Incident-aware structured response plan (`incident_id` optional, `language`, optional `query`). Returns `headline`, ordered `steps[]` (`key`, `title`, `detail`, `priority` in `critical`/`high`/`medium`, `timeframe`, `completed`), `missing_information`, grounded citations, and a guidance-only disclaimer. Steps are built deterministically from the incident + checklist and then enriched by the LLM; the endpoint degrades to the deterministic plan when no provider is configured. Requires AI consent and the per-user AI rate limit.
- `POST /api/v1/ai/summarise?incident_id={id}` — Summarise confirmed incident timeline and containment status. Incident id is a **query parameter**; deleted or unauthorized incidents return `404`.
- `POST /api/v1/ai/extract` — Multilingual EN/BN/Banglish structured field extractor (`intent`, `device_brand`, `location_mention`, `time_mentions`, `imei_masked`, `imei_luhn_valid`, `uncertain_fields`).
- `POST /api/v1/ai/report-draft` — Generate watermarked `[DRAFT ONLY]` bilingual Online GD preparation draft + checklist summary (uses the shared case-file payload builder). Drafts get an incremented `version`; `source` is `backend_ai` when the provider answered and `manual` when the deterministic fallback was used. Deleted/unauthorized incidents return `404`.
- `GET /api/v1/ai/assess/{incident_id}` — Deterministic explainable GD readiness score (`gd_readiness_score`, rule trace, missing fields). Deleted/unauthorized incidents return `404`.
- `POST /api/v1/ai/ml/predict-context` — Executes `LinearSVC` activity classifier (`561` features) + `OneClassSVM` anomaly detection + top permutation importance XAI signals. If `incident_id` is supplied, ownership and non-deletion are verified.

## 7. Guard Telemetry (`/api/v1/guard`)
- `POST /api/v1/guard/devices/heartbeat` — Device telemetry upsert (armed, lockdown, capabilities, battery, network, `location_sharing`). Updates `last_seen_at`. Without `consent_location_capture`, `location_sharing` is forced false and latest coordinates are cleared.
- `POST /api/v1/guard/location` — Upload a single latest location ping (`latitude`, `longitude`, `accuracy_meters`, `source` in `routine`/`emergency`/`command`/`event`). Only this endpoint sets `location_sharing = true`. Returns `403` without `consent_location_capture`; `source=routine` is rejected with `409` unless the device is currently armed. Ownership conflicts (`409`), unknown devices (`404`), and blank fingerprints (`400`) are unchanged.
- `POST /api/v1/guard/events` — Batch Guard event ingestion (202). `client_event_id` is idempotent **per device**. Coordinates are stored and update the device's latest location only with `consent_location_capture`; otherwise they are stripped and never set `location_sharing`.
- `GET /api/v1/guard/commands/pending` — Device polling for pending commands by `device_fingerprint`; returned commands become `delivered` until acknowledged.
- `POST /api/v1/guard/commands/{command_id}/ack` — Acknowledge command (`acknowledged`/`failed`/`rejected`, optional result/error).

## 8. Admin & Reviewer Console (`/api/v1/admin`)
Requires `role` in `{"reviewer", "admin"}` (`admin` required for user role updates, knowledge management, remote sync/lockdown/siren controls, location pings, command cancellation, and case-file regeneration):
- `GET /api/v1/admin/dashboard` — Incident totals, active incidents, review queue depth, ML readiness metadata.
- `GET /api/v1/admin/incidents` — Cross-user incident review queue (`status` filter, `imei_masked` only). Each row now includes `device_name`, `case_file_status`, and `has_case_file` so reviewers can immediately see whether a prefilled GD draft is ready for police filing.
- `POST /api/v1/admin/incidents/{id}/review` — Set review decision. Allowed transitions: `submitted_for_review → {under_review, additional_info_requested, closed}`, `under_review → {additional_info_requested, approved, closed}`, `additional_info_requested → {under_review, closed}`, `approved → {closed}`. Invalid transitions return `400`.
- `GET /api/v1/admin/users` / `PATCH /api/v1/admin/users/{id}/role` — Manage user roles & account status (`admin` only). The last active admin cannot be demoted or deactivated (`400`).
- `GET /api/v1/admin/knowledge` / `POST /api/v1/admin/knowledge` / `POST /api/v1/admin/knowledge/{doc_id}/toggle` / `POST /api/v1/admin/knowledge/{doc_id}/reindex` — Manage & re-index verified knowledge base documents (`admin` only; the dashboard shows reviewers a read-only view).
- `GET /api/v1/admin/ai-monitoring` — LLM provider health/latency/fallback telemetry & ML stats.
- `GET /api/v1/admin/audit-logs` — Chronological security & administrative audit stream.

### Guard devices and live map
- `GET /api/v1/admin/guard/devices` — Guard device telemetry with `armed`, `lockdown_active`, capabilities, `pending_commands` (pending or delivered awaiting ACK), and latest location (`last_latitude`, `last_longitude`, `last_location_accuracy`, `last_location_at`, `last_location_source`, `location_sharing`, `location_age_seconds`).
- `GET /api/v1/admin/guard/live-map` — All devices with latest location plus `emergencies`: active Guard incidents linked to a device event in the last 30 minutes, deduplicated by incident, with decrypted event/device coordinates and `case_file_status`. Coordinates are exposed only when owner consent and `location_sharing` remain active. Latest location only; no trail.
- `GET /api/v1/admin/guard/events` — Guard event timeline (`device_id`, `severity`, `limit` filters).

### Guard command center
- `POST /api/v1/admin/guard/commands` — Queue `request_checkin` (reviewer or admin) or `request_location_ping`, `sync_now`, `engage_lockdown`, `end_lockdown`, `stop_siren` (admin only; 403 for reviewers). Requires `reason` (3–500 chars) and `expires_in_minutes` (1–1440, default 30); location pings require the owner’s active `consent_location_capture` (`409` otherwise). Reason is stored in `payload_json`, the audit log, and command history.
- `GET /api/v1/admin/guard/commands` — Command history with `device_id`, `status`, and `command` filters; includes reason, payload, requester, delivery/ack/expiry timestamps.
- `POST /api/v1/admin/guard/commands/{command_id}/cancel` — Admin-only cancellation of a `pending` or `delivered` command (`403` for reviewers, `409` otherwise). Audited as `admin.guard_command_cancelled`.

### Case files
- `GET /api/v1/admin/case-files` — Latest report draft per incident (highest version) with `source`, `case_file_status`, `device_name`, `imei_masked`, `is_official_gd`, `draft_preview`, `missing_information`, owner, and timestamps. Filters: `source`, `status` (incident status), `limit`.
- `GET /api/v1/admin/incidents/{incident_id}/case-file` — Structured case-file payload, full draft text/source/version, `device_name`, `imei_masked`, decrypted latest consented coordinates, timeline, missing information, owner, and draft disclaimer. Owner-facing incident APIs never expose precise coordinates.
- `POST /api/v1/admin/case-files/{incident_id}/regenerate` — Admin-only (202). Queues a forced backend AI enhancement in a background task; audited as `admin.case_file_regenerate_requested`.

## 9. Tester Diagnostics (`/api/v1/diagnostics`)
Remote-tester log streaming for the Android diagnostics card and the dashboard **Tester Logs** tab.
- `POST /api/v1/diagnostics/logs` — Anonymous batch ingest from the Android client. Requires the shared `X-Guard-Log-Key` header matching `GUARD_LOG_INGEST_KEY` (no JWT). Body: `device_id`, optional `device_label`, `tester_name`, `session_id`, `app_version`, `android_version`, and `logs[]` with `client_log_id`, `level` (`debug`/`info`/`warn`/`error`), `tag`, `message`, optional `metadata` (max 25 keys, 800 chars per value), and `occurred_at`. Idempotent per `device_id` + `client_log_id`; returns `accepted`, `duplicates`, and the JSONL `stored_file`.
- `GET /api/v1/diagnostics/logs` — Reviewer/admin live tail. Filters: `after` (exclusive UTC cursor on `received_at`), `limit` (1–1000, default 200), `device_id`, `tester`, `level`, `tag`. Returns newest-first `logs[]` plus `server_time`; timestamps are UTC ISO-8601 (`Z`/`+00:00`).
- `DELETE /api/v1/diagnostics/logs` — Admin-only purge, optionally scoped by `device_id` / `tester`; returns `{ "deleted": n }`.
- Ingested rows are also appended to `DEVICE_LOG_DIR/device-logs-YYYY-MM-DD.jsonl`; files older than `DEVICE_LOG_RETENTION_DAYS` are pruned.

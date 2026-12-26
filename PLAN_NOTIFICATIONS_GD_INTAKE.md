# Plan: Notification delete/unsend + GD draft intake link + AI resend

Status: IMPLEMENTED — v1.4.0 released; GD SMS/PDF follow-up and mandatory Render hook workflow active
Created: 2026-12-15
Owner: opencode
Target release: Android 1.4.0 (versionCode 7), backend migration `010` + release seed `011`, dashboard GD Intake tab
Related plans: `PLAN_INTRUDER_PHOTOS.md`, `AI_AUTOPILOT_PLAN.md`

---

## MANDATORY Render deploy workflow (do after every change/push)

- Render deploy hooks are saved locally in **`render-deploy-hooks.local`** (gitignored via `*.local`; contains secret keys, so never commit or paste them into repo files).
  - API service hook target: `https://api.render.com/deploy/srv-dc5279k9v7es738t26u0`
  - Dashboard service hook target: `https://api.render.com/deploy/srv-dc526uk9v7es738t0kh0`
- After every `git push render main`, **always trigger both deploy hooks**:
  ```powershell
  $hooks = Get-Content render-deploy-hooks.local | ConvertFrom-Json
  Invoke-WebRequest -Method Post -Uri $hooks.api -UseBasicParsing | Out-Null
  Invoke-WebRequest -Method Post -Uri $hooks.dashboard -UseBasicParsing | Out-Null
  ```
- Then verify: API `https://guardian-api-edy8.onrender.com/health` returns 200, expected OpenAPI path is live, and dashboard `https://guardian-dashboard-e7b6.onrender.com` returns 200.
- **This is mandatory work**: do not treat a push as deployed until the hook POSTs and live checks succeed.

---

## 1. Objective

Ship two user-facing Guardian AI features:

1. **Notification delete and unsend**
   - A signed-in user can delete any admin notification from the app inbox.
   - The app system tray notification can be dismissed/cancelled and deletion persists for that user.
   - Any admin can "unsend" a notification or broadcast batch from the admin dashboard so it stops showing for all recipients.

2. **GD draft intake link + automatic AI finalize/resend**
   - When a remote device triggers lockdown, the GD draft shown in the Guardian app is sent as a unique, expiring web link to the number/chat that triggered the lockdown.
   - The recipient opens a public mobile form, fills missing information (full IMEI, existing GD copy photos, reporter details, etc.), uploads documents, and submits.
   - The admin panel records the submission; the backend automatically finalizes the draft with AI when consent allows (deterministic fallback otherwise), renders a PDF, and SMS-resends the final draft link to the triggering device/trusted recipient only (never the form reporter phone).
   - Admins can view the full intake workflow and manually retry/resend/revoke.

Out of scope for this release:
- Official General Diary filing or claiming the draft is an official GD.
- Standalone WhatsApp Business Cloud API integration (Meta business verification, templates, opt-in, conversation costs).
- Sending full GD text as SMS (SMS length limits); SMS carries a secure link to the PDF.
- In-app receipt of final draft updates beyond existing draft sync (backend draft is authoritative in admin panel/PDF).

---

## 2. Decisions (confirmed with user)

| Decision | Choice |
| --- | --- |
| Intake link recipient | Triggering sender first; fallback to the user's primary trusted emergency contact when no trigger sender exists, the trigger has no chat reply path, or chat reply delivery fails |
| WhatsApp/chat delivery | Reply inside the triggering chat notification thread (existing `GuardNotificationReplier` mechanism) + report delivery to backend; SMS fallback to emergency contact on failure |
| Final send mode | Automatic after form submission (backend AI or deterministic fallback, PDF, SMS) with admin visibility and manual retry/re-finalize |
| Final SMS content | Short SMS with a secure, expiring link to the completed draft PDF |
| Intake form scope | Full set + uploads: full IMEI (Luhn), brand/model, date/time, location, thana/district, narrative, reporter name/phone, optional NID, already-filed GD details, and photos/PDFs |
| Upload limits | Up to 5 files, 5 MB each, 20 MB total; JPEG/PNG/WebP/PDF with magic-byte checks |
| Admin permissions | Reviewer can view GD intake and notification history; only `admin` role can unsend notifications and resend/revoke/retry GD intake |
| Draft disclaimer | Every draft, public page, PDF, and final SMS state it is a draft / not an official GD |

---

## 3. Verified current system

### 3.1 Notification backend and dashboard

- `backend/app/models/entities.py:404` — `Notification` fields: `id`, `user_id`, `title`, `body`, `is_read`, `kind` (default `admin`), `data_json`, `target_device_id`, `sent_at`, `created_at`. No batch/revoke/delete fields.
- `backend/app/api/v1/app_control.py:211`
  - `GET /api/v1/notifications` — filters `user_id`, optional `unread_only`, `after`; returns `notifications` + `server_time`.
  - `POST /api/v1/notifications/{notification_id}/read` — owner-scoped mark-read.
  - `POST /api/v1/notifications/read-all` — marks all unread for user.
  - No delete endpoint; no revocation filtering.
- `backend/app/api/v1/admin.py:2603` — `GET /admin/notifications` lists `kind == "admin"` rows with `user_email`, `target_device_id`, read/sent/created timestamps; not grouped by batch.
- `backend/app/api/v1/admin.py:2638` — `POST /admin/notifications/send` (admin-only, 201):
  - Supports `target_type` `user`, `device`, `all`; builds one `Notification` per recipient; no shared batch ID.
  - Sends data-only FCM `type=admin_notification` with `notification_id` per recipient; marks pushed rows read so telemetry polling does not duplicate.
  - Returns `notification_ids`, `recipients`, push totals, config flags; writes `admin.notification_sent` audit.
  - Honours `admin_messages_enabled` app config.
- Push helper `backend/app/services/push.py:134` `send_to_tokens(tokens, title=None, body=None, data=..., high_priority=True)` supports data-only messages (`title`/`body` omitted, TTL 600s) and returns `PushResult`.
- Dashboard `dashboard/src/app/page.tsx`:
  - State `sentNotifications` and `notifyForm` (`:249`, `:275`), fetch `/admin/notifications?limit=50` (`:506`), send handler (`:1135`), notification UI around `:2878-3103`.
  - No unsend/batch grouping.

### 3.2 Android notification pipeline

- `GuardianViewModel.kt:107-120`: `_adminNotifications` state, `AdminInboxSeenStore`, `_adminInboxSeen`; unread IDs = notifications not in local seen set.
- `GuardianViewModel.kt:150-194`: `refreshAdminNotifications` calls `GET api/v1/notifications?unreadOnly=false&limit=50`, filters `kind == "admin"`; `markAdminInboxSeen` writes local seen IDs and mark-read API calls. No delete.
- `AdminInboxUi.kt:424-540`: `InboxMessageList` / `AdminInboxMessageRow`; rows show title, body, NEW badge, timestamp; no delete action; sheet hosted from `MainActivity.kt:534-541`.
- `GuardPushService.kt:18-49`: data-only FCM:
  - `admin_notification` → `GuardNotificationHelper.showAdminNotification(...)` + acknowledge mark-read.
  - `guard_command` → telemetry worker; else fallback title/body notification.
- `GuardTelemetryWorker.kt:96-111`: polls `getNotifications(unreadOnly = true, limit = 20)` and also calls `showAdminNotification` + marks read.
- `GuardNotificationHelper.kt:113-151`:
  - Dedupe key = `notificationId`; dedupe prefs `guard_admin_notification_dedupe` / `shown_ids`, cap 100.
  - System notification ID = `GuardConstants.NOTIFICATION_ID_ADMIN_BASE + dedupeKey.hashCode().and(0x0FFF)`.
  - `PendingIntent` opens `MainActivity` with only `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_CLEAR_TOP`; no admin-inbox extra.
  - No cancel method; no mapping from server notification ID to a batch.
- `GuardianApiService.kt`: `NotificationDto` (`:262`), `NotificationsRes` (`:275`), `GET api/v1/notifications` (`:639`), `POST api/v1/notifications/{id}/read` (`:646`).
- `AdminInboxSeenStore.kt`: local seen store; `AdminInboxSeenStore` used on login/refresh to hide NEW badges.

### 3.3 GD draft / emergency / SMS current system

- `backend/app/api/v1/incidents.py:386` — `_sync_incident_upsert`:
  - Creates/updates `Incident` with category, title, description, occurred_at, device brand/model, encrypted IMEI + last4, optional location/consent.
  - Does not accept structured trigger sender/channel/package.
- `backend/app/api/v1/incidents.py:518-640` — `sync_offline_outbox`:
  - Per-item savepoint; `incident_case_file` calls `handle_incident_case_file_sync`; collects `case_file_incidents`; after commit schedules `enhance_case_file` background task per incident.
- `backend/app/services/case_file.py`:
  - `DRAFT_DISCLAIMER = "DRAFT ONLY — NOT AN OFFICIALLY SUBMITTED GENERAL DIARY"`.
  - `build_structured_payload(db, incident)` (`:84`) builds confirmed-fields-only payload; masks IMEI as `***********{last4}`; includes timeline, location label, missing fields.
  - `build_deterministic_draft(incident, payload)` (`:121`) builds fallback draft text.
  - `latest_case_file(db, incident_id)` (`:140`), `case_file_status` (`:149`), `store_on_device_case_file` (`:187`), `enhance_case_file` (`:252`).
  - `enhance_case_file` **returns None when `UserProfile.consent_ai_processing` is off**; otherwise calls `LLMRouter().generate(...)` with prompt forbidding invented facts/coordinates/phones/IMEIs and stores a `ReportDraft` with `source="backend_ai"`, `is_official_gd=False`.
  - `VALID_CASE_FILE_SOURCES = {"on_device", "backend_ai", "manual"}`.
  - `handle_incident_case_file_sync` (`:359`) stores on-device draft and extra payload keys: `trigger_source`, `on_device_generated_at`, `device_missing_information`, `device_timeline_count`.
- `backend/app/services/case_file_pdf.py:69` — `render_case_file_pdf(draft, incident, contact, payload, location=None)`:
  - Requires `TrustedContact`; footer hardcoded `"Guardian AI - emergency contact copy - not an official GD"`; emergency-contact copy only.
  - Bengali font support via `emergency_pdf_font_path`/Noto candidates, fallback Helvetica.
- `backend/app/services/emergency_contact.py`:
  - Providers: `mock`, `textbee` (`api.textbee.dev`, SMS-only; paired Android gateway), `twilio`.
  - `normalize_phone`, `mask_phone`, `primary_contact(db, user_id)` (requires `is_primary_emergency` + `emergency_consent`), `contact_phone` decrypts/normalizes, `provider_status`, `_link_base_url` (uses `PUBLIC_BASE_URL`).
  - Tokenized emergency PDF route `GET /api/v1/e/{token}` in `backend/app/api/v1/emergency.py:18` with no-cache/noindex/referrer headers.
  - `Public base URL` from `settings.public_base_url`; config `emergency_link_ttl_hours = 72`.
- `backend/app/api/v1/guard.py`:
  - Public inline HTML precedent `GET /guard/media/{token}` (`:462`) returns `HTMLResponse`, escaped with `html.escape`, headers no-store/no-referrer.
  - `_read_capture_upload` (`:67`) enforces 2 MB limit + magic bytes.
  - `GuardCaptureMedia.data` bytea precedent for storing uploaded bytes.
- `backend/app/main.py:77-86` includes api routers with `/api/v1` prefix; any short public link routes (`/gd/{token}`, `/gd-final/{token}`) need a separate root-included router.
- `backend/app/models/entities.py`: `TrustedContact` (`:204`) has encrypted phone, `is_primary_emergency`, `emergency_consent`, `notify_sms_consent`; `ReportDraft` (`:303`); `Incident` (`:87`); `IncidentLocation`, `IncidentEvent`, `IncidentEvidence`; `AuditLog` (`:419`); `GuardCaptureMedia` exists as bytea precedent.

### 3.4 Android trigger + GD draft flow

- `GuardTriggerSource` (`GuardConstants.kt:91-101`): `SMS("sms")`, `NOTIFICATION("notification")`, `POCKET`, `CHARGER`, `SIM`, `USB`, `POWER`, `MANUAL`, `REMOTE`.
- `GuardNotificationContext` (`GuardNotificationReplyStore.kt:6`): `packageName`, `sender`, `replyAction: GuardReplyAction?`, `notificationKey`.
- `GuardNotificationReplyStore.kt`: **in-memory only** (`ConcurrentHashMap` + `AtomicReference`), per-incident TTL 60 min, max 32 incidents; `rememberForIncident`, `getForIncident`, `clearForIncident`.
- `GuardNotificationReplier.kt:39-89`: `sendReply(context, action, text, packageName, senderHint, notificationKey)` tries supplied `PendingIntent` then falls back to `GuardNotificationListenerService.findLiveReplyAction(...)`; logs failure via `GuardEventLogger`.
- `GuardTriggerManager.kt`:
  - `onSmsReceived` (`:14-71`) → `trigger(context, SMS, sender, ...)`; late reply via `sendLateReplyIfAlarmActive` (`:338-362`) calls orchestrator with `source=SMS`.
  - `onNotificationKeyword` (`:73-143`) receives `GuardNotificationContext` and source (default `NOTIFICATION`); `NOTIFICATION_TRIGGER_PACKAGES` includes SMS apps as well as WhatsApp/Telegram/Messenger/etc. (`GuardConstants.kt:60-88`).
  - Sensor triggers (`:145-175`) pass `settings.lastTriggerSender.ifBlank { null }` as sender.
  - `trigger()` (`:177-269`) → `GuardEmergencyOrchestrator.respond(...)`.
- `GuardEmergencyOrchestrator.respond` (`:20-273`):
  - Validates sender phone via `GuardSmsSender.isValidPhone(it)` and `!isOwnNumber`.
  - Reuses `GuardRuntimeStore.recentIncidentId()` or calls `repository.createIncidentOfflineFirst(...)`; sender only embedded in description text.
  - Builds auto reply text; stores `replyContext` via `GuardNotificationReplyStore.rememberForIncident`.
  - Sends chat reply for notification triggers if `settings.locationReplyEnabled` and reply action exists; falls back to SMS if `validSender` exists; logs failures.
  - Starts intruder capture when enabled; starts location sharing.
  - Calls `repository.generateGuardCaseFile(incidentId, source.label)` (`:250-256`).
  - Emergency-contact SMS is owned by backend autopilot (`contactsAlerted = 0`).
- `GuardianRepository.kt`:
  - `createIncidentOfflineFirst(...)` (`:150-231`): creates local incident, encrypts IMEI with `KeystoreCryptoManager`, enqueues outbox `inc-{id}` with `entity_type="incident_upsert"` and payload fields.
  - `generateGuardCaseFile(incidentId, triggerSource)` (`:233-275`): builds `GuardCaseFileBuilder` draft, stores `reportDraftText`, enqueues `casefile-{id}-{now}` with `entity_type="incident_case_file"`, payload `client_incident_id`, `trigger_source`, `generated_at`, `draft_text`, `missing_information`, `timeline_count`; enqueues `IncidentSyncWorker`.
- `IncidentSyncWorker.kt`: batches all pending outbox items to `POST api/v1/sync/outbox`; work name `guardian_outbox_sync`.
- `GuardPushService.kt` / `GuardTelemetryWorker.kt` are the only current admin notification display paths.

---

## 4. Feature 1 — In-app notification delete + admin unsend

### 4.1 Data model (migration `010_notifications_gd_intake.py`)

Add to `notifications`:

| Column | Type | Notes |
| --- | --- | --- |
| `batch_id` | `String(36)` nullable, indexed | One batch per admin send request; backfill existing rows with `id`; new rows always set |
| `revoked_at` | `DateTime(timezone=True)` nullable | Set when admin unsends |
| `revoked_by_user_id` | `String(36)` FK `users.id` `ON DELETE SET NULL` nullable | Admin actor for audit |
| `deleted_by_user_at` | `DateTime(timezone=True)` nullable | User soft-delete marker |

Index: `ix_notifications_batch_id`. Existing rows remain readable; server-side filters hide legacy missing values safely.

### 4.2 Backend API and behavior

**Send batch**
- Generate one `batch_id = new_uuid()` per `POST /api/v1/admin/notifications/send` request.
- Assign same `batch_id` to every recipient row.
- Return `batch_id` in response alongside existing `notification_ids`, `recipients`, push totals.
- Keep existing `target_type` behavior and audit; include `batch_id` in audit details.

**User notification list/read**
- `GET /api/v1/notifications`: filter `user_id == user.id`, `revoked_at IS NULL`, `deleted_by_user_at IS NULL`; keep `unread_only` and `after`. Optionally include `batch_id` in response for diagnostics.
- `POST /api/v1/notifications/{id}/read`: scoped to `user_id`, plus `revoked_at IS NULL`, `deleted_by_user_at IS NULL`; 404 if hidden.
- `POST /api/v1/notifications/read-all`: update only visible, non-revoked, non-deleted unread rows.

**User delete**
- New `DELETE /api/v1/notifications/{notification_id}`:
  - Authenticated user; find row by `id` + `user_id`.
  - If missing/other user → 404.
  - Set `deleted_by_user_at = utcnow()` if null; idempotent 200 on repeat.
  - Return `{id, deleted: true}`.
  - Does not delete row from DB; admin history remains; no effect on other recipients.

**Admin unsend**
- New `POST /api/v1/admin/notifications/batches/{batch_id}/unsend`:
  - Requires `require_roles("admin")`; reviewer gets 403.
  - Find all `Notification` rows with `batch_id == batch_id` and `kind == "admin"`.
  - 404 if no rows.
  - For each row with `revoked_at IS NULL`: set `revoked_at = now`, `revoked_by_user_id = admin.id`.
  - Commit; write audit `admin.notification_unsent` with `batch_id`, `revoked_count`, `already_revoked_count`.
  - Send FCM cancellation data messages (see 4.3) best-effort; return push totals + `revoked`, `already_revoked`, `recipients`.
  - Idempotent: second call reports `already_revoked` and sends no new state change; may still resend cancellation (safe) or skip; recommend still send best-effort cancellation for stale trays, but audit only state change.
  - Use `batch_id = notification.id` for old rows because migration backfills `batch_id = id`; new single-recipient send still has a batch ID (can equal or differ from row id).

**Admin list**
- `GET /api/v1/admin/notifications` response rows add:
  - `batch_id`, `revoked_at`, `revoked_by_user_id`, `deleted_by_user_at`, `status` (`sent` / `revoked` / `deleted_by_user`), maybe `revoked_by_email`.
  - Keep existing fields and array shape for compatibility; dashboard groups by `batch_id`.

### 4.3 FCM revocation and tray reconciliation

- Add backend push helper (or extend `push_service`) to send data-only message:
  ```json
  {
    "type": "admin_notification_revoked",
    "notification_id": "<recipient notification row id>",
    "batch_id": "<batch uuid>"
  }
  ```
- Do **not** set `title`/`body` so `send_to_tokens` sends data-only (TTL 600s, high priority). Send even if `admin_messages_enabled` is false when FCM configured, because it cancels already-delivered tray notifications; respect `is_configured()` and record skipped/failed/invalid token totals.
- Recipient selection for revocation:
  - If row has `target_device_id`, send to that device's token when present (same as original device target).
  - Otherwise send to all user's devices with `fcm_token IS NOT NULL`, deduped; invalid tokens cleared like send path.
  - One revocation message per row/device with that row's `notification_id`; `batch_id` included for diagnostics.
- Limits: FCM data delivery to a force-stopped app may not arrive; tray cancellation is best-effort. Server-side filtering + app reconciliation on next inbox refresh/telemetry sync guarantees the notification disappears from inbox and tray once app runs.

### 4.4 Android behavior

- **API:** add `@DELETE("api/v1/notifications/{notificationId}") suspend fun deleteNotification(@Header("Authorization") bearer: String, @Path("notificationId") notificationId: String): Response<Unit>` (or typed response).
- **Pending-delete store:**
  - Add `AdminInboxPendingDeleteStore` (or extend `AdminInboxSeenStore`) storing pending deleted IDs in SharedPreferences.
  - On delete: optimistically remove from `_adminNotifications`; add ID to pending store; call API.
  - On success: remove from pending store and seen store.
  - On failure/offline: keep pending; retry on next refresh / telemetry worker; filter pending IDs out of fetched lists so they do not reappear.
- **ViewModel:**
  - Add `deleteAdminNotification(id)`; handle in-flight duplicate taps; set error if terminal failure (e.g., 401), but keep hidden optimistically.
  - `refreshAdminNotifications()`: flush pending deletes before/after fetch; filter `kind == admin`; filter pending IDs; update seen store; then reconcile tray notifications (see below).
- **Inbox UI:**
  - `AdminInboxMessageRow` adds a delete icon button (e.g., `Icons.Outlined.Delete`) with content description and row test tag; optional swipe-to-delete if not disruptive to existing sheet layout.
  - Confirm via small dialog/snackbar? Use a confirmation dialog or undo-free explicit delete icon; requirement says user clicks and can delete — add confirmation dialog "Delete this notification?" with Delete/Cancel to avoid accidental loss.
  - Add handlers through `AdminInboxSheet` -> `InboxMessageList` -> row; update ViewModel call.
- **System notification tap deep link:**
  - `GuardNotificationHelper.showAdminNotification` builds `openGuard` intent with extras:
    - `EXTRA_OPEN_ADMIN_INBOX = true`
    - `EXTRA_ADMIN_NOTIFICATION_ID = notificationId`
  - Add constants in `GuardConstants`.
  - `MainActivity` handles intent in initial launch and `onNewIntent` (set `showAdminInbox = true` when logged in/ready; clear extras after handling to avoid reopening on rotation if `rememberSaveable`).
  - If not logged in, normal launch; after login user can tap bell.
- **Tray cancellation and reconciliation:**
  - Add `GuardNotificationHelper.cancelAdminNotification(context, notificationId: String?)`:
    - Derive same system ID from `dedupeKey`/`notificationId`; call `NotificationManagerCompat.from(context).cancel(id)`; remove ID from shown/dedupe prefs.
    - Keep mapping/support for legacy notifications with null/blank ID: handle shown IDs list.
  - Add `reconcileAdminNotifications(context, activeNotificationIds: Set<String>)`:
    - For each stored shown ID not in active set: cancel derived system ID and remove dedupe entry.
    - Called after successful inbox refresh and after telemetry poll, using active visible IDs from server. This covers admin unsend and user delete on other devices, and notifications delivered by `GuardTelemetryWorker` polling.
  - In `GuardPushService.onMessageReceived`:
    - Handle `type == "admin_notification_revoked"` before `else`: call `cancelAdminNotification(applicationContext, data["notification_id"])`; optionally trigger `GuardTelemetryWorker.enqueue` to refresh state; do **not** call `showAdminNotification`.
    - For `admin_notification` path: after showing, existing acknowledge mark-read remains.
  - In `GuardTelemetryWorker` polling:
    - After showing/syncing unread rows, reconcile tray against returned active IDs; ensure revoked/deleted rows absent server-side.
  - Keep existing dedupe behavior so active notifications are not re-shown; removing dedupe on delete/revoke allows future new notifications with same row ID? IDs are unique so fine.

### 4.5 Dashboard UI

- Add `batch_id`, `revoked_at`, `deleted_by_user_at`, `status` to `AdminNotificationRow` TypeScript type.
- Group `sentNotifications` by `batch_id` for display:
  - Show one card per batch with title/body, target type/label (from first row or fields), recipient count, read count, sent time, status (`sent`, `revoked`, `partially revoked` if mixed, `deleted by user` informational).
  - Keep existing "Recent admin messages" location/flow; replace flat row list with grouped cards; fallback key is `id` for legacy rows.
- Add **Unsend** button visible only to admin role (or always shown and let API 403 for reviewer; prefer hide when `role !== "admin"` based on existing auth state pattern) on non-revoked batches.
  - Confirm dialog: "Unsend this notification for all recipients? It will disappear from their inbox and system notifications."
  - Handler: `POST /admin/notifications/batches/{batch_id}/unsend` via existing `apiFetch` + auth token; set busy/error state; refresh `sentNotifications` or update local status; show success/error.
  - After unsend show `revoked` badge, date/actor if returned, disable button.
- Update send handler to capture `batch_id` from response if needed; refresh list already exists.

### 4.6 Acceptance criteria

- [ ] User deletes a notification in app: immediately disappears from inbox; remains gone after refresh/re-login; API returns 404/absent; other users unaffected.
- [ ] Admin unsends a batch: all recipients' `/notifications` responses hide it; admin list shows revoked; audit exists; second unsend is idempotent.
- [ ] FCM revocation message cancels matching tray notification when app receives it; inbox refresh reconciles stale tray notifications from server active list.
- [ ] Tapping an admin system notification opens the admin inbox sheet directly.
- [ ] Reviewer cannot unsend (403); admin can; route permission tests pass.
- [ ] All existing notification tests and new tests pass; dashboard build passes; Android compile/tests pass.

---

## 5. Feature 2 — GD draft intake link, public form, automatic AI finalize/resend

### 5.1 End-to-end flow

1. Remote device triggers lockdown via SMS, WhatsApp/chat, sensor, or other source.
2. App captures trigger context (channel, sender, package, chat reply metadata) and creates/reuses incident; on-device GD draft is generated and synced with trigger context.
3. Backend creates an intake link for the incident's latest draft:
   - SMS/valid phone sender or non-chat trigger fallback → backend sends initial SMS link directly using TextBee/Twilio/mock.
   - Chat notification trigger → app requests link via authenticated API and replies in the triggering chat; if reply fails, backend sends fallback SMS to primary emergency contact.
4. Recipient opens `<PUBLIC_BASE_URL>/gd/{token}` on mobile, sees draft and missing fields, fills form + uploads photos, submits.
5. Backend stores submission, updates incident, generates final draft with AI (when owner consent allows) or deterministic fallback, renders PDF, creates final PDF token, and sends final SMS with link to reporter/trigger phone.
6. Admin sees workflow in dashboard GD Intake tab; can inspect fields/photos/final draft/PDF/SMS attempts and retry/resend/revoke.

### 5.2 Trigger context capture (app -> backend)

**App side**
- Add persistent `GuardTriggerContextStore` (SharedPreferences or DataStore-backed JSON keyed by incident ID, 24h TTL, max 32 entries) storing:
  - `incident_id`, `source` label, `channel` (`sms`, `whatsapp`, `telegram`, `messenger`, `chat`, `power`, `pocket`, `charger`, `sim`, `usb`, `remote`, `manual`), `sender_raw` (for local display/reply), `sender_phone` (only valid phone if available), `package_name`, `sender_hint`, `notification_key`, `created_at_millis`, `chat_reply_pending`.
  - Cannot persist `PendingIntent`/`RemoteInput` safely; persist package/sender/notificationKey and fall back to live reply action via `GuardNotificationListenerService.findLiveReplyAction(notificationKey/packageName/senderHint)`. Keep existing in-memory `GuardNotificationReplyStore` for immediate action use.
- In `GuardEmergencyOrchestrator.respond`, compute channel from `source` + `notificationContext`:
  - `SMS` or notification package in SMS apps set → `sms` (sender phone from real sender if valid).
  - WhatsApp packages (`com.whatsapp`, `com.whatsapp.w4b`) → `whatsapp`; Telegram packages → `telegram`; Messenger → `messenger`; other chat packages → `chat`; package stored separately.
  - Other sources → source label (`pocket`, `charger`, `sim`, `usb`, `power`, `remote`, `manual`).
  - Persist trigger context as soon as incident ID known; keep `GuardNotificationReplyStore.rememberForIncident` for reply worker.
- Update `GuardianRepository.createIncidentOfflineFirst(...)` with optional trigger context args and add payload fields to outbox `incident_upsert`:
  - `trigger_channel`, `trigger_sender`, `trigger_sender_phone` (if valid), `trigger_package`.
  - Existing callers default null; orchestrator passes values.
- Update `GuardianRepository.generateGuardCaseFile(incidentId, triggerSource)` to read the persistent trigger context and add same fields to `incident_case_file` outbox payload (alongside existing `trigger_source`). This ensures reused incidents update context on each trigger and survives process restart.

**Backend side**
- Add `Incident` columns (migration 010):
  - `trigger_channel: String(32) nullable`
  - `trigger_sender_encrypted: Text nullable` (raw sender display/phone)
  - `trigger_sender_masked: String(120) nullable`
  - `trigger_sender_phone_encrypted: Text nullable` (only when a validated sender phone is supplied; never log plaintext)
  - `trigger_package: String(120) nullable`
- Helper `apply_trigger_context(db, incident, payload)`:
  - Validate channel against allowlist; truncate/clean package and sender.
  - Normalize phone with `normalize_phone` (reuse from `emergency_contact.py`) for SMS channel or supplied valid phone; store encrypted; mask with `mask_phone` / name mask.
  - Store raw sender encrypted; `trigger_sender_phone_encrypted` only for valid phone; never include in logs.
- Call helper from both `_sync_incident_upsert` and `handle_incident_case_file_sync` when fields are present; do not overwrite good fields with empty values.
- No Room schema migration needed: trigger context is stored in SharedPreferences and payload JSON already in outbox; on-device incident model unchanged unless implementation chooses to add local display fields (optional, not required).

### 5.3 Data model (migration `010_notifications_gd_intake.py`)

New tables plus new config values:

**`gd_intake_links`**
- `id String(36) PK`
- `incident_id FK incidents.id ON DELETE CASCADE`, indexed
- `user_id FK users.id ON DELETE CASCADE`, indexed
- `report_draft_id FK report_drafts.id ON DELETE SET NULL` nullable — snapshot draft shown in app at link creation
- `token_hash String(64) unique index` — SHA-256 hex of raw token
- `token_encrypted Text nullable` — encrypted raw token for admin resend/link copy; never logged
- `channel String(32)` — `sms` / `whatsapp` / `telegram` / `messenger` / `chat` / `email` not used / sensor labels
- `recipient_kind String(32)` — `trigger_sender`, `emergency_contact`, `admin_manual`, `none`
- `recipient_masked String(120) nullable`
- `recipient_phone_encrypted Text nullable`
- `delivery_via String(32) nullable` — `sms`, `chat_reply`, `fallback_sms`, `manual`
- `status String(32) default "created"` — lifecycle: `created`, `sending`, `sent`, `chat_pending`, `chat_sent`, `fallback_sent`, `awaiting_recipient`, `send_failed`, `opened`, `submitted`, `processing`, `draft_ready`, `final_sending`, `completed`, `final_send_failed`, `processing_failed`, `expired`, `revoked`
- `expires_at DateTime(timezone=True)`
- `opened_at DateTime(timezone=True) nullable`
- `revoked_at DateTime(timezone=True) nullable`
- `created_at`, `updated_at`

**`gd_intake_submissions`**
- `id String(36) PK`
- `link_id FK gd_intake_links.id ON DELETE CASCADE unique`
- `incident_id FK incidents.id ON DELETE CASCADE`, indexed
- `reporter_name String(160)`
- `reporter_phone_encrypted Text`
- `reporter_phone_masked String(64)`
- `imei_encrypted Text`
- `imei_last4 String(4)`
- `device_brand String(80) nullable`, `device_model String(120) nullable`
- `occurred_at DateTime(timezone=True) nullable`
- `location_label String(255) nullable`, `thana String(120) nullable`, `district String(120) nullable`
- `narrative Text nullable`
- `nid_encrypted Text nullable`
- `already_filed_gd Boolean default false`, `gd_number String(120) nullable`, `gd_date Date nullable`, `gd_thana String(120) nullable`
- `notes Text nullable`
- `structured_json JSON default dict` — sanitized copy of submitted fields (no full IMEI/NID/phone)
- `status String(32) default "submitted"` — `submitted`, `processing`, `draft_ready`, `final_send_failed`, `completed`, `processing_failed`
- `final_report_draft_id FK report_drafts.id ON DELETE SET NULL nullable`
- `final_token_hash String(64) unique nullable`
- `final_token_encrypted Text nullable`
- `final_expires_at DateTime(timezone=True) nullable`
- `processing_error Text nullable`
- `submitted_at`, `processed_at`, `created_at`, `updated_at`

**`gd_intake_attachments`**
- `id String(36) PK`
- `submission_id FK gd_intake_submissions.id ON DELETE CASCADE`, indexed
- `incident_id FK incidents.id ON DELETE CASCADE`, indexed
- `kind String(32)` — `existing_gd_copy`, `invoice_or_box`, `device_photo`, `other`
- `file_name String(255)` (sanitized basename)
- `mime_type String(120)`
- `size_bytes Integer`
- `sha256_hash String(64)`
- `data LargeBinary` — raw file bytes (bytea; matches `GuardCaptureMedia` precedent)
- `created_at`

**`gd_intake_messages`**
- `id String(36) PK`
- `link_id FK gd_intake_links.id ON DELETE CASCADE`, indexed
- `submission_id FK gd_intake_submissions.id ON DELETE SET NULL nullable`
- `kind String(32)` — `initial_sms`, `chat_reply`, `fallback_sms`, `admin_resend_link`, `final_sms`, `admin_resend_final`
- `recipient_masked String(120) nullable`
- `provider String(32) nullable` — `textbee`, `twilio`, `mock`, `app_chat`
- `provider_message_id String(255) nullable`
- `status String(32)` — `sent`, `queued`, `failed`, `skipped`, `mock`
- `error Text nullable`
- `created_at`
- Never store full message body or raw token in logs/messages table.

**Config additions (`backend/app/core/config.py`)**
- `gd_intake_link_ttl_hours: int = 72` (intake link)
- `gd_intake_final_ttl_hours: int = 72` (final PDF link; resend rotates expired token)
- Use existing `public_base_url`; if blank in live provider, fail with visible error (`public_base_url_missing`) as emergency flow does.
- Use existing `emergency_provider`, `textbee_*`, `twilio_*` settings.

### 5.4 Recipient and fallback matrix

| Trigger channel / context | Primary delivery | Fallback |
| --- | --- | --- |
| `sms` with valid sender phone | Backend initial SMS to sender | Primary trusted contact SMS if sender phone missing/invalid/own number |
| Chat notification (`whatsapp`, `telegram`, `messenger`, `chat`) | App requests link, replies in triggering chat thread (`GuardNotificationReplier`) | Backend fallback SMS to primary trusted contact on app report of chat reply failure / no reply action / reply timeout |
| Other trigger (`pocket`, `charger`, `sim`, `usb`, `power`, `remote`, `manual`) with valid sender phone (e.g. `lastTriggerSender`) | Backend initial SMS to sender | Primary trusted contact SMS |
| Other trigger with no valid sender phone | Primary trusted contact SMS | Link created for admin manual resend |
| No recipient phone at all | Link stored `awaiting_recipient`; admin can resend/copy link | Manual admin action |
| Primary contact selection | `TrustedContact` where `user_id == incident.user_id`, `is_primary_emergency == True`, `emergency_consent == True`, decryptable valid phone; latest `updated_at` | If none, no fallback recipient |

Rules:
- Deduplicate/idempotently create one active link per incident while unexpired, unrevoked, unsubmitted; repeated syncs/retries do not resend initial SMS or duplicate links.
- If existing link expired/revoked and incident has not been completed/submitted, create a new link/token on next ensure/resend.
- If existing link already submitted/completed, do not create duplicate automatic link; admin can create/resend only per explicit admin action.
- App chat path does not also trigger backend initial SMS; backend initial SMS only for non-chat channels or explicit admin resend.
- Chat reply failure reporting happens through authenticated delivery endpoint; backend then triggers fallback SMS once (log attempt, audit) to avoid loops.

### 5.5 Backend endpoints

**Public root routes (new router included in `main.py` without `/api/v1` prefix; declare static `/gd-final/...` before dynamic `/gd/{token}`)**
- `GET /gd/{token}` → HTML intake page; validates token hash/status/expiry; records `opened_at`; `noindex`, `no-store`, CSP, `Referrer-Policy: no-referrer`.
- `POST /gd/{token}` → multipart form submit; returns HTML confirmation/error page (re-renders form with errors on validation failure; escaping all values).
- `GET /gd-final/{token}` → PDF response inline with no-cache/noindex/no-referrer; validates final token hash + submission completed/ready + expiry.

**Authenticated app endpoints (`/api/v1` prefix; add to `guard` router or new `gd_intake` router)**
- `POST /api/v1/guard/gd-intake/links`
  - Auth user; body `{client_incident_id, channel?, sender?, package?}` (or incident server ID; support client ID lookup for app).
  - Finds incident for user, applies trigger context if supplied, requires latest case file; creates/reuses active link; returns `{link_id, url, expires_at, status, already_delivered}`.
  - If incident/draft not synced yet → 409 `pending_sync` so app worker retries with backoff (or 404 with explicit code).
  - If active link already chat-delivered/sent → `already_delivered: true` so app does not send duplicate reply.
- `POST /api/v1/guard/gd-intake/links/{link_id}/delivery`
  - Auth user; body `{delivered: boolean, error?: string}`.
  - Owner check via incident/link user.
  - On success: record `gd_intake_messages(kind=chat_reply, provider=app_chat, status=sent)`, set `delivery_via=chat_reply`, status `chat_sent`/`awaiting_recipient`; mark chat reply done.
  - On failure: record attempt; if fallback contact exists and not already sent, send fallback SMS now (idempotent), record `fallback_sms` message; return status.
- Keep existing `/api/v1/guard/*` endpoints unchanged.

**Admin endpoints (`/api/v1/admin/gd-intake...`, reviewer/admin read, admin actions)**
- `GET /api/v1/admin/gd-intake?limit=100&status=` — list links/workflows with incident summary, user email, channel, recipient masked, status, timestamps, final SMS status, last error; newest first.
- `GET /api/v1/admin/gd-intake/{link_id}` — detail: link, incident summary, submission fields (decrypted for admin where needed), draft snapshot text, final draft, attachments metadata, SMS message attempts; no raw token unless needed for admin copy (return link URL from encrypted token if explicit).
- `GET /api/v1/admin/gd-intake/attachments/{attachment_id}` — authenticated binary download; `X-Content-Type-Options: nosniff`; safe content type/filename; no public caching.
- `POST /api/v1/admin/gd-intake/{link_id}/resend-link` — admin only; rotates token if expired/revoked/expired-link or if `rotate=true`; sends SMS to stored recipient or optional validated override phone (fallback contact if stored none); logs message/audit; returns new link status/url? Return masked URL or link ID; admin UI can display/copy; do not log token.
- `POST /api/v1/admin/gd-intake/{link_id}/revoke-link` — admin only; sets link `revoked_at`, status `revoked`; public GET/POST reject 410/404; audit.
- `POST /api/v1/admin/gd-intake/{link_id}/resend-final` — admin only; requires final draft; rotates final token if expired/revoked; sends final SMS to reporter phone (or validated override); idempotent per explicit request; logs message/audit.
- `POST /api/v1/admin/gd-intake/{link_id}/retry-finalize` — admin only; if submission exists and status `submitted`/`processing_failed`/`final_send_failed`, re-run idempotent finalization with proper locking; audit.
- Record audit actions: `gd_intake.link_created`, `gd_intake.link_delivered`, `gd_intake.link_resent`, `gd_intake.link_revoked`, `gd_intake.submitted`, `gd_intake.finalized`, `gd_intake.final_resent`, `gd_intake.final_send_failed`, etc.

### 5.6 Public intake page and validation

**Display**
- Draft snapshot (from `gd_intake_links.report_draft_id`; fallback latest case file at creation) shown read-only with disclaimer; mask IMEI (`***********last4`), do not show coordinates, full phone, NID, or raw trigger sender beyond generic label.
- Bilingual labels (English + Bangla where existing copy style supports it), mobile-friendly inline CSS, accessible inputs; no external CDN required.

**Fields**
| Field | Required | Notes |
| --- | --- | --- |
| Full IMEI | Yes | 15 digits, Luhn check; server + client JS validation; stored encrypted + last4 |
| Device brand / model | Yes | Prefill known values from draft if available |
| Incident date/time | Yes | HTML `datetime-local`; interpreted as Asia/Dhaka (UTC+06:00), stored UTC; display timezone label |
| Location (text) | Yes | Area/location description; no GPS coordinates requested |
| Thana | Yes | Police station/thana text |
| District | Yes | District text |
| Narrative | Yes | Recipient's account; separate from existing draft narrative; may prefill hints |
| Reporter name | Yes | For draft/final record |
| Reporter mobile | Yes | Normalized with `normalize_phone` (Bangladesh/ E.164); used for final SMS; do not prefill from stored trigger phone to avoid leaking if link is forwarded |
| NID | No | Encrypted; never sent to LLM; not in SMS |
| Already filed GD? | Yes (boolean) | If true → GD number, GD date, GD thana required + at least one `existing_gd_copy` upload |
| GD copy photos | Conditional/optional | Kinds: `existing_gd_copy`, `invoice_or_box`, `device_photo`, `other`; up to 5 total |
| Notes | No | Optional free text |

**Uploads**
- Max 5 files total; max 5 MB per file; max 20 MB total per submission.
- Allowed types: JPEG, PNG, WebP, PDF; validate magic bytes (JPEG `FF D8 FF`, PNG `89 50 4E 47 0D 0A 1A 0A`, WebP `RIFF....WEBP`, PDF `%PDF-`) plus declared/content type; reject mismatch; sanitize filename; store bytea in `gd_intake_attachments`; sha256.
- Enforce size before reading entire upload/stream where possible; return 413/415 with safe HTML errors.

**Token/security behavior**
- Generate 32-byte URL-safe random token (`secrets.token_urlsafe(32)`); store only sha256 hex + encrypted raw token; constant-time compare by hash lookup (unique index); never log token or full URL.
- Intake link expiry 72h; `GET` records `opened_at`; expired/revoked → 410 Gone page; invalid → 404.
- One submission per link; duplicate POST returns existing confirmation page (no reprocessing).
- Rate limit unauthenticated GET/POST by IP + token (use existing rate limit utilities if suitable; otherwise simple in-memory/DB limiter with tests); honeypot field + reject bots.
- HTML escaping with `html.escape` for draft/user fields; CSP restricts inline script/style to nonce or `unsafe-inline` only as needed; add `X-Robots-Tag: noindex, nofollow`, `Cache-Control: no-store`, `Referrer-Policy: no-referrer`, `X-Content-Type-Options: nosniff`.
- Do not allow user-supplied HTML/Markdown rendering.

### 5.7 Submission processing, AI finalize, PDF, final SMS

**Transaction on submit**
1. Validate token/status/expiry (must be active, not submitted/revoked/expired); validate fields/uploads; normalize phone/IMEI/date; store submission + attachments in one transaction; update link `status=submitted`, `submitted_at`; add incident event.
2. Update incident from submission:
   - IMEI: encrypted + last4; brand/model if provided; occurred_at from reported incident time if valid (log previous/new in event); narrative: append structured intake summary without destroying original trigger description; location label/thana/district add/update latest `IncidentLocation.location_label` (no coordinates; consent remains false for this text unless existing consent); add `IncidentEvidence` metadata rows for attachments (`evidence_type="gd_intake_{kind}"`, filename/mime/sha256/notes); recompute `missing_fields` with `_compute_missing_fields`; add `IncidentEvent(event_type="gd_intake_submitted", actor_role="gd_intake")` with safe note; audit.
   - Do not expose decrypted full IMEI/NID/phone in logs.
3. Commit, then schedule background task `finalize_gd_intake_submission(submission_id)` via FastAPI `BackgroundTasks`; status `submitted` → task claims `processing`.

**Background finalization (idempotent)**
- Claim work atomically (if status already `processing`/`draft_ready`/`completed`, exit; if `processing_failed`/`final_send_failed` allowed on retry). Use a fresh DB session (`SessionLocal`).
- Build merged confirmed payload:
  - Start from `build_structured_payload(db, incident)` (has masked IMEI intentionally).
  - Add intake fields: reporter name/phone? Keep PII out of LLM; add full IMEI, NID encrypted only for deterministic final output; add thana/district, submitted date/time, existing GD details, attachment summary, intake narrative. Keep `imei_masked` for LLM prompt; deterministic renderer uses decrypted full IMEI/NID/reporter phone where required by the official GD draft.
  - Deterministic draft text created with disclaimer + confirmed details (including full IMEI, reporter name/phone, existing GD details, attachments list, etc.).
- AI path:
  - If owner `UserProfile.consent_ai_processing` is true, call `LLMRouter().generate(...)` with prompt containing confirmed non-sensitive fields (no full IMEI/NID/phone; mention these are present but withheld), deterministic fallback text, `contains_sensitive_incident_data=True`, feature `gd_intake_finalize`; if provider fails, LLMRouter returns deterministic fallback or we catch and use deterministic.
  - Compose final `draft_text`: AI narrative body (ensure disclaimer prefix) + deterministic "Confirmed Intake Details" section containing validated sensitive identifiers so AI can never invent/alter them.
  - If AI consent off or AI error/failure: use deterministic merged draft only; no AI call.
- Store `ReportDraft`:
  - `incident_id`, next version via existing version pattern, `is_official_gd=False`, `structured_payload` (masked identifiers + intake summary + ai metadata), `draft_text`, `source="backend_ai"` if AI used else `"manual"`, `user_verified=False`.
  - Add `IncidentEvent(event_type="case_file_finalized", note="GD intake finalized ... (DRAFT ONLY)", actor_role="gd_intake")`; audit; update submission `final_report_draft_id`, status `draft_ready`.
- Render PDF via new generic renderer (see below), generate final token (32-byte random, sha256 hash + encrypted token, expiry `gd_intake_final_ttl_hours`), save `final_token_hash`, `final_token_encrypted`, `final_expires_at`; status `final_sending`.
- Final SMS:
  - Recipient: `submission.reporter_phone_encrypted` → normalized phone; if missing (not possible if form required but guard) fallback trigger sender phone; else fallback primary contact; else mark failed visible to admin.
  - Message: `Guardian AI: updated GD draft is ready: {PUBLIC_BASE_URL}/gd-final/{token} (draft only, not an official GD).`
  - Send via generic provider helper; record `gd_intake_messages(kind=final_sms, ...)`; on success submission `status=completed`, link `status=completed`, audit; on failure submission `status=final_send_failed`, error stored, audit.
- On any processing exception: status `processing_failed` with safe error message, no partial duplicate final drafts/tokens if possible (transaction boundaries); admin can retry via endpoint; task never crashes API silently.

**PDF renderer refactor**
- Extract shared PDF building helpers from `case_file_pdf.py`; keep existing `render_case_file_pdf(draft, incident, contact, payload, location=None)` behavior/signature or wrap new generic function so emergency-contact PDF tests stay valid and footer remains appropriate.
- Add `render_gd_intake_pdf(draft: ReportDraft, incident: Incident, payload: dict, intake: IntakeRenderData) -> bytes`:
  - Header: Guardian AI, "Draft case file prepared from GD intake", disclaimer (English + Bangla when font available).
  - Confirmed fields: incident ref/title/category/status, reported occurred time, device brand/model, full IMEI (validated), location/thana/district, narrative, reporter name/phone, optional NID, existing GD details if filed, attachment list, protection actions/timeline, AI/deterministic note.
  - Footer: "Guardian AI - draft case file - not an official GD", page number; no emergency-contact wording.
  - Escape all text via existing `_safe_paragraph`/`escape`; Bengali font fallback behavior preserved.

**Public final link**
- `GET /gd-final/{token}`: lookup hash, ensure submission exists, `status in {draft_ready, final_sending, completed, final_send_failed}` and final token not expired/revoked (if revoked? add revocation? if link revoked, final token still valid? tie revocation to link; if link revoked maybe final token remains valid for completed draft? Decide: revoke-link invalidates intake link only; admin can reset final token via resend-final if needed; plan can allow link revoke to also revoke final token; keep explicit doc). Render PDF on demand from `final_report_draft_id` + stored intake data; headers no-store/noindex/no-referrer/inline filename; 404 invalid, 410 expired.
- Final token rotation on resend; old token becomes invalid when rotated (clear/overwrite hash).

### 5.8 SMS provider refactor

- In `emergency_contact.py` extract shared low-level send helpers for:
  - TextBee SMS: existing `api.textbee.dev/api/v1/gateway/send-sms` request structure/API key/device id/from settings; parse provider message ID and error.
  - Twilio SMS: existing Messages API credentials/from/messaging service SID; parse sid/error.
  - Mock: success/mock result with no external call.
- Expose `send_plain_sms(phone: str, body: str) -> ProviderResult` (plus provider metadata) that normalizes E.164 and returns structured result; existing emergency-contact send functions can reuse low-level code or remain unchanged.
- `provider_status` continues to reflect configured/live status for dashboard; never expose secrets.
- Add tests with mock provider (tests must explicitly set `EMERGENCY_PROVIDER=mock` as existing tests do) and monkeypatched live helper for failure cases.
- For `gd_intake_messages`, record provider name (`textbee`/`twilio`/`mock`/`app_chat`), provider message ID, status, error; never body/token.
- Message length keep under SMS limits; no newlines needed; use short English message (existing user base bilingual; could include Bangla? keep short; link is primary).

### 5.9 Dashboard — GD Intake tab

- Add tab to `TABS` in `dashboard/src/app/page.tsx` near `:1558`, e.g. `{ id: "gdintake", label: "GD Intake", icon: <FileSearch ... /> }`; available to reviewer/admin.
- State: list, selected detail, loading, error, action busy; fetch `/admin/gd-intake?limit=100` when tab opens/refresh; detail fetch `/admin/gd-intake/{id}`.
- List/cards show: incident title/id, user email, channel icon/label, recipient masked, status badge, created/submitted/final SMS time, last error; click opens detail panel/modal/drawer.
- Detail panel:
  - Link status, expiry, opened/submitted times, channel, recipient masked, revoke/resend buttons.
  - Draft snapshot and final draft text (scrollable preformatted).
  - Submission fields (full IMEI/NID/reporter phone revealed to admin per existing sensitive admin patterns; ensure role checks and audit for views if applicable), attachments with authenticated download/preview.
  - SMS attempts table from `gd_intake_messages`: kind, recipient masked, provider, status, error, time.
  - Action buttons with confirm and busy state:
    - Resend link (admin only; optional phone override input or fallback contact)
    - Revoke link (admin only; confirm)
    - Retry finalize (admin only; for failed/stuck)
    - Resend final SMS (admin only; rotates expired token automatically)
    - Refresh.
- Attachment fetching: use `apiFetch`/fetch with `Authorization` header and blob URL for preview/download (avoid putting tokens in query strings); for images render `<img>` with blob URL, for PDF open blob; revoke object URLs on cleanup.
- Show helpful empty/error states; existing dashboard style (ink/olive/red, light cards) preserved.
- Case Files tab automatically shows final `ReportDraft` versions (no extra API needed); optionally add "Finalized via GD Intake" badge in case-file list/detail if data available.

### 5.10 Android chat reply worker

- Add `GdIntakeLinkWorker` (WorkManager `CoroutineWorker`):
  - Input `incidentId`; unique work name `gd_intake_link_{incidentId}` with `ExistingWorkPolicy.KEEP`/`REPLACE` (use KEEP to avoid duplicate replies).
  - Constraints: connected network; exponential backoff; max attempts (e.g., 6) then mark local failure/log.
  - Steps:
    1. Read persistent `GuardTriggerContextStore` for incident; only run for chat channels/notification triggers with pending chat reply (or if explicit fallback requested).
    2. Ensure outbox sync attempted: call `IncidentSyncWorker.enqueue` or share sync logic; then call `POST api/v1/guard/gd-intake/links` with bearer + client_incident_id + channel/sender/package. If 409 pending_sync / no draft yet → `Result.retry()` with backoff. If 401/4xx terminal → fail/log.
    3. If response `already_delivered=true` → mark local done, clear pending chat flag, success.
    4. Else use `GuardNotificationReplyStore.getForIncident` action if still in memory; otherwise `GuardNotificationReplier.sendReply` with `action=null`, persisted packageName/sender/notificationKey (it resolves live reply action via `GuardNotificationListenerService.findLiveReplyAction` + registers reply action? Confirm hidden API accessibility availability). Send short message containing returned URL (from link endpoint; URL based on `PUBLIC_BASE_URL`).
    5. Report result `POST api/v1/guard/gd-intake/links/{link_id}/delivery` with `{delivered: true|false}`; on success clear persistent chat pending flag after response; on failure let backend trigger fallback SMS; do not retry chat indefinitely after reported failure (max 2 tries), stop and mark done/failure.
  - Log safe telemetry (`gd_intake_link_requested`, `gd_intake_chat_reply_sent`, `gd_intake_chat_reply_failed`) without URL/token.
- Orchestrator changes:
  - Enqueue `GdIntakeLinkWorker` only when channel is chat/notification and a reply context exists; for SMS/phone/sensor/non-chat triggers, backend handles link creation/SMS automatically; no worker.
  - Store trigger context before `generateGuardCaseFile`; clear after worker success or expiry cleanup; optionally clear when incident closed? Leave TTL-based cleanup.
- If user disables location reply or similar setting? GD intake should be part of guard lockdown response; likely respect `settings.armed` trigger pipeline already; should it depend on `locationReplyEnabled`? Requirement says when lockdown triggered; decide: trigger intake link follows trigger regardless of locationReplyEnabled? Existing auto-reply setting might be off. Use guard trigger as trigger for GD intake; do not gate on locationReplyEnabled (or gate? user expects lockdown -> link; don't hide). Mention in plan: link flow tied to lockdown trigger, not display-only location reply setting; existing location SMS/reply logic unchanged.

### 5.11 Security, privacy, and operational guardrails

- All public tokens unguessable, hashed at rest, encrypted copy only for admin resend; never logged; rotation on resend; expiry/revoke; rate limits.
- Public page shows masked draft only; no exact coordinates, full IMEI, NID, phone, or full trigger identity; server-rendered escaping + CSP.
- Full IMEI/NID/reporter phone encrypted at rest; admin-only decryption; AI prompt excludes full IMEI/NID/phone; deterministic injection of confirmed identifiers.
- Uploads validated by magic bytes/size, stored privately as bytea, served only admin-authenticated with safe headers; total DB size bounded by per-submission limits; consider retention/cleanup policy later.
- Admin actions audit-logged; role checks (`reviewer` read, `admin` write); existing JWT/security reused.
- SMS provider errors visible, not silently swallowed; mock provider clearly marked in tests; live missing credentials record failures.
- Draft-only disclaimer in app draft, public page, AI output, deterministic fallback, PDF, and SMS; no claim of official GD filing.
- Trigger context is sensitive sender data: encrypted + masked server-side; local app SharedPreferences is app-private; avoid logging raw phone/sender.
- WhatsApp standalone business API not part of scope; chat reply only where Android notification reply action/live notification reply is available; fallback SMS handles unavailable chats.

### 5.12 Acceptance criteria

- [ ] Remote SMS trigger → backend creates intake link after case-file sync and sends initial SMS to trigger sender; fallback to primary contact works when sender invalid/missing.
- [ ] Chat trigger → app requests link and replies in triggering chat; chat reply failure triggers backend fallback SMS to primary contact.
- [ ] Public form opens with masked draft and missing fields; validates required fields, Luhn IMEI, date/time, phone, GD-filed conditional fields, file count/size/magic bytes; rejects expired/revoked/already-submitted links appropriately.
- [ ] Successful submit updates incident/evidence/events and creates submission/attachments atomically; resubmission idempotent.
- [ ] AI-configured + owner consent on → AI final draft with disclaimer; consent off or AI error → deterministic merged draft; both include validated full IMEI/details in PDF without leaking identifiers to LLM.
- [ ] Final PDF accessible via `/gd-final/{token}` with correct draft-only content; expired/invalid tokens rejected.
- [ ] Final SMS automatically sent to reporter phone with PDF link; failure shows status/error and admin resend succeeds; resend rotates expired token.
- [ ] Admin GD Intake tab lists workflow/detail/attachments/messages and admin actions work with role enforcement; reviewer cannot mutate.
- [ ] Existing emergency-contact PDF/alert tests remain green; existing case-file/on-device draft flows unaffected.
- [ ] Android compiles/tests pass; WorkManager retry path tested where feasible; manual E2E on device including offline trigger → sync → link → submit → final SMS.

---

## 6. File-by-file impact map

### Backend

| File | Change |
| --- | --- |
| `backend/migrations/versions/010_notifications_gd_intake.py` | New migration: notification columns/index/backfill; incident trigger columns; GD intake tables/indexes/FKs |
| `backend/app/models/entities.py` | Add `Notification` fields; `Incident` trigger fields; new `GdIntakeLink`, `GdIntakeSubmission`, `GdIntakeAttachment`, `GdIntakeMessage` models |
| `backend/app/core/config.py` | Add GD intake TTL settings |
| `backend/app/api/v1/app_control.py` | Filter notifications; delete endpoint; read/read-all guard hidden rows |
| `backend/app/api/v1/admin.py` | Add batch_id in send; admin list fields; unsend endpoint + revocation push; GD intake schemas/imports/routes or delegate to new module |
| `backend/app/api/v1/incidents.py` | Apply trigger context in `_sync_incident_upsert`; handle case-file sync trigger context; schedule GD intake link task after case-file sync |
| `backend/app/services/case_file.py` | Extend helper/sync for trigger context; optional shared draft helpers for intake finalization; keep existing AI/consent behavior intact |
| `backend/app/services/case_file_pdf.py` | Extract reusable helpers; add `render_gd_intake_pdf` generic PDF; keep emergency-contact renderer compatible |
| `backend/app/services/emergency_contact.py` | Extract `send_plain_sms`/provider helpers; reuse normalize/mask/primary contact |
| `backend/app/services/gd_intake.py` (new) | Token helpers, link ensure/create/deliver, fallback, submission processing, AI/deterministic finalization, PDF orchestration, SMS logging |
| `backend/app/api/v1/gd_intake.py` (new) | Public HTML/form/final PDF router + authenticated app link/delivery routes; include root router in `main.py` and api routes with `/api/v1` (or split public/api) |
| `backend/app/services/push.py` | Possibly helper for revocation data messages; reuse `send_to_tokens` |
| `backend/app/schemas/dto.py` | Request DTOs for app link/delivery/admin actions if using Pydantic; response models optional |
| `backend/app/main.py` | Include public `gd_intake` router without `/api/v1` prefix; include api router with prefix |
| `backend/app/tests/test_guardian_backend.py` (or new test file) | Tests for all new backend behavior |
| `backend/render.yaml` / env docs | Check `PUBLIC_BASE_URL`, `EMERGENCY_PROVIDER`, `TEXTBEE_API_KEY` documented; no secret commit |

### Android

| File | Change |
| --- | --- |
| `app/build.gradle.kts` | `versionCode = 7`, `versionName = "1.4.0"` |
| `app/src/main/java/com/example/data/remote/GuardianApiService.kt` | Delete notification; GD intake link + delivery DTOs/endpoints |
| `app/src/main/java/com/example/guard/GuardNotificationHelper.kt` | Deep link extras; cancel + reconcile methods; dedupe/shown ID management |
| `app/src/main/java/com/example/guard/GuardPushService.kt` | Handle `admin_notification_revoked` cancellation/refresh |
| `app/src/main/java/com/example/guard/GuardTelemetryWorker.kt` | Reconcile notifications against active IDs after poll |
| `app/src/main/java/com/example/guard/GuardConstants.kt` | Intent/extra constants for admin inbox deep link; optional worker TTL constants |
| `app/src/main/java/com/example/guard/AdminInboxSeenStore.kt` | Pending delete storage/helpers (or separate `AdminInboxPendingDeleteStore.kt`) |
| `app/src/main/java/com/example/ui/viewmodel/GuardianViewModel.kt` | Delete optimistic + pending retry; filter hidden; reconcile tray on refresh |
| `app/src/main/java/com/example/ui/screens/AdminInboxUi.kt` | Row delete action + confirm dialog; pass handlers |
| `app/src/main/java/com/example/MainActivity.kt` | Handle admin inbox deep-link intent; pass delete handler |
| `app/src/main/java/com/example/guard/GuardTriggerContextStore.kt` (new) | Persist per-incident trigger context + chat reply metadata |
| `app/src/main/java/com/example/guard/GuardEmergencyOrchestrator.kt` | Compute/persist trigger context; pass to incident creation/case file; enqueue chat link worker |
| `app/src/main/java/com/example/data/repository/GuardianRepository.kt` | Add trigger context to incident_upsert and incident_case_file payloads; optional args |
| `app/src/main/java/com/example/guard/GdIntakeLinkWorker.kt` (new) | WorkManager request link + chat reply + delivery report |
| `app/src/main/java/com/example/guard/GuardNotificationReplyStore.kt` | Keep in-memory action; optionally coordinate with persistent trigger context |
| Existing Android tests | Add ViewModel delete/tombstone tests, helper cancellation tests, link worker tests if test infrastructure allows |

### Dashboard / website

| File | Change |
| --- | --- |
| `dashboard/src/app/page.tsx` | Group notifications by batch + Unsend; add GD Intake tab and UI; types and API calls |
| `dashboard` optional new components | Extract GD intake panel/notification batch card if `page.tsx` becomes unwieldy; follow existing conventions |
| `D:\Guardian ANTI THIEF\Production-website\guardian-anti-theft\...` (outside repo) | On app release: update APK/public file, `src/lib/site.ts`, `netlify.toml` redirect for old versions to latest APK, rebuild/deploy |
| `backend/migrations/versions/011_seed_app_release_150.py` (implemented; 1.4.0/code 7 was website-only) | Seed app release 1.5.0 / versionCode 8 with force update active; 1.4.0/code 7 was published to the website before this release |

---

## 7. Testing plan

### Backend (pytest, mock provider)

- Notification:
  - User delete own notification hides from list and read endpoints; other user's delete 404; repeated delete idempotent; admin list still shows with status.
  - Admin send creates shared `batch_id`; unsend revokes all rows, hides from each user's list, audit written, second call idempotent.
  - Reviewer denied unsend (403), unauthenticated 401.
  - FCM revocation `send_to_tokens` called with data-only payload containing `type`, `notification_id`, `batch_id`; skips when FCM unconfigured; invalid tokens cleared.
- GD intake:
  - Trigger context sync on incident upsert and case-file sync; channel mapping; encrypted fields not plaintext in DB/debug output.
  - Link ensure idempotency; token hash/encrypted storage; expiry; rate limit basics; old links invalidated on expiry/revoke.
  - Initial SMS recipient rules matrix (SMS phone, fallback emergency contact, chat link request, chat delivery failure fallback, no recipient).
  - Public page GET: HTML escaping/XSS attempt in draft; no sensitive full fields exposed; expired/revoked 410; opened_at update.
  - Submit validation: required fields, Luhn valid/invalid IMEI, date conversion, phone normalization, `already_filed_gd` conditional requirements, file count/size/magic bytes, duplicate submit idempotency, attachment storage/hash.
  - Finalize: AI consent on with mocked LLM success; AI consent off; AI exception/fallback; deterministic fields include full IMEI; LLM prompt/payload excludes full IMEI/NID/phone; draft disclaimer present; final `ReportDraft` version/source/is_official_gd false; PDF bytes starts `%PDF-`; PDF link expiry; final SMS targets the trusted link recipient (trigger sender), never the form reporter phone; provider failure marks `final_sms_failed` and admin resend works; retry-finalize works.
  - PDF attachments: valid uploaded proof images are embedded in the final draft PDF; every attachment is listed with a token-scoped secure URL; corrupt image uploads fall back without breaking PDF generation; public attachment download enforces token expiry/revocation and submission ownership.
  - Admin GD intake list/detail/attachments auth; reviewer read-only; admin resend-link/resend-final/revoke-link/retry-finalize audit and state.
  - Regression: existing emergency-contact PDF/alert tests, case-file sync/enhancement tests, notification tests.
- Run from backend environment: `python -m pytest app/tests/test_guardian_backend.py -q` (plus any new test module); ensure fresh `alembic upgrade head` reaches 010 (and 011 later).

### Android

- `.\gradlew.bat :app:compileDebugKotlin`
- `.\gradlew.bat :app:testDebugUnitTest`
- `.\gradlew.bat :app:assembleDebug`
- Unit tests: notification deletion ViewModel/pending store; helper cancel/reconcile ID derivation; trigger context persistence/channel mapping if isolated; worker input/response mapping as feasible.
- Manual device checks after build:
  - Admin notification tap opens inbox sheet.
  - Delete notification hides immediately, stays hidden offline/after restart/after sync.
  - Admin unsend cancels tray notification when app running/receives FCM; refresh removes stale tray notifications; reviewer UI/API restrictions.
  - SMS keyword trigger → backend link SMS arrives; open form; fill/upload; submit; admin panel shows submission; final SMS arrives with PDF link; open PDF and verify draft-only disclaimer/IMEI/details.
  - WhatsApp trigger (notification listener enabled, armed, chat notifications allowed) → existing location reply; intake link arrives as second chat reply; if reply action unavailable/dismissed → fallback SMS to emergency contact.
  - Offline trigger then reconnect → outbox sync → link created/SMS or chat reply sent; no duplicate SMS/links on retry.

### Dashboard

- `npm run lint` (if configured; Next lint may prompt; at minimum `npm run build`/typecheck)
- `npm run build`
- Manual admin panel checks: send notification to all/user/device, group by batch, unsend, role visibility; GD Intake tab list/detail/attachments/actions with real/mock data.

---

## 8. Rollout and release

1. Implement migration 010 + backend + tests; run backend tests; verify fresh migration upgrade and existing DB upgrade path (Postgres compatibility; SQLite tests).
2. Deploy backend to Render (`git push render main` per repo workflow; confirm migration runs, FCM/TextBee env vars set; never print secrets). Verify production endpoints with admin credentials (not yet re-verified in previous session).
3. Implement dashboard notifications + GD Intake tab; run build/lint; deploy dashboard.
4. Implement Android changes; build/test/assemble; bump version to 1.4.0 / versionCode 7.
5. Build signed release APK (existing signing config/keystore; do not commit secrets), compute SHA-256 and size.
6. Create migration 011 seed `AppRelease` 1.4.0 / versionCode 7 (optional required-update fields follow existing release/force-update policy); deploy to backend.
7. Update production website (outside repo): upload `guardian-ai-v1.4.0.apk`, update `src/lib/site.ts` version/hash/size/path, update `netlify.toml` redirects for old APK paths (`v1.2.*`, `v1.3.*`) → `v1.4.0`, remove old APK files so only latest remains, rebuild `npm run build`, deploy with `netlify deploy --prod --dir=dist`; verify live links/headers/hash.
8. Run manual E2E against production using real TextBee/WhatsApp/SMS where safe; verify logs/audit/status; document any residual limitations (FCM revocation best-effort, chat reply depends on notification reply action).

Rollback considerations:
- Migration 010 additive columns/tables; keep app backwards-compatible: old app ignores new response fields; old app has no delete/GD intake features; backend fallback still works for legacy rows (`batch_id=id`).
- If provider misconfigured, links remain stored and visible to admin; no data loss.
- Backend/dashboard deploy before new APK; old APK users continue existing flows.

---

## 9. Execution checklist

### Phase 0 — Plan + migration
- [x] Create plan file.
- [x] Add migration `010_notifications_gd_intake.py` (notification columns/backfill; incident trigger columns; GD intake tables/indexes).
- [x] Update `backend/app/models/entities.py` and `backend/app/core/config.py`.
- [x] Verify `alembic upgrade head` on fresh SQLite DB (001 -> 010 passed).

### Phase 1 — Feature 1 backend
- [x] Notification send sets `batch_id`; admin list adds fields.
- [x] User delete endpoint + filter in list/read/read-all.
- [x] Admin batch unsend endpoint + audit + FCM revocation helper.
- [x] Backend notification tests pass.

### Phase 2 — Feature 2 backend
- [x] Incident trigger context sync helpers; incident/case-file handlers updated.
- [x] `gd_intake.py` service: token/link lifecycle, recipient/fallback, SMS provider helper.
- [x] Public `/gd/{token}` GET/POST and `/gd-final/{token}` routes; HTML escaping/security headers.
- [x] Form validation/uploads storage (magic bytes, sizes, hashes).
- [x] Submission processing + AI/deterministic finalization + PDF generic renderer + final token/SMS.
- [x] Admin GD intake routes + attachment download + actions.
- [x] App-driven scheduling after incident sync + idempotent link/finalization retries.
- [x] Backend tests for GD intake + regression tests pass (43 passed after follow-up fixes).

### Phase 3 — Android Feature 1
- [x] API delete notification.
- [x] Pending delete store + ViewModel optimistic delete/retry/filtering.
- [x] Inbox UI delete action + confirmation.
- [x] Notification deep link + push revoke handler + cancel/reconcile helpers.
- [x] Telemetry poll reconciliation.

### Phase 4 — Android Feature 2
- [x] Persistent trigger context store + orchestrator/repository payload updates.
- [x] GD intake link/delivery API DTOs/endpoints.
- [x] `GdIntakeLinkWorker` + enqueue logic for chat triggers.
- [x] Android compile/unit tests/assembleDebug pass.

### Phase 5 — Dashboard
- [x] Notification batch grouping + Unsend UI.
- [x] GD Intake tab list/detail/attachments/actions.
- [x] Dashboard typecheck + production build pass (`next lint` is unconfigured/interactive).

### Phase 6 — Release and verification
- [x] Version bump 1.4.0/code 7.
- [x] Release APK built/signed/hashed: 51,725,473 bytes, SHA-256 `d1a12dccee893122d40e1bfadccb7bea5d1fc29af744da1ad8657660e6638d65`.
- [ ] Migration 011 release seed.
- [x] Backend/dashboard deploy: Render health 200 and 106 OpenAPI paths including GD intake/unsend routes and final attachment downloads; production dashboard chunk contains GD Intake/Unsend.
- [ ] Production admin auth/env config verification (admin credentials, TextBee, FCM still unconfirmed).
- [x] Website APK upload `guardian-ai-v1.4.0.apk`, site.ts/metadata updated, old v1.2/v1.3 links 301 to v1.4.0, Netlify production deploy live with verified 51,725,473-byte APK and matching SHA-256.
- [ ] Manual E2E checklist completed.

### Phase 7 - GD SMS recipient and PDF proof follow-up
- [x] Final GD SMS now always uses the trusted link recipient (trigger sender/fallback trusted contact); form-supplied reporter phone is never an SMS target.
- [x] Proof images embedded in final draft PDF; attachment list includes secure token-scoped links.
- [x] Public attachment endpoint enforces final token validity/revocation and submission ownership.
- [x] `pillow>=11.0.0` added; backend tests expanded to 43 passing.
- [x] No Android code change required, but APK rebuilt from current code (`c6e5d1f`) as requested and republished: 51,725,473 bytes, SHA-256 `d1a12dccee893122d40e1bfadccb7bea5d1fc29af744da1ad8657660e6638d65`; v1.4.0/code 7 unchanged.
- [x] Mandatory Render hooks: saved in gitignored `render-deploy-hooks.local`; POSTed API and dashboard hooks (both HTTP 200) after push.
- [x] Post-hook live verification: API `/health` 200, OpenAPI 106 paths including `/gd-final/{token}/attachments/{attachment_id}`, dashboard 200.
- [x] Netlify redeployed with rebuilt APK and new SHA in `site.ts`; live download verified 51,725,473 bytes, SHA-256 `d1a12dccee893122d40e1bfadccb7bea5d1fc29af744da1ad8657660e6638d65`, new JS bundle contains updated hash.

### Verification results (2026-12-16)
- `python -m pytest backend/app/tests/test_guardian_backend.py -q` -> 43 passed after security hardening and GD follow-up fixes.
- GD PDF proof follow-up: valid image proofs (JPEG/PNG/WebP) are embedded as resized thumbnails; all attachments list filename/type/size and expose token-scoped `/gd-final/{token}/attachments/{id}` links; route enforces token expiry/revocation and attachment-submission ownership; `pillow>=11.0.0` added for image normalization/EXIF stripping. No Android code change was needed; the v1.4.0/code 7 APK was rebuilt from current code and republished to the website.
- Mandatory Render deploy workflow: hooks stored only in gitignored `render-deploy-hooks.local` (keys never committed); both API and dashboard hooks POSTed `200` after push; live API/dashboard verified.
- Hardening coverage includes revoked/deleted/blocked-owner final PDF rejection, duplicate submission race handling, formatted sensitive-number redaction before AI, GD public per-IP rate limiting behind Render proxy headers, access-log token redaction, sender-phone masking in Android logs/incident descriptions, and durable local delete/revocation tombstones that also block late duplicate pushes.
- Fresh SQLite `alembic upgrade head` -> 001 through 010 applied successfully.
- `npx tsc --noEmit` (dashboard) -> passed.
- `npm run build` (dashboard) -> compiled successfully, static/dynamic routes generated.
- `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug` -> BUILD SUCCESSFUL (53 Android tests, 0 failures).
- `.\gradlew.bat clean :app:assembleRelease --console=plain --no-daemon` -> BUILD SUCCESSFUL; `versionCode 7`, `versionName 1.4.0`; rebuilt release APK 51,725,473 bytes, SHA-256 `d1a12dccee893122d40e1bfadccb7bea5d1fc29af744da1ad8657660e6638d65`.
- Render production live: `/health` 200, 106 OpenAPI paths including all GD intake public/app/admin routes and attachment download route; production dashboard 200 with GD Intake/Unsend UI chunk.
- Netlify production live at `https://guardianlock.netlify.app`: page shows v1.4.0 and new APK link; rebuilt APK URL 200, `application/vnd.android.package-archive`, 51,725,473 bytes, downloaded SHA-256 `d1a12dccee893122d40e1bfadccb7bea5d1fc29af744da1ad8657660e6638d65`; site JS bundle references the new hash; old v1.2/v1.3 APK URLs return 301 to v1.4.0.

---

## 10. Risks, notes, and open considerations

- **Chat reply persistence:** Existing `GuardNotificationReplyStore` is in-memory with 1h TTL. New persistent trigger context must store only reply metadata (not PendingIntent) and rely on `findLiveReplyAction`; if notification is gone and fallback phone unavailable, link remains for admin resend. Manual testing should cover screen-locked/armed WhatsApp trigger and worker delay.
- **WhatsApp limitations:** Notification RemoteInput replies are text-only and depend on notification availability; standalone WhatsApp Business Cloud API is explicitly out of scope. SMS fallback is the reliability path.
- **AI consent/fallback:** `enhance_case_file` currently returns `None` when owner AI consent off; GD intake finalizer must implement deterministic merge independently. AI prompt must not receive full IMEI/NID/phone; inject validated values deterministically after AI narrative.
- **PDF compatibility:** Refactor must not break existing emergency-contact PDF rendering/tests. Bengali font detection differs across Windows/Linux/render environment; preserve existing font candidates/fallback.
- **Tray cancellation limitation:** FCM revocation is best-effort and cannot cancel a notification if app is force-stopped/offline; inbox filtering + refresh reconciliation are authoritative. Server response should set realistic admin expectations.
- **Duplicate SMS/replies:** Ensure idempotent link creation and delivery status checks; app worker should not double-reply when backend link already delivered; backend fallback SMS should send once per failed delivery path (log attempts, admin retries explicit).
- **Sensitive data in logs:** Never log raw tokens, full URLs, full IMEI/NID/phone; review provider error strings and audit details for PII.
- **DB storage for uploads:** Bytea matches existing capture precedent but increases Postgres/storage usage; limits (5 files, 5/20 MB) bound each submission. Consider future object storage/retention cleanup.
- **Production verification gaps:** Production backend/dashboard deployment and website APK download are verified, but production admin credentials, TextBee key/env, and FCM configuration remain unconfirmed. Verify without exposing secrets.
- **Timezone:** Intake form date/time interpreted as Asia/Dhaka (UTC+06:00); document on form label and store UTC; ensure tests cover conversion.
- **App version/release (updated 2026-12-26):** Current release is `versionCode 12 / 1.6.3`; APK 51,741,909 bytes, SHA-256 `e434a5b71756997dacdd38bc288143576b55600389dd77630db28e2842c562ce`, hosted at `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.3.apk`; older website APK paths 301-redirect to it. Migration `015_seed_app_release_163` sets `min_supported_version_code = 12`. Website repo lives outside `E:\GUARDIAN` (`D:\Guardian ANTI THIEF\Production-website\guardian-anti-theft`); keep APK/site metadata/redirect changes in sync when releasing and trigger Render deploy hooks after pushes.
- **Force-update enforcement follow-up (2026-12-16):** `1.4.0/code 7` was never seeded in `app_releases` (production API still served `1.3.0/code 6`, min 1), and the app only rechecked `/app/version` on launch/resume. Release `1.5.0/code 8` adds a 10-second foreground check while resumed so the full-screen non-dismissible blocker appears without restarting. Migration `011_seed_app_release_150` activates `1.5.0` with `min_supported_version_code = 8` to block every build below code 8. Dashboard force toggle clarifies lower-version blocking, disables policy edits on inactive releases, and backend validation rejects `min_supported_version_code > version_code`.

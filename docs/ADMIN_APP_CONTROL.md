# Admin App Control — Implementation Plan

Status: backend + dashboard deployed live (2026-12-11); Firebase configured; final APK built; GitHub release pending
Owner: Guardian AI
Goal: Let admins fully control the Android APK and its users from the dashboard:
block users, push admin messages, force APK updates, monitor app usage, and
issue remote commands (sync, lockdown, stop siren, unlock).

## Decisions

| Area | Decision |
| --- | --- |
| Push delivery | Firebase Cloud Messaging (FCM) as primary; polled inbox as fallback |
| Blocking | Access block only — cloud APIs stop, local Guard protection keeps running |
| Usage monitoring | Non-invasive activity analytics (no UsageStats / other-app inspection) |
| Remote controls | Sync now, remote config, engage lockdown, end lockdown/unlock, stop siren |
| APK hosting | GitHub Releases on the public `Abir7109/guardian-ai` repo |
| APK signing | Debug-signed (same keystore as installed builds → in-place updates) |
| New app version | `versionCode 3`, `versionName 1.2.0` |

## Prerequisites (owner actions)

1. Create a Firebase project, add Android app `com.aistudio.guardianai.bdrxmk`,
   download `google-services.json` to `app/google-services.json`.
2. Firebase → Project Settings → Service Accounts → generate a private key.
   Add these Render environment variables (never commit):
   - `FCM_PROJECT_ID`
   - `FCM_SERVICE_ACCOUNT_JSON` (raw JSON or base64)
3. Enable Firebase Cloud Messaging API in Google Cloud console.
4. Optional: keep Firebase config out of git; the app builds without it
   (google-services plugin uses `MissingGoogleServicesStrategy.WARN`) and falls
   back to polled delivery.

Without Firebase configured the APK still works; admin messages arrive on the
next telemetry sync instead of instantly. Adding Firebase later requires one
rebuild because FCM is compiled into the app.

## Architecture

- **FCM is a trigger, not the source of truth.** Data messages enqueue
  `GuardTelemetryWorker`, which fetches/executes/acks commands from the backend.
  Commands remain auditable server-side and expire safely.
- **Notification messages** are stored in the `notifications` table, delivered
  by FCM, shown on the device through a new `guard_admin` channel, and readable
  from an in-app inbox. If FCM is unavailable, the telemetry worker fetches
  unseen notifications and shows them.
- **Releases and remote config are DB-driven** and managed from a new dashboard
  "App Control" tab. The app checks version/config on launch, foreground, and
  heartbeat.
- **Blocking reuses `is_active`**, already enforced on every request
  (`backend/app/core/security.py`). Dedicated block/unblock endpoints add a
  reason and audit trail; the app maps the 403 to a clear message.
- **Activity analytics** is an append-only event table fed by a batched Android
  worker (app opens, sessions, screens, features). No message content or
  other-app usage is collected.

## Backend

### Migration `007_app_control`

New tables:

- `app_releases`: `id`, `platform`, `version_code`, `version_name`,
  `min_supported_version_code`, `apk_url`, `sha256`, `size_bytes`,
  `release_notes`, `is_active`, `published_by_user_id`, `published_at`,
  `created_at`.
- `app_config`: `key` (PK), `value_json`, `updated_by_user_id`, `updated_at`.
- `app_activity_events`: `id`, `user_id`, `device_fingerprint`, `event_type`,
  `screen`, `duration_seconds`, `metadata_json`, `client_event_id`,
  `occurred_at`, `created_at`; unique `(user_id, client_event_id)`.

New columns:

- `users`: `blocked_at`, `blocked_reason`, `blocked_by_user_id`.
- `guard_devices`: `fcm_token`, `push_token_updated_at`.
- `notifications`: `kind` (default `admin`), `data_json`, `sent_at`,
  `target_device_id` (nullable).

Indexes: activity by `(user_id, occurred_at)` and `(event_type, occurred_at)`;
releases by `(platform, version_code)`; devices by `fcm_token`.

### API endpoints

Auth / device:

- `POST /api/v1/guard/push-token` — register/refresh FCM token for the caller's
  device fingerprint.
- `DELETE /api/v1/guard/push-token` — clear token (logout / permission off).
- `GET /api/v1/notifications` — own inbox.
- `POST /api/v1/notifications/{id}/read` — mark read.
- `POST /api/v1/notifications/read-all`.

Public app control:

- `GET /api/v1/app/version?platform=android&version_code=N` — latest release,
  `update_available`, `force_update`, `min_supported_version_code`,
  `apk_url`, `sha256`, `release_notes`.
- `GET /api/v1/app/config` — public flags (safe subset only).

Activity:

- `POST /api/v1/app/activity` — batch ingest (≤100 events, deduped per user).

Admin:

- `POST /admin/users/{user_id}/block` — body `{reason}`; 400 for last active
  admin; 409 if already blocked.
- `POST /admin/users/{user_id}/unblock`.
- `POST /admin/notifications/send` — target `all | user | device`, title, body;
  stores notifications and pushes via FCM; returns recipient/push counts.
- `GET /admin/notifications?limit=` — recent admin sends.
- `GET /admin/app/releases` / `POST /admin/app/releases` (upsert by version) /
  `PATCH /admin/app/releases/{id}` (publish/unpublish). Both accept
  `notify_devices` (default `true`): when a release is an active force update
  (`min_supported_version_code >= version_code`) and has not been announced
  yet, backend sends an `app_update` FCM data push to every registered device
  token (deduped, invalid tokens pruned) and returns `push` stats plus
  `push_pending` / `push_announced_at`. Releases flagged `push_pending` (e.g.
  seeded by migration) are announced once by the backend startup worker when
  FCM is configured; otherwise the flag stays queued.
- `GET /admin/app/config` / `PATCH /admin/app/config` (key/value upsert).
- `GET /admin/usage/overview?days=7|30` — DAU, sessions, avg duration, top
  screens/features, version distribution, active/new users.
- `GET /admin/users/{user_id}/usage?days=` — per-user activity summary.

Commands (extend `AdminGuardCommandCreate` literal):

- `request_checkin` (reviewer or admin), `request_location_ping` (admin-only).
- `sync_now` — enqueue incident/telemetry sync now; admin-only.
- `engage_lockdown` — alarm + siren + lockdown state + telemetry; immediately
  SMSes every consented emergency contact of the device owner (preferred
  language per contact) from the command request and returns
  `sms_notifications` stats; admin-only.
- `end_lockdown` — admin unlock: clear alarm, stop siren/location sharing,
  reset lockdown; protection service keeps running; admin-only.
- `stop_siren` — stop siren only; admin-only.

On command creation, backend sends an FCM data message to the device token
(fire-and-forget) so the next worker run happens immediately. The existing
15-minute periodic worker remains the fallback.

### Auth behavior

- Login: if email/password valid but `is_active=false` → `403` detail
  `"Account blocked by administrator"`.
- Refresh: inactive user → `403` same detail; missing/deleted user → `401`.
- All authenticated endpoints already reject inactive users.

### FCM service (`backend/app/services/push.py`)

- Uses `google-auth` service-account credentials + FCM HTTP v1 (no heavy SDK).
- Sends to tokens in chunks; prunes tokens FCM reports as invalid.
- No-op with a logged warning when `FCM_PROJECT_ID` /
  `FCM_SERVICE_ACCOUNT_JSON` are not set.
- Add `google-auth>=2.35.0` to `backend/requirements.txt`.

### Purge helper

Extend `_purge_user_account_data` to delete `app_activity_events` for the user
(notifications/devices/commands already covered); clear FCM tokens with devices.

## Dashboard

- **Users & Roles**: Active/Blocked badge, Block/Unblock action with reason
  prompt, last-admin safeguard reflected from API errors.
- **Guard Devices**: command buttons for Sync now, Engage lockdown, End
  lockdown/unlock, Stop siren, routed through the existing reason/expiry
  confirmation composer. Shows push-ready status.
- **New "App Control" tab**:
  - Releases: publish new version (versionCode/name, min supported, APK URL,
    SHA-256, notes), activate/deactivate.
  - Push composer: audience selector (all/user/device), title/body, preview,
    recipient counts, recent sends.
  - Remote config: maintenance banner, admin messages enabled, photo capture
    default for new installs, command poll interval.
  - Usage: DAU/WAU, sessions, average duration, top screens/features, version
    distribution, active devices; per-user drilldown. Uses `recharts` (already
    installed).
- Types and calls in `dashboard/src/lib/api.ts`.

## Android

### Push

- Add `firebase-messaging` dependency; keep `google-services` plugin.
- `GuardianMessagingService` (FirebaseMessagingService):
  - token refresh → register via API; store token locally.
  - data messages → enqueue `GuardTelemetryWorker`; notification payloads are
    shown locally.
- `guard_admin` notification channel in `GuardNotificationHelper`.
- Register on login/startup when Firebase is configured; no crash when the
  Firebase config is missing.
- In-app inbox screen (list, mark read) reachable from Profile/Home.

### Blocking

- Parse login/refresh error detail; show "Account blocked by administrator" on
  the login screen.
- On 401 after failed refresh, clear tokens; set a "blocked" note when the API
  returns the blocked detail. Local Guard protection continues.
- Guard worker treats 401/403 as permanent stop (no retry storm).

### Force update

- `GuardPushService` handles `type = "app_update"` pushes: posts a
  high-importance notification on the `guard_update` channel and immediately
  runs `GuardUpdateManager.check()`. Tapping it opens the app, where the
  non-dismissible force-update screen takes over.
- `AppUpdateManager` checks `/app/version` on launch/foreground and stores the
  result; heartbeat response may also carry update info.
- Below `min_supported_version_code`: full-screen, non-dismissible update
  screen. Otherwise, dismissible update banner.
- Download with `DownloadManager`, verify SHA-256, open installer via
  `FileProvider` + `ACTION_VIEW`; requires `REQUEST_INSTALL_PACKAGES` and the
  user's "install unknown apps" permission.
- Debug-signed builds keep the signature stable for in-place updates.

### Remote commands

- Extend `GuardRemoteCommandPolicy` actions.
- `sync_now` → enqueue sync + ack.
- `engage_lockdown` → `GuardLockdownController.engageRemote()` (new function:
  no emergency call/SMS side effects).
- `end_lockdown` → `GuardLockdownController.release(context, "remote_admin")`.
- `stop_siren` → `GuardServiceController.stopSiren`.
- All acks keep the existing audit loop; admin commands are audited server-side.

### Remote config

- Cache `/app/config` in DataStore; apply on startup and heartbeat:
  `admin_messages_enabled`, `photo_capture_default`, `command_poll_minutes`,
  `maintenance_banner`.
- Never override user privacy choices silently.

### Activity analytics

- `AppActivityWorker` + bounded local queue (same pattern as telemetry).
- Events: `app_open`, `session_end` (duration), `screen_view`, `feature_used`
  (AI chat, report draft, checklist, case file, arm/disarm, test siren),
  login/logout. Batched every 15 min and on app background.
- No message content, no location beyond existing Guard telemetry.

### Version

- `versionCode 3`, `versionName 1.2.0`.
- Build with
  `GUARDIAN_BACKEND_URL_DEBUG=https://guardian-api-edy8.onrender.com`.

### Implemented in the local 1.2.0 build

- Push: `GuardPushService` + `GuardPushTokenRegistrar` (`firebase-messaging`
  added). Token registration retries on login/startup/heartbeat and is cleared
  on logout/block. Notification payloads show on the new `guard_admin` channel;
  data messages enqueue telemetry. The app still builds and polls when
  `google-services.json` is absent.
- Inbox fallback: the telemetry worker fetches unread notifications, displays
  them, and marks them read. A dedicated in-app inbox screen is not included;
  notifications surface through the system tray.
- Blocking: login parses the 403 detail (`Account blocked by administrator`);
  failed refresh signs out and posts a persistent blocked notice; heartbeat 403
  clears activity/push registration. Local Guard protection keeps running.
- Force update: `GuardUpdateManager` + `GuardUpdateDownloadWorker` download the
  APK with OkHttp, verify SHA-256, and open the installer via FileProvider.
  Forced updates show a non-dismissible screen with download progress polling;
  non-forced updates surface as a notification rather than a banner.
  `REQUEST_INSTALL_PACKAGES` and the `updates/` cache path are added.
- Remote commands: policy now allows `sync_now`, `engage_lockdown`,
  `end_lockdown`, and `stop_siren`; the worker executes and acks each. Remote
  lockdown reuses the existing `GuardLockdownController.engage(...)` path.
- Remote config: cached in SharedPreferences; `command_poll_minutes` drives the
  periodic worker, `maintenance_banner` shows as a one-time snackbar,
  `admin_messages_enabled` gates inbox polling, and the force-update message is
  applied. `photo_capture_default` is stored for future setup use only.
- Analytics: `GuardActivityReporter` queues bounded JSON events and flushes them
  in the telemetry worker. Implemented events: `app_open`, `session_end`,
  `screen_view`, `login`, `logout`. Queue is flushed/cleared on logout and
  account blocking to avoid cross-account attribution. Feature-level
  `feature_used` events are not instrumented yet.
- Verified locally: backend 35 tests, dashboard `tsc`/`next build`, Android
  50 unit tests, and `assembleDebug` for v3/1.2.0 with the branded splash and
  sheriff-ghost launcher icon (APK SHA-256
  `B256359E53A1EA3083598D3B3A18448FAC6F8D41EA5BC4D22887532A1A818113`).

## Testing

- Backend: block/unblock, force update/version, command permissions/ack,
  notification send with mocked FCM, activity ingest/usage aggregation, purge
  coverage. Full suite (30 existing + new) must pass.
- Dashboard: `npx tsc --noEmit` and `npm run build` must pass.
- Android: unit tests for command policy (including admin control commands);
  `gradlew testDebugUnitTest assembleDebug` must pass (currently 50 tests,
  0 failures, v3/1.2.0 APK built).
- Live E2E after deploy:
  1. Send push from dashboard → tray + inbox.
  2. Block user → app signs out, local Guard still runs; unblock → login works.
  3. Sync now / lockdown / stop siren / unlock → acked on dashboard.
  4. Usage tab shows activity; release publish forces v2 → v3 update.

## Deploy runbook

1. Backend changes + migration → push `render/main` → verify health and new
   endpoints.
2. Firebase env vars added in Render.
3. Dashboard build → push `render/main`.
4. Build debug APK with live URL; run unit tests.
5. Publish APK as GitHub release `v1.2.0`
   (`gh release create v1.2.0 ...`) and register it in App Control.
6. Install on the test device; set `min_supported_version_code = 3` once
   installed so older builds are forced to update.
7. Update `AI_AUTOPILOT_PLAN.md` changelog.

## Safety and operations

- Remote unlock intentionally bypasses the local-PIN rule per owner decision.
  Remote sync, lockdown, unlock, and siren commands and their cancellation are
  admin-only and audited; commands remain reason-gated. FCM credentials stay in
  Render env only.
- Blocking does not disable local protection; it only blocks cloud access.
- Debug signing is machine-specific: future updates must use the same
  `~/.android/debug.keystore` or installs will fail signature checks.
- FCM tokens are pruned on failure; invalid Firebase config degrades to
  polling, never a crash.

## Release 1.5.0 force-update enforcement

- Android `1.5.0` (`versionCode 8`) checks `/app/version` immediately on launch
  and every 10 seconds while the activity is resumed, so a force-update block
  appears without backgrounding or restarting the app. The full-screen
  non-dismissible blocker stays locked until the installed build is no longer
  below `min_supported_version_code`.
- Migration `011_seed_app_release_150` activates `1.5.0` with
  `min_supported_version_code = 8`; every installed build below code 8 is
  blocked and directed to the signed `guardian-ai-v1.5.0.apk`. Devices already
  on code 8 or newer are not blocked by this release.
- Admin release policy: force update only applies to the active release.
  "Enable force" sets `min_supported_version_code` to the release
  `version_code`; "Stop force" resets it to `1`. The dashboard disables the
  toggle on inactive releases and backend validation rejects
  `min_supported_version_code > version_code`.
- The release APK is 51,725,469 bytes with SHA-256
  `4b69318ad04d9cf5643a6362ca5fb72b5269c015a7a588119d66385c064ba40c`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.5.0.apk`; older
  `v1.2.*`, `v1.3.*`, and `v1.4.*` website APK paths 301-redirect to it.

## Release 1.6.0 auto-restore hardening

- Android `1.6.0` (`versionCode 9`) adds `GuardAutoRestore`, which restarts
  `GuardProtectionService` whenever the app process starts while persisted
  `armed` and `autoStart` are both enabled. Hooks run from
  `GuardianApplication.onCreate`, `GuardAccessibilityService.onServiceConnected`,
  `GuardNotificationListenerService.onListenerConnected`, `GuardBootReceiver`,
  and the foreground activity effect.
- This closes the MIUI gap where `MY_PACKAGE_REPLACED` is rejected with
  `process is not permitted to auto start`: MIUI still starts the app process
  for the system-bound accessibility service after an update, so protection now
  resumes without waiting for the user to reopen the app or grant MIUI
  AutoStart.
- `GuardAutoRestore` is idempotent when protection is already running, and the
  restore is still gated by `armed && autoStart`. Unit coverage is in
  `GuardAutoRestoreTest` (armed/auto-start starts the service; disarmed or
  auto-start disabled does not; running protection is not started twice;
  persisted settings restore from the repository).
- Migration `012_seed_app_release_160` activates `1.6.0` with
  `min_supported_version_code = 8`. Devices below code 8 remain forced to
  update; devices on code 8 (`1.5.0`) see an optional update and are not
  blocked.
- The release APK is 51,725,469 bytes with SHA-256
  `c3e18a60e0320be71327d90c873842085e8ee4bc1c24714656f3a2e387b2ae02`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.0.apk`; older
  `v1.2.*` through `v1.5.*` website APK paths 301-redirect to it.

## Release 1.6.1 post-update trigger recovery

- Android `1.6.1` (`versionCode 10`) fixes missing chat triggers after an
  in-app APK update:
  - `GuardAccessibilityService` now skips fallback notifications only when the
    notification listener is actually connected, not merely when its permission
    is listed as granted.
  - `GuardNotificationRecovery` calls `requestRebind()`, verifies the binding
    after five seconds, and resets the listener component disabled/re-enabled
    with `DONT_KILL_APP` if OEM firmware ignored the rebind. It is invoked from
    app start, boot/package-replaced handling, accessibility connect, listener
    disconnect, auto-restore, the protection service loop, and update recovery.
  - `GuardUpdateRecovery` arms an `AlarmManager` recovery broadcast before the
    in-app installer opens, then restores armed protection and listener binding
    with backoff retries for up to one hour after the new version starts.
- Unit coverage is in `GuardRecoveryTest`; the full Android suite (63 tests)
  passes.
- Migration `013_seed_app_release_161` activates `1.6.1` with
  `min_supported_version_code = 10`, forcing every older build to update.
- The release APK is 51,725,493 bytes with SHA-256
  `d1f05992743745d2849427051cff8faa4853177d5290e8b2f195e8c7562dfafb`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.1.apk`; older
  `v1.2.*` through `v1.6.*` website APK paths 301-redirect to it.

## Release 1.6.2 GD sender routing and location fallback

- Android `1.6.2` (`versionCode 11`) fixes Guardian Defense intake SMS routing
  and emergency location reporting:
  - Backend GD-intake links target the triggering SMS sender instead of the
    primary contact, retarget reused active links to a new trigger sender, and
    preserve same-sender retries when an empty phone payload is received.
  - Android scopes notification reply context to notification triggers,
    persists encrypted trigger sender context with an in-memory fallback,
    synchronizes Keystore operations, and scopes GD request idempotency by
    trigger version.
  - Emergency alerts now prefer a fresh cached fix, query Fused and all
    `LocationManager` providers for the best last-known location, and skip the
    location-sharing initial SMS only when the alert already carried location.
- Unit coverage: backend 46 tests; Android 67 tests across the debug suite
  (`GuardCoreTest` 33), plus `lintVitalRelease` and signed release assembly.
- Migration `014_seed_app_release_162` activates `1.6.2` with
  `min_supported_version_code = 11`, forcing every older build to update.
- The release APK is 51,725,493 bytes with SHA-256
  `e99379066c0fa59b1a53fe06d8cea33472b22e7888816ec3143bb4ba2627aaf8`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.2.apk`; older
  `v1.2.*` through `v1.6.*` website APK paths 301-redirect to it.

## Release 1.6.3 reliability hardening

- Android `1.6.3` (`versionCode 12`) hardens Guard recovery and remote lockdown
  controls:
  - GD intake, media upload, and incident sync workers enforce trigger-version
    ordering so late or retried older triggers cannot reopen handled cases or
    overwrite current incident state.
  - Remote siren stops are isolated from lockdown release: stopping the siren no
    longer dismisses the lockdown PIN or decoy screen.
  - A periodic `AlarmManager` watchdog and telemetry heartbeat restore the Guard
    protection service when an OEM kills it while the device is idle.
- Unit coverage: backend 46 tests; Android 73 tests across the debug suite
  (`GuardCoreTest` 35, `GuardWatchdogTest` 4), plus `lintVitalRelease` and signed
  release assembly.
- Migration `015_seed_app_release_163` activates `1.6.3` with
  `min_supported_version_code = 12`, forcing every older build to update.
- The release APK is 51,741,909 bytes with SHA-256
  `e434a5b71756997dacdd38bc288143576b55600389dd77630db28e2842c562ce`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.3.apk`; older
  `v1.2.*` through `v1.6.*` website APK paths 301-redirect to it.

## Release 1.6.4 Guard location consent

- Android `1.6.4` (`versionCode 13`) makes Guard location sharing an explicit,
  informed consent:
  - Arming requires acknowledgement of the location-sharing disclosure in the
    app; consent is stored per account and synchronized with the backend.
  - While armed, routine 3-minute and emergency 10-second location updates are
    mandatory and location sharing cannot be withdrawn until Guard is disarmed.
  - Withdrawal clears local Guard-event, telemetry-queue, and queued
    location-bearing SMS data; the backend clears device/event coordinates,
    forces `location_sharing = false`, and cancels pending or delivered location
    pings.
- Backend coverage: `403` on location upload without consent, `409` on
  admin-created location pings without consent, and owner ownership checks
  remain in force. Android also gates sensor, trigger, emergency, startup
  cleanup, telemetry, and trigger-late-reply location paths.
- Unit coverage: backend 48 tests; Android 74 tests plus `lintVitalRelease` and
  signed release assembly.
- Migration `016_seed_app_release_164` activates `1.6.4` with
  `min_supported_version_code = 13`, forcing every older build to update.
- The release APK is 51,741,909 bytes with SHA-256
  `526051b6a767fae0a8ac39f453881906b0510eca03625eb1dbd7a8059931c4ad`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.4.apk`; older
  `v1.2.*` through `v1.6.*` website APK paths 301-redirect to it.

## 1.6.5 — incident reporting, assistant fixes, and update pushes

- Android: report a phone or SIM incident directly from Home (`Report incident`
  card → `NewIncidentScreen` with prefilled device/IMEI, Luhn validation,
  offline-first queue) and browse incident records from Home; AI chat
  auto-scrolls and shows a localized busy label; handles `app_update` FCM
  pushes with a high-importance update notification.
- Backend: `ai_action_plan` and `incident_agent` now use resolved language
  (`explicit → query → context`, bilingual → `bn`) and structured JSON mode;
  GD intake keeps IMEI optional and never overwrites an existing incident IMEI.
- Migrations: `017_app_release_update_push` adds `push_pending` and
  `push_announced_at` to `app_releases`; `018_seed_app_release_165` activates
  `1.6.5` with `min_supported_version_code = 14` (force update) and
  `push_pending = true` so the backend startup worker pushes the update
  announcement to every registered device once FCM is configured.
- Admin dashboard: publish form gains a "Send push notification to every
  device" toggle for force updates; publish/update notices and release history
  show push delivery/queue state.
- Release APK: version code 14 / `1.6.5`, 51,774,677 bytes, SHA-256
  `5e1ca7b16d50160b1b183c147f72b9598ea8ffe1163425963598f80840ccbf93`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.5.apk`; older
  `v1.2.*` through `v1.6.*` website APK paths 301-redirect to it.
- Unit coverage: backend 53 tests; Android 76 tests plus `lintVitalRelease` and
  signed release assembly.

## 1.6.6 — emergency contact SMS alerts

- Backend: admin `engage_lockdown` now SMSes every consented emergency contact
  of the device owner immediately from the command request, in each contact's
  preferred language, using the configured `EMERGENCY_PROVIDER`. The command
  response returns `sms_notifications` stats (plus `note` text for the dashboard
  toast); SMS failures never block the lockdown command and are audited
  (`guard.lockdown_emergency_sms`).
- Backend: adding or updating a contact (`PUT /api/v1/contacts/{client_contact_id}`
  or `POST /api/v1/contacts` with `notify_sms_consent`) immediately SMSes the
  contact a notice; unchanged re-syncs do not re-send. `PUT` accepts
  `is_primary_emergency` (default `true`) so additional emergency contacts sync
  without demoting the primary contact; lockdown SMS reaches primary and
  additional consented contacts. Contact responses include `sms_notified` and
  notices are audited (`contact.change_sms_notified`).
- Android: additional trusted contacts with SMS consent now sync to the admin
  backend and receive the same add/update SMS notices; contact saves report
  whether the SMS notice was sent; retry sync covers additional contacts.
- Migration `019_seed_app_release_166` activates `1.6.6` with
  `min_supported_version_code = 15` (force update) and `push_pending = true` so
  the startup worker pushes the update announcement to every registered device.
- Release APK: version code 15 / `1.6.6`, 51,774,673 bytes, SHA-256
  `37396c09f4704e0fee8f21ad038cc729418be4486d7644f217ce7c26f3dc5485`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.6.apk`; older
  `v1.2.*` through `v1.6.5` website APK paths 301-redirect to it.
- Unit coverage: backend 54 tests; Android 76 tests plus signed release
  assembly.

## 1.6.7 — SMS consent ticked by default and admin notification box

- Android: the emergency-contact SMS consent checkbox is ticked by default in
  the trusted-contact add dialog, the primary emergency contact editor, and the
  Guard setup contact form, so new contacts sync and receive SMS alerts without
  extra taps.
- Backend: every SMS failure is recorded in a persistent admin alert feed
  (`admin_alerts`: lockdown SMS failures/skips/no-contact, contact add/update
  SMS failures, emergency case-file SMS failures) with the provider error
  detail, e.g. "SMS balance or quota may be exhausted (Insufficient credits)".
  Update-push and admin notification push failures are recorded too. Lockdown
  command notes now include the first failure reason.
- Admin dashboard: header notification bell with unread badge opens a
  notification box listing failures/warnings, with per-item Mark read, Mark
  all read, refresh, time, category, and an Open device link for device alerts.
  Endpoints: `GET /api/v1/admin/alerts`, `POST /api/v1/admin/alerts/{id}/read`,
  `POST /api/v1/admin/alerts/read-all` (reviewer/admin).
- Migrations: `020_admin_alerts` creates the `admin_alerts` table;
  `021_seed_app_release_167` activates `1.6.7` with
  `min_supported_version_code = 16` (force update) and `push_pending = true`.
- Release APK: version code 16 / `1.6.7`, 51,774,673 bytes, SHA-256
  `df6f3d7aff876ebacb2e4c77ec585f0e7bd8dc7e26a90af51974f6f730d67970`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.7.apk`; older
  `v1.2.*` through `v1.6.6` website APK paths 301-redirect to it.
- Unit coverage: backend 55 tests; Android 76 tests plus signed release
  assembly.

## 1.6.8 — clean assistant replies and complete failure notifications

- Android: assistant chat replies are rendered as clean conversational text
  instead of raw Markdown. `AssistantFormatting.kt` converts Markdown bold,
  italic, inline code, links, headings, and list bullets into styled chat text
  and a clean copyable string; copy-to-clipboard strips formatting too.
- Backend AI chat: the system prompt now forbids Markdown symbols and asks for
  clean conversational text, and `plain_chat_text()` sanitizes assistant replies
  server-side so older app builds benefit as well.
- Admin notification box now records and displays failures across all major
  flows:
  - Guard commands: FCM wake-up failures/rejections/crashes and missing push
    tokens, expired commands, and device `failed`/`rejected` acknowledgements.
  - AI: every deterministic fallback (`assistant_chat`, action plan, incident
    agent, summarise, report draft, case-file enhancement, autopilot triage and
    handover, admin briefing, sentinel brief) plus case-file enhancement and GD
    AI finalization errors.
  - Autopilot: warning/error activities are mirrored to the alert feed, plus
    triage, notification, check-in queueing, emergency draft, handover, and
    active-incident/offline-device scan failures.
  - GD intake: intake/final link SMS not sent, invalid phone, provider failure,
    chat delivery failure, finalization failure, and final SMS failure.
  - Sync, push, and update delivery: offline outbox item failures, notification
    revoke push failures, and pending/failed update push announcements.
  - Identical alerts are deduplicated for a short window to avoid flooding the
    feed; every alert includes resource and detail metadata for debugging.
- Dashboard: the notification bell now shows API/connection failures even during
  silent polling, so errors are never hidden; category styling supports the new
  alert categories.
- Migration `022_seed_app_release_168` activates `1.6.8` with
  `min_supported_version_code = 17` (force update from 1.6.7 and older) and
  `push_pending = true`.
- Release APK: version code 17 / `1.6.8`, 51,791,057 bytes, SHA-256
  `89592f3fb41f4c10ab94ecdae6bde45fda4d0459b427e395f716d78ca781cc0a`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.8.apk`; older
  `v1.2.*` through `v1.6.7` website APK paths 301-redirect to it.
- Unit coverage: backend 56 tests; Android 77 tests plus signed release
  assembly.

## 1.6.9 — reliable login and hardened auth sessions

- Android login/registration screen rebuilt for reliability and compatibility
  on Android 7.0+:
  - Saveable form state across rotation/process recreation; keyboard-safe
    `imePadding` scrolling; proper email/phone/password keyboard types, IME
    Next/Done actions, and focus movement between fields.
  - Inline validation for full name, optional phone, email, password, and a
    new confirm-password field during registration; errors clear as the user
    edits; validation strings are bilingual.
  - Show/hide password toggles, dismissible error banner, explicit login vs
    create-account tabs, honest password-help dialog, and an explicit
    confirmation dialog before entering Offline-First Mode.
  - English/Bangla switch on the auth screen itself; auth failures now render
    in Bangla when the app language is Bangla.
- Auth/session hardening:
  - `AuthErrorMessages.kt` parses FastAPI error bodies and distinguishes 401
    bad credentials, 403 blocks, 422 validation, 429 throttling, and 5xx/network
    outages instead of treating every failure as a wrong password.
  - Failed registration no longer creates an implicit offline workspace;
    users see the actual server/network error and can retry or choose Offline
    Mode explicitly.
  - Token refresh signs the user out only on explicit 401/403 refresh rejection,
    preserving sessions through transient network/5xx/429 failures.
  - Backend email lookups/duplicate checks use case-insensitive `lower(email)`
    and Neon database config has separate pooled runtime and direct migration
    URLs (`DATABASE_URL_UNPOOLED`), `pool_pre_ping`, a 300s recycle, and a 10s
    connect timeout.
- Migration `023_seed_app_release_169` activates `1.6.9` with
  `min_supported_version_code = 18` (force update from 1.6.8 and older) and
  `push_pending = true`.
- Release APK: version code 18 / `1.6.9`, 51,807,633 bytes, SHA-256
  `4dc2fc4c3002ebd081b5ebfb00ee43ec60a36c429f4e5d309070fd1338969341`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.9.apk`; older
  `v1.2.*` through `v1.6.8` website APK paths 301-redirect to it.
- Unit coverage: backend 58 tests; Android 81 tests plus signed release
  assembly.

## 1.6.10 — database-migration forced re-authentication

- Required security update for every installed Android device:
  - Force update from all older release codes (`min_supported_version_code = 19`,
    so 1.6.9 and older are blocked until updated).
  - On first launch after the update, any old local session or offline workspace
    is cleared and the user must sign in again online; offline mode is hidden
    and blocked while migration re-authentication is pending.
  - Auth screen shows a persistent bilingual notice: “Database migrated” /
    “ডেটাবেস মাইগ্রেট হয়েছে” explaining that old sessions were cleared and that
    users should sign in again or create a new account.
  - Successful login or registration clears the migration notice and registers
    the device/FCM token against the new Neon database; local FCM registration
    cache is cleared during the reset so tokens are published again.
- Migration `024_seed_app_release_1610` activates `1.6.10` with
  `min_supported_version_code = 19` (force update from 1.6.9 and older) and
  `push_pending = true`.
- Release APK: version code 19 / `1.6.10`, 51,807,637 bytes, SHA-256
  `3933df29963ddeb312414a7f6e50dfd89296251589b8bf406c7a20d87da68c10`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.10.apk`; older
  `v1.2.*` through `v1.6.9` website APK paths 301-redirect to it.
- Unit coverage: backend 58 tests; Android 83 tests plus signed release
  assembly.

## 1.6.11 — live-map location-consent sync hotfix

- Required hotfix for devices that upgraded to 1.6.10:
  - Clears location-sharing consent during a forced database-migration reset so
    the next explicit consent is synced to the new account.
  - On first launch after the 1.6.11 upgrade, repairs devices already on 1.6.10
    by marking stale “synced” consent pending, then re-syncing the existing local
    consent to the user profile so armed devices report location to the admin
    live map.
  - Includes the 1.6.10 forced re-authentication notice and offline lockout.
- Migration `025_seed_app_release_1611` activates `1.6.11` with
  `min_supported_version_code = 20` (force update from 1.6.10 and older) and
  `push_pending = true`.
- Release APK: version code 20 / `1.6.11`, 51,807,637 bytes, SHA-256
  `3488069b7fb4796fe26822b28c61aee4a4d2f1ced4102cfdb30758bd4398a0fc`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.11.apk`; older
  `v1.2.*` through `v1.6.10` website APK paths 301-redirect to it.
- Unit coverage: backend 58 tests; Android 84 tests plus signed release
  assembly.

## Uninstall watch (backend-only, 2026-12-28)

- Purpose: notify admins when a user removes the Guardian AI app and give them
  contact details for follow-up.
- Android limitation: Android does not send an uninstall callback, so removal
  detection is best-effort and every alert states that. No Android change or
  new APK is required for this feature.
- Detection:
  - FCM presence check every `uninstall_presence_check_hours` (default 6):
    sends a data-only `{"type": "presence_check"}` message with normal priority
    and no title/body, so the app does not show a notification. When FCM reports
    an invalid/unregistered token, the backend clears the token, flags the device
    `fcm_token_invalid`, and creates an admin alert.
  - Telemetry silence fallback every `uninstall_watch_tick_seconds` (default
    300): devices with no telemetry (heartbeat or location) for
    `uninstall_silence_hours` (default 24) are flagged `telemetry_silence`
    without clearing the push token. Account-deleted users are ignored.
  - Startup grace: `uninstall_watch_startup_grace_seconds` (default 1200)
    delays silence checks after a backend start to avoid false positives after
    Render sleep; presence checks run immediately. The loop is disabled for
    SQLite and runs in the FastAPI lifespan.
  - Any heartbeat, location upload, event batch, or push-token registration
    clears the suspicion marker so a later removal can alert again. A device is
    alerted once per suspicion cycle; repeated invalid-token results do not
    duplicate the alert.
  - Invalid tokens seen by release update pushes, Guard command pushes, admin
    notification sends, and admin notification unsends also feed the same
    uninstall alert path.
- Admin visibility:
  - Alert feed: category `uninstall`, severity `warning`, title
    `Possible app uninstall: <owner>`, with device label, app version, reason,
    last telemetry, and user email/phone in `details`.
  - AlertBox shows `Email user` and `Call user` actions. Guard Devices shows a
    `Possible uninstall` badge and a detail warning with the reason and contact
    email.
- Migration `026_guard_uninstall_watch` adds nullable
  `guard_devices.uninstall_suspected_at` and `uninstall_suspected_reason`; it
  revises `025_seed_app_release_1611`.
- Settings live in `backend/app/core/config.py` and can be overridden with
  `UNINSTALL_PRESENCE_CHECK_HOURS`, `UNINSTALL_SILENCE_HOURS`,
  `UNINSTALL_WATCH_TICK_SECONDS`, and
  `UNINSTALL_WATCH_STARTUP_GRACE_SECONDS`.
- Coverage: backend 60 tests (2 new uninstall-watch tests); dashboard build and
  typecheck pass. Android remains at 84 tests and APK 1.6.11 / versionCode 20.

## 1.6.12 — power-shield hardening and chat-trigger SMS safety

- Required security hotfix:
  - Power/emergency shield no longer depends on `GuardAlarmActivity` being on
    screen; fake-shutdown gating, power-window precedence, and shade power-dialog
    detection are hardened, with a watchdog and synchronous critical runtime
    writes.
  - After reboot, an active alarm/lockdown restores its notification, siren,
    alarm UI, and location sharing; boot-time bypass emits a local
    `POWER_SHIELD_BYPASSED` event and critical `power_shield_bypassed` telemetry
    for the admin alert feed.
  - Chat-triggered emergencies never send SMS to the triggering number across
    reply, location, photo-link, GD-intake, and final-PDF flows; SMS-origin
    triggers retain SMS behavior with trusted-contact fallback controls enforced
    on the backend.
- Migration `027_seed_app_release_1612` activates `1.6.12` with
  `min_supported_version_code = 21` (force update from 1.6.11 and older) and
  `push_pending = true`, deactivating older Android releases.
- Release APK: version code 21 / `1.6.12`, 51,807,637 bytes, SHA-256
  `170ef96337144ab580f49ecd52fd45fcaea3b2a01c1bf0d61bc83df44a42ad05`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.12.apk`; older
  `v1.2.*` through `v1.6.11` website APK paths 301-redirect to it.
- Unit coverage: backend 63 tests; Android 89 tests plus signed release assembly.
- Known issues and platform limits for this release are tracked in
  `docs/KNOWN_ISSUES.md`.

## 1.6.13 — hardware-key chord and immediate boot-restore hardening

- Required security hardening for 1.6.12 and older:
  - Delivered power/volume key chords during active lockdown are tracked with
    stale-key expiry, diverted to the fake-shutdown screen, consumed across all
    key actions, and reported as critical `hardware_button_blocked` telemetry
    with `chord` / `three_button_combo` metadata.
  - `GuardAlarmActivity` configures Device Owner lock-task packages and
    `LOCK_TASK_FEATURE_NONE` before pinning when Guardian is provisioned as
    Device Owner, suppressing the software global-actions/power menu. This is
    gated on actual Device Owner state and does not affect normal devices.
  - `GuardShutdownReceiver` persists shutdown broadcasts during active
    lockdown; `GuardLockdownController.restoreAfterBoot` reports
    `bypass=shutdown_broadcast` plus `shutdown_action` when present, otherwise
    `bypass=power_off_or_reboot`.
  - `GuardBootReceiver` restores the active alarm/lockdown immediately after
    boot and before protection/notification/update recovery work, while still
    running the armed auto-restore and recovery steps afterward.
  - The all-three-button (`Power + Volume Up + Volume Down`) forced power-off on
    the Redmi Note 14 Pro+ 5G is a firmware/PMIC-level path and cannot be blocked
    by an ordinary Android app; see KI-003 in `docs/KNOWN_ISSUES.md` for the
    platform limit and mitigation options.
- Migration `028_seed_app_release_1613` activates `1.6.13` with
  `min_supported_version_code = 22` (force update from 1.6.12 and older) and
  `push_pending = true`, deactivating older Android releases.
- Release APK: version code 22 / `1.6.13`, 51,807,637 bytes, SHA-256
  `48f5d522b13f8531ef69f204a604c1b1cb5563c18343e5f2ed77ce7ac8d67d6c`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.13.apk`; older
  `v1.2.*` through `v1.6.12` website APK paths 301-redirect to it.
- Unit coverage: Android 93 tests; backend migration/head and tests verified
  before deployment. Signed release assembly verified with `apksigner`.
- Known issues and platform limits for this release are tracked in
  `docs/KNOWN_ISSUES.md`.

## 1.6.14 — armed power-menu, shutdown, SIM-swap, and USB data guard

- Required protection update for 1.6.13 and older:
  - While Guard is armed, the software power/global-actions menu is dismissed
    immediately and `power_menu_dismissed` is logged (non-critical unless
    lockdown is active).
  - Armed-device shutdowns are recorded and queued as
    `power_shutdown_observed` telemetry; severity is `critical` during an active
    lockdown and `warning` otherwise.
  - SIM removal/change while armed is detected even inside a safe zone or trigger
    cooldown and triggers an immediate protection response. Serial-restricted
    devices fall back to carrier/country/display-name fingerprints.
  - On supported Device Owner devices, `GuardUsbMonitor` blocks USB data
    signaling while armed and restores signaling/restrictions on disarm and
    startup cleanup. Any data-capable USB connection still detected triggers
    `usb_connected` / `usb_blocked` telemetry and an alert; charging-only
    connections are ignored. USB and SIM protections return to normal when Guard
    is disarmed.
  - The forced-update screen now shows the release's `release_notes` in a styled
    "What's New" card above the team message.
- Migration `029_seed_app_release_1614` activates `1.6.14` with
  `min_supported_version_code = 23` (force update from 1.6.13 and older),
  `push_pending = true`, and multi-line release notes, deactivating older Android
  releases.
- Release APK: version code 23 / `1.6.14`, 51,824,021 bytes, SHA-256
  `523f482048a18d716e17850d72398cc2769a47bde30d9fa84ba3df0060e8fffd`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.14.apk`; older
  `v1.2.*` through `v1.6.13` website APK paths 301-redirect to it. The APK is
  signed with the same Guardian AI upload certificate as 1.6.13 (certificate
  SHA-256 `5687f0d2724babc7c26d13988f3739e462e9a42532cc4d24e9b983a8ea7957d6`).
- Unit coverage: Android 95 tests; signed release assembly verified with
  `apksigner`; backend migration/head and tests verified before deployment.
- Platform limits remain in `docs/KNOWN_ISSUES.md`: USB blocking requires Device
  Owner provisioning and OEM support; SIM serial access can be restricted; the
  all-three-button hardware forced power-off cannot be blocked by an app.

## 1.6.15 — HyperOS power-menu detection and dismissal fix

- Required fix for 1.6.14 and older on Xiaomi / HyperOS (Android 16) devices:
  - `GuardPowerMenuDetector` now recognizes the observed
    `miui.systemui.plugin` / `com.miui.systemui.plugin` SystemUI dialog packages
    and any package containing `systemui`, so armed detection no longer ignores
    the HyperOS `android.app.Dialog` power menu.
  - `GuardAccessibilityService` now sends `ACTION_DISMISS` and clicks
    dismiss/cancel labels across recognized power-menu windows instead of only
    `rootInActiveWindow`.
  - Dismissal is retried, and if a power menu is still visible while Guard is
    armed or shielded, the service falls back to `GLOBAL_ACTION_LOCK_SCREEN` so
    the menu cannot remain available for selecting Power off. Short power
    presses and disarmed behavior remain normal.
  - Regression coverage added for `miui.systemui.plugin` dialogs and false
    positives; `power_menu_dismissed` telemetry now records the HyperOS plugin
    package when the dialog is detected.
- Migration `030_seed_app_release_1615` activates `1.6.15` with
  `min_supported_version_code = 24` (force update from 1.6.14 and older),
  `push_pending = true`, and multi-line release notes, deactivating older Android
  releases.
- Release APK: version code 24 / `1.6.15`, 51,824,017 bytes, SHA-256
  `47e27fab66ef4f076156af8357d3b888fd98b007a00a876547865884c7c056f0`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.15.apk`; older
  `v1.2.*` through `v1.6.14` website APK paths 301-redirect to it. The APK is
  signed with the same Guardian AI upload certificate as 1.6.14 (certificate
  SHA-256 `5687f0d2724babc7c26d13988f3739e462e9a42532cc4d24e9b983a8ea7957d6`).
- Unit coverage: Android 96 tests; signed release assembly verified with
  `apksigner`; backend migration/head and tests verified before deployment.
- Platform limits remain in `docs/KNOWN_ISSUES.md`: power-menu interception is
  best-effort via AccessibilityService; hardware/PMIC forced power-off cannot be
  blocked by an app.

## 1.6.16 - forced-shutdown intrusion photo/location alerts and New Year 2027 gift card

- Required protection update for 1.6.15 and older:
  - When Guard is armed or in lockdown and the device shuts down, the Android
    app reports the shutdown to `POST /api/v1/guard/shutdown-alert` with the
    latest fresh intruder capture (within 24 hours, preferring the front camera
    from the same capture pair), last consented location, and shutdown action.
  - The backend creates a `shutdown_alert` Guard event, sends an English SMS
    alert with last location, intruder photo link, and incident view link to
    emergency contacts who have SMS alert consent, and raises a
    `guard_shutdown` admin alert.
  - If the phone dies without delivering a shutdown broadcast, the backend
    dark-device watch (`guard_dark_watch_enabled`, 20-second tick, startup
    grace 120 seconds) detects armed devices running 1.6.16+ whose presence
    stops for 150 seconds (70 seconds in lockdown) and raises the same photo,
    location, SMS, and admin alerts once per 30-minute cooldown.
  - Android devices on 1.6.16+ report Guard presence from
    `GuardProtectionService` (`POST /api/v1/guard/devices/presence`, 45 seconds
    armed / 15 seconds lockdown), so the backend can distinguish a powered-off
    phone from an idle one. Presence is sent as disarmed on disarm to prevent
    false alarms.
  - The admin dashboard live map and emergency notifications now include
    forced-shutdown pop-ups for 30 minutes with the intruder photo, source
    (device shutdown broadcast or backend presence watch), time, and location;
    photo URLs are tokenized under `/api/v1/guard/media/`.
- Migration `031_guard_presence_tracking` adds `guard_devices.last_presence_at`
  for the dark-device watch. Migration `032_seed_app_release_1616` activates
  `1.6.16` with `min_supported_version_code = 25` (force update from 1.6.15 and
  older), `push_pending = true`, and multi-line release notes, deactivating
  older Android releases.
- Happy New Year 2027 surprise:
  - At local `2027-01-01 00:00:00`, an exact `AlarmManager` broadcast posts a
    high-importance notification with a full-screen intent and, when overlay
    permission is granted, opens `NewYearGiftActivity` directly. If the app is
    open, a top-level Compose dialog overlay shows the same card immediately.
  - The interactive gift card reveals a bilingual greeting
    (`Happy New Year 2027` / `শুভ নববর্ষ ২০২৭`), a personal note, a tappable
    rotating blessing, a share action, and a dismiss action. It remains
    available through New Year's Day and is remembered as dismissed.
  - `NewYearCelebration` reschedules the midnight alarm from application start
    and boot/package-replace handling; `USE_EXACT_ALARM` and
    `SCHEDULE_EXACT_ALARM` are declared with an inexact fallback.
- Release APK: version code 25 / `1.6.16`, 51,840,637 bytes, SHA-256
  `e3c495c329be5369189641fc5b74f16dfa437e38971e8ebc71d0c1a18de1a36e`, hosted at
  `https://guardianlock.netlify.app/apk/guardian-ai-v1.6.16.apk`; older website
  APK paths 301-redirect to it. Signed with the same Guardian AI upload
  certificate as 1.6.15.
- Unit coverage: backend 65 tests; Android 103 tests plus signed release
  assembly.
- Platform note: the all-three-button hardware forced power-off cannot be
  blocked by an Android app (KI-003), but 1.6.16 now reports it through the
  graceful shutdown path or the backend dark-device watch when connectivity
  allows.

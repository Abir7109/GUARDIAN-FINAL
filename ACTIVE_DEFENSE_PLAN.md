# Guardian AI — Active Device Defence Plan & Change Log

## Purpose
Add an offline-first active anti-theft defence layer to the existing Guardian AI app without removing or altering any existing feature. The first stage is a standalone APK with local/SMS/sensor defence. Firebase remote management is intentionally deferred to stage 2.

## Non-negotiable constraints
- Do not redesign or replace existing screens, navigation, colours, typography, or components.
- New UI must reuse `GuardianAITheme`, `OrganicEditorialCard`, `GuardianCard`, `StatusPill`, `SoftCircularProgressRing`, `SectionHeader`, `TimelineStepRow`, and the existing warm ivory/pastel palette.
- Existing onboarding, auth, offline mode, incidents, AI assistant, checklist, trusted contacts, resources, evidence, PDF export, and sync behaviour must remain intact.
- Keep the existing five-tab dock exactly as it is. Add Guard entry points inside Home and Profile, plus new routes.
- No destructive Room migration. Existing local data must survive.
- Stage 1 must not depend on Firebase or the network. Alarm, siren, lock and SMS reply must work offline.
- Every material change must be recorded in the Change Log at the bottom of this file.

## Stage 1 scope (this implementation)
### Included
- 4-digit PIN setup and salted PBKDF2 verification.
- Armed/disarmed state and local Guard event history.
- Foreground protection service with:
  - proximity/pocket detection
  - charger disconnect detection
  - USB device removal detection
  - SIM removal/change detection
  - restart after task removal
  - boot restart when armed
- SMS keyword trigger from any sender.
- Notification-listener keyword trigger for SMS/chat/social apps on an allowlist.
- Alarm siren service with max alarm volume, vibration, volume-guard loop, and audio-focus handling.
- Full-screen Compose alarm activity with PIN entry, attempt lockout, lockscreen/wake flags, blocked back navigation, and task-removal restart watchdog.
- Location capture with timeout and last-known fallback.
- SMS reply with Google Maps link, device, battery, network and time.
- Continuous 10-second location SMS stream while the alarm is active and a sender is known.
- Safe-zone suppression with fail-safe alarm when location is unavailable.
- Optional accessibility detection when the system power menu is opened while armed.
- Optional device-admin activation for uninstall friction.
- Shutdown best-effort guard event logging.
- Guard dashboard, setup checklist, sensors, keyword, safe zone, recent events, and test siren.
- Home card and Profile row entry points; no new bottom-nav tab.

### Deferred to stage 2
- Firebase client configuration, FCM token registration, remote trigger/stop/location commands.
- Admin-panel wiring.
- Cloud sync of Guard events.
- Remote policy updates.

## Architecture
- New feature package: `com.example.guard`.
- New event persistence: Room `guard_events` table with database migration 1 → 2.
- Separate `GuardPreferencesRepository` backed by its own DataStore (`guardian_guard_prefs`), so existing `UserPreferencesRepository` keys and UI state remain unchanged.
- `GuardController` holds runtime-only state (armed, siren, alarm) for services and UI.
- `GuardTriggerManager` orchestrates cooldown → safe zone → location → siren/alarm → notification → SMS reply.
- Services/receivers are declared additively in the manifest.
- UI lives in new files and is reached through new routes; existing Home/Profile files receive only additive parameters/content.

## Planned files
### New Kotlin
- `app/src/main/java/com/example/guard/GuardConstants.kt`
- `app/src/main/java/com/example/guard/GuardSettings.kt`
- `app/src/main/java/com/example/guard/GuardPreferencesRepository.kt`
- `app/src/main/java/com/example/guard/GuardPinManager.kt`
- `app/src/main/java/com/example/guard/GuardController.kt`
- `app/src/main/java/com/example/guard/GuardPermissions.kt`
- `app/src/main/java/com/example/guard/GuardOemCompat.kt`
- `app/src/main/java/com/example/guard/GuardServiceController.kt`
- `app/src/main/java/com/example/guard/GuardLocationHelper.kt`
- `app/src/main/java/com/example/guard/GuardSystemInfo.kt`
- `app/src/main/java/com/example/guard/GuardSmsSender.kt`
- `app/src/main/java/com/example/guard/GuardSafeZone.kt`
- `app/src/main/java/com/example/guard/GuardNotificationReplier.kt`
- `app/src/main/java/com/example/guard/GuardNotificationReplyStore.kt`
- `app/src/main/java/com/example/guard/GuardNotificationHelper.kt`
- `app/src/main/java/com/example/guard/GuardEventLogger.kt`
- `app/src/main/java/com/example/guard/GuardTriggerManager.kt`
- `app/src/main/java/com/example/guard/service/GuardProtectionService.kt`
- `app/src/main/java/com/example/guard/service/GuardSirenService.kt`
- `app/src/main/java/com/example/guard/service/GuardLocationSharingService.kt`
- `app/src/main/java/com/example/guard/GuardNotificationListenerService.kt`
- `app/src/main/java/com/example/guard/GuardAccessibilityService.kt`
- `app/src/main/java/com/example/guard/GuardSmsReceiver.kt`
- `app/src/main/java/com/example/guard/GuardBootReceiver.kt`
- `app/src/main/java/com/example/guard/GuardShutdownReceiver.kt`
- `app/src/main/java/com/example/guard/GuardDeviceAdminReceiver.kt`
- `app/src/main/java/com/example/GuardAlarmActivity.kt`
- `app/src/main/java/com/example/data/local/GuardEventEntity.kt`
- `app/src/main/java/com/example/data/local/GuardEventDao.kt`
- `app/src/main/java/com/example/ui/viewmodel/GuardViewModel.kt`
- `app/src/main/java/com/example/ui/screens/GuardScreens.kt`
- `app/src/main/java/com/example/ui/screens/GuardAlarmScreen.kt`
- `app/src/main/java/com/example/ui/screens/GuardCopy.kt`
- `app/src/test/java/com/example/GuardCoreTest.kt`

### New resources
- `app/src/main/res/raw/guard_siren.mp3` (owned siren asset copied from the existing Sentinel project)
- `app/src/main/res/xml/guard_accessibility_service.xml`
- `app/src/main/res/xml/guard_device_admin_policies.xml`
- `app/src/main/res/drawable/ic_guard_shield.xml`

### Modified existing files
- `app/src/main/AndroidManifest.xml` — permissions, services, receivers, activities.
- `app/src/main/java/com/example/GuardianApplication.kt` — expose Guard repositories and collect armed state.
- `app/src/main/java/com/example/data/local/GuardianDatabase.kt` — version 2, guard event entity/DAO, migration.
- `app/src/main/java/com/example/MainActivity.kt` — Guard routes and callbacks only.
- `app/src/main/java/com/example/ui/screens/HomeScreen.kt` — additive Guard card and callback.
- `app/src/main/java/com/example/ui/screens/ProfileAndSubScreens.kt` — additive Guard row and callback.
- `app/src/main/res/values/strings.xml` — accessibility service description.
- `app/build.gradle.kts` and `gradle/libs.versions.toml` — no dependency changes required; existing Compose, Room, DataStore, Play Services Location and Material Icons Extended cover stage 1.
- `app/src/test/java/com/example/...` — new Guard tests; existing tests untouched.

## Change log
Each entry records a material implementation change. File-level entries include the reason and the exact area affected.

### 2026-11-25 — Plan created
- Created `ACTIVE_DEFENSE_PLAN.md` with stage 1 scope, architecture, file inventory, and this change-log process.

### 2026-11-25 — Guard core, persistence and app wiring
- Added `GuardSettings.kt`, `GuardPinManager.kt`, `GuardPreferencesRepository.kt`, `GuardConstants.kt`, `GuardController.kt`.
- Added `GuardEventEntity.kt`, `GuardEventDao.kt`, `GuardEventLogger.kt`.
- Updated `GuardianDatabase.kt` to version 2 with additive `guard_events` table and non-destructive `MIGRATION_1_2`.
- Updated `GuardianApplication.kt` to construct `GuardPreferencesRepository` and keep `GuardController.armed` in sync with stored settings.
- Existing checklist/resource seed copy is byte-for-byte unchanged; only the Guard entity, DAO, version, migration and builder calls were added.
- Added `GuardCoreTest.kt` covering PBKDF2 PIN round-trip, safe-zone distance logic and guard event persistence.

### 2026-11-25 — Permissions, trigger pipeline and device services
- Added `GuardPermissions.kt`, `GuardServiceController.kt`, `GuardLocationHelper.kt`, `GuardSystemInfo.kt`, `GuardSmsSender.kt`, `GuardSafeZone.kt`, `GuardNotificationReplier.kt`, `GuardNotificationReplyStore.kt`, `GuardNotificationHelper.kt`, `GuardTriggerManager.kt`.
- Added `service/GuardProtectionService.kt`: foreground sensor watch (proximity, charger, USB, SIM), task-removal restart, foreground notification, SIM baseline persistence.
- Added `service/GuardSirenService.kt`: looping siren asset, max alarm volume, volume-guard receiver, vibration waveform, audio focus, wake lock and 10-minute safety stop.
- Added `service/GuardLocationSharingService.kt`: foreground location replies every 10 seconds for up to 5 minutes.
- Added `GuardNotificationListenerService.kt`, `GuardAccessibilityService.kt`, `GuardSmsReceiver.kt`, `GuardBootReceiver.kt`, `GuardShutdownReceiver.kt`, `GuardDeviceAdminReceiver.kt`.
- Trigger pipeline: SMS or allowlisted notification keyword → armed check → cooldown → location/timeout → safe-zone check for sensors → full-screen alarm notification → siren service → SMS reply with Maps/device/battery/network/time → live location stream.
- Foreground-service starts are guarded so unsupported background starts stop cleanly instead of crashing.

### 2026-11-25 — Guard UI and entry points
- Added `ui/viewmodel/GuardViewModel.kt` with settings/events/runtime/permission flows, PIN attempt lockout, arm/disarm/stop-alarm actions, sensor toggles, safe-zone actions, history clearing and siren testing.
- Added `ui/screens/GuardScreens.kt`, `ui/screens/GuardAlarmScreen.kt`, `ui/screens/GuardCopy.kt` using only existing theme colours, typography and `GuardianCard`/`OrganicEditorialCard`/`StatusPill`/`SectionHeader`/`TimelineStepRow`/`OrganicWellnessBadge` components.
- Added `GuardAlarmActivity.kt` with full-screen/lockscreen flags, keep-screen-on, blocked back navigation and PIN-controlled stop.
- Updated `MainActivity.kt` additively: `GUARD` and `GUARD_SETUP` routes, Guard callbacks to Home/Profile, and armed-state collection for the Home card.
- Updated `HomeScreen.kt` additively with a Guard status card; updated `ProfileAndSubScreens.kt` additively with a Guard row in the existing Protection Hub.
- No sixth bottom-nav tab and no redesign of existing screens.

### 2026-11-25 — Manifest, assets and verification
- Copied owned siren asset to `res/raw/guard_siren.mp3`.
- Added `res/drawable/ic_guard_shield.xml`, `res/xml/guard_accessibility_service.xml`, `res/xml/guard_device_admin_policies.xml` and `guard_accessibility_description` string.
- Updated `AndroidManifest.xml` additively with SMS/location/notification/boot/vibrate/wake-lock/overlay/full-screen/FGS permissions, Guard activity, four Guard services, four Guard receivers and device-admin metadata.
- No existing manifest permission or component was removed or changed.
- Verification: `:app:compileDebugKotlin` passed; `:app:testDebugUnitTest` passed; `:app:assembleDebug` passed. No physical device was attached for an on-device smoke test at verification time.

### 2026-11-27 — Notification reply fix and OEM compatibility hardening
- Fixed the WhatsApp notification keyword reply: `GuardNotificationListenerService` skips `FLAG_GROUP_SUMMARY` notifications and passes the individual chat's `GuardNotificationContext` through `GuardTriggerManager.onNotificationKeyword` into `GuardEmergencyOrchestrator.respond`; the orchestrator prefers the explicit context over the stored fallback. User confirmed the location reply sends.
- Re-added SMS apps to `GuardConstants.NOTIFICATION_TRIGGER_PACKAGES` because excluding them broke RCS notification triggers; `GuardTriggerManager.sendLateReplyIfAlarmActive` covers the notification/SMS cooldown race.
- Expanded `NOTIFICATION_TRIGGER_PACKAGES` for Signal, Viber, LINE, Discord, Slack, Teams, WeChat, Kakao, Snapchat, Telegram variants, and common OEM SMS apps.
- Hardened `GuardNotificationListenerService`: added `EXTRA_PEOPLE_LIST`/`Person` sender extraction, subtext/summary/conversation-title/ticker text, and API-safe Person handling.
- Hardened `GuardNotificationReplier.extractReplyAction` to require a non-null action `PendingIntent`.
- Added `GuardOemCompat.kt`, a Brand setup card in `GuardPermissionWizard.kt`, and a persistent Device compatibility card in `GuardScreens.kt` with explicit autostart/battery intents for Xiaomi/Redmi/POCO, Oppo/Realme, Vivo/iQOO, Huawei/Honor, OnePlus, Asus, and Samsung, plus an app-details fallback.
- Added Android 13+ restricted-settings guidance to the notification-listener and accessibility permission rows.
- Updated `features-plan.md` with the verified WhatsApp reply, SMS/keypad status, compatibility matrix, remaining checks, and limits.

### 2026-11-27 — Admin panel upgrade (live map, mandatory pings, case files, command center)
- Backend: latest Guard location fields + migration `002_guard_live_location.py`; `POST /guard/location`; `ReportDraft.source`; `incident_case_file` outbox sync; shared `case_file.py` builder/enhancer; admin live-map, case-file list/detail/regenerate, and reason-required command center with admin-only location pings and cancellation.
- Android: 3-minute latest-location pings while armed, 10-second emergency uploads, command pings; on-device DRAFT ONLY case file synced via outbox; remote command policy (location ping only when armed with permission); setup disclosure; local `case_file_generated` timeline event.
- Dashboard: Leaflet/OSM live map, sticky emergency banner, case files tab with jsPDF download, and audited command center.
- Verification: backend 7 tests passed; Android 18 unit tests passed; dashboard production build passed.
- Remaining: manual browser verification, multi-OEM ping validation, production tile provider, release/R8 verification.
- Verification: `:app:testDebugUnitTest` passed (16 tests, 0 failures); `:app:assembleDebug` passed; APK installed on Samsung `RFCX20WT3CL`; notification listener bound; protection service ran while Guard was armed, and the current device state is disarmed. Device compatibility card renders, and “Open brand settings” opens Samsung `BatteryActivity`.
- Full technical runbook, exact debug commands, verification evidence, and PII-redaction notes: `features-plan.md` §18.

## 20. Offline SMS reliability integration (2026-12-09)

Status: **implementation complete; compile/unit/APK gates green; lint has 18 pre-existing errors; on-device verification pending**.

### Goal
Make Guardian's existing SMS emergency path dependable when mobile data/Wi-Fi are off:
- Send from the correct active SIM, not only the platform default.
- Detect send failure instead of returning success immediately.
- Retry temporary failures (no service, radio off, SIM not ready) without flooding.
- Keep the SMS receiver short-lived by handing trigger work to the running protection foreground service.
- Include plain coordinates, accuracy, fix age, and an honest network/SMS state in the message.
- Preserve the current keyword, alarm, incident, contact, and location-sharing behaviour.

### Owner decisions / limits
- The owner confirmed SIM balance and carrier SMS service are prerequisites; no app can send without them.
- Delivery reports are carrier-dependent; `sentIntent` acceptance is not proof of delivery.
- No new permissions are required: `SEND_SMS`, `RECEIVE_SMS`, and `READ_PHONE_STATE` already exist.
- Do not reintroduce device logs or break the current logging kill switch.
- Do not change the existing UI design language; SMS reliability is primarily an internal integration plus message content.

### Architecture
1. `GuardSmsSender` becomes the transport layer:
   - Try the default SMS subscription first, then active SMS-capable subscriptions.
   - Use `SmsManager.createForSubscriptionId` (API 31+) / `getSmsManagerForSubscriptionId` (older).
   - Attach a `sentIntent` to every multipart segment and await the result with a bounded timeout.
   - Return `Sent`, `RetryableFailure`, or `PermanentFailure`.
2. `GuardSmsQueue` persists unsent alerts in `SharedPreferences` JSON:
   - Dedupe by recipient + message hash for a short window.
   - Cap queue size/age and attempt count.
3. `GuardSmsRetryWorker` (WorkManager, no network constraint) drains the queue:
   - Retry temporary failures with WorkManager backoff.
   - Drop permanent failures and expired entries.
4. `GuardSmsStateReceiver` wakes the retry worker on SIM/service changes; boot already restarts protection.
5. `GuardSmsDispatcher` is the single app-facing facade:
   - `send` -> immediate transport result, queueing retryable failures.
   - `flush` -> schedules the retry worker.
6. `GuardSmsReceiver` parses the SMS and hands it to `GuardProtectionService` through `GuardServiceController`; the service runs the existing `GuardTriggerManager.onSmsReceived` pipeline. The receiver finishes immediately.
7. `GuardLocationHelper` adds a direct `GPS_PROVIDER` fallback after FusedLocation and exposes fix age/accuracy/source formatting.
8. `GuardSystemInfo` reports cellular SMS readiness/operator separately from validated data connectivity, using `Locale.US` time formatting.
9. `GuardContactAlerter` and `GuardLocationSharingService` use `GuardSmsDispatcher` and the shared compact message formatter.

### Planned files
- Modify: `GuardConstants.kt`, `GuardSmsSender.kt`, `GuardSmsReceiver.kt`, `GuardServiceController.kt`, `GuardProtectionService.kt`, `GuardContactAlerter.kt`, `GuardEmergencyOrchestrator.kt`, `GuardLocationSharingService.kt`, `GuardLocationHelper.kt`, `GuardSystemInfo.kt`, `AndroidManifest.xml`, `GuardCoreTest.kt`.
- Add: `GuardSmsSentReceiver.kt`, `GuardSmsQueue.kt`, `GuardSmsRetryWorker.kt`, `GuardSmsStateReceiver.kt`, `GuardSmsDispatcher.kt`.

### Implementation checklist
- [x] Add plan and constants (`ACTION_SMS_TRIGGER`, `ACTION_SMS_SENT`, SMS timeout/retry/queue limits/extras).
- [x] Add sent-result receiver and transport outcome types (`GuardSmsSentReceiver` + in-process waiter registry).
- [x] Rewrite `GuardSmsSender` for dual-SIM + sentIntent + timeout (`GuardSmsResult`: `SENT`/`RETRY`/`FAILED`; per-part callbacks; retryable radio/no-service).
- [x] Add persistent SMS retry queue (`GuardSmsQueue`, SharedPreferences JSON, dedupe, age/attempt/size caps).
- [x] Add retry worker and state-change receiver (`GuardSmsRetryWorker`, `GuardSmsStateReceiver`, manifest entries).
- [x] Add dispatcher facade and wire orchestrator/contact call sites (`GuardSmsDispatcher`, queued accepted state).
- [x] Move SMS trigger work from receiver to protection service (`dispatchSmsTrigger`, `onStartCommand` action, receiver fallback only).
- [x] Add GPS-provider fallback and location metadata (`GPS_PROVIDER` after fused, age/accuracy/source formatter, map link).
- [x] Add SMS-aware network/SIM label and `Locale.US` time (`data off; SMS (operator)`, validated-data check, API 35 `isDeviceSmsCapable`).
- [x] Add coordinates/accuracy/age to reply and update messages; location sharing uses the dispatcher and compact update formatter.
- [x] Add unit tests for message/queue/result helpers (`GuardCoreTest`: number matching, alert/location formatting, queue dedupe/retry/cap/removal).
- [x] Run `compileDebugKotlin`, `testDebugUnitTest`, `assembleDebug`.
- [x] Record final verification and remaining device checks.

### Acceptance
- A keyword SMS while armed hands off from `GuardSmsReceiver` without waiting for GPS in the receiver.
- Emergency SMS is attempted on the default SIM, then another active SIM if the first returns a retryable failure.
- A radio-off/no-service failure is queued and retried; a success is recorded only after all segments report `RESULT_OK`.
- Reply text includes raw coordinates, accuracy, fix age, source/network state, and a map link, and stays compact/ASCII.
- No duplicate SMS flood; queue entries are capped, deduped, and expire.
- Existing unit/build gates remain green.

### Change log policy for this section
Every code edit below is followed by an update to the checklist and a dated entry in §17 Change Log. The plan must remain the source of truth while implementation is in progress.

### Progress log
- 2026-12-09: Plan added; no Kotlin/app changes yet.
- 2026-12-09: `GuardConstants.kt` — added SMS trigger/sent actions, retry/queue limits, and sender/body/send-id extras. Baseline `:app:compileDebugKotlin` was green before edits.
- 2026-12-09: `GuardSmsSentReceiver.kt` + `AndroidManifest.xml` — added explicit non-exported sent-result receiver and registry for per-part `RESULT_OK`/error callbacks.
- 2026-12-09: `GuardSmsSender.kt` — replaced fire-and-forget boolean with suspend `GuardSmsResult`; default SIM plus active subscriptions; per-part `sentIntent`; bounded wait; radio/no-service/generic failures marked retryable. Call sites not yet wired (expected compile break until dispatcher step).
- 2026-12-09: `GuardSmsQueue.kt` — added persisted retry queue with recipient/message fingerprint dedupe, 30-entry cap, 12-attempt cap, 24-hour expiry.
- 2026-12-09: `GuardSmsRetryWorker.kt`, `GuardSmsStateReceiver.kt`, `AndroidManifest.xml` — added no-network WorkManager retry with exponential backoff, SIM/service/boot wake-up, and event-log outcomes.
- 2026-12-09: `GuardSmsSender.kt` — compile fix: `createForSubscriptionId` is an instance method; switched to the static `getSmsManagerForSubscriptionId` for per-SIM managers.
- 2026-12-09: `GuardSmsDispatcher.kt`, `GuardContactAlerter.kt`, `GuardEmergencyOrchestrator.kt` — added facade; contact/sender replies now use accepted-or-queued semantics; reply includes incident ref, raw coordinates, accuracy, age, source, and map link.
- 2026-12-09: `GuardLocationHelper.kt` — fused request gets half the timeout; direct `GPS_PROVIDER` single-update fallback added; metadata helpers for age, accuracy, provider, and map link added.
- 2026-12-09: `GuardLocationSharingService.kt` — live updates now use `GuardSmsDispatcher` and `GuardContactAlerter.buildLocationUpdate`; queued updates count toward the five-update cap and location is no longer limited to a map link.
- 2026-12-09: `GuardSystemInfo.kt` — time is fixed to `Locale.US`; network label now separates validated internet from cellular SMS readiness/operator and reports `data off; SMS (operator)` honestly.
- 2026-12-09: `GuardSmsReceiver.kt`, `GuardServiceController.kt`, `GuardProtectionService.kt` — receiver now dispatches the parsed SMS to the running protection FGS and returns; `goAsync` remains only as a fallback when the service cannot be started.
- 2026-12-09: `GuardSmsRetryWorker.kt` — changed unique-work policy from `KEEP` to `APPEND_OR_REPLACE` so an SMS queued while the worker is already running is not stranded after the current drain finishes.
- 2026-12-09: `GuardCoreTest.kt` — added five tests for phone matching, compact alert/location formatting (coordinates, accuracy, age, map link, ASCII), queue dedupe, retry metadata, removal, invalid recipients, and 30-entry cap behavior.
- 2026-12-09: `GuardSmsSender.kt`, `GuardLocationHelper.kt` — added `@SuppressLint("MissingPermission")` on functions that already guard or runCatching permission-sensitive telephony/location calls, clearing the new lint errors without changing runtime behavior.
- 2026-12-09: `GuardSmsReceiver.kt` — hand off only when `GuardController.value.protectionRunning` is true; otherwise use the existing `goAsync` fallback. This avoids losing an SMS trigger when the OS rejects a background FGS start or the service is not actually running.
- 2026-12-09: `GuardSystemInfo.kt` — reports `SMS radio off (airplane mode)` when airplane mode is on with a ready SIM, instead of overstating SMS availability; falls back to `SIM ready (SMS unverified)` when capability is unclear.
- 2026-12-09: Verification — `:app:testDebugUnitTest` passed (43 tests, 0 failures; `GuardCoreTest` 19); `:app:assembleDebug` passed; debug APK built at `app/build/outputs/apk/debug/app-debug.apk`. `:app:lintDebug` still fails on 18 pre-existing errors outside this feature (first: accessibility `ACTION_CLOSE_SYSTEM_DIALOGS`); the new SMS/location lint errors are gone. No device attached, so radio-off/no-service/dual-SIM/queued-retry checks remain manual.

## 21. Power-button decoy restricted to the emergency PIN screen (2026-12-09)

Status: **fixed, verified on device**.

### Problem
The fake "Powering off" screen (`GuardFakeShutdown` → `GuardFakeShutdownActivity`) appeared on ordinary power presses whenever the guard was armed. To the user this looked like the app randomly faking a shutdown.

### User rule
The decoy may only appear while the emergency alarm / PIN screen (`GuardAlarmActivity`) is active. If that screen is not active, the power button must behave normally.

### Fix
- `GuardAlarmActivity` now exposes `isScreenActive` (companion `@Volatile`, set true in `onStart`, false in `onStop`/`onDestroy`).
- `GuardFakeShutdown.show()` returns false unless `GuardAlarmActivity.isScreenActive`; the decoy can no longer launch from a generic power press. The 5 s cooldown remains.
- `GuardAccessibilityService.onKeyEvent` no longer arms any decoy path; it only consumes shield presses and dismisses the system power menu while the alarm is up. The unused long-press runnable and `POWER_LONG_PRESS_MS` constant were removed; `handlePowerMenuDetected` keeps its 60 ms debounce.
- A first attempt (long-press only while armed-idle) was superseded by the stricter PIN-screen-only rule.

### Verification
- `:app:compileDebugKotlin`, unit tests 49/49, `:app:assembleRelease`, installed on Xiaomi 24115RA8EG.
- On-device: short power presses with the guard armed behave normally (lock/wake, no decoy); the decoy appears only while the emergency PIN screen is displayed. User confirmed success.

### Change log
- 2026-12-09: Added `GuardAlarmActivity.isScreenActive` and gated `GuardFakeShutdown.show()` on it; simplified `GuardAccessibilityService.onKeyEvent`; rebuild/tests green; installed and verified on device.

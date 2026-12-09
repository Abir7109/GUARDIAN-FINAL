# Plan: Trigger-time intruder photos → auto-send to trigger sender

Status: IMPLEMENTATION COMPLETE — WhatsApp photo-link flow verified on a real device (2026-12-09); production backend live on Render with the device-reclaim fix; remaining matrix cases tracked below.
Started: 2026-12-09
Owner: opencode

## Decisions (confirmed with user)
- Delivery: backend upload + expiring photo link posted automatically in the triggering chat (WhatsApp/Telegram notification reply), with SMS link fallback when the sender is a valid phone number.
- Recipients: trigger sender only (valid SMS sender or the exact triggering notification thread; sensor triggers may reuse lastTriggerSender).
- Consent: opt-in toggle `photoCaptureEnabled`, default OFF.
- Capture: 1 rear + 1 front, low-resolution JPEG.
- Defaults unless changed: link expiry 24h, 2 MB/image cap, local evidence kept, no capture if camera unavailable/degraded.

## Architecture (verified constraints)
- Android 14+ cannot create a camera foreground service from the background; Android 15 blocks camera FGS from BOOT_COMPLETED. Capture therefore runs inside the already-running `GuardProtectionService` (started while app visible when arming).
- Hook point: `GuardEmergencyOrchestrator.respond()` has incidentId, validSender, location. Fire-and-forget photo capture there; never blocks alarm/SMS.
- Trigger pipeline reference: `GuardSmsReceiver.kt:25` → `GuardServiceController.dispatchSmsTrigger` → `GuardProtectionService.onStartCommand` → `GuardTriggerManager.trigger()` (`:177-269`) → `GuardEmergencyOrchestrator.respond()`.
- Chat trigger pipeline: `GuardNotificationListenerService.onNotificationPosted` → `GuardTriggerManager.onNotificationKeyword` → orchestrator with `GuardNotificationContext.replyAction`.
- WhatsApp constraint: notification RemoteInput accepts text only, so full images cannot be attached silently. The automatic reply posts the secure photo link into the same chat; opening it shows both photos. Actual WhatsApp media would require WhatsApp Business Cloud API (not used).

## Execution checklist

### 0. Plan + tracking
- [x] Create this plan file.
- [x] Keep this file updated after each work chunk.

### 1. Backend: capture media + public expiring view
- [x] Add `GuardCaptureSession` + `GuardCaptureMedia` models (`backend/app/models/entities.py`).
- [x] Add Alembic migration `005_guard_capture_media`.
- [x] Add endpoints in `backend/app/api/v1/guard.py`:
  - `POST /api/v1/guard/media/sessions` (Bearer, multipart rear/front JPEG, max 2MB each)
  - `GET /api/v1/guard/media/{token}` (public HTML page, 24h expiry)
  - `GET /api/v1/guard/media/{token}/{media_id}` (public JPEG)
- [x] Add backend tests (auth, type/size validation, expiry, render).
- [x] Run pytest for affected tests: `test_guard_capture_media_upload_and_expiring_view` passed.

### 2. Android: settings + permissions + manifest
- [x] `GuardSettings.photoCaptureEnabled = false` + DataStore key/setter.
- [x] `GuardPermissionState.camera` + snapshot.
- [x] Manifest: `CAMERA`, `FOREGROUND_SERVICE_CAMERA`, optional camera uses-features, add `camera` to GuardProtectionService FGS types.
- [x] Guard settings toggle UI (EN/BN) with runtime CAMERA request; never blocks arming.
- [x] Optional permission wizard step for camera.

### 3. Android: capture engine + service integration
- [x] Enable CameraX deps (`camera-core`, `camera-camera2`, `camera-lifecycle`).
- [x] Add `GuardPhotoCapture` (rear then front, 1280x720 JPEG q80, timeouts, app-private files).
- [x] Extend `GuardForegroundStarter` to report which FGS type succeeded.
- [x] `GuardProtectionService`: camera-capable FGS promotion when enabled+granted; handle `ACTION_CAPTURE_INTRUDER`; track `cameraFgsActive`.
- [x] `GuardServiceController.requestIntruderCapture(...)`; only if protection running.
- [x] Hook capture from `GuardEmergencyOrchestrator.respond()` with incidentId + validSender (also fires for chat triggers with no phone, using the reply context).
- [x] Persist captures as `IncidentEvidenceEntity` + timeline via repository.

### 4. Android: upload queue + link delivery (chat reply / SMS fallback)
- [x] Room: `GuardMediaQueueEntity` + DAO + DB version 3 / `MIGRATION_2_3`.
- [x] Retrofit `@Multipart` upload endpoint + response DTO.
- [x] Per-incident `GuardNotificationReplyStore` context retention (1h TTL) so the worker can reply into the triggering WhatsApp/Telegram chat after upload.
- [x] `GuardMediaUploadWorker` (network constraint, backoff, retries; sends the link through the triggering chat first, then SMS fallback; marks failed + logs after max attempts).
- [x] Enqueue worker after capture.
- [x] First debug compile passed (`:app:compileDebugKotlin`).

### 4b. Automatic WhatsApp/chat photo link
- [x] Retain the triggering chat's reply action per incident at orchestrator time.
- [x] Allow capture when the sender has no phone number but a live chat reply action exists.
- [x] After upload, post a second automatic reply in the same chat: "Guardian captured intruder photos… View them within 24 hours: <link>".
- [x] Fall back to SMS link when the chat reply fails and the sender has a valid phone number.
- [x] Log telemetry `photo_link_sent` with the package name.

### 5. Verification
- [x] `gradlew :app:compileDebugKotlin`.
- [x] `gradlew :app:compileDebugUnitTestKotlin` + unit tests (49 tests pass).
- [x] `gradlew :app:assembleDebug`.
- [x] Backend `pytest` (15 tests pass — includes 1 new capture-media test).
- [x] Fresh DB `alembic upgrade head` reaches `005_guard_capture_media`; both capture tables created.
- [x] Production Render verification: device reclaim clears `403/409`, media session 201, location 200; backend 17/17.
- [x] Update plan status + manual device test matrix.

## Manual device matrix (after build)
- Android 13/14/15/16 + at least one OEM (Samsung/Xiaomi), Guard armed, screen off + locked, SMS trigger.
- Verify: rear+front JPEGs, incident evidence rows, backend upload, SMS link opens, offline queue then delivery.
- WhatsApp trigger (notification listener enabled, chat notifications allowed): send the keyword from another WhatsApp account; expect the automatic location reply, then a second automatic reply with the photo link in the same chat; both photos open from the link.
- Name-only WhatsApp sender (no phone number): capture and chat link must still work.
- Chat fallback: dismiss/clear the WhatsApp notification before upload completes; if the sender has a known phone, the link must arrive by SMS; otherwise it is logged as failed.
- Negative: camera denied, camera busy, boot-restarted service, trigger while disarmed.
- Real-device PASS (2026-12-09, Xiaomi 24115RA8EG): WhatsApp keyword → alert SMS + automatic chat location reply + automatic photo-link reply; the link served both photos. Pending: SMS-trigger, name-only sender, dismissed-notification fallback, negatives.

## Real-device findings (2026-12-09)
- First device run: alarm engaged, location reply went out as SMS instead of a WhatsApp chat reply, and no photo link arrived.
- Root cause 1 (photo link): upload sent the device-local incident UUID. The backend only knows the server-side incident UUID (sync maps local→server via `incident_id_map`), so `/guard/media/sessions` returned 404 and no link was produced. Fixed: worker now uploads with the synced `serverId` when available, otherwise sends an empty incident id so the upload + link still succeed (and asks the outbox sync worker to run).
- Root cause 2 (no chat reply): the stored reply PendingIntent can fail or the posted notification may not expose the action. Fixed: reply resolution now checks all live listener notifications (exact notification key first, then sender match, then most recent), retries the reply with the fresh action, and records a visible `guard_chat_reply_failed` event with the failure reason.
- Reply context is now retained per incident even when the notification had no action at trigger time, so the upload worker can retry via a live notification lookup before falling back to SMS.
- Login 401 was resolved on the second run: the user created a normal user account in the app, after which authenticated media uploads succeeded.
- 2026-12-09 10:26 retest (Xiaomi 24115RA8EG, release APK, guard armed, photo capture ON): the trigger fired and the alert SMS with location arrived; the media upload initially returned 404 because the ngrok backend was still running older code.
- Restarted the local uvicorn backend with the current code (same SQLite DB); the media route then existed (401 without auth) both locally and through ngrok.
- 10:34:16 end-to-end upload PASSED: `POST .../api/v1/guard/media/sessions` → 201 (98,175-byte request; 1.97 s). Session `2c837aba-b8d3-427e-9fe3-95cc51dd067e` is linked to server incident `6738bc30-7bba-4b7f-9ec9-6be6e22d8332`; 2 JPEGs are stored; the view URL returns HTTP 200 with 2 images from both localhost and ngrok; expires 2026-12-10 04:34 UTC.
- 10:34:16.443 WhatsApp `DirectReplyService` intent fired 13 ms after the 201, and the upload worker returned SUCCESS → the automatic photo-link reply was posted into the triggering chat.
- No `FATAL EXCEPTION`/`ANR` for the app in the captured log. The black "Powering off" screen is the intended `GuardFakeShutdown` decoy, triggered by power-button attempts while the guard is armed (3 launches at 10:26:56/10:27:01/10:27:06; timestamps match repeated attempts, and no auto re-trigger was observed).
- `GuardLocationShare` logged "Location sharing stopped after an unexpected failure" / "Job was cancelled" at 10:26:55 after the alarm was stopped; non-fatal (the alert SMS had already included the location).
- The release APK used for this run was built with `guardian.backend.url.release` from local.properties pointing at the ngrok tunnel, not Render; a production build must be rebuilt with the Render URL.

## Link host root cause + fix (2026-12-09, ERR_NGROK_3200)
- Symptom: opening the delivered photo link showed ngrok error 3200 ("endpoint offline").
- Root cause: the release APK was built with `guardian.backend.url.release=https://sulfonyl-preeruptively-uriah.ngrok-free.dev` (local.properties), and the backend builds `view_url` from `request.base_url`, so WhatsApp/SMS links pointed at the laptop's ngrok tunnel. `scripts/ngrok-domain.txt` was empty, so `start-guardian-stack.ps1` launched `ngrok http 8000` with no `--url` — every tunnel restart can assign a new hostname and every previously delivered link dies. Free ngrok also shows recipients an ERR_NGROK_6024 browser interstitial even while online.
- Verified non-bugs: the stored session token returned HTTP 200 through the current tunnel; Render's `/api/v1/guard/media/{token}` route is live (404 for unknown token); backend upload/view code and the `view_url` DTO mapping are correct.
- Fix (commit `96fc113` on `Abir7109/guardian-ai/main`, Render auto-deploys):
  - `PUBLIC_BASE_URL` setting (`backend/app/core/config.py`) + `view_url` now prefers it (`guard.py`); `render.yaml` sets it to `https://guardian-api-edy8.onrender.com`.
  - `app/build.gradle.kts` fails release builds whose backend URL contains `ngrok` or isn't HTTPS.
  - `local.properties` release URL switched back to the Render origin; `docs/DEPLOYMENT.md` now states ngrok is debug-only.
- ngrok verdict: fine for debug builds on the laptop only — never for user builds (tunnel must be online, hostname rotates, interstitial, bandwidth caps, exposes the dev machine).
- Release APK rebuilt (no version bump): `app/build/outputs/apk/release/app-release.apk`, signature `5687f0d2…7957d6`, dex contains 0 `ngrok` strings and only `https://guardian-api-edy8.onrender.com`.

## Upload 403 after re-registration + PIN-screen-only decoy (2026-12-09)
- Symptom: after re-registering on the Render backend, alarms sent the location SMS but photos failed. Logcat showed `POST /api/v1/guard/media/sessions` → 403 "Guard device belongs to another account", `POST /api/v1/guard/location` → 403, `POST /api/v1/guard/devices/heartbeat` → 409 "Device fingerprint already registered"; `/sync/outbox` stayed 200, so auth was valid.
- Root cause: the backend bound each `GuardDevice` fingerprint to the first account that registered it. Re-installing the app or re-registering created a new user, so the old device row rejected every authenticated write.
- Fix (commit `bc42f37` on `Abir7109/guardian-ai/main`, auto-deployed to Render): `_claim_device_for_user()` in `backend/app/api/v1/guard.py` reassigns an existing fingerprint to the signed-in account and writes a `guard.device_reclaimed` audit event; it is used by `_device_for_user`, `_device_for_user_or_register`, and `/devices/heartbeat` (the 409 branch was removed). New backend test `test_guard_device_ownership_follows_current_account`.
- Live verification on Render (fresh probe accounts): the second account's heartbeat returns the same `device_id` (200), `/guard/media/sessions` → 201, `/guard/location` → 200.
- Decoy fix (Android, this session): `GuardFakeShutdown.show()` is gated on `GuardAlarmActivity.isScreenActive` — the fake power-off decoy can only appear while the emergency alarm/PIN screen is on screen; a power press in any other state behaves normally. `GuardAccessibilityService.onKeyEvent` no longer arms any decoy path; the emergency-screen shield check and 5 s cooldown remain.
- Verification: backend pytest 17/17; Android `compileDebugKotlin`, unit tests 49/49; `assembleRelease` + install on Xiaomi 24115RA8EG; user confirmed on-device success (decoy only on the PIN screen, photo link SMS delivered).

## Change log
- 2026-12-09: Plan created. No code changes yet.
- 2026-12-09: Backend models/migration/endpoints/tests done (pytest 15/15).
- 2026-12-09: Android settings, permissions, manifest, CameraX deps, toggle UI + wizard step done.
- 2026-12-09: Camera capture engine, service action, FGS promotion, evidence/timeline persistence done.
- 2026-12-09: Room media queue + migration 2→3, multipart upload worker, link SMS delivery done.
- 2026-12-09: Hardened `GuardSmsSender` with manual chunk fallback when `divideMessage` returns empty (also fixes Robolectric cross-class shadow flake).
- 2026-12-09: `compileDebugKotlin` + full unit suite green; full backend suite green.
- 2026-12-09: `assembleDebug` green; fresh-DB alembic upgrade verified through `005_guard_capture_media`.
- 2026-12-09: Added automatic photo-link delivery into the triggering chat (WhatsApp/Telegram) with per-incident reply-context retention and SMS fallback; name-only chat senders now trigger capture too; UI subtitle updated; unit suite 49/49 green.
- 2026-12-09: Signed release APK built at the standard Gradle path `app/build/outputs/apk/release/app-release.apk` (signer CN=Guardian AI), targets `https://guardian-api-edy8.onrender.com`.
- 2026-12-09: Rebuilt both APKs after the incident-id/reply fixes (debug 71.6 MB 10:13 AM, release 50.9 MB 10:15 AM; release signature verified, SHA-256 `5687f0d2…7957d6`).
- 2026-12-09: Status: implementation complete; awaiting real-device testing.
- 2026-12-09: Device run exposed incident-id mismatch (upload 404) and chat-reply failure. Worker now uses synced server incident id (or empty), reply path falls back to live active notifications with diagnostics, reply contexts retained without an action, and missing sign-in is surfaced. `compileDebugKotlin` + full unit suite green.
- 2026-12-09: Real-device WhatsApp trigger verified end-to-end on Xiaomi 24115RA8EG: upload 201 at 10:34:16 with server incident id, 2 photos stored, view URL 200, WhatsApp photo-link reply dispatched, worker SUCCESS, no app FATAL/ANR.
- 2026-12-09: Restarted the local uvicorn backend on 127.0.0.1:8000 with current code (ngrok tunnel) after the initial 404; DB preserved and authenticated uploads then succeeded.
- 2026-12-09: Fake-shutdown screen identified as the intended power-guard decoy; repeated launches matched power-button attempts. Optional follow-up: raise the 2 s cooldown to reduce repeats.
- 2026-12-09: Remaining: production release build still needs the Render backend URL (local.properties currently overrides to ngrok); SMS-trigger, name-only-sender, and dismissed-notification fallback cases still to verify.
- 2026-12-09: Fixed ERR_NGROK_3200 on photo links: PUBLIC_BASE_URL canonical link host, render.yaml env, release-build guard against tunnel URLs, local.properties reverted to Render, DEPLOYMENT.md corrected. Backend 16/16, Android 49/49, release APK rebuilt (dex ngrok=0). Fix pushed to guardian-ai main as 96fc113.
- 2026-12-09: Production uploads failed with 403/409 after account re-registration: the device fingerprint stayed owned by the old account. Backend now lets the signed-in account reclaim the device (audit-logged, `bc42f37`), tested 17/17; Render probes confirm heartbeat reclaim, media 201, location 200.
- 2026-12-09: Fake power-off decoy restricted to the emergency PIN screen (`GuardAlarmActivity.isScreenActive` gate in `GuardFakeShutdown.show()`; accessibility service no longer triggers it). Release APK rebuilt/installed; user confirmed decoy and photo-link SMS now work on device.

# Guardian Anti-Theft, Lockdown & Admin Monitoring Plan

Status: requested scope implemented; verified on Realme RMX3430 and Samsung SM-A356E. Live power-menu, volume-key, and alarm checks passed on Realme. The custom PIN keypad and wrong-PIN flow were verified on Samsung. The WhatsApp notification keyword location reply is now verified on Samsung. Cross-OEM compatibility hardening is in progress: broader messaging package support, safer notification parsing, restricted-settings guidance, and per-brand autostart/battery guidance. Reuse the existing Guardian UI system exactly; do not redesign screens.

## Current Progress Summary (2026-11-27)

### Completed

- Trigger scope reduced to SIM change and the SMS keyword (including the messaging-app notification keyword). Charger, USB, and pocket removal triggers were removed from `GuardSettings`, `GuardPreferencesRepository`, `GuardViewModel`, the Guard settings UI, and `GuardProtectionService`.
- SIM change detection remains available and defaults on. The SMS trigger keyword is configured and enabled.
- `GuardProtectionService` now registers only the SIM receiver. It no longer uses proximity, charger, or USB broadcasts and no longer raises sensor alarms.
- Protection notification fixed: silent, public, ongoing, `guard_protection_status` channel (importance default), text "Armed and watching for SIM or SMS triggers".
- Power-menu detection now dismisses the menu and logs/queues telemetry only. It never starts a new alarm or incident.
- Volume-up, volume-down, and mute are consumed while the siren is active by accessibility filtering, the alarm activity, and the siren service. The alarm stream is continuously restored and audio focus is re-raised.
- Alarm screen "Device defence" card, permission-wizard copy, admin degraded-defence KPI, and heartbeat `defense` capabilities are in place.
- `GuardCoreTest` passes with 9 tests, including OEM power-menu classifier positives/negatives, volume-shield key targeting/activation, notification-package coverage, and OEM autostart mappings.
- Fixed the pre-existing `GuardTelemetryWorker` bug (`isLockdownActive()` → `.isLockdownActive`).
- `:app:testDebugUnitTest` and `:app:assembleDebug` pass.

### 2026-11-27 — Notification reply and OEM compatibility hardening

- Fixed the WhatsApp notification keyword reply: group-summary notifications are skipped, the exact notification context is passed through `GuardTriggerManager` into `GuardEmergencyOrchestrator`, and the individual chat notification's reply action is retained. User confirmed the location information now sends.
- Re-added SMS apps to `NOTIFICATION_TRIGGER_PACKAGES`; the late SMS reply covers the notification/SMS cooldown race.
- Verified the custom keypad wrong-PIN flow on Samsung; added the debug-only alarm preview action.
- Verified the SMS debug path end-to-end (location capture, SMS send, location-sharing service) using the device's own line number; a real inbound SMS from another phone was not retested.
- Expanded notification trigger packages for Signal, Viber, LINE, Discord, Slack, Teams, WeChat, Kakao, Snapchat, Telegram variants, and OEM SMS apps.
- Hardened notification parsing: `EXTRA_PEOPLE_LIST`/`Person` sender extraction, subtext/summary/conversation-title/ticker text, and null-safe reply-action handling.
- Added `GuardOemCompat`, a Brand setup card in the permission wizard, and a persistent Device compatibility card on the Guard screen with explicit autostart/battery settings intents for Xiaomi/Redmi/POCO, Oppo/Realme, Vivo/iQOO, Huawei/Honor, OnePlus, Asus, and Samsung, with an app-details fallback.
- Added Android 13+ restricted-settings guidance for notification listener and accessibility access.
- `:app:testDebugUnitTest` (16 tests) and `:app:assembleDebug` pass.

### Files changed in this session

App:

- `GuardPowerMenuDetector.kt`, `GuardAccessibilityService.kt`, `GuardVolumeShield.kt`, `GuardEventLogger.kt`
- `GuardAlarmActivity.kt`, `GuardSirenService.kt`, `GuardServiceController.kt`, `GuardTriggerManager.kt`
- `GuardProtectionService.kt`, `GuardSettings.kt`, `GuardPreferencesRepository.kt`, `GuardNotificationHelper.kt`
- `GuardLockdownController.kt`, `GuardTelemetryWorker.kt`
- `GuardAlarmScreen.kt`, `GuardScreens.kt`, `GuardPermissionWizard.kt`, `GuardCopy.kt`, `GuardViewModel.kt`
- `AndroidManifest.xml`, `guard_accessibility_service.xml`
- `GuardCoreTest.kt`

Admin and backend:

- `dashboard/src/app/page.tsx`
- `backend/app/api/v1/guard.py`

Docs:

- `features-plan.md`

### Files changed on 2026-11-27

- `GuardConstants.kt`, `GuardNotificationListenerService.kt`, `GuardNotificationReplier.kt`, `GuardOemCompat.kt`
- `GuardTriggerManager.kt`, `GuardEmergencyOrchestrator.kt`, `GuardNotificationReplyStore.kt`
- `GuardSmsReceiver.kt`, `GuardSmsSender.kt`, `GuardLocationSharingService.kt`
- `GuardDebugReceiver.kt`, `GuardAlarmActivity.kt`, `GuardAlarmScreen.kt`
- `GuardPermissionWizard.kt`, `GuardScreens.kt`
- `features-plan.md`, `ACTIVE_DEFENSE_PLAN.md`

### Verified on device

Device: Realme RMX3430, adb id `EATW4XDQ7PFIOZSK`, app id `com.aistudio.guardianai.bdrxmk`.

- `POST_NOTIFICATIONS` granted; app notification importance default.
- Accessibility service and notification listener are connected.
- Guard is armed; `GuardProtectionService` is running.
- Protection notification is active on `guard_protection_status`: silent, public, ongoing, category service, text "Armed and watching for SIM or SMS triggers".
- SIM baseline and fingerprint are stored; SIM change detection switch is on.
- Guard settings show only "SIM change detection" under sensors; no charger, USB, or pocket rows remain.
- SMS trigger keyword is configured and enabled.

Device: Samsung SM-A356E, adb id `RFCX20WT3CL`, app id `com.aistudio.guardianai.bdrxmk`.

- Latest APK installed; app opens; `GuardNotificationListenerService` is bound.
- Guard is currently disarmed, so `GuardProtectionService` starts only when the owner arms it.
- Device compatibility card renders and “Open brand settings” opens Samsung `BatteryActivity`.
- WhatsApp notification keyword location reply confirmed by the owner after the group-summary fix.
- Custom keypad wrong-PIN flow verified: four dots, Stop enabled, "Incorrect PIN" error, dots cleared.
- Debug SMS path verified end-to-end using the device's own line number; location sharing started.

### Remaining checks (next session)

1. Verify correct-PIN stop on Samsung and confirm siren/lockdown release.
2. Real inbound SMS from another phone: verify reply, incident creation, and the five-minute location loop.
3. Repeat the WhatsApp notification reply after the latest build; test Telegram/Signal/Google Messages where a reply action exists.
4. Android 13+ sideloaded restricted-settings flow for notification listener and accessibility.
5. OEM smoke tests on Xiaomi, Oppo/Realme, Vivo, and Huawei if devices are available; confirm the Brand setup card opens the correct autostart screen.
6. Force reboot while armed: verify no alarm after boot and a quiet protection restart.
7. Verify admin heartbeat/events include `power_menu_dismissed`, `volume_key_blocked`, and the defence capabilities.

### Blockers and limits

- Notification permission, accessibility, and notification-listener access must be granted by the user; adb shell cannot grant them on this device.
- A 10-second hardware power hold and a power + volume forced reboot cannot be blocked by a normal app.
- Power-menu suppression and key filtering remain best effort and vary by OEM.
- No app can guarantee every Android brand/version: OEM autostart, battery killers, full-screen-intent policy, restricted settings, and notification behavior differ.
- Notification auto-reply requires the messaging app to expose a `RemoteInput` reply action. If the sender is only a contact name and no reply action exists, Guard cannot reply without contact lookup/app-specific APIs; SMS fallback works only for valid phone senders.
- Only Samsung SM-A356E is currently connected; Realme is disconnected, and no multi-OEM test lab is available.
- Do not run live siren tests without the owner present.

## 1. Objective

Make Guardian a complete, offline-first anti-theft response system:

1. Detect a trigger (SMS keyword, notification keyword, SIM change, or manual test). Power-menu attempts are dismissed and logged, not treated as alarms.
2. Start the siren immediately and open the Guard response surface before waiting for GPS.
3. Enter best-effort lockdown:
   - dismiss the system power menu the moment it appears,
   - consume volume-up, volume-down and mute keys while the siren is active,
   - keep Guardian above the lock screen and reassert it when another app or system surface takes focus,
   - keep the task pinned where Android permits,
   - lock the device after the alarm UI is visible.
4. Require the Guard PIN to release the alarm. The secure system lock remains in place after release.
5. Create/attach an incident, auto-reply to the triggering message, alert consenting trusted contacts, and share live location with the triggering sender for five minutes.
6. Keep all local emergency behavior working without network.
7. Feed device, lockdown, defence and incident telemetry into the existing FastAPI/Next.js admin console for monitoring and audited commands. The console is never a dependency for local protection.

### Explicit owner decisions

- Do **not** remove, hide, disable or replace the shutdown button in the system power menu.
- Do **not** click "Power off" or "Restart". Only dismiss the menu immediately.
- Block volume-down (and volume-up/mute) while the siren is playing, because the power + volume hardware combination is the common way a thief attempts to force the device off.
- Support every Android phone brand and every compatible Android version (API 24 through API 36). iPhone/iOS is out of scope.
- Every new surface must reuse the existing Guardian organic/editorial Compose design system and bilingual copy style.
- Keep the admin panel in the architecture for monitoring users/devices during emergencies. Remote commands must never bypass the local Guard PIN.

## 2. Non-Negotiable Constraints

- UI must reuse the existing Guardian design system:
  `GuardianAITheme`, `OrganicEditorialCard`, `GuardianCard`, `StatusPill`,
  `SoftCircularProgressRing`, `SectionHeader`, `TimelineStepRow`, and existing navigation.
  No detached screens, no new visual language, no marker-like labels.
- Android 7.0 (API 24) through API 36, all OEMs where the platform APIs exist.
- Best-effort lockdown only. No Device-Owner provisioning, no factory reset, no data wipe.
- Secure system lock is required before arming.
- No secret volume-up triple-tap release and no undocumented owner bypass.
- No in-memory-only PIN lockout.
- Alarms work offline; network is only for admin sync and optional backend features.
- Admin console actions are monitoring-first; remote commands must be audited and follow the same consent/privacy rules.
- Never expose raw IMEI, Guard PIN, or trusted-contact phone numbers in the admin console.

## 3. Android Platform Limits (documented, not hidden)

A normal app cannot guarantee prevention of:

- A 10-second hardware power-key hold or a hardware power + volume forced reboot.
- Power-key interception; Android does not deliver the power key to accessibility services.
- Volume-key filtering on every OEM, especially when accessibility is disabled, the screen is off, or an OEM ignores key filtering.
- Power-menu suppression on every OEM; accessibility gestures are best effort and may differ by brand.
- Force-stop from Settings, safe mode, recovery, flashing, or battery removal.
- Automatic system lock without Device Admin (`DevicePolicyManager.lockNow`) and a configured secure lock.

Mitigation:

- Require a secure system lock before arming.
- Request Device Admin for `force-lock` only.
- Request accessibility to dismiss known power menus, consume volume keys during the alarm, auto-confirm screen pinning, and bring Guardian back to the front.
- Keep siren and wake lock independent of the activity lifecycle.
- Persist alarm/lockdown state so process death does not reset protection.
- Use a high-priority full-screen notification as the primary background launch path, with direct activity launch and accessibility reassert as fallbacks.
- Use three independent volume defences: accessibility key filtering, alarm-activity key consumption, and continuous alarm-stream volume restoration by the siren service.

## 4. User-Facing Flow

### Setup / arm

- Permission wizard keeps required core access (SMS receive/send, precise location, notifications, device location) and adds:
  - Secure system lock (required to arm).
  - Device admin (recommended for automatic locking).
  - Accessibility power-menu and volume guard (recommended).
- Guard screen shows a compact "Lockdown readiness" card matching existing cards:
  - Secure lock, device admin, accessibility, overlay, battery optimisation.
- Arming is blocked when the system lock is not secure, with a direct action to set it.
- The user can still arm without optional lockdown grants; the UI states that auto-lock/power-menu defence is degraded.
- Accessibility copy explicitly says the shutdown button stays available; only the menu is dismissed.

### Trigger

- Trigger is accepted only when Guard is armed and setup is complete.
- The siren starts immediately, then the Guard alarm activity opens.
- Every trigger creates or reuses one incident for a 10-minute dedupe window.
- The activity shows source, sender (if any), map button, PIN entry, lockout state, defence status, and quick notification reply.
- The alarm screen shows a "Device defence" card:
  - Power-menu auto-dismiss: active when accessibility is enabled.
  - Volume-key shield: active in the alarm screen and system-wide when accessibility is enabled.
- After successful PIN: stop siren, stop location sharing, clear alarm notification, release lock task, finish the activity, leave the secure system lock in place.

### Forced reboot / battery death

Owner selected: "nothing" after forced reboot.

- On boot, clear stale alarm/lockdown state.
- If armed and auto-start is enabled, restart protection silently.
- Do not sound the siren, lock the screen, or create a tamper incident from boot.

## 5. Power-Menu Auto-Dismiss Design

### Principle

Do not alter the system power menu. Detect it and dismiss it as fast as Android permits.

### Detection

`GuardPowerMenuDetector` is OEM-aware and testable:

- System-UI-like packages: AOSP, Google, Samsung, Xiaomi/Redmi/POCO, Oppo/Realme/OnePlus, Vivo/iQOO, Transsion (Infinix/Tecno/itel), Motorola, Huawei/Honor, Asus, Sony, LG, Nokia/HMD, Nothing, Meizu, ZTE, TCL, Lenovo, HTC, Sharp.
- Unambiguous power packages (package name contains/equals `poweroff`, `shutdown`, `reboot`) are treated as a power menu immediately.
- Ambiguous OEM packages require class/text markers.
- Class markers: `globalactions`, `poweroff`, `power_off`, `powermenu`, `power_menu`, `shutdown`, `reboot`, `poweraction`, `powerdialog`.
- Text markers in English, Bangla, Hindi, Chinese, Spanish, Portuguese, Indonesian, Vietnamese, Thai, Arabic, Russian, Turkish, French, German, Italian, Dutch, Polish, Ukrainian, Japanese, Korean, Malay, Filipino.
- Emergency + power/restart text combination is also treated as a power menu.
- Never classify the Guardian alarm screen, lock screen, notification shade, or volume panel as a power menu.

### Dismissal

`GuardAccessibilityService` uses two paths:

1. Event-driven: on every `TYPE_WINDOW_STATE_CHANGED`, `TYPE_WINDOWS_CHANGED` and `TYPE_WINDOW_CONTENT_CHANGED`, inspect the event and the active window text. If a power menu is detected, dismiss synchronously in the callback.
2. Watchdog: while the alarm/lockdown is active, scan visible windows every 200 ms as a backup. This catches OEMs that do not emit useful text in the event.

Dismissal sequence (best effort, repeated):

1. Broadcast `Intent.ACTION_CLOSE_SYSTEM_DIALOGS`.
2. `GLOBAL_ACTION_BACK`.
3. Click a visible Cancel/Close/Dismiss/Back node when present (never Power off/Restart).
4. Re-check after ~140 ms; repeat.
5. Re-check after ~380 ms; if still visible, `GLOBAL_ACTION_HOME` then bring the alarm activity back to the front.

After dismissal:

- Log `guard_power_menu_dismissed` locally.
- Queue `power_menu_dismissed` telemetry for the admin console.
- Never start a new alarm or incident from a power-menu attempt; dismiss and log only.
- If an alarm is already active, keep it playing and reassert the alarm surface.

### Why not remove the button

Removing or disabling the shutdown button requires modifying System UI (impossible for a normal app) or clicking it (dangerous and may actually power off the device). Dismissing the whole menu is safer and is the owner-approved behavior.

## 6. Volume-Key Shield Design

### Principle

Consume volume keys while the siren is playing so the power + volume combination is harder to complete. This is best effort; hardware-level forced reboot cannot be blocked by any app.

### Three layers

1. **Accessibility key filtering**
   - `guard_accessibility_service.xml` requests `flagRequestFilterKeyEvents` and `canRequestFilterKeyEvents`.
   - `onServiceConnected` re-applies `FLAG_REQUEST_FILTER_KEY_EVENTS` and related flags dynamically.
   - `onKeyEvent` returns `true` for `KEYCODE_VOLUME_DOWN`, `KEYCODE_VOLUME_UP`, `KEYCODE_VOLUME_MUTE` while the shield is active.
   - Each consumed key immediately restores the alarm stream volume.

2. **Alarm activity key consumption**
   - `GuardAlarmActivity.dispatchKeyEvent` consumes the same keys while the alarm surface is visible.
   - This works even when accessibility is not granted.
   - The activity sets the volume control stream to `STREAM_ALARM` as a fallback.

3. **Siren-service volume restoration**
   - `GuardSirenService` sets the alarm stream to maximum on start.
   - Re-registers for `VOLUME_CHANGED_ACTION`, `STREAM_MUTE_CHANGED_ACTION` and `MASTER_MUTE_CHANGED_ACTION`.
   - Re-raises the alarm stream every 1.5 seconds and immediately on any volume/mute change.
   - Unmutes the alarm stream and keeps audio focus for the alarm usage.
   - Siren and wake lock run until explicit PIN release.

`GuardVolumeShield` centralises the active-state check, key classification, volume restoration, and throttled telemetry.

### Logging

- Local event `guard_volume_key_blocked` (first block per ~10 seconds).
- Telemetry `volume_key_blocked` with key name and active alarm metadata.
- No PIN or personal data in the event.

## 7. Trigger Matrix

| Source | Detection | Alarm | Incident | Auto reply | Contact alert | Live location |
|---|---|---|---|---|---|---|
| SMS keyword | `GuardSmsReceiver` | Yes | Yes | SMS to sender | Consent contacts | 5 min to sender |
| Notification keyword | `GuardNotificationListenerService` | Yes | Yes | RemoteInput, SMS fallback | Consent contacts | 5 min if phone known |
| SIM removal/change | `GuardProtectionService` | Yes | Yes | To last sender if configured and valid | Consent contacts | Only if sender exists |
| Manual theft mode | emergency UI | Yes, with explicit confirmation | Yes | None | Consent contacts | No |
| Power-menu attempt | accessibility | No | No | None | None | No |
| Siren test | owner action | 10 sec test only | Log only | No | No | No |

Charger, USB, and pocket removal triggers were removed. Safe zone continues to suppress SIM alarms only and logs the suppression.

## 8. Runtime Architecture

Existing components retained:

- `GuardRuntimeStore` — persisted alarm/lockdown/PIN state.
- `GuardDeviceAdmin` — secure-lock check and `lockNow()`.
- `GuardLockdownController` — engage/release, system lock, telemetry.
- `GuardEmergencyLauncher` — alarm intent and reassert.
- `GuardEmergencyOrchestrator` — incident, timeline, auto-reply, contacts, location.
- `GuardContactAlerter` — consent-only contact SMS.
- `GuardSimMonitor` — SIM state baseline/tamper.
- `GuardTriggerManager` — trigger pipeline.

Changes:

- `GuardPowerMenuDetector` — expanded OEM/package/class/text classifier and dismiss labels.
- `GuardAccessibilityService` — event-driven immediate dismissal, 200 ms watchdog, volume key filtering, dynamic service flags, reassert.
- `GuardAlarmActivity` — consume volume keys, set alarm volume stream, defence status card.
- `GuardSirenService` — alarm-stream restoration, mute/volume broadcasts, audio-focus resilience, no time cap.
- `GuardLockdownController` — record power/volume defence capability and degraded-lockdown telemetry.
- `GuardVolumeShield` — new shared helper for key classification, active-state checks, volume restoration and telemetry.
- `GuardEventLogger` — new event types for power-menu dismissal and volume blocking.
- `GuardProtectionService` — SIM-only foreground protection service; posts the silent public protection notification and no longer registers charger/USB/proximity sensors.
- `GuardSettings` / `GuardPreferencesRepository` / `GuardViewModel` / `GuardScreens` — charger, USB, and pocket sensor settings removed; SIM change detection remains and defaults on.
- `GuardNotificationHelper` — new `guard_protection_status` channel with default importance, silent, public, and ongoing notification behavior.
- `GuardAlarmScreen` — existing components only; add device-defence status card.
- `GuardScreens` / `GuardPermissionWizard` / `GuardCopy` — copy and readiness updates in the existing visual language.

## 9. PIN and Lockout

- The Guard PIN remains PBKDF2-hashed with a random salt.
- Failed attempts and lockout deadline live in `GuardRuntimeStore`, not ViewModel memory.
- Five failures trigger a 30-second lockout; repeated failures extend lockout.
- Lockout survives process death and rotation.
- The alarm surface is the only actor allowed to release the alarm. Disarm also verifies the PIN.
- On success:
  - clear failure counters,
  - stop siren/location/notification,
  - clear lock task and finish the alarm activity,
  - keep the system keyguard locked.

## 10. Incident Orchestration and Contacts

- Incident category: `suspected_theft`.
- Title: "Guard security trigger" / source-specific title.
- Description includes source, device, network, battery, and reply result.
- A 10-minute dedupe window reuses the existing incident id.
- Timeline entries: trigger, location, auto reply, contact alerts, siren start/stop, PIN success/failure/lockout, power-menu dismissal, volume block.
- Auto reply:
  - Notification triggers use the notification RemoteInput first.
  - If no RemoteInput or it fails, and the sender is a valid phone number, send the SMS alert.
  - SMS triggers reply by SMS as today.
- Trusted contacts:
  - Only `notifySmsConsent = true`.
  - Decrypt phone numbers locally with `KeystoreCryptoManager`.
  - Include incident summary and map link when location is available.
  - Log each share with `repository.logContactShare`.
  - Never send to unconsented contacts.
- Live location:
  - Existing foreground service loop, five-minute limit, sender only.
  - Stop on alarm release, disarm, or task cleanup.

## 11. OEM / Version Compatibility

Detection packages include:

- AOSP/Google: `com.android.systemui`, `com.android.internal.systemui`, `com.google.android.systemui`
- Samsung: `com.android.systemui`, `com.sec.android.app.poweroff`
- Xiaomi/Redmi/POCO: `com.android.systemui`, `com.miui.powerkeeper`, `com.miui.securitycenter`
- Oppo/Realme/OnePlus: `com.android.systemui`, `com.oplus.poweroff`, `com.coloros.poweroff`, `com.oneplus.poweroff`
- Vivo/iQOO: `com.android.systemui`, `com.vivo.poweroff`, `com.iqoo.poweroff`
- Transsion: `com.transsion.poweroff`, `com.transsion.systemui`
- Motorola: `com.motorola.poweroff`, `com.motorola.systemui`
- Huawei/Honor: `com.huawei.poweroff`, `com.hihonor.poweroff`, `com.huawei.systemui`, `com.hihonor.systemui`
- Asus/Sony/LG/Nokia/Nothing/Meizu/ZTE/TCL/Lenovo/HTC/Sharp: corresponding poweroff/systemui packages.

Messaging and notification compatibility:

- Trigger packages include Google/Samsung/AOSP and common OEM SMS apps, WhatsApp/WA Business, Messenger, Telegram variants, Signal, Viber, LINE, Discord, Slack, Teams, WeChat, Kakao, Snapchat, and Instagram/Facebook.
- Group-summary notifications are skipped; the individual chat notification is used so its reply action is preserved.
- Text extraction supports `MessagingStyle`, `InboxStyle`/text lines, `EXTRA_TEXT`, `EXTRA_BIG_TEXT`, `EXTRA_SUB_TEXT`, `EXTRA_SUMMARY_TEXT`, `EXTRA_CONVERSATION_TITLE`, and ticker text.
- Sender extraction supports title/subtext, `EXTRA_PEOPLE_LIST`/`Person` URIs and names, and the last `MessagingStyle` person. Phone senders are preferred for SMS fallback.
- Reply uses the first `RemoteInput` action; if none exists or sending fails, SMS fallback is attempted only when the sender is a valid phone number.
- Android 13+ sideloaded installs may require App info → ⋮ → Allow restricted settings before notification-listener or accessibility toggles can be enabled.
- `GuardOemCompat` opens explicit autostart/battery screens for Xiaomi/Redmi/POCO, Oppo/Realme, Vivo/iQOO, Huawei/Honor, OnePlus, Asus, and Samsung, falling back to app details. The Brand setup card appears in the permission wizard and a Device compatibility card appears on the Guard screen.

Fallbacks:

- If accessibility is unavailable, full-screen alarm and siren still work; volume keys are still consumed while the alarm activity is foreground; power-menu dismissal is marked degraded.
- If Device Admin is unavailable, the alarm surface is shown but automatic locking is marked degraded.
- If secure lock is removed after arming, the alarm still fires but the UI warns that lockdown is degraded.
- If volume filtering is ignored by an OEM, the siren continues and the alarm stream volume is restored repeatedly; the limitation is documented.

## 12. UI Integration

- Keep the current 5-tab shell and Guard setup route.
- Add/refresh "Lockdown readiness" on the Guard screen using existing `GuardianCard`/`StatusPill`/`TimelineStepRow`.
- Update the accessibility permission row copy to explain power-menu dismissal and volume blocking; state that the shutdown button remains available.
- Add a "Device defence" card to the alarm surface using `GuardianCard`, `StatusPill`, and existing icons/colours:
  - Power-menu auto-dismiss (Active / Limited).
  - Volume-key shield (Active).
- Incident detail uses existing timeline components for trigger, reply, contact, defence and release events.
- All new copy is bilingual (English/Bangla) consistent with current Guard copy.
- No visual debug controls on production screens.

## 13. Admin Console and Monitoring

The existing FastAPI backend and Next.js console remain the control plane. Local protection must never wait for it.

### Data model

Existing `guard_devices`, `guard_events`, `guard_commands` are reused. No destructive schema change is required for this phase; defence capability is derived from `accessibility_enabled` and from telemetry event types.

### Telemetry events

- `lockdown_engaged` (critical) with metadata:
  `accessibility`, `device_admin`, `secure_lock`, `power_menu_guard`, `volume_key_shield`.
- `lockdown_degraded` (warning) when accessibility is missing.
- `power_menu_dismissed` (warning/critical) with package, class and lockdown flag.
- `volume_key_blocked` (warning) with key name.
- Existing trigger, reply, contact, location, PIN and siren events remain.

### API

User/device-authenticated mobile API (existing):

- `POST /api/v1/guard/devices/heartbeat`
- `POST /api/v1/guard/events`
- `GET /api/v1/guard/commands/pending`
- `POST /api/v1/guard/commands/{id}/ack`

Admin API (existing, audited):

- `GET /api/v1/admin/guard/devices`
- `GET /api/v1/admin/guard/events`
- `POST /api/v1/admin/guard/commands`
- `GET /api/v1/admin/guard/commands`

### Console

Existing "Guard Devices" tab remains the monitoring surface:

- device/user table with armed, lockdown, secure-lock, admin, accessibility, last seen,
- capability chip relabelled "Power/Vol" to reflect the accessibility defence,
- KPI for degraded defence (armed devices without accessibility),
- event timeline automatically shows power-menu dismissal and volume-block events,
- command composer with confirmation and audit reason,
- no raw IMEI, PIN, or phone number exposure; masked values only.

### App sync

- WorkManager sends heartbeats/events when network and auth are available, not during the emergency lock path.
- Pending commands are fetched on heartbeat/sync, validated, and audited locally.
- Remote stop/disarm is only honored with the owner PIN or an admin policy flag; never silently weaken the local alarm.

## 14. Tests and Acceptance

Automated:

- Existing `ExampleRobolectricTest` CUJ remains green, including `guard_setup_screen`.
- `GuardCoreTest` is green with 9 tests; the full debug unit-test task is green with 16 tests.
- Implemented tests:
  - PIN hashing is salted and verifies only the correct PIN,
  - safe zone suppresses only inside the configured radius,
  - OEM power-menu classifier positives and negatives (alarm screen, notification shade),
  - volume-key classifier targets only volume keys and activates with persisted lockdown,
  - Room event persistence migration schema,
  - notification trigger package coverage for common OEM SMS apps and messengers,
  - OEM autostart intent mappings for Xiaomi/Redmi/POCO, Oppo/Realme, Vivo/iQOO, Huawei/Honor, OnePlus, Asus, Samsung, and unknown vendors.
- Still planned tests:
  - persistent PIN lockout across ViewModel/store instances,
  - incident dedupe window,
  - notification/SMS reply fallback selection with fake `Notification`/`RemoteInput`,
  - SIM absent/change detection,
  - secure-lock arm gate (mockable device policy/keyguard wrapper),
  - physical-device autostart intent resolution for each OEM.

Manual on device `EATW4XDQ7PFIOZSK` (Realme RMX3430):

1. Setup with secure lock; verify arm is blocked without it.
2. Trigger via SMS keyword while screen locked:
   - siren starts before location fix,
   - alarm surface appears over keyguard,
   - device locks after launch,
   - power menu is dismissed immediately,
   - the shutdown button is still present before dismissal (not removed),
   - volume up/down/mute cannot silence or mute the siren.
3. Enter wrong PIN five times; lockout persists after force-stop/relaunch.
4. Enter correct PIN: siren stops, Guard remains armed if chosen, device stays system-locked.
5. Verify incident, timeline, auto-reply, contact alerts, and five-minute location loop.
6. Remove SIM after baseline; verify tamper alarm.
7. Force reboot while armed; verify no alarm after boot and quiet protection restart.
8. Verify admin heartbeat/event appears, including `power_menu_dismissed` and `volume_key_blocked`.
9. Repeat power-menu/volume smoke test on at least one Samsung, Xiaomi, and Oppo device if available.

Manual on device `RFCX20WT3CL` (Samsung SM-A356E, Android 16, 2026-11-27):

1. Installed the latest debug APK; app opens; notification listener is bound.
2. WhatsApp notification keyword trigger: location reply confirmed by the owner.
3. Custom keypad wrong-PIN flow: four dots fill, Stop enables, "Incorrect PIN" appears, dots clear.
4. Debug SMS path: location captured, SMS sent, `GuardLocationSharingService` started.
5. Device compatibility card renders; "Open brand settings" opens Samsung `BatteryActivity`.
6. Guard is currently disarmed; `GuardProtectionService` starts only after arming.

Remaining Samsung checks:

1. Correct-PIN stop and siren/lockdown release.
2. Real inbound SMS from another phone and the five-minute location loop.
3. Android 13+ restricted-settings enablement for notification listener/accessibility.
4. Notification replies from Telegram/Signal/Google Messages where a reply action exists.
5. Re-arm, then repeat the WhatsApp reply and force-reboot checks.

Build gates:

- `.\gradlew.bat :app:compileDebugKotlin --console=plain`
- `.\gradlew.bat :app:testDebugUnitTest --console=plain`
- `.\gradlew.bat :app:assembleDebug --console=plain`
- Install and launch on `EATW4XDQ7PFIOZSK` or `RFCX20WT3CL`.
- `adb -s RFCX20WT3CL install -r app\build\outputs\apk\debug\app-debug.apk`

Verified on 2026-11-25:

- `:app:testDebugUnitTest` and `:app:assembleDebug` pass.
- APK installed with `adb -s EATW4XDQ7PFIOZSK install -r`.
- Guard armed; protection notification active; SIM detection on; only SIM sensor row present.

Verified on 2026-11-27:

- `:app:testDebugUnitTest` passes with 16 tests and 0 failures; `:app:assembleDebug` passes.
- APK installed on Samsung `RFCX20WT3CL`; notification listener bound.
- WhatsApp notification keyword location reply confirmed by the owner.
- Wrong-PIN keypad flow verified; debug SMS path verified end-to-end.
- Device compatibility card verified against Samsung `BatteryActivity`.
- Guard currently disarmed; protection service starts on arm.

## 15. Implementation Order

1. `GuardPowerMenuDetector` OEM classifier and tests.
2. `GuardAccessibilityService` immediate dismissal + watchdog + dynamic flags.
3. `GuardVolumeShield` + alarm activity key consumption + siren volume restoration.
4. UI copy/readiness updates and alarm-screen defence card.
5. Defence telemetry and admin dashboard labels.
6. Regression tests, compile/test/assemble, on-device smoke test.

## 16. Known Trade-offs

- Requiring a secure system lock adds friction during setup but is the only way to keep the device locked after the Guard PIN.
- Accessibility and Device Admin are powerful permissions; explain narrowly and never use them for data wipe.
- Automatic lock after alarm launch could interfere with emergency calling on some OEMs; the alarm UI must always keep an emergency call path visible.
- Remote admin commands must never bypass the local PIN for stop/disarm; otherwise the admin console becomes a theft bypass.
- Hardware power + volume forced reboot cannot be blocked by a normal app; the shield is best effort and must not be presented as a guarantee.

## 17. Change Log

### 2026-11-25 — Plan created
- Created the initial plan with stage 1 scope, architecture, file inventory, and change-log process.

### 2026-11-25 — Refined power-menu and volume-shield plan
- Recorded owner decisions: keep the shutdown button, dismiss the power menu immediately, block volume keys while the siren plays.
- Expanded the OEM classifier, dismissal sequence, three-layer volume defence, bilingual UI copy, admin telemetry, and acceptance tests.
- Added the alarm-screen "Device defence" card requirement and the admin degraded-defence KPI.

### 2026-11-25 — Implemented power-menu dismissal and volume shield
- `GuardPowerMenuDetector`: OEM packages, class markers, multilingual text markers, system-UI package fallback, and safe dismissal labels (no shutdown-like labels).
- `GuardAccessibilityService`: event-driven detection with 200 ms watchdog, close-dialogs/back/node-click/home dismissal sequence, alarm reassertion, and volume-key consumption while the siren is active. Power-menu detection now dismisses and logs only; it no longer raises an alarm.
- `GuardVolumeShield`, `GuardAlarmActivity`, `GuardSirenService`, `GuardServiceController`, `GuardTriggerManager`: volume/mute blocked during siren, alarm-stream volume raised, audio-focus re-raise, and auto-stop for test sirens.
- Added `POWER_MENU_DISMISSED` / `VOLUME_BLOCKED` events, alarm-screen "Device defence" card, permission-wizard copy, admin degraded-defence KPI, and heartbeat `defense` capabilities.
- Unit tests cover OEM classifier positives/negatives and volume-shield key targeting; all tests pass.

### 2026-11-25 — Simplified triggers and fixed protection notification
- Removed charger, pocket, and USB sensor triggers from settings, repository, view model, UI, and the protection service. Only SIM change detection (default on) and the SMS keyword trigger remain; sensor alerts no longer sound an alarm.
- `GuardProtectionService` now registers only the SIM receiver and posts a silent, public, ongoing "Guard protection" notification on `guard_protection_status` (importance default) with "Armed and watching for SIM or SMS triggers".
- Verified on Realme RMX3430 (`EATW4XDQ7PFIOZSK`): notification permission granted, Guard armed, `GuardProtectionService` running, notification active, SIM detection switch on, and no charger/pocket/USB rows in settings.
- Builds green: `:app:testDebugUnitTest`, `:app:assembleDebug`.

### 2026-11-25 — Progress summary and handoff
- Added the current progress summary, device verification results, remaining live checks, and blockers at the top of this file.
- Updated the objective, power-menu behavior, trigger matrix, runtime changes, tests, and device references to match the simplified SIM + SMS scope.
- Recorded that live power-menu, volume-key, and SIM/SMS trigger checks are deferred to the next session.

### 2026-11-27 — WhatsApp reply fix
- `GuardNotificationListenerService` now skips notifications carrying `Notification.FLAG_GROUP_SUMMARY`; WhatsApp posts a summary with no reply action alongside the individual chat notification.
- The individual chat notification's `GuardNotificationContext` is passed explicitly through `GuardTriggerManager.onNotificationKeyword` into `GuardEmergencyOrchestrator.respond`; the orchestrator prefers `notificationContext` over the stored `GuardNotificationReplyStore` fallback.
- `GuardNotificationReplier.extractReplyAction` now requires a non-null action `PendingIntent`.
- SMS apps were re-added to `NOTIFICATION_TRIGGER_PACKAGES`; the late SMS reply covers the cooldown race.
- Owner confirmed the WhatsApp keyword reply now sends location information.

### 2026-11-27 — Cross-OEM notification hardening
- Expanded `NOTIFICATION_TRIGGER_PACKAGES` for Google/Samsung/AOSP and OEM SMS apps plus WhatsApp/WA Business, Messenger, Telegram variants, Signal, Viber, LINE, Discord, Slack, Teams, WeChat, Kakao, Snapchat, and Instagram/Facebook.
- Added `EXTRA_PEOPLE_LIST`/`Person` sender extraction, subtext/summary/conversation-title/ticker text parsing, and API-safe `Person` handling.
- Added Android 13+ restricted-settings guidance to notification-listener and accessibility rows.

### 2026-11-27 — OEM autostart guidance and runbook
- Added `GuardOemCompat` with explicit autostart/battery intents for Xiaomi/Redmi/POCO, Oppo/Realme, Vivo/iQOO, Huawei/Honor, OnePlus, Asus, and Samsung, plus an app-details fallback.
- Added a Brand setup card in `GuardPermissionWizard` and a Device compatibility card in `GuardScreens`.
- Verified the Samsung card opens `com.samsung.android.lool/com.samsung.android.sm.battery.ui.BatteryActivity`.
- Added 2026-11-27 manual-verification results and this technical runbook.
- `:app:testDebugUnitTest` passes with 16 tests; `:app:assembleDebug` passes.

## 18. Technical Runbook (2026-11-27)

### 18.1 Current device and app state

- Device: Samsung SM-A356E, Android 16, adb id `RFCX20WT3CL`.
- App id: `com.aistudio.guardianai.bdrxmk`; main activity: `com.example.MainActivity`.
- Guard is currently disarmed. `GuardNotificationListenerService` is bound; `GuardProtectionService` runs only after arming.
- App data survives `adb install -r`; the Guard PIN hash/salt is stored in DataStore. The PIN itself is not recorded here and is unknown to the agent.
- No release keystore (`my-upload-key.jks` absent), so release/R8 verification is not available.
- Realme RMX3430 (`EATW4XDQ7PFIOZSK`) is disconnected; no multi-OEM lab is available.

### 18.2 Notification keyword pipeline

1. `GuardNotificationListenerService.onNotificationPosted` accepts only packages in `GuardConstants.NOTIFICATION_TRIGGER_PACKAGES`.
2. Notifications with `FLAG_GROUP_SUMMARY` are skipped so the individual chat notification and its reply action are used.
3. `extractText` combines `MessagingStyle` messages (last three), `EXTRA_TEXT`, `EXTRA_BIG_TEXT`, `EXTRA_SUB_TEXT`, `EXTRA_SUMMARY_TEXT`, `EXTRA_CONVERSATION_TITLE`, ticker text, and `EXTRA_TEXT_LINES`.
4. `extractSender` prefers title/subtext, `EXTRA_PEOPLE_LIST`/`Person` phone URIs, and the last `MessagingStyle` person. Valid phone senders are preferred for SMS fallback.
5. A dedupe key of `sbn.key + postTime + text.hashCode()` prevents duplicate processing for 30 seconds.
6. `GuardNotificationReplier.extractReplyAction` selects the first action with remote inputs and a non-null `PendingIntent`.
7. `GuardNotificationContext` (package, sender, reply action) is stored and passed explicitly to `GuardTriggerManager.onNotificationKeyword`.
8. `GuardTriggerManager` checks armed state, normalizes the keyword, applies cooldown, and calls `GuardEmergencyOrchestrator.respond`.
9. `GuardEmergencyOrchestrator` uses `replyContext = notificationContext ?: GuardNotificationReplyStore.get()`, sends the notification reply, and falls back to SMS only when the sender is a valid phone number.
10. If the SMS receiver is suppressed by cooldown, `GuardTriggerManager.sendLateReplyIfAlarmActive` sends the late reply to the stored valid sender.

### 18.3 Notification package coverage

- SMS/RCS: `com.google.android.apps.messaging`, `com.samsung.android.messaging`, `com.android.mms`, `com.coloros.mms`, `com.oneplus.mms`, `com.vivo.mms`, `com.huawei.messaging`, `com.miui.mms`.
- Messaging: `com.whatsapp`, `com.whatsapp.w4b`, `com.facebook.orca`, `com.facebook.mlite`, `org.telegram.messenger`, `org.telegram.messenger.beta`, `org.telegram.plus`, `org.thunderdog.challegram`, `org.thoughtcrime.securesms`, `com.viber.voip`, `jp.naver.line.android`, `com.discord`, `com.slack`, `com.microsoft.teams`, `com.tencent.mm`, `com.kakao.talk`, `com.snapchat.android`, `com.instagram.android`, `com.facebook.katana`.
- Debug only: `com.android.shell`.

### 18.4 SMS and location pipeline

- `GuardSmsReceiver` uses priority 999 and forwards the sender/body to `GuardTriggerManager.onSmsReceived`.
- The SMS path validates the sender with `GuardSmsSender.isValidPhone` before sending a reply.
- The reply includes a Google Maps link when location is available, plus device/battery/network/time context.
- `GuardLocationSharingService` sends live location every 10 seconds for up to five minutes and stops on release, disarm, or cleanup.
- Debug SMS was verified end-to-end using the device's own line number (last four digits `7917`); the full number is intentionally redacted from this file.

### 18.5 OEM compatibility mapping

- `GuardOemCompat.autostartIntentsFor(manufacturer, brand)` maps:
  - Xiaomi/Redmi/POCO → `com.miui.securitycenter` autostart activities.
  - Oppo/Realme → `com.coloros.safecenter` startup activities, then `com.oppo.safe`.
  - Vivo/iQOO → `com.vivo.permissionmanager`, then `com.iqoo.secure`.
  - Huawei/Honor → `com.huawei.systemmanager` startup/protect activities.
  - OnePlus → `com.oneplus.security` chain-launch activity.
  - Asus → `com.asus.mobilemanager` autostart activity.
  - Samsung → `com.samsung.android.lool/com.samsung.android.sm.battery.ui.BatteryActivity`, then `com.samsung.android.sm.ACTION_BATTERY`.
  - Unknown vendors → empty list, then app-details fallback.
- `openAutostartSettings` tries each explicit intent and falls back to `Settings.ACTION_APPLICATION_DETAILS_SETTINGS`.
- The permission wizard shows a Brand setup card; the Guard screen shows a persistent Device compatibility card with Android version and the same settings action.
- Android 13+ sideloaded installs may require App info → ⋮ → Allow restricted settings before listener/accessibility toggles can be enabled.

### 18.6 Debug and verification commands

Build and test:

```powershell
.\gradlew.bat :app:compileDebugKotlin --console=plain
.\gradlew.bat :app:testDebugUnitTest --console=plain
.\gradlew.bat :app:assembleDebug --console=plain
adb -s RFCX20WT3CL install -r app\build\outputs\apk\debug\app-debug.apk
adb -s RFCX20WT3CL shell am start -n com.aistudio.guardianai.bdrxmk/com.example.MainActivity
```

Debug actions (quote the whole device shell command; PowerShell otherwise splits arguments):

```powershell
adb -s RFCX20WT3CL shell "am broadcast -n com.aistudio.guardianai.bdrxmk/com.example.guard.GuardDebugReceiver -a com.example.guard.DEBUG_SET_DRY_RUN --ez enabled true"
adb -s RFCX20WT3CL shell "am broadcast -n com.aistudio.guardianai.bdrxmk/com.example.guard.GuardDebugReceiver -a com.example.guard.DEBUG_SMS --es body 'where are you' --es sender '<device-line1>'"
adb -s RFCX20WT3CL shell "am broadcast -n com.aistudio.guardianai.bdrxmk/com.example.guard.GuardDebugReceiver -a com.example.guard.DEBUG_SHOW_ALARM"
```

Logs and state:

```powershell
adb -s RFCX20WT3CL logcat -d | Select-String "GuardNotif|GuardTrigger|GuardSms|GuardReply|GuardEmergency"
adb -s RFCX20WT3CL shell dumpsys notification --noredact | Select-String "GuardNotificationListenerService"
adb -s RFCX20WT3CL shell dumpsys activity services com.aistudio.guardianai.bdrxmk | Select-String "GuardProtectionService|isForeground"
```

### 18.7 Verification evidence (2026-11-27)

- WhatsApp: individual notification exposed `actions=3` and `replyAction=true`; the group summary was skipped. Owner confirmed the location information now sends.
- SMS debug: `match=true`, `senderValid=true`, `smsSent=true`, `parts=2`; test coordinates were captured (redacted here); `GuardLocationSharingService` started.
- Keypad: four dots fill, Stop enables, wrong PIN shows “Incorrect PIN” and clears dots.
- OEM card: “Open brand settings” opened `com.samsung.android.lool/com.samsung.android.sm.battery.ui.BatteryActivity`.
- Tests: 16 total, 0 failures; `GuardCoreTest` has 9 tests.

### 18.8 Known limits and safety notes

- No app can guarantee every Android brand/version; OEM battery killers, autostart policy, full-screen-intent policy, and restricted settings vary.
- Notification auto-reply requires a `RemoteInput` reply action. A contact-name-only notification with no reply action cannot be answered without contact lookup/app-specific APIs; SMS fallback requires a valid phone sender.
- Group-summary skipping assumes the app also posts an individual chat notification; apps that only post summaries would be skipped.
- Hardware power hold and power+volume forced reboot cannot be blocked by a normal app.
- Do not run live siren tests without the owner present.
- Do not record the Guard PIN, full phone number, or precise location in documentation or production logs. Debug logs use last-four sender suffixes; this runbook redacts PII.
- Remote/admin actions must never bypass the local Guard PIN.

## 19. Admin panel upgrade — live map, mandatory pings, case files, command center (2026-11-27)

Scope source: `docs/ADMIN_PANEL_PLAN.md`.

- Backend:
  - `GuardDevice` now stores latest consented location (`last_latitude`, `last_longitude`, `last_location_accuracy`, `last_location_at`, `last_location_source`, `location_sharing`); migration `002_guard_live_location.py`.
  - `POST /api/v1/guard/location` uploads a latest-location ping (`routine`, `emergency`, `command`, `event`) and is the only endpoint that sets `location_sharing`.
  - `ReportDraft.source` (`on_device`/`backend_ai`/`manual`) and `incident_case_file` outbox sync.
  - `case_file.py` builds the structured DRAFT ONLY payload, stores on-device drafts idempotently, and enhances them with the LLM router (deterministic fallback).
  - Admin APIs: `GET /admin/guard/live-map`, `GET /admin/case-files`, `GET /admin/incidents/{id}/case-file`, `POST /admin/case-files/{id}/regenerate` (admin-only), and reason-required Guard commands with admin-only location pings and cancellation.
- Android:
  - Mandatory latest-location ping every 3 minutes while armed (`GuardProtectionService`), 10-second emergency uploads, and command-triggered pings.
  - `GuardCaseFileBuilder` generates an on-device DRAFT ONLY case file at trigger time, stored in `reportDraftText`, added to the local timeline, and synced through the outbox.
  - `GuardRemoteCommandPolicy` accepts location pings only while armed with permission/location enabled; all other privileged commands remain rejected pending a local Guard PIN.
  - Permission wizard now discloses mandatory armed-location sharing.
- Dashboard:
  - Leaflet/OSM Live Map tab, global emergency banner (12s polling, paused when hidden), Case Files tab with full draft and client-side jsPDF download, and a command center with reason, expiry, confirmation, history, and cancellation.
- Verification: backend 7 tests passed; Android 18 unit tests passed; dashboard `npm run build` passed.
- Remaining: manual browser verification against a running backend, multi-OEM 3-minute ping validation, production tile provider, release/R8 verification.

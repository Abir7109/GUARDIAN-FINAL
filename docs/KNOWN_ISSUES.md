# Guardian AI - Known Issues

Tracked from live device testing. Newest reports are added under **Open** and
moved to **Resolved** only after a verified fix.

## Open

### KI-001 - Device can be powered off during active lockdown (Critical)

- **Reported:** 2026-12-29 during a live WhatsApp-triggered lockdown test on
  `Xiaomi 24115RA8EG` (Android 16, app `1.6.11` / versionCode 20, ADB serial
  `626d456`).
- **Status:** Open — software-path fix shipped in Android `1.6.12` (commit
  `4e9c2f2`); pending live device verification (ADB device is disconnected).
  The hardware all-three-button bypass is tracked separately as KI-003.
- **Symptom:** While the alarm/lockdown was active, the user was able to turn
  the device off. Powering off stops the siren/lockdown and lets the user escape
  the emergency state.
- **Live evidence (UTC):**
  - `06:17:12` - `lockdown_engaged` (`Guard alarm and best-effort lockdown engaged`).
  - `06:17:13` - incident created and `auto_reply` sent through the WhatsApp notification.
  - Last device heartbeat before the disconnect: `06:18:48`
    (`armed=true`, `protection_service_running=true`, `location_sharing=true`).
  - ADB lost the device shortly afterward while it was still supposed to be in
    lockdown.
  - `06:20:20` and `06:20:46` - `alarm_released` after the device came back.
- **Expected behavior:** During an active lockdown, the power button, power
  menu, shutdown, and reboot should be blocked or diverted to the fake shutdown
  screen. If the device still powers off, the lockdown state must resume
  automatically after boot (alarm, siren, protection service, and an alert that
  the power-off shield was bypassed).
- **Suspected areas to investigate:**
  - `app/src/main/java/com/example/guard/GuardAccessibilityService.kt`
    (power key watchdog, power-menu dismissal, fake shutdown gating).
  - `app/src/main/java/com/example/guard/GuardPowerMenuDetector.kt` and
    `GuardFakeShutdown.kt` (OEM power-dialog detection/interception).
  - `app/src/main/java/com/example/guard/GuardLockdownController.kt` and
    `GuardTriggerManager.kt` (lockdown persistence and boot-time restore).
  - Long-press power / Xiaomi HyperOS shutdown path may bypass the current
    accessibility-only interception; verify whether the fake shutdown overlay
    was shown and whether a `guard_shutdown` / `power_menu_dismissed` event was
    recorded.
- **Follow-up checks:** Enable remote/local file logging, reproduce with ADB
  connected, capture logcat around the power key press, and confirm whether
  the service restarts armed after reboot. Test on other OEMs before closing.
- **Fix shipped in Android 1.6.12:**
  - `GuardFakeShutdown.kt` allows the decoy whenever the emergency shield
    is active, without requiring `GuardAlarmActivity` to be the current screen.
  - `GuardPowerMenuDetector.kt` checks explicit power window classes before
    notification-shade exclusion and adds `looksLikeShadePowerDialog(...)` for
    system-UI power dialogs over the shade during active alarms.
  - `GuardAccessibilityService.kt` runs the watchdog through the full
    `handlePowerMenuDetected` path (log/dismiss/divert), scans the shade root
    for power-dialog text during active alarms, and no longer rejects known
    power windows simply because the shade is active.
  - `GuardRuntimeStore.kt` writes critical alarm/lockdown state synchronously
    with `.commit()` so a rapid power-off cannot lose persisted state.
  - `GuardBootReceiver.kt` restores any persisted active alarm/lockdown after
    boot without the previous 1-hour age cutoff. `GuardLockdownController.restoreAfterBoot(...)`
    re-raises the alarm notification, siren, alarm UI, and location sharing
    (blank sender, skipped initial SMS), and emits local `guard_boot_restart` /
    `guard_power_shield_bypassed` events plus critical `power_shield_bypassed`
    telemetry for boot actions.
- **Known platform limit:** A non-device-owner app still cannot prevent a
  kernel/hardware-enforced forced power-off, and direct-boot before first unlock
  is not supported. The fix hardens interception, persists state, and restores
  plus reports the bypass after boot; full pre-unlock restore would require a
  direct-boot-aware app using device-protected storage. Device-owner/DPC
  provisioning only adds lock-task restrictions after Android starts.

### KI-002 - WhatsApp/Telegram trigger also sends SMS to the triggering number (High)

- **Reported:** 2026-12-29 after triggering security from WhatsApp on the same
  live test device.
- **Status:** Open — fix shipped in Android `1.6.12` (commit `4e9c2f2`);
  pending live device verification (ADB device is disconnected).
- **Symptom:** The alert reply was delivered through WhatsApp, but an SMS was
  also sent to the same WhatsApp number that triggered the alert.
- **Expected routing rules (from owner):**
  - **Notification trigger (WhatsApp/Telegram):** reply, intruder photo link,
    and GD intake link must go through the triggering chat only. Do **not** send
    any SMS to the triggering number. SMS should go only to verified emergency
    contacts.
  - **SMS trigger:** SMS reply/location updates back to the SMS sender are
    allowed and expected, in addition to emergency-contact alerts.
  - No SMS-to-trigger-sender fallback for WhatsApp/Telegram triggers, even if
    the chat reply fails; log/alert the failed chat reply instead.
- **Live evidence (UTC):**
  - `06:17:13` - `auto_reply`: automatic reply sent through the triggering notification.
  - `06:17:16` - `photo_link_sent`: intruder photo link sent through `com.whatsapp`.
  - `06:17:17` - `gd_intake_link`: GD intake link delivered via chat.
  - No `sms_reply` telemetry event was recorded for that trigger, but the user
    saw the extra SMS in the phone's SMS inbox.
- **Likely sources to check:**
  - `GuardEmergencyOrchestrator.kt` already skips its immediate SMS reply when
    `autoReplySent` is true, but `startLocationSharing(...)` sets
    `skipInitialSms = (autoReplySent || smsAccepted) && safeLocation != null`.
    If location was unavailable at trigger time (`safeLocation == null`), the
    initial SMS is not skipped.
  - `GuardLocationSharingService.kt` sends the initial location SMS and then
    periodic SMS updates to the trigger sender whenever `sender` is non-blank,
    regardless of whether the original trigger came from WhatsApp/Telegram.
    This can happen even after a successful chat auto-reply.
  - `GdIntakeLinkWorker.kt` / backend `gd_intake.py` can fall back to SMS to the
    trigger sender when `chat_available` is false or chat delivery fails. In
    this test the GD link was logged as delivered via chat, so verify the
    location-sharing path first.
  - Keep the existing rule that emergency-contact SMS is owned by the backend
    autopilot (the triggered device must not message emergency contacts
    directly), unless a separate in-app emergency-contact flow is explicitly
    designed.
- **Fix direction:** Carry the trigger source/channel into location sharing and
  GD-link flows; for notification triggers, disable all SMS to the trigger
  sender (initial and periodic) while still uploading location to the backend.
  For SMS triggers, keep SMS reply/update behavior.
- **Fix shipped in Android 1.6.12:**
  - Android: `GuardConstants.kt` adds `GuardTriggerRouting` and the SMS-app
    package set; `GuardEmergencyOrchestrator.kt` only uses the trigger sender
    for SMS replies/location SMS when the origin is an SMS conversation, and
    suppresses all chat-trigger SMS fallback (while logging `chat_reply_failed`
    telemetry on failed chat replies).
  - Android: `GdIntakeLinkWorker.kt` sends `triggerSenderPhone` only for
    SMS-origin triggers; `GuardMediaUploadWorker.kt` drops the SMS fallback for
    chat-trigger photo links.
  - Backend: `gd_intake.py` selects the trigger sender only for SMS-origin
    incidents. Chat-origin links stay in chat; if chat delivery fails, SMS
    fallback may go only to a verified primary trusted contact whose phone does
    not match the trigger sender (including masked last digits), otherwise it is
    suppressed with `sms_to_trigger_sender_blocked` and an admin alert. Final GD
    PDF SMS follows the same rule, and link creation only sends SMS for
    SMS-origin links.
- **Regression tests:** Backend `backend/app/tests/test_guardian_backend.py`
  passes **63 tests** (including new chat-origin trigger-sender suppression and
  trusted-contact fallback tests). Android `testDebugUnitTest` passes **93 tests**
  including `GuardPowerShieldTest.kt` coverage for routing, shade power-dialog
  detection, fake-shutdown gating, hardware key-chord detection, device-owner
  gating, and boot restore/bypass telemetry.
- **Live verification still required:** Trigger from WhatsApp/Telegram and
  confirm only chat messages are sent to the triggering number, then trigger
  from an SMS app and confirm the SMS reply/updates still work.

### KI-003 - All-three physical-button hardware force-off bypasses lockdown (Critical — platform limit)

- **Reported:** 2026-12-29 by the owner after the `1.6.12` rollout (exact
  installed version not confirmed; ADB serial `626d456` disconnected).
- **Status:** Open — hardware/platform limit. Best-effort Android hardening
  shipped in `1.6.13` (migration `028_seed_app_release_1613`), with armed
  shutdown observation added in `1.6.14` (migration `029_seed_app_release_1614`)
  and forced-shutdown intrusion photo/location alerting added in `1.6.16`
  (migrations `031_guard_presence_tracking`, `032_seed_app_release_1616`).
  Server-side tests pass; pending live device verification of the end-to-end
  alert.
- **Symptom:** During an active lockdown, holding all three physical buttons
  (`Power + Volume Up + Volume Down`) turns the device off immediately. The
  siren and alarm UI stop and the lockdown state ends until the device boots
  again.
- **Diagnosis:** On the Redmi Note 14 Pro+ 5G (`24115RA8EG`, HyperOS/Android
  16), this button chord is consistent with a low-level/PMIC or bootloader
  forced power-off/reboot path. Xiaomi support material documents hardware
  key combinations for forced reboot/recovery. Android apps do not receive
  `KEYCODE_POWER` reliably from `AccessibilityService`, cannot consume the
  chord before Android receives it, and standard Device Owner/MDM APIs do not
  disable a PMIC-level hard-reset chord. This cannot be fixed by an ordinary
  app.
- **Hardening shipped in Android 1.6.13:**
  - `GuardVolumeShield.kt` now tracks held `Power`/`Volume Up`/`Volume Down`
    keys, detects power+volume and three-button chords, and logs a critical
    `hardware_button_blocked` telemetry event (`chord`,
    `three_button_combo=true`) when Android delivers the events. Stale held
    keys expire after 15 seconds.
  - `GuardAccessibilityService.onKeyEvent` consumes every key action while the
    emergency shield is active, diverts delivered chords to the fake-shutdown
    decoy, and resets chord state when the shield ends or the service dies.
  - `GuardDeviceAdmin.kt` adds `isDeviceOwner(...)` and
    `prepareLockTaskIfOwner(...)`. When Guardian is provisioned as Device Owner,
    `GuardAlarmActivity` configures lock-task packages and
    `LOCK_TASK_FEATURE_NONE` before `startLockTask()`, suppressing the software
    global-actions/power menu while the alarm is in lock task.
  - `GuardShutdownReceiver` synchronously persists the shutdown action in
    `GuardRuntimeStore` during an active lockdown. After boot,
    `GuardLockdownController.restoreAfterBoot` reports
    `bypass=shutdown_broadcast` (with `shutdown_action`) instead of the
    generic `power_off_or_reboot` when that marker exists, then clears it.
    Existing `1.6.12` behavior still restores alarm notification, siren, alarm
    UI, location sharing, and critical bypass telemetry after boot.
- **Optional Device Owner provisioning:** On a spare/unprovisioned device with
  no accounts, run:
  `adb shell dpm set-device-owner com.aistudio.guardianai.bdrxmk/com.example.guard.GuardDeviceAdminReceiver`
  A factory reset is normally required if accounts/setup already exist. This
  blocks the software power/global-actions menu, not hardware button chords.
- **Forced-shutdown alerting added in 1.6.16:** The power-off cannot be
  blocked, but it is now reported. On a graceful `ACTION_SHUTDOWN`,
  `GuardShutdownReceiver` posts `POST /api/v1/guard/shutdown-alert` (8-second
  timeout) with the latest fresh intruder capture and last consented location;
  the backend creates a `shutdown_alert` event, texts consented emergency
  contacts the last location, photo link, and incident view link, and raises a
  `guard_shutdown` admin alert shown on the dashboard pop-up and Guard live map
  for 30 minutes. If the PMIC cut delivers no broadcast, 1.6.16+ devices report
  Guard presence every 45 seconds armed (15 seconds in lockdown) to
  `POST /api/v1/guard/devices/presence`, and the backend dark-device watch
  raises a `shutdown_detected` alert with the same photo/location/SMS/dashboard
  flow after 150 seconds without presence (70 seconds in lockdown), once per
  30-minute cooldown. Devices older than 1.6.16 do not send presence and are not
  dark-watch eligible.
- **What still cannot be prevented:** If the PMIC cuts power, the phone stays
  off until manually restarted; the owner can keep it off to silence the
  alarm. Bootloader recovery/fastboot combos can run before Android and are
  outside app control. SMS delivery also requires connectivity before power
  loss or when the backend dark-device watch fires; an offline phone cannot
  send a graceful-shutdown report and the backend cannot reach contacts while
  the phone is off until the dark-watch timeout fires. Direct-boot restore before first unlock is not
  supported because runtime state and Room telemetry use credential-encrypted
  storage; restore begins after `BOOT_COMPLETED` / first unlock.
- **Practical mitigations outside the app:** A physical button-blocking case,
  an OEM/MDM configuration that specifically exposes hardware-key/hard-reset
  blocking (not available through standard Android APIs and not known to be
  exposed on this consumer Xiaomi build), or a rooted/custom system/kernel
  modification (out of scope and weakens device security). Treat a forced-off
  device as a lost-device scenario and use remote device protection/FRP.
- **Next verification:** Connect ADB, test single power press, software power
  menu, power+volume combos, and all three buttons while armed and in active
  lockdown; confirm normal key behavior when disarmed, that delivered chords
  show fake shutdown + critical telemetry, and that a forced-off/reboot device
  restores lockdown after boot with the correct bypass metadata. Verify Device
  Owner lock-task behavior separately on a test-provisioned device.

### KI-004 - Armed SIM/USB/power-menu protections are best-effort on some devices (Medium — platform limits)

- **Status:** Open — shipped in Android `1.6.14` (migration
  `029_seed_app_release_1614`); Xiaomi / HyperOS detection and dismissal gap
  fixed in `1.6.15` (migration `030_seed_app_release_1615`); armed shutdown
  photo/location alerts added in `1.6.16` (migrations
  `031_guard_presence_tracking`, `032_seed_app_release_1616`); 103 Android unit
  tests and 65 backend tests pass, pending live device verification with ADB
  disconnected.
- **Armed power menu:** `GuardAccessibilityService` dismisses detected software
  power/global-actions dialogs while Guard is armed and logs
  `power_menu_dismissed`. `1.6.15` adds `miui.systemui.plugin` /
  SystemUI-plugin package detection (observed on the owner's Xiaomi
  `24115RA8EG` running Android 16), `ACTION_DISMISS` across recognized power
  windows, retries, and a `GLOBAL_ACTION_LOCK_SCREEN` fallback if a menu remains
  visible. OEM dialogs with unrecognized window/text structure may still evade
  detection, and an accessibility service cannot suppress a hardware/PMIC power
  cut. Guard must be armed for this protection; the latest owner heartbeat after
  the report was disarmed with the protection service stopped, so the test may
  have run with Guard off.
- **Diagnostics from the 2026-12-30 report:** no `power_menu_dismissed` events
  were queued on `1.6.14`, consistent with `miui.systemui.plugin` being excluded
  from the detector's known SystemUI packages; earlier telemetry showed that
  package owning the HyperOS power dialog during lockdown.
- **Armed shutdown:** `GuardShutdownReceiver` records
  `power_shutdown_observed` (`critical` during lockdown, `warning` otherwise)
  when Android broadcasts the shutdown. A firmware/PMIC forced-off path may not
  deliver that broadcast; boot-restore bypass reporting remains the fallback.
- **SIM swap:** Removal/change detection runs while armed without safe-zone or
  cooldown suppression. On Android 10+ devices where SIM serial/ICC access is
  restricted, matching falls back to carrier/country/display-name fingerprints,
  so a swap between SIMs with identical fingerprints may not be distinguishable.
- **USB data guard:** Device Owner policy blocks USB data signaling while armed
  (`GuardUsbMonitor`), and detected data-capable connections are alerted, while
  charging-only connections are ignored. The block requires Device Owner
  provisioning plus OEM/API support; on non-Device-Owner or unsupported devices
  only detection/alerting is available. Normal USB behavior is restored on
  disarm and startup cleanup.
- **Verification still required:** On a provisioned test device, arm Guard,
  attempt the software power menu, insert a data-capable USB cable and a
  charging-only cable, remove/swap the SIM, disarm Guard and confirm normal
  behavior, and confirm the expected telemetry appears in the admin feed.

## Resolved

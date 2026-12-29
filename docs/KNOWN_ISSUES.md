# Guardian AI - Known Issues

Tracked from live device testing. Newest reports are added under **Open** and
moved to **Resolved** only after a verified fix.

## Open

### KI-001 - Device can be powered off during active lockdown (Critical)

- **Reported:** 2026-12-29 during a live WhatsApp-triggered lockdown test on
  `Xiaomi 24115RA8EG` (Android 16, app `1.6.11` / versionCode 20, ADB serial
  `626d456`).
- **Status:** Open — fix implemented in working tree; pending live device
  verification (ADB device is currently disconnected).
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
- **Fix implemented (uncommitted, pending live verification):**
  - `GuardFakeShutdown.kt` now allows the decoy whenever the emergency shield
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
  plus reports the bypass after boot; full pre-unlock restore would require
  device-owner/DPC provisioning.

### KI-002 - WhatsApp/Telegram trigger also sends SMS to the triggering number (High)

- **Reported:** 2026-12-29 after triggering security from WhatsApp on the same
  live test device.
- **Status:** Open — fix implemented in working tree; pending live device
  verification (ADB device is currently disconnected).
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
- **Fix implemented (uncommitted, pending live verification):**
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
  trusted-contact fallback tests). Android `testDebugUnitTest` passes **89 tests**
  including `GuardPowerShieldTest.kt` coverage for routing, shade power-dialog
  detection, fake-shutdown gating, and boot restore/bypass telemetry.
- **Live verification still required:** Trigger from WhatsApp/Telegram and
  confirm only chat messages are sent to the triggering number, then trigger
  from an SMS app and confirm the SMS reply/updates still work.

## Resolved

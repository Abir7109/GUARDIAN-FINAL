# Guardian Guard permission wizard — visual and UX plan

## Objective

Make Guard setup feel calm, understandable, and honest before Android's sensitive permission/settings screens appear. Each page should answer: **what is this access, what exactly will Guardian do with it, is it required, and what happens if I decline?** Add one small, consistent transparent sticker to each existing permission step. Keep Android's real permission dialog/settings as the place where the user grants access; stickers are explanatory, never fake controls or consent.

This is a planning and asset folder only. No app source has been edited here.

## What the current wizard contains

`GuardPermissionWizard.kt` builds a device/version-dependent sequence. It currently has 14 possible steps, with background location only on Android 10+ and full-screen-intent access only on Android 14+:

| # | Current step | Current tier | Sticker file | Art status |
|---|---|---|---|---|
| 1 | Receive SMS | Required | `stickers/01-receive-sms.png` | Ready |
| 2 | Send SMS | Required | `stickers/02-send-emergency-sms.png` | Ready |
| 3 | Phone/SIM state | Required | `stickers/03-phone-and-sim.png` | Ready |
| 4 | Precise location | Required | `stickers/04-precise-location.png` | Ready |
| 5 | Notifications | Required | `stickers/05-notifications.png` | Ready |
| 6 | Android location services | Required | `stickers/06-location-services.png` | Ready |
| 7 | Secure screen lock | Required | `stickers/07-secure-screen-lock.png` | Ready |
| 8 | Background location (Android 10+) | Recommended | `stickers/08-background-location.png` | Ready |
| 9 | Full-screen alarm (Android 14+) | Recommended | `stickers/09-full-screen-alarm.png` | Ready |
| 10 | Display over other apps | Recommended | `stickers/10-display-over-apps.png` | Ready |
| 11 | Battery optimisation exemption | Recommended | `stickers/11-battery-reliability.png` | Ready |
| 12 | Chat keyword notification access | Currently labelled Required | `stickers/12-chat-keyword-notifications.png` | Ready |
| 13 | Accessibility service | Required | `stickers/13-accessibility-alarm.png` | Ready |
| 14 | Device admin | Optional | `stickers/14-device-admin.png` | Ready |

The readiness gate in `GuardScreens.kt` is narrower than the list: it requires SMS receive/send, phone state, precise location, notifications, Android location enabled, secure screen lock, and accessibility. The chat-notification listener can be a preferred trigger channel, with accessibility as a fallback; this relationship should be represented clearly rather than making users think both channels are independently mandatory.

## Visual direction

- Use one 512 × 512 transparent sticker per permission page, rendered around 80–104 dp (not a giant hero). Keep the current warm ivory / charcoal / butter / sage / powder-blue / soft-coral visual language from the welcome wizard.
- Keep the art centered, simple, and recognizable at small size; no text, tiny UI, fake Android screens, real brand logos, badges, or scary surveillance imagery.
- Place the sticker beside or above the step title, with the existing tier and granted/not-granted status still visible. On narrow screens, let the whole card scroll while keeping the main action reachable.
- Retain Material icons as small status/action cues if helpful, but avoid competing icons next to the sticker. Use concise localized content descriptions, or mark the sticker decorative if its meaning is fully repeated in the adjacent text.
- Use the same sticker on the corresponding settings-return state; update the status badge after the user comes back. Never depict a permission as granted just because its settings screen opened.
- Keep all labels and explanations in native English/Bangla UI, not baked into images.

## Recommended page structure

1. **Intro / disclosure at top:** “Set up only the protection you want.” Say that some access is required to arm Guard, other access is optional or device-specific, and users can review permissions in Settings. Do not make users infer the consequences from a permission name.
2. **Progress:** distinguish required setup readiness from optional recommendations. A label such as “5 of 8 required checks” is clearer than a single count over a platform-dependent list.
3. **One focused access card:** sticker, short title, one-sentence purpose, concise data/behaviour disclosure where relevant, required/recommended/optional label, status, and one clearly named action (“Allow SMS”, “Open location settings”, etc.).
4. **Navigation:** Back and Skip/Not now remain available where safe. State that skipping a required step prevents arming, not emergency calling or normal app use. Keep “Continue to PIN” disabled only for true blockers and explain the exact missing blockers.
5. **Settings return:** refresh on resume, show “Ready” only after checking actual Android state, and offer a retry/open-settings fallback if the device's settings screen did not grant it. Keep the selected step stable when returning from Settings.
6. **Optional/recommended group:** show why it helps and that Guard can still arm without it. Label OS-version-only items as “Not available on this Android version” or hide them consistently; do not count hidden rows in a confusing denominator.

## Copy and behaviour corrections to make before styling

These are important correctness/privacy issues found while reading the current wizard and related code. Resolve them before baking wording into visual or UX decisions:

- **Location is not merely a one-time choice in Guard setup.** `GuardCopy.locationSharingDisclosure()` says Guard sends location to the Guardian server every 3 minutes while armed and every 10 seconds for up to 5 minutes during an emergency; reviewers/admins can see it, and it cannot be stopped while Guard remains armed. Put this disclosure directly before the location grant / arm confirmation, in both languages, with clear acknowledgement. Keep this consistent with onboarding and other privacy copy.
- **Accessibility wording overclaims power-key control.** The current page says it “blocks the power button.” Android does not allow an ordinary app to guarantee that. Describe the actual best-effort behavior instead: the service can observe relevant UI events and may respond to a detectable power menu/re-show an alarm; OEM behavior varies and the phone can still be powered off. Link to the device limitation disclosure.
- **Accessibility and notification-listener access are sensitive.** Explain that notification access can inspect incoming notification contents for the configured trigger; the accessibility fallback can receive accessibility events and may inspect visible window text to detect system power UI. Clearly state scope, when the service acts, and the limits. Do not say “reads only keywords” unless implementation is actually restricted to that.
- **Chat trigger tier/gate must be coherent.** The UI labels Chat keyword access as Required, while `messagingTriggerReady` accepts either the notification listener or accessibility; accessibility is also separately required by `accessReady`. Make the preferred/fallback relationship explicit and ensure the status/tier matches the real gate.
- **Phone-state copy should match tested APIs.** The current explanation says it prevents sending SMS to the owner's own number. Keep this claim only if the app can reliably read/compare the line number across supported devices; otherwise say what state is actually read and that own-number detection is best-effort.
- **SMS send disclosure:** say when an SMS may be sent, to whom (the owner's configured emergency contacts), what it can contain (including location where applicable), and that carrier charges may apply. Do not make the artwork imply a message is sent merely by granting permission.
- **Device admin:** retain its optional status and explain that it may make uninstall harder but cannot erase user data. Avoid lock-in or coercive language.
- **Battery / background reliability:** say these settings can improve reliability but cannot guarantee it; OEM power management may still stop background work.

## Acceptance criteria

- The user understands why each access is requested before opening Android settings.
- Required, recommended, optional, and OS-conditional states are accurate and visually distinct.
- Declining optional/recommended items does not block the core flow; declining a true required item shows the exact reason and can be revisited.
- Location cadence, visibility, and the fact that sharing continues while Guard is armed are disclosed before consent.
- Accessibility and notification access disclosures do not understate what Android may expose to the service.
- Settings-return state is re-checked from Android, not assumed from a button tap; Back/Skip/retry work on small screens.
- Every visible permission page has its matching sticker; the artwork is decoration, not a substitute for accurate text or controls.
- English and Bangla fit at large font sizes and on short screens; TalkBack has sensible focus order and no duplicate descriptions.
- Verify flows on Android 10, 13, 14, and 15+, including permissions that do not exist on older versions and restricted-settings recovery.

## Sticker inventory

All 14 page-specific stickers are in `stickers/` as transparent 512 × 512 PNGs. Backgrounds were removed and alpha transparency verified.

## Android integration status

The stickers are wired into the app. Copies live in
`app/src/main/res/drawable-nodpi/permission_*.png` and are rendered at 92 dp by
`GuardPermissionWizard.kt`. The wizard now groups required, recommended, and
optional access, shows required-check progress, uses per-permission action
labels, and keeps Android settings as the only place where access is granted.
The location, accessibility, notification-listener, SMS, phone-state, battery,
and device-admin disclosures were corrected to match current behavior.

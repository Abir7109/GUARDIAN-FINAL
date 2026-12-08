# Guardian AI welcome wizard — context-first plan

## Goal

A first-time user should understand, on the first screen, that Guardian AI is a **phone-loss / phone-theft response companion**: it helps them secure accounts, record incident details, and prepare a police-report draft. It is not a phone tracker, police service, or emergency-response service.

The current wizard names theft and loss, but its lead title and broad feature copy do not explain the product quickly enough. Reorder the explanation around the user's situation and the three questions they need answered: **What is this for? What can it do? What choices remain mine?**

## Proposed three-screen story

### 1. Start with the purpose — make the first glance unmistakable

**Eyebrow:** WHEN YOUR PHONE IS LOST OR STOLEN  
**Headline:** A clear next step when your phone goes missing.  
**Body:** Guardian AI helps you secure your SIM and mobile-money accounts, record what happened, and prepare a police-report draft—in English or Bangla.  
**Visual:** `01-phone-loss-response.png`  
**Small safety note:** A response companion, not the police or 999. It does not file a report automatically. If someone is in immediate danger, call 999.

Present three short actions in the surrounding UI (not baked into the artwork): **Secure accounts · Record the incident · Prepare a draft**. This is the key screen: put the purpose and first action in the visible area without requiring a swipe or scrolling on common phone sizes.

### 2. Explain the optional prevention feature

**Eyebrow:** OPTIONAL ON-DEVICE PROTECTION  
**Headline:** Set up Guard before you need it.  
**Body:** If you choose, arm Guard for on-device alerts such as a detected SIM change and an emergency alarm. You decide whether to enable it and grant its permissions. Availability can vary by Android version and device settings.
**Visual:** `02-optional-guard.png`

Make clear that Guard is optional and user-configured. Do not imply that it secretly tracks a person, guarantees recovery, blocks every hardware action, or works identically on every Android device. Explain sensitive permissions later, in the Guard setup flow, immediately before requesting them.

### 3. Set expectations about privacy, offline use, and consent

**Eyebrow:** PRIVATE, OFFLINE-READY, YOUR CHOICE  
**Headline:** Your information stays in your control.  
**Body:** Save incident details locally and continue with core steps offline. Sensitive values such as an IMEI are protected on the device. Location is used only through a location-sharing or incident-location choice you enable. Cloud sync and AI features need connectivity and applicable consent.
**Visual:** `03-private-and-offline.png`

Keep the copy precise: offline support does not mean every cloud feature works offline; location behaviour depends on the user's explicit location/sharing choice; and AI-generated report text remains a draft for the user to review.

## Visual and layout guidance

- Use the supplied wide PNGs as **illustrations**, not as screenshots or text-bearing UI. Keep all headings, labels, and controls as native Compose text so English/Bangla localization and accessibility work correctly.
- Use `ContentScale.Fit` (or another treatment that preserves the full composition) and a soft ivory/pastel surface consistent with the app. Avoid cropping the first illustration's three response moments.
- Add meaningful localized content descriptions for the illustrations; if an image is purely decorative and the adjacent copy fully explains it, mark it decorative for accessibility.
- Keep a compact product mark, language switch, three-step progress indicator, and one high-contrast Continue/Get started action. The main purpose text should appear before any secondary trust note.
- Ensure the content column can scroll on small screens while the primary button remains reachable. Check both English and Bangla text expansion at small device heights and large font settings.
- Avoid adding permission prompts, login fields, or setup requirements to the welcome wizard. It should explain the app before asking for action.

## Language principles

- Say **“helps you”**, **“prepare a draft”**, and **“if you choose”**; do not claim Guardian AI blocks a SIM, freezes a wallet, files a GD, dispatches help, or guarantees theft prevention.
- Use Bangladesh examples such as mobile financial services and Online GD only as examples of user-directed steps. Clearly distinguish a draft from official filing.
- Keep the first-page copy short and concrete. The image communicates the sequence; the UI copy explains the scope and limitation.
- Have a fluent Bangla reviewer check naturalness and terminology before release.

## Suggested acceptance checks

1. A new user can explain the app's purpose after seeing only screen one.
2. The first screen visibly communicates phone loss/theft response, account protection, incident recording, and draft preparation.
3. The official-service boundary is easy to notice, without overpowering the main purpose.
4. A new user understands Guard is optional and may require permissions; the wizard does not imply guaranteed protection.
5. A new user understands which parts are offline, that cloud services need connectivity, and that location sharing is opt-in.
6. All three screens work in English and Bangla, with large fonts, and on a short-height Android screen.
7. Artwork contains no important text, branding, or controls that can become inaccurate or inaccessible.

## Supplied visual assets

- `01-phone-loss-response.png` — the user's response path: protect accounts, capture the incident, prepare a report draft.
- `02-optional-guard.png` — optional owner-armed on-device Guard protection.
- `03-private-and-offline.png` — local/offline support, protected data, and user-directed location choices.

These are standalone, AI-generated concept illustrations. They are wired into the welcome wizard through alpha-cropped copies in `app/src/main/res/drawable-nodpi/` (`onboarding_phone_loss.png`, `onboarding_guard.png`, `onboarding_privacy.png`), displayed with `ContentScale.Fit` so the full composition remains visible.

### Transparent-background exports

Transparent PNG versions are in `transparent/`. The outer, connected ivory canvas background has been removed and alpha transparency added; intentional colored illustration shapes (such as the first image's three panels and the third image's soft backdrop) are retained. Use these cutouts directly on app surfaces:

- `transparent/01-phone-loss-response-transparent.png`
- `transparent/02-optional-guard-transparent.png`
- `transparent/03-private-and-offline-transparent.png`

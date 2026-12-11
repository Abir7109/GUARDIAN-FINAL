# Guardian AI — Branded Launch / Loading Screen: Plan & Implementation Guide

**Status:** assets final, integration not yet applied to `app/`
**Owner:** whoever wires it into the Android source
**Branch:** `arena/d3869dcc-guardian-final`
**Applies to:** `app/` (Android), versionCode 3 / 1.2.0 baseline

Everything in this folder is **copy-ready**. Nothing here has been applied to the
app module yet, so the repo still builds exactly as it did before. Follow the
steps in §7 and you are done in about 20 minutes.

---

## 1. What we are building

A launch sequence with **two layers**, because a single layer cannot be flicker-free:

| Layer | What it is | Why it exists |
|---|---|---|
| **L1 — Native splash window** | `Theme.SplashScreen` with an ivory canvas + the shield mark | Painted by the OS **before** any app code runs. This is the only surface guaranteed to be the *first* frame. Kills the black/white flash. |
| **L2 — Branded loader** | The full artwork + wordmark + tagline + breathing progress ring | Shown while Compose boots, session restores, and the first screen composes. This is the "beautiful loading screen" the user actually reads. |

L2 fades in over L1 (both share the exact same canvas colour, so there is no
visible seam), then fades out when the app is actually ready. Total minimum
on-screen time: **640 ms** — long enough to feel intentional on a warm start,
short enough to never feel like a delay.

### Design intent

The artwork says *calm, protective, official-adjacent* — not surveillance, not
gamified. A single sage shield held in soft light, silk ribbons, a slow dotted
halo. The wordmark sits in the deliberately empty lower third.

**Deliberate constraints:**
- No spinning spinner-of-doom: the ring is one hairline arc, slow (1.15 s/turn),
  plus a 2.6 s breathe. Nothing bounces.
- No progress percentage. We cannot honestly report startup progress, and a fake
  bar is the fastest way to lose a user's trust in a safety product.
- The safety note ("not the police or 999") is present **on the splash**, so the
  very first claim the product makes about itself is a truthful one.

---

## 2. Asset inventory

All artwork lives in `design/splash/`.

### 2.1 Source masters

| File | Size | Use |
|---|---|---|
| `splash-portrait.png` | 940 × 1672 | Approved artwork master (day). Do not edit; regenerate from here. |
| `splash-mark.png` | 1024 × 1024 | Approved emblem master (shield + phone + butter arc). |

### 2.2 Production exports — `design/splash/exports/`

These are the print/hand-off masters. **They are not what ships** — the shipped
files are the WebP versions in §2.3, which are ~25× smaller.

| File | Size | Use |
|---|---|---|
| `guardian_splash_1080x1920.png` | 1080 × 1920 | Day backdrop master (1.9 MB PNG). |
| `guardian_splash_1080x1920_night.png` | 1080 × 1920 | Night backdrop master (1.6 MB PNG). |
| `guardian_splash_1440x2560_night.png` | 1440 × 2560 | QHD night master, for large-screen hand-off. |
| `guardian_splash_940x1672.png` | 940 × 1672 | Native-size contribution (no resampling). |
| `window_bg_720x1280.png`, `window_bg_1440x2560.png` | 2 sizes | Pre-cropped `windowBackground` variants if you ever need a PNG in `windowBackground`. |
| `launch_mark_256/512/1024.png` | transparent RGBA | The emblem with the ivory plate removed. Used for the API 31+ circular mask and any Compose `Image`. |

**Night variant** is a brand duotone of the day art (deep olive-teal ramp
`#0B0E0C → #667B69`), not an inverted image. Highlights stay muted sage so it
never reads as a "dark mode filter".

### 2.3 Android drop-in tree — `design/splash/android/res/`

This mirrors `app/src/main/res/` exactly. **Copy the contents in, not the
folder** (see §7.1). Total shipped weight: **≈ 0.5 MB**.

```
android/res/
├── drawable/guardian_splash_icon.xml            # pre-API-31 splash icon (plate + mark)
├── drawable/guardian_spinner.xml                # hairline ring + butter arc vector
├── drawable/guardian_splash_scrim.xml           # legibility gradient (day)
├── drawable-night/guardian_splash_scrim.xml     # same, night canvas
├── drawable-nodpi/
│   ├── guardian_splash_backdrop.webp            # 1080×1920 day    · 77 KB · q92
│   ├── guardian_splash_backdrop_xxhdpi.webp     # 1440×2560 day    · 125 KB · q92
│   ├── guardian_splash_mark.webp                # 512 RGBA lossless · 66 KB
│   └── guardian_splash_mark_x3.webp             # 1024 RGBA lossless · 174 KB
├── drawable-night-nodpi/
│   └── guardian_splash_backdrop.webp            # 1080×1920 night  · 76 KB · q92
├── layout/guardian_splash_overlay.xml           # the branded loader (L2)
├── mipmap-anydpi-v26/ic_splash.xml              # optional adaptive icon
├── mipmap-anydpi-v26/ic_splash_round.xml
├── mipmap-{m,h,xh,xxh,xxxh}dpi/
│   └── ic_splash_foreground.png                 # 108/162/216/324/432 px, art at 56 %
├── values/splash_colors.xml
├── values/splash_theme.xml                      # Theme.GuardianAI.Splash (API 23–30)
├── values-v31/splash_theme.xml                  # Theme.GuardianAI.Splash (API 31+)
├── values/strings_splash.xml
├── values-bn/strings_splash.xml                 # Bangla copy
├── values-night/splash_colors.xml
└── kotlin/
    ├── SplashBrandedView.kt                     # L2 controller (View overlay)
    └── GuardianSplash.kt                        # Compose equivalent + static variant
```

> **Why WebP.** All backdrops ship as WebP q92: visually identical to the PNG
> master at **25× smaller** (1.88 MB → 77 KB). `minSdk` is 24, so WebP is
> supported everywhere. Resource names are unchanged, so every XML reference
> (`@drawable/guardian_splash_backdrop`) works as written.
>
> If you ever need to re-export:
> `PIL.Image.save(dst, "WEBP", quality=92, method=6)` for colour art, and
> `lossless=True` for the transparent marks.

### 2.4 Palette

| Token | Value | Notes |
|---|---|---|
| Canvas (day) | `#F7F3E9` | Matches existing `Theme.GuardianAI` `windowBackground` `#FFF8F3E7` within 2/255 — **no seam**. |
| Plate (day) | `#F3EFE2` | Halo behind the mark on pre-31. |
| Ink | `#1F2421` | Existing `TextPrimary`. |
| Ink muted | `#6E7871` | Existing `TextMuted`. |
| Accent | `#5F7562` | Existing sage. |
| Accent soft | `#D9F27A` | Existing butter, used only on the arc. |
| Canvas (night) | `#0B0E0C` | |
| Ink (night) | `#F1F4EE` | |

Contrast: wordmark on scrim ≥ 7:1; tagline ≥ 4.6:1; safety note 0.75 alpha ≥ 4.5:1.

---

## 3. Timing & motion spec

| Stage | Duration | Property |
|---|---|---|
| Native splash (L1) | until L2 has drawn once | `setKeepOnScreenCondition { overlay.alpha <= 0.01f }` |
| L2 attach fade-in | 260 ms | `alpha 0 → 1`, decelerate |
| Wordmark entrance | 520 ms, starts at +60 ms | `alpha 0 → 1`, `translationY +12dp → 0` |
| Tagline entrance | 520 ms, starts at +160 ms | same |
| Spinner entrance | 420 ms, starts at +320 ms | `alpha 0 → 1` |
| Spinner rotation | 1150 ms/turn, infinite | linear |
| Spinner breathe | 2600 ms, reverse | `scale 0.94 ↔ 1.04` |
| Minimum L2 visible | **640 ms** | prevents a flicker on warm start |
| L2 fade-out | 380 ms | `alpha 1 → 0`, decelerate, then `removeView` |

**Reduced-motion:** if `Settings.Global.ANIMATOR_DURATION_SCALE == 0`, skip the
entrances and only swap the alpha (see §8, checklist item 9).

---

## 4. The four startup paths (all must be covered)

| # | Path | What the user must see | How |
|---|---|---|---|
| 1 | **Cold start** — process dead, launcher tap | L1 then L2 | Native splash + overlay |
| 2 | **Warm start** — activity in back stack | L1 (brief) then L2 ≥ 640 ms or straight to UI | Overlay + `MIN_VISIBLE_MS` |
| 3 | **Alarm / Guard path** — alarm fires while app is dead | **No branding, no delay.** Full-screen alarm immediately. | `GuardAlarmActivity` must keep its own theme and **must not** get the splash overlay |
| 4 | **Process death restore** — killed, relaunched from recents | Same as cold start; must not lose `GuardRuntimeStore` alarm state | Overlay is purely visual; it touches no state |

Path 3 is the one that matters most in this app. **Never** put
`Theme.GuardianAI.Splash` on `GuardAlarmActivity` or
`GuardFakeShutdownActivity` — a 640 ms logo while a siren is meant to be
screaming is a safety defect.

---

## 5. How the layering works (the important bit)

```
frame 0      OS paints windowBackground from Theme.GuardianAI.Splash
             → solid #F7F3E9, shield mark centred. No black flash.

frame 1-n    MainActivity.onCreate → setContent { GuardianAppRoot() }
             Compose starts, but the first composition is expensive:
             DataStore read, Room open, GuardianApplication hydration.

             ← this gap is what currently shows a blank ivory screen

frame n      SplashBrandedView.attach(...) inflates guardian_splash_overlay
             on top of the content root and fades it in over 260 ms.
             The user now sees artwork + wordmark + progress ring.

ready        SplashBrandedView.dismiss() → honour 640 ms floor → fade out 380 ms
             → removeView. The real UI is already fully composed underneath.
```

Because L1 and L2 use the **same canvas colour and the same mark**, the swap is
invisible. That is the whole trick; there is no cross-fade of the backdrop.

---

## 6. Copy

Day/EN (final):

> **Guardian AI**
> MOBILE THEFT RESPONSE
> *Preparing your protection*
> A companion app — not the police or 999. In immediate danger, call 999.

Bangla (final, `values-bn`):

> **Guardian AI**
> মোবাইল চুরি প্রতিক্রিয়া
> *আপনার সুরক্ষা প্রস্তুত হচ্ছে*
> এটি একটি সহায়ক অ্যাপ — পুলিশ বা ৯৯৯ নয়। তাৎক্ষণিক বিপদে ৯৯৯-এ কল করুন।

Copy rules:

1. The tagline is **not** a feature list. One line, uppercase, tracked +0.14 em.
2. Never say "Securing…", "Connecting…", "Scanning…". We do not know, so we do
   not claim. "Preparing your protection" is true in every path.
3. The safety note is **not removable**. If a designer asks to drop it for
   cleanliness, the answer is no.
4. Bangla must not be machine-translated further; these strings are reviewed.

---

## 7. Integration — step by step

### 7.1 Copy resources

From the repo root:

```bash
# Everything except the Kotlin files
rsync -a --exclude kotlin \
  design/splash/android/res/ app/src/main/res/

# Kotlin goes into the source tree, not into res/
mkdir -p app/src/main/java/com/example/ui/splash
cp design/splash/android/res/kotlin/SplashBrandedView.kt \
   design/splash/android/res/kotlin/GuardianSplash.kt \
   app/src/main/java/com/example/ui/splash/
```

> `res/kotlin/` is a staging folder. Android will reject unknown directories
> inside `res/`, so **never** copy it there — that is why the command excludes it.

### 7.2 Add the dependency

`gradle/libs.versions.toml`:

```toml
[versions]
coreSplashscreen = "1.0.1"

[libraries]
androidx-core-splashscreen = { group = "androidx.core", name = "core-splashscreen", version.ref = "coreSplashscreen" }
```

`app/build.gradle.kts` → `dependencies { ... }`:

```kotlin
implementation(libs.androidx.core.splashscreen)
```

### 7.3 Point MainActivity at the launch theme

`app/src/main/AndroidManifest.xml` — **only** the `MainActivity` block:

```xml
<activity
    android:name=".MainActivity"
    android:exported="true"
    android:label="@string/app_name"
    android:theme="@style/Theme.GuardianAI.Splash"
    android:windowSoftInputMode="adjustResize">
```

Leave `GuardAlarmActivity`, `GuardFakeShutdownActivity`, and the `<application>`
theme exactly as they are. §4 path 3.

### 7.4 Install the splash before `super.onCreate`

`MainActivity.kt`:

```kotlin
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.ui.splash.SplashBrandedView

class MainActivity : ComponentActivity() {
    private var sessionStartedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()   // MUST be before super
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GuardianAITheme {
                GuardianAppRoot()
            }
        }
        // Overlay lives above Compose, so it survives every recomposition.
        SplashBrandedView.attach(this, splashScreen)
    }
```

### 7.5 Dismiss when the app is genuinely ready

The app is "ready" when the session restore has resolved — i.e. we know whether
to show onboarding, auth, or the main shell. In `GuardianAppRoot()`:

```kotlin
@Composable
fun GuardianAppRoot(viewModel: GuardianViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // ...

    // Ready = the first real destination is decidable.
    LaunchedEffect(state.prefs) {
        if (state.prefs.isLoggedIn || state.prefs.onboardingDone) {
            SplashBrandedView.dismiss()
        }
    }
    // Auth / onboarding screens are also valid destinations:
    LaunchedEffect(state.prefs.onboardingDone, state.prefs.isLoggedIn) {
        SplashBrandedView.dismiss()
    }
}
```

Two safety nets so the splash can never get stuck:

```kotlin
// In MainActivity.onCreate, after attach:
lifecycleScope.launch {
    delay(6_000)          // absolute ceiling
    SplashBrandedView.dismiss()
}
```

> Why a ceiling: `GuardianAppRoot` currently returns early for
> `OnboardingScreen` / `AuthScreen`. If someone adds another early return and
> forgets `dismiss()`, the ceiling guarantees the app is still usable.

### 7.6 Optional — replace the launcher icon

Only if you want the new shield as the launcher icon:

```xml
<application
    android:icon="@mipmap/ic_splash"
    android:roundIcon="@mipmap/ic_splash_round"
    ... >
```

Test on a Pixel (circle mask), Samsung (squircle), and MIUI (teardrop) before
shipping. If any clips, reduce `inner` in §8.4 and re-export.

---

## 8. Decisions that need a human (do these before merging)

1. **Wordmark type.** The layout uses the platform default bold at 34 sp so the
   file is dependency-free. The app already ships `outfit_bold.ttf` and
   `nunito_bold.ttf`. Recommendation: set the wordmark in **Outfit Bold** to
   match onboarding, via `fonts.xml` + `android:fontFamily`. Do not add a new
   font file.
2. **Bangla in the overlay.** `values-bn/strings_splash.xml` is included, but
   the overlay reads the device locale, not the in-app language preference. If
   you want the splash in the user's *chosen* language, that value lives in
   DataStore and is not available at `attach()` time. Recommendation: ship
   locale-based (current behaviour), because the in-app language is unknown
   before DataStore is read — which is exactly what the splash is covering.
3. **Tagline wording.** "Mobile theft response" matches `strings.xml`'s
   `tagline` ("Mobile Theft Response & Digital Protection"). Shortened for
   tracked uppercase. Approve or swap.
4. **Adaptive-icon safe area.** Foreground art is drawn at 56 % of the canvas
   (safe zone is 66.6 %). Conservative on purpose.
5. **APK size.** The complete splash adds **≈ 0.5 MB** (WebP q92 backdrops +
   lossless WebP marks + vectors). The PNG masters in `exports/` are for design
   hand-off only and are not shipped. No size trade-off is needed — ship day
   **and** night.

---

## 9. QA checklist

| # | Test | Pass condition |
|---|---|---|
| 1 | Cold start on a mid-range device (Snapdragon 6xx) | No black frame, no ivory blank frame; artwork appears within ~120 ms of tap |
| 2 | Warm start (back from recents) | Branding shows ≤ 640 ms, no flash of a blank screen |
| 3 | Airplane mode, cold start | Same sequence; no network wait in the splash path |
| 4 | Dark mode | Night backdrop + night scrim; **no white flash at any point** |
| 5 | Bangla device locale | `values-bn` strings render, no clipping at 1.3× font scale |
| 6 | 1.3× and 2.0× display/font size | Wordmark does not collide with the spinner; safety note still 2 lines |
| 7 | Cutout / tall 20:9 and short 4:3 screens | `centerCrop` keeps the emblem in the upper third; wordmark never over the emblem |
| 8 | Alarm fires while app is cold | Full-screen alarm **immediately**; no splash, no 640 ms delay |
| 9 | Developer options → animation scale 0 | Splash appears/disappears without bouncing; total ≤ 900 ms |
| 10 | Killed process restore from recents | Splash shows, then straight to the correct destination (no onboarding flash for a logged-in user) |
| 11 | 10 consecutive cold starts | No stuck splash (verify the 6 s ceiling actually fires) |
| 12 | `mipmap/ic_launcher` untouched | Launcher icon unchanged unless §7.6 was applied deliberately |

Automated guard for #11:

```kotlin
@Test
fun splash_is_dismissed_within_ceiling() = runTest {
    SplashBrandedView.attach(activity, null)
    advanceTimeBy(6_100)
    assertTrue(overlayIsDetached())
}
```

---

## 10. Rollback

The whole feature is additive. To remove it:

```bash
git revert <integration commit>
```

or manually: restore `MainActivity`'s `android:theme` to
`@style/Theme.GuardianAI`, delete `SplashBrandedView.attach` /
`installSplashScreen` / `dismiss` calls, and delete
`app/src/main/java/com/example/ui/splash/`. The resource files become unused
(and are then stripped by shrinking).

---

## 11. Where this connects to the rest of the repo

- **`theme.xml#Theme.GuardianAI`** already paints `#FFF8F3E7`; the splash canvas
  `#F7F3E9` is within 2/255 of it, so the hand-off is seamless **without
  editing the existing theme**.
- **`GuardianApplication`** hydrates prefs, remote config, push token, and the
  Guard runtime state. That work is what the loader is covering — do not move
  it into the splash path.
- **`GuardAlarmActivity`** and `GuardFakeShutdownActivity` must stay on their
  current themes. See §4 path 3 and §9 test 8.
- **`GuardRemoteLogger.ENABLED = false`** (see repo audit): the splash adds no
  new logging. If diagnostics are re-enabled later, log
  `splash_first_frame_ms` and `splash_dismiss_ms` — those are the only two
  numbers worth having.

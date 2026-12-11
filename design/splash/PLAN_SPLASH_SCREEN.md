# Guardian AI — Branded Launch / Loading Screen
### v2 — built around the sheriff-ghost mascot

**Status:** assets final · integration not applied to `app/`
**Branch:** `arena/d3869dcc-guardian-final`
**Applies to:** `app/` (Android), 1.2.0 baseline
**Supersedes:** v1 (shield emblem). The shield artwork is retired — see §11.

Everything in this folder is **copy-ready**. Nothing has been written into the
app module, so the repo still builds exactly as it did before. §7 is the
~20 minute integration.

---

## 1. The identity decision

The logo is now the **favicon mascot** from `favicon_io (1)/` on `main`:

> A cream ghost-skull in a cream cowboy hat, green star on the hat band,
> angular green eye slits, small green diamond nose, and a butter-cream
> four-point sparkle in the upper-left. All of it sits on a rounded-square
> plate filled with a light-to-deep green gradient.

**This is one composition, not a mascot on a background.** The ghost's body
fuses into the plate at the bottom edge — there is no full-body mascot behind
the plate to lift out. Every attempt to separate them produced rim artifacts
and a lost drop shadow, which is why the plate is *part of the logo*.

That single fact drives the whole design:

| Consequence | What we do instead |
|---|---|
| The logo cannot be a transparent floating mark | Keep the plate. It *is* the mark. |
| The plate carries its own green gradient | The splash canvas stays ivory; the plate is the only strong colour on screen |
| The sparkle overlaps the plate | Separate it *once* as an animation layer (§3.3) so it can twinkle |
| Adaptive icons must be full-bleed | Extend the plate's own gradient outward (§2.2) |

### Design intent

The mascot is already doing the emotional work: a friendly ghost in a sheriff
hat says *"something is watching over your phone"* without a single word. The
screen's job is to **frame that character and get out of its way**.

Deliberate constraints:

- **No bounce, no spin.** The mascot *settles* into place and then *breathes*.
  A law-enforcement-adjacent safety product must not look like a game.
- **No progress percentage.** We cannot honestly report startup progress.
- **The safety note stays.** First truthful claim the product makes about itself.
- **Ivory canvas, not green.** A full-bleed green screen would fight the app's
  existing cream `windowBackground` (`#FFF8F3E7`) and produce a visible seam at
  hand-off. The plate supplies the colour, the canvas supplies the calm.

---

## 2. Assets

### 2.1 Source of truth

| File | Size | What it is |
|---|---|---|
| `exports/guardian_logo_1024.png` | 1024 × 1024 | Canonical logo. Lossless enlargement of the 512 master. |
| `exports/guardian_logo_512.png` | 512 × 512 | The original `android-chrome-512x512.png`, untouched. |
| `exports/guardian_mark_1024.png` | 1024 × 1024 | Logo with the sparkle removed — the base for animation. |

**Never re-draw the mascot.** Every asset in this drop is derived
programmatically from the 512 master. If you need a new size, resample it; do
not trace it.

### 2.2 Launcher / app icon

The manifest already points at `@mipmap/ic_launcher` +
`@mipmap/ic_launcher_round`, and `mipmap-anydpi-v26/ic_launcher.xml` already
declares an adaptive icon. **Drop these files on top and the app icon changes
with no code edits.**

```
mipmap-anydpi-v26/ic_launcher_background.png   432²  full-bleed green gradient
mipmap-anydpi-v26/ic_launcher_foreground.png   432²  badge at 58 % of the layer
mipmap-mdpi/ic_launcher.png                     48²   the badge, as-is
mipmap-hdpi/ic_launcher.png                     72²
mipmap-xhdpi/ic_launcher.png                    96²
mipmap-xxhdpi/ic_launcher.png                  144²
mipmap-xxxhdpi/ic_launcher.png                 192²
mipmap-{density}/ic_launcher_round.png         same sizes, circular crop
```

Two things worth understanding, because they are easy to get wrong:

1. **The background layer is the plate's gradient, extended seamlessly.** The
   plate's rounded corners leave transparent triangles. Filling them with
   "nearest edge colour + blur" leaves a visible ridge where the plate edge is,
   and the icon reads as a sticker on a green square. Instead the background is
   the **harmonic (Laplace) extension** of the plate: the plate's rim pixels are
   Dirichlet boundary values, the outside is solved, and Neumann
   (edge-replicate) conditions apply at the canvas border. The extension is
   therefore continuous with the plate edge *by construction* — there is no
   seam to hide. A 10 % vignette is added afterwards for depth.

2. **The foreground is the badge at 72 % of the plate's width.** At 58 % the
   badge corners sit comfortably inside the mask and the sticker edge shows. At
   ~72 % the plate edge lands almost exactly on the mask edge, so the badge
   *becomes* the icon. Beyond ~0.80 the sparkle starts getting clipped by the
   top of the mask, which is why 0.72 and not more.

3. **Resize with premultiplied alpha.** PIL's `resize()` works on straight
   (non-premultiplied) RGBA, and the master's transparent border is `(0,0,0,0)`.
   A naive resize drags that black into the plate edge and leaves a dark fringe
   — extremely visible on a launcher icon. `premult_resize()` in the build
   script premultiplies, resizes, then unpremultiplies.

> **Monochrome (themed icons, Android 13+).** The current
> `ic_launcher.xml` also declares `<monochrome android:drawable="@drawable/ic_launcher_foreground" />`.
> Left as-is, the themed icon becomes a coloured badge silhouette, which looks
> wrong on a tinted launcher. Either delete the `<monochrome>` line, or point it
> at a flat single-colour ghost. This is decision **D1** in §10.

### 2.3 Splash assets — `android/res/drawable-nodpi/`

Total shipped weight **191 KB** for the entire splash (all WebP).

| File | Size | Bytes | Notes |
|---|---|---|---|
| `guardian_splash_backdrop.webp` | 1080 × 1920 | 18.2 KB | Day canvas + glow + badge + sparkle, composited |
| `guardian_splash_backdrop_xxhdpi.webp` | 1440 × 2560 | 27.2 KB | QHD variant |
| `guardian_splash_mark.webp` | 512 × 512 | 18.1 KB | Canonical logo, transparent corners |
| `guardian_splash_mark_x3.webp` | 768 × 768 | 44.4 KB | Hi-DPI mark |
| `guardian_splash_mark_plain.webp` | 512 × 512 | 17.4 KB | Logo **without** the sparkle |
| `guardian_sparkle_layer.webp` | 512 × 512 | 4.0 KB | Sparkle alone, position preserved |
| `guardian_glow.webp` | 512 × 512 | 11.7 KB | Soft radial bloom behind the plate |

`drawable-night-nodpi/` mirrors the two backdrops (20.6 KB / 30.0 KB).

The 432 px `ic_launcher_*` / `ic_splash_*` layers add a further 300 KB as PNG —
adaptive-icon layers must be PNG, and they are two files each.

**Encoding.** Backdrops and marks are WebP **q92**; measured error against the
PNG master is mean 1.06/255, p99 7/255 — invisible, at 1/7th the size of the
previous lossless versions. The sparkle layer is lossless (it is 4 KB, and its
alpha ramp matters). If you ever re-export:
`im.save(dst, "WEBP", quality=92, method=6)`; lossless is
`im.save(dst, "WEBP", lossless=True, method=6, exact=True)`.

### 2.4 Palette (sampled from the artwork, not invented)

| Token | Value | Where it comes from |
|---|---|---|
| `guardian_splash_canvas` | `#F7F3E9` | existing `Theme.GuardianAI` `windowBackground` — **no seam** |
| `guardian_splash_plate` | `#F3EFE2` | the plate's lightest edge, for icon slots |
| `guardian_plate_green` | `#598D44` | mid-plate gradient |
| `guardian_plate_green_deep` | `#2F5828` | plate shadow / vignette |
| `guardian_plate_cream` | `#ECEBC2` | mascot body |
| `guardian_accent_butter` | `#FFFAE0` → `#F7E28A` | the sparkle's core → edge |
| `guardian_ink` | `#1F2421` | wordmark |
| `guardian_ink_muted` | `#6E7871` | tagline / safety note |
| night canvas | `#0B0E0C` | true low-light, not inverted |

> The old accent `#D9F27A` (acid lime) is retired — it belongs to the shield
> identity. The mascot's accent is **butter-cream**, not lime. Keeping the lime
> would have made the loading ring clash with the sparkle on the logo.

---

## 3. Motion spec

The animation exists to answer one question — *"is it alive or frozen?"* — and
then stop being interesting. It runs **once on entry**, then settles into two
slow idle loops.

### 3.1 Entry (one-shot, 1.04 s total)

| t (ms) | What happens | Property | Easing |
|---|---|---|---|
| 0 | Halo ring blooms out from behind the plate | `alpha 0 → 0.26`, `scale 1.6 → 1.0` | `easeOutCubic` |
| 120 | **Plate rises and settles** | `scale 0.88 → 1.0`, `alpha 0 → 1` | `easeOutBack( overshoot 1.30 )` |
| 200 | Glow fades up behind the plate | `alpha 0 → 0.46` | `easeOutCubic`, 700 ms |
| 560 | **Sparkle pops in** | `scale 0 → 1.0` | `easeOutBack( overshoot 2.40 )`, 460 ms |
| 760 | Halo fades away | `alpha 0.26 → 0` | linear, 420 ms |
| 780 | Idle loop 1 begins | — | — |

The `easeOutBack` on the plate is **the only overshoot on screen**, and it is
1.30 — a 3 % overshoot. Enough to feel like the badge *lands*, not enough to
read as a bounce.

### 3.2 Idle (loops forever, both are slow)

| Loop | Period | Property | Notes |
|---|---|---|---|
| **Breathe** | 3200 ms | plate `scale 1.000 ↔ 1.018` | sine, not reversed-linear — a reversed linear tween has a visible corner at each extreme |
| **Twinkle** | 2600 ms | sparkle `alpha 0.72 ↔ 1.00` + `scale 0.94 ↔ 1.06` | cosine, so it eases at both ends |

Both loops are phase-offset: the sparkle twinkle starts at t = 560, the breathe
at t = 780. They never peak together, so the screen never "pulses".

### 3.3 Why the sparkle is a separate layer

In the source art the sparkle sits **on top of** the green plate. To twinkle it
independently we needed it as its own alpha layer, which means removing it from
the plate without leaving a hole.

The plate's gradient is smooth and low-frequency, so the removal is done with a
**harmonic (Laplace) infill** over a mask restricted to the sparkle's bounding
box ∩ the plate. That reconstructs the gradient exactly — no smudge, no blur
seam, no colour drift — and the sparkle's own alpha is recovered by
**colour-unmixing** against the repaired plate:

```
C_sparkle = (C_original − (1 − α)·C_plate) / α
```

Both layers ship pre-baked (`guardian_splash_mark_plain.webp` +
`guardian_sparkle_layer.webp`), so **you never run this process** — it is
documented only so nobody re-does it badly.

**Alignment.** Both files are 512 × 512 and share the same coordinate space.
To place the sparkle correctly you must draw the mark and the sparkle at the
*same* size and *same* origin:

```kotlin
// mark is 512², sparkle is also 512² with the star at (106,81)-(174,150)
canvas.drawBitmap(markPlain, srcRect, dstRect, paint)
canvas.drawBitmap(sparkle,   srcRect, dstRect, paint)   // same dstRect
```

Do **not** crop the sparkle and re-centre it — the star is off-centre on
purpose (upper-left, on the hat brim's diagonal).

### 3.4 Reduced motion

If `Settings.Global.ANIMATOR_DURATION_SCALE == 0f`, or
`ValueAnimator.areAnimatorsEnabled()` is false:

- Skip the entry entirely. Show the final composed frame (`..._mark` **with**
  sparkle, i.e. just the backdrop WebP) at full opacity.
- Stop both idle loops.
- The overlay still fades in/out with the app (alpha only), because a hard cut
  from the native splash would be more jarring, not less.

---

## 4. The four startup paths

| # | Path | What the user must see | How |
|---|---|---|---|
| 1 | **Cold start** | L1 → L2 | Native splash + overlay |
| 2 | **Warm start** | L1 brief → L2 ≥ 700 ms, or straight to UI | `MIN_VISIBLE_MS` floor |
| 3 | **Alarm / Guard** | **No branding, no delay.** Full-screen alarm *now*. | `GuardAlarmActivity` keeps its own theme; **never** gets the overlay |
| 4 | **Process-death restore** | Same as cold start | Overlay is visual only; touches no state |

Path 3 is the one that matters. A 700 ms logo while a siren is meant to be
screaming is a **safety defect**. `Theme.GuardianAI.Splash` must never appear
on `GuardAlarmActivity` or `GuardFakeShutdownActivity`.

---

## 5. Layering

```
frame 0    OS paints windowBackground → solid #F7F3E9 + the badge mark.
           Identical to the backdrop's average colour, so no flash.

frame 1-n  MainActivity.onCreate → setContent { GuardianAppRoot() }
           Compose boots: DataStore, Room, GuardianApplication hydration.
           ← this gap is what currently shows a blank ivory screen

frame n    SplashBrandedView.attach(...) inflates the overlay and fades it in
           over 260 ms. Entry animation starts. The user now sees the mascot.

ready      dismiss() → honour 700 ms floor → fade out 380 ms → removeView.
           The real UI is already composed underneath.
```

Since L1 and L2 share the canvas colour **and** the mark, the hand-off is
invisible. That is the whole trick — there is no cross-fade of the backdrop.

---

## 6. Copy

Day / EN (final):

> **Guardian AI**
> MOBILE THEFT RESPONSE
> *Preparing your protection*
> A companion app — not the police or 999. In immediate danger, call 999.

Bangla (`values-bn`):

> **Guardian AI**
> মোবাইল চুরি প্রতিক্রিয়া
> *আপনার সুরক্ষা প্রস্তুত হচ্ছে*
> এটি একটি সহায়ক অ্যাপ — পুলিশ বা ৯৯৯ নয়। তাৎক্ষণিক বিপদে ৯৯৯-এ কল করুন।

Rules:

1. The tagline is **not** a feature list. One line, uppercase, tracked +0.14 em.
2. Never "Securing…", "Connecting…", "Scanning…" — we do not know, so we do not
   claim. "Preparing your protection" is true on every path.
3. The safety note is **not removable**.
4. Bangla is reviewed copy — do not machine-translate further.

---

## 7. Integration

### 7.1 Copy resources

```bash
# Everything except the Kotlin staging folder
rsync -a --exclude kotlin design/splash/android/res/ app/src/main/res/

# Kotlin goes into the source tree
mkdir -p app/src/main/java/com/example/ui/splash
cp design/splash/android/res/kotlin/SplashBrandedView.kt \
   design/splash/android/res/kotlin/GuardianSplash.kt \
   app/src/main/java/com/example/ui/splash/
```

> `res/kotlin/` is a **staging folder**. Android rejects unknown directories
> inside `res/`, so never copy it there — hence `--exclude kotlin`.
>
> The `mipmap-*` files overwrite the existing `ic_launcher*.png` **by design**.
> Back them up first if you want to A/B the icon.

### 7.2 Add the dependency

`gradle/libs.versions.toml`:

```toml
[versions]
coreSplashscreen = "1.0.1"

[libraries]
androidx-core-splashscreen = { group = "androidx.core", name = "core-splashscreen", version.ref = "coreSplashscreen" }
```

`app/build.gradle.kts`:

```kotlin
implementation(libs.androidx.core.splashscreen)
```

### 7.3 Point MainActivity at the launch theme

`AndroidManifest.xml`, on the `<activity android:name=".MainActivity">` element
only:

```xml
android:theme="@style/Theme.GuardianAI.Splash"
```

**Do not** change `android:theme` on `<application>`, on `GuardAlarmActivity`,
or on `GuardFakeShutdownActivity`.

### 7.4 Install the splash before `super.onCreate`

```kotlin
override fun onCreate(savedInstanceState: Bundle?) {
    val splash = installSplashScreen()          // androidx.core.splashscreen
    super.onCreate(savedInstanceState)

    setContent { GuardianAppRoot() }

    SplashBrandedView.attach(this, splash)
}
```

`installSplashScreen()` **must** come before `super.onCreate` — that is what
replaces the launch theme and hands `postSplashScreenTheme` control.

### 7.5 Dismiss when the app is genuinely ready

Call once, from wherever "first real screen is ready" is known:

```kotlin
LaunchedEffect(Unit) {
    GuardianApp.awaitFirstScreenReady()      // or your existing signal
    SplashBrandedView.dismiss()
}
```

`dismiss()` is `@AnyThread` and idempotent. It enforces the 700 ms floor
(`MIN_VISIBLE_MS`).

### 7.6 Optional — themed icon

If you want a proper Android 13+ monochrome icon, replace the `<monochrome>`
line in `mipmap-anydpi-v26/ic_launcher.xml` with a flat single-colour ghost
drawable. Otherwise delete the line (see decision **D1**).

---

## 8. Rebuilding the assets

`tools/build_splash_assets.py` regenerates every file in this folder from the
512 master. Run it from the repo root:

```bash
python3 -m venv .venv-img && .venv-img/bin/pip install pillow numpy scipy
.venv-img/bin/python design/splash/tools/build_splash_assets.py \
  --master "favicon_io (1)/android-chrome-512x512.png" \
  --out design/splash
```

It is deterministic: same master in, byte-identical assets out (WebP encoding
differences aside).

---

## 9. QA checklist

1. `./gradlew assembleDebug` — confirms every `@drawable` reference resolves.
2. Cold start on API 31+ **and** API 24: no black frame, no white frame before
   the badge.
3. Warm start from recents: overlay never flashes for < 300 ms.
4. Trigger `GuardAlarmActivity` from a killed process: **no** logo, siren
   immediately.
5. Enable "Remove animations" in Developer options → entry is skipped, final
   frame shows, no loops.
6. Dark mode: night backdrop, no inverted glow.
7. Font scale 200 %: wordmark and tagline stay inside the safe margins.
8. Bengali locale: strings swap, no tofu.
9. Adaptive icon preview in Android Studio on circle, squircle, and rounded-square
   masks — badge corners never clipped.
10. Themed icon (Android 13+) looks intentional, not like a coloured blob.

---

## 10. Decisions for a human

| # | Decision | Recommendation |
|---|---|---|
| **D1** | Keep `<monochrome>` pointing at the coloured foreground, or ship a flat ghost? | Delete the line until a flat ghost exists. A coloured silhouette looks broken on a themed launcher. |
| **D2** | Wordmark face: the app already bundles **Outfit** (`outfit_bold.ttf`). Use it, or keep the system font? | Use Outfit SemiBold. It is already in `res/font/`, so the splash adds zero APK weight and matches the in-app type. |
| **D3** | Tagline wording — "Mobile theft response" describes the product; it does not reassure. | Keep it. The *loading* line below it ("Preparing your protection") carries the reassurance. |

---

## 11. What happened to the shield

The v1 splash (shield portrait, shield mark, `launch_mark_*`, lime
`guardian_spinner.xml`) is **retired**. It is kept in `exports/_deprecated/`
for exactly one reason: if the mascot identity is ever reversed, the shield art
should not have to be re-drawn.

**Nothing in the current Android tree references it.** If you are wiring this
drop in fresh, ignore `exports/_deprecated/` entirely.

Specifically retired:

- `exports/_deprecated/splash-portrait.png`, `exports/_deprecated/splash-mark.png`
  — the shield masters, kept only as a rollback reference
- `launch_mark_*.png`, `window_bg_*.png` — shield derivatives, **deleted**
- the lime arc ring drawable — **replaced** by the butter-cream version now in `drawable/guardian_spinner.xml`
- the old `launch_mark` adaptive icon foregrounds

---

## 12. Where this connects

- `app/src/main/res/values/themes.xml` — `Theme.GuardianAI` `windowBackground`
  is `#FFF8F3E7`; `guardian_splash_canvas` is `#F7F3E9`. They must stay within
  2/255 of each other or the hand-off shows a seam. **If either changes, change
  both.**
- `app/src/main/res/font/outfit_*.ttf` — see D2.
- `GuardAlarmActivity` / `GuardFakeShutdownActivity` — see §4 path 3.

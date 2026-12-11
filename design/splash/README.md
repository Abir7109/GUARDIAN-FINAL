# Guardian AI — splash / launch screen assets

**Building a branded loading screen around the sheriff-ghost mascot, and using
that same mascot as the app logo.**

Read [`PLAN_SPLASH_SCREEN.md`](PLAN_SPLASH_SCREEN.md) before touching anything —
it explains why the artwork is structured the way it is and what breaks if you
change it.

---

## The 30-second version

| | |
|---|---|
| **The logo** | The mascot badge from `favicon_io (1)/` — cream ghost-skull in a cowboy hat on a green gradient plate, with a butter-cream sparkle. |
| **The splash** | Ivory canvas (`#F7F3E9`), the badge centred and glowing, wordmark + tagline + safety note, one hairline progress arc. |
| **The animation** | The badge *settles* (120 ms, 3 % overshoot), the sparkle *pops* (560 ms), then two slow idle loops: breathe (3.2 s) and twinkle (2.6 s). No bounce, no spin. |
| **Total shipped weight** | **≈ 191 KB** of WebP for the entire splash, plus 300 KB of PNG for the adaptive-icon layers. |
| **Integration** | Copy `android/res/` into `app/src/main/res/`, copy 2 Kotlin files, add one dependency, one manifest attribute. ~20 minutes. See plan §7. |

---

## What's in here

```
design/splash/
├── PLAN_SPLASH_SCREEN.md          ← the plan. Start here.
├── README.md                      ← this file
├── source/
│   └── mascot-master-512.png      ← unmodified master, copied from main
├── exports/                       ← editable masters (PNG, not shipped)
│   ├── guardian_logo_1024.png     ← the logo, canonical
│   ├── guardian_mark_1024.png     ← logo without sparkle (animation base)
│   ├── splash_*.png               ← 3 sizes × day/night
│   ├── preview_day.png            ← 432×960
│   ├── preview_night.png
│   └── _deprecated/               ← retired shield art. Do not use.
├── animation/
│   ├── 00…07_*.png                ← keyframes of the entry sequence
│   └── timeline.json              ← exact timings, machine-readable
├── android/res/                   ← DROP THIS INTO app/src/main/res/
│   ├── drawable-nodpi/*.webp      ← backdrops, marks, sparkle, glow
│   ├── drawable-night-nodpi/*.webp
│   ├── drawable/*.xml             ← splash icon, spinner, scrim
│   ├── drawable-night/*.xml
│   ├── layout/guardian_splash_overlay.xml
│   ├── mipmap-anydpi-v26/         ← adaptive launcher + splash icons
│   ├── mipmap-*/ic_launcher*.png  ← legacy launcher icons
│   ├── values*/                   ← theme, colours, copy (EN + BN)
│   └── kotlin/                    ← STAGING ONLY. Not a resource dir.
│       ├── BadgeAnimView.kt
│       └── SplashBrandedView.kt
└── tools/
    └── build_splash_assets.py     ← regenerates everything from the master
```

---

## Preview

| Day | Night |
|---|---|
| ![day](exports/preview_day.png) | ![night](exports/preview_night.png) |

Entry sequence ([`animation/`](animation)):

| t | frame |
|---|---|
| 0 ms | `00_t0_start` — empty canvas, halo beginning |
| 150 ms | `01_t150_halo` — halo blooms, badge barely visible |
| 400 ms | `02_t400_mark` — badge settling |
| 700 ms | `03_t700_spark` — sparkle popping in |
| 1000 ms | `04_t1000_settled` — final composition |
| 2400 ms | `05_t2400_breathe` — idle, mid-breath |
| 4200 ms | `06_t4200_twinkle` — idle, mid-twinkle |
| — | `07_night_settled` |

---

## Quick start

```bash
# 1. resources
cp -a design/splash/android/res/. app/src/main/res/

# 2. Kotlin (NOT into res/)
mkdir -p app/src/main/java/com/example/ui/splash
cp design/splash/android/res/kotlin/*.kt app/src/main/java/com/example/ui/splash/
```

Then plan §7.2 – §7.5 for the dependency, the manifest theme, and the two call
sites. The `mipmap-*` files overwrite the current `ic_launcher*.png` on purpose
— that is how the app icon becomes the mascot.

---

## Regenerating

```bash
python3 -m venv .venv-img
.venv-img/bin/pip install pillow numpy scipy
.venv-img/bin/python design/splash/tools/build_splash_assets.py
```

You only need this if the master artwork changes. The assets are committed.

---

## Three things not to do

1. **Do not separate the mascot from its plate.** The ghost's body fuses into
   the plate at the bottom edge; there is no full-body mascot behind it. Every
   extraction attempt recovered a mascot with rim artifacts and no drop shadow.
2. **Do not crop the sparkle and re-centre it.** It is off-centre on purpose
   (upper-left, on the hat brim's diagonal) and shares a 512×512 coordinate
   space with the mark. Draw both at the same size and origin.
3. **Do not put the splash theme on `GuardAlarmActivity`.** A 700 ms logo while
   a siren should be sounding is a safety defect. See plan §4.

---

## Open decisions

Three, listed in plan §10: the Android 13+ monochrome icon (D1), whether to use
the bundled **Outfit** font for the wordmark (D2), and the tagline wording (D3).

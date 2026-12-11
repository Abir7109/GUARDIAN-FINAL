# Guardian AI — Launch / Loading Screen assets

> **Read `PLAN_SPLASH_SCREEN.md` first.** It is the implementation guide (30 min,
> copy-paste, with a QA checklist). This file is just the map.

## Folder contents

```
design/splash/
├── PLAN_SPLASH_SCREEN.md      ← the plan. Start here.
├── README.md                  ← this file
├── splash-portrait.png        ← approved artwork master (940×1672, day)
├── splash-mark.png            ← approved emblem master (1024², shield + phone + arc)
├── exports/                   ← PNG masters for hand-off (shipped files are WebP, see android/res)
└── android/res/               ← drop-in Android resources (mirrors app/src/main/res/)
    └── kotlin/                ← staging only · copy to app/src/main/java/com/example/ui/splash/
```

## The 60-second version

Two layers, because one cannot be flicker-free:

1. **`Theme.GuardianAI.Splash`** — the OS paints ivory + shield before any app
   code runs. First frame is branded, never black.
2. **`guardian_splash_overlay.xml` + `SplashBrandedView`** — artwork, wordmark,
   tagline, slow breathing ring, safety note. Shown while Compose boots and the
   session restores, then fades out (`min 640 ms`, `max 6 s` ceiling).

## What you copy

```bash
rsync -a --exclude kotlin design/splash/android/res/ app/src/main/res/
mkdir -p app/src/main/java/com/example/ui/splash
cp design/splash/android/res/kotlin/*.kt app/src/main/java/com/example/ui/splash/
```

Then: add `androidx.core:core-splashscreen:1.0.1`, set
`MainActivity android:theme="@style/Theme.GuardianAI.Splash"`, call
`installSplashScreen()` before `super.onCreate`, and
`SplashBrandedView.dismiss()` when the session is restored.

**Do not** add the splash theme to `GuardAlarmActivity` — an alarm must never
wait for a logo.

## Non-negotiables

- The safety note ("not the police or 999") stays on the splash.
- No percentage progress. We cannot honestly measure startup, and a fake bar is
  a trust violation in a safety product.
- Alarm path outranks branding. Always.

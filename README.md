# Fein Health

A personal Android app made only for Fein, to track eating, sleeping,
weight and water while gaining healthy weight and muscle.

- Package: `com.fein.health`
- Version: 1.2.2 (versionCode 5)
- Min Android: 8.0 (API 26), target Android 14 (API 34)
- **Private by design.** No account, no analytics. All health data is stored
  in a local SQLite database on the phone and never sent anywhere. Internet
  is used only to check for and download app updates from Fein's own GitHub
  repo (see Updates below); auto-check can be turned off in More.

## Install

1. Copy `FeinHealth.apk` to the phone (USB, WhatsApp to yourself, etc.).
2. Open it and allow "Install unknown apps" for your file manager/browser
   when Android asks.
3. Open **Fein Health**, allow notifications (for meal reminders).
4. Log your starting weight in the Weight tab.

## What it tracks

- **Today** — greeting, weight/BMI, last night's sleep, water glasses,
  and the 5-slot food checklist (breakfast, mid-morning snack, lunch,
  evening snack, dinner) with Kerala meal hints. Tap a slot to log what
  you ate, the time, and whether it had protein.
- **Food** — any date's meals, extra food, protein count, water, and a
  last-7-days adherence view (x/5 per day).
- **Sleep** — bedtime, wake time, duration, quality 1–5, notes,
  7-night average and bar chart.
- **Weight** — weekly weigh-ins, BMI from your height, progress toward
  your target, and a weight chart with the target line.
- **More** — profile (name, height, target weight, water target),
  reminder toggle, CSV export/share, and delete-all-data.

Starting profile (editable in More → Profile): height 168 cm,
target 50 kg, water 8 glasses/day.

## Reminders

On by default, toggle in More: 8:30 AM breakfast, 11 AM snack, 1 PM lunch,
5 PM snack, 8:30 PM dinner, 10:30 PM wind down, bed 11 PM, 7 AM wake up, Sunday 7:30 AM weigh-in.
A meal reminder is skipped if that meal is already logged that day.
Reminders re-arm automatically after a reboot.

**Smart shifting (v1.1):** if a meal is eaten late, the app suggests new
times for the rest of the day and moves their reminders to match. It keeps
a minimum gap after the late meal (90 min before a snack/lunch, 150 min
before the evening snack, 120 min before dinner), then eases back to the
normal clock. Dinner is never pushed past 9:30 PM, to protect sleep.
Example: breakfast at 10:30 AM instead of 8:30 → snack 12:00 PM,
lunch 1:30 PM, evening snack 5 PM (back on plan), dinner 8:30 PM.
Early meals never pull later meals earlier.

## Rebuild

Needs JDK 17+ and Android SDK build-tools 34.0.0 + platform android-34.
No Gradle required.

Linux/macOS (verified route):

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_SDK=/path/to/android-sdk
./build.sh
```

Windows (mirrors build.sh; set the same two env vars, then rename
`build.ps1.txt` to `build.ps1` — Muse can't write script files to the PC
directly — and run):

```powershell
.\build.ps1
```

The build compiles resources with aapt2, compiles Java, runs
`tests/LogicTest.java` (50 checks), dexes with d8, zipaligns and signs.

## Signing key — keep it safe

`keystore/fein-health.keystore` + `signing.properties` sign every build.
Android only accepts updates signed with the same key, so **do not lose
or share these files** — without them, a future update would need an
uninstall, which erases the app's logged data. They live only in this
folder on your PC and in Muse's workspace copy.

## Health note

This app tracks; it doesn't diagnose. A doctor check comes first to rule
out causes of low weight. Target gain is about 0.25–0.5 kg/week once
eating is consistent. If eating this much feels impossible, or weight
doesn't move in 3–4 weeks, tell the doctor.

## Updates (v1.2+)

The app updates itself from `seenByYx/fein-health` on GitHub:

1. On open (if auto-check is on) or via More → Check for updates, it fetches
   `version.json` from the repo.
2. If `versionCode` there is higher, it offers the update with release notes.
3. On tap, it downloads `FeinHealth.apk.b64` from the repo (the APK
   base64-encoded as text, because the publishing tool only pushes text
   files), decodes it, verifies the SHA-256
   published in `version.json`, and hands it to Android's installer.
   Android also rejects any APK not signed with the same key.
4. Logged data is preserved across updates.

To publish a new version: build, update `version.json` (versionCode,
versionName, sha256 of the new APK, notes), and push both `version.json`
and `FeinHealth.apk.b64` (`base64 -w 76 FeinHealth.apk > FeinHealth.apk.b64`)
to the repo's main branch. The repo is public so the
phone can fetch without a login — it contains app code and the APK only,
never the signing keystore, `signing.properties`, or any health data.

## Sleep target

Suggested: **bed 11:00 PM, wake 7:00 AM** (8 hours), wind-down reminder
10:30 PM. Fits dinner 8:30 PM and breakfast 8:30 AM. Editable in
Sleep → Change sleep / wake times; reminders follow the targets.

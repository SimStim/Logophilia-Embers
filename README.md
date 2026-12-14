# Embers

A personal, sideloaded Android app for reading KDP sales. It replaces Publisher
Champ with a quiet daily log: one card per day, one row per title, orders and
KENP as colour-coded badges.

- No account, no cloud, no telemetry. Everything lives in a local Room database.
- The only credential is Amazon's post-login **session cookie**, encrypted with a
  device-bound Android Keystore key. The password is only ever typed into
  Amazon's own page inside the app's WebView.
- Manual sync only, at most once an hour (a sync also runs on open when due).

## Build

Requirements: JDK 21 (with `javac`), Android SDK 37.

```sh
./gradlew :app:assembleDebug
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. Install it with:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## First run

1. Tap **Connect KDP** and sign in on Amazon inside the app.
2. The first sync seeds monthly history and walks 90-day daily windows from
   1 May 2024 to today (about two minutes; data begins in August 2024).
3. Later syncs re-read the last week and can run once an hour.

The first tap on the tick before Amazon finishes signing in shows a short hint;
the capture also happens automatically when the reports page loads.

## Tests

```sh
./gradlew :app:testDebugUnitTest          # parser + sync planner
./gradlew :app:connectedDebugAndroidTest  # ingestion grain split (needs a device)
```

Parser tests read the real workbooks in `app/src/test/resources/seed/` when they
are present and skip otherwise. Those files, and the debug seed assets, are
git-ignored sales data.

## Layout

- `data/kdp` — XLSX reader, workbook parser, report client
- `data/sync` — resumable backfill engine and date planner
- `data/db` — Room entities and DAOs
- `ui/log`, `ui/settings`, `ui/login` — Compose screens
- `PLAN.md` — protocol notes, schema, palette and decisions

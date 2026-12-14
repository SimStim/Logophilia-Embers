# Logophilia Embers

A small Android app for reading KDP sales, currently sideloaded. It replaces
Publisher Champ with a quiet daily log — one card per day, one row per title,
orders and KENP as colour-coded badges — and a Home dashboard that compares this
month's totals with last month's, plus a linear full-month projection.

- No account, no cloud, no telemetry. Everything lives in a local Room database.
- The only credential is Amazon's post-login **session cookie**, encrypted with a
  device-bound Android Keystore key. The password is only ever typed into
  Amazon's own page inside the app's WebView.
- Manual sync only, at most once an hour after a successful run (a sync also runs on
  open when due). Downloads happen only over an unmetered connection, so a sync never
  spends mobile data.
- No settings screen; the theme follows the system.
- Book covers come from Amazon's image CDN by ASIN. They download during sync and
  are read from disk afterwards, so they work offline and never spend mobile data.
  Each sync compares the CDN's `Last-Modified` with the cached file's timestamp and
  downloads only a missing or strictly newer cover.

## Build

Requirements: JDK 21 (with `javac`), Android SDK 37.

```sh
./gradlew :app:assembleDebug
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. Install it with:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Release build

```sh
./gradlew :app:assembleRelease
```

The signed APK is at `app/build/outputs/apk/release/app-release.apk`
(currently `0.0.1 (1)`); release artifacts are staged in the Nextcloud `Apps/`
folder as `LogophiliaEmbers-<version>.apk`. Release signing reads `keystore.properties` from the
repository root. The actual keystore and password file live outside the repo,
next to Hermes' (in `Documents/keystores/`):

- `embers-release.keystore`
- `embers-release-KEYSTORE-PASSWORD.txt`

`keystore.properties` is git-ignored and points at those files with an absolute
path. Back up the keystore and password together. Without them the release
build still assembles but is unsigned.

All user-facing copy lives in
`app/src/main/res/values/strings.xml`; edit it there rather than in Kotlin.

## First run

1. Tap **Connect KDP** and sign in on Amazon inside the app.
2. The first sync walks **backwards** from today in 90-day daily windows until a
   window has no data, then seeds the monthly history (about two minutes here;
   this account's data begins in August 2024).
3. Later syncs re-read the last week and can run once an hour. Sync now is disabled
   on mobile data; use an unmetered connection.

When the first sync finishes, Home shows the monthly tables (current and projected);
Logs shows the daily document.

The first tap on the tick before Amazon finishes signing in shows a short hint;
the capture also happens automatically when the reports page loads.

## Tests

```sh
./gradlew :app:testDebugUnitTest          # parser, sync planner, home maths, covers
./gradlew :app:connectedDebugAndroidTest  # ingestion grain split (needs a device)
```

Parser tests read the real workbooks in `app/src/test/resources/seed/` when they
are present and skip otherwise. Those files are git-ignored local fixtures. No
sales data ships in any build: the database starts empty and only sync fills it.

`connectedDebugAndroidTest` uninstalls the app after the run, which deletes its
local database. Back up any emulator data you want to keep before running it.

## Layout

- `data/auth` — encrypted cookie store
- `data/kdp` — report client and workbook parser
- `data/cover` — ASIN-derived cover downloads, cached on disk
- `data/net` — unmetered-connection gate for downloads
- `data/sync` — resumable backfill engine and date planner
- `data/db` — Room entities and DAOs
- `ui/home`, `ui/log`, `ui/login`, `ui/sync` — Compose screens
- `ui/components` — metric chips and number formatting
- `PLAN.md` — protocol notes, schema, palette and decisions

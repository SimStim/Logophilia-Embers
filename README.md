# Logophilia Embers

A small Android app for reading KDP sales, currently sideloaded. It replaces the
previous app with a quiet daily log — one card per day, one row per title,
orders and KENP as colour-coded badges — a Day card that compares today with the
two days before it, a Month dashboard that compares this month's totals with
last month's, plus a linear full-month projection, and an Ever view summing the
complete history.

- No account, no cloud, no telemetry. Everything lives in a local Room database.
- Settings are local too: the theme choices are ordered **System**, **Light**,
  **Dark**, **Phosphor P3**, **Phosphor P31**, **C=64** (Commodore 64), **ZX Spectrum**;
  Settings keeps System on its own line and pairs Light/Dark, Phosphor P3/P31
  and C=64/ZX Spectrum on shared rows. The app can open on Day, Month
  (Detail or Visual), Ever (Detail or Visual), or Log, with Month and Ever
  using inline Detail/Visual switches on the Startup card that remember the
  last Month/Ever sub-view even while the default view is Day or Log, and
  **Sync on app start** can optionally start a sync when the app opens or
  returns to the foreground if connected, unmetered and outside the cooldown
  (off by default). The theme defaults to the system and the startup view to
  Month (Detail). A sun/moon
  button in the top bar toggles directly between explicit light and dark (moon in
  light mode, sun in dark mode); System and the CRT themes are available only on
  the Settings page.
- Dark mode follows the website's cobalt palette: Rich Gold marks active and selected
  controls, Ultimate Gray marks muted text, and Douglas Fir remains the light theme's
  growth accent. Four retro CRT-style themes preserve their source palettes:
  **Phosphor P3** and **Phosphor P31** are built around the measured amber
  `#FFB000` and green `#33FF33` phosphors, with every role, chart shade and chip
  staying in that base hue (black/surface shades use the same hue darker,
  foregrounds use the base or lighter); **Commodore 64** uses the exact
  16-colour Pepto VIC-II palette arranged around the blue BASIC 2.0 start
  screen (light-blue border/background, blue cards, white/yellow/green ink);
  **ZX Spectrum** uses the exact 15 distinct PixelSynth colours (bright black
  is still black) as a light theme with pure black ink on white, light cards
  in the palette's normal white and bright Spectrum accents. The C64 and
  Spectrum themes use those codes with no shading or lightening. Cover images
  are reduced in memory to the nearest exact palette colour for those two
  themes and kept crisp and scanline-free, like an emulator on a modern
  display; the phosphor themes tint covers to their single hue at draw time
  with subtle scanlines. Cover files stay untouched; Light/Dark keep the
  original full-colour art.
- The Day card takes KENP pages and paid/free orders from the daily Log workbooks
  and daily royalties from one-day `marketplaceOverviewV2` snapshots, which
  include KENP. The Royalties row carries the day's converted total in the
  account's base currency on a full-width subtle tonal row shade with bold
  totals, with each native currency listed separately beneath
  it; a day whose report has not arrived reads `—`, and a small note names the
  base currency like the Month card. Month (Detail) and Ever (Detail) use the
  same full-width tonal shade behind their base-currency Royalties total rows. The three columns always end on today, not on the
  newest stored day. Tapping anywhere in one of the day columns (not just the
  header) selects that day and highlights its header; the card below then lists
  the books active on that selected day in the Log row layout: cover, title with
  best paid BSR, and order/KENP chips. Today is selected by default.
- The Ever tab has a Detail/Visual switch; Detail shows the all-time table summed
  from every stored day, with the semi-bold base-currency royalty Total and the
  native currencies beneath it. Visual has five reorderable cards, each with a
  compact caption above its covers: **Bestseller rank**, **Royalties (EUR)**
  (the account's base currency), **KENP**, **Top marketplaces** and **Royalty
  sources**. The three book carousels rank by best paid BSR (free BSR as
  secondary; paid on line one, free on line two, `-` when absent), all-time
  base-currency royalties (just the number under each cover), and lifetime KENP
  pages read descending (including zero for titles with no logged reads). The
  two pies are summed over the whole daily royalty history. Every card has a
  grabber and the order persists.
- The only credential is Amazon's post-login **session cookie**, encrypted with a
  device-bound Android Keystore key. The password is only ever typed into
  Amazon's own page inside the app's WebView. The full sign-in and session
  lifecycle is documented in `LOGIN.md`. Holding the top-bar wordmark/short name
  for five seconds opens a hidden **Reset app** confirmation: after confirmation
  it waits for any running sync to finish, then clears the database, archived
  downloads, covers, settings, session, WebView cookies/storage and the Keystore
  key, and opens a fresh app task. A normal tap on the wordmark still opens About.
  The Sync page's **Connect KDP**/Reconnect button has a hidden five-second hold
  for Play Store review: after a warning confirmation it replaces local data
  with the demonstration dataset downloaded from
  `https://logophilia.eu/files/embers-demo.bin` over an unmetered connection,
  adds three demonstration days ending today, rebuilds the summaries and
  fetches covers from Amazon's public image CDN. The warning says to fully reset
  before connecting a real KDP account; normal sync behavior is unchanged.
- Manual sync only by default; the control is rate-limited after a successful
  run (debug builds: 1 minute; release builds: 10 minutes). Nothing
  syncs on its own when the app opens or after sign-in unless **Sync on app
  start** is enabled in Settings, in which case foreground start/resume starts a
  sync when connected, unmetered and outside the cooldown. Screens no longer
  recompute live during a sync: when a sync writes new
  data, the Month and Ever summaries are calculated once at the end and the views
  receive one refresh trigger. Month and Ever read precomputed snapshots stored
  in the local database; Day and Log fetch their rows once on the same trigger
  (Month and Day also reload on screen resume for the date window). Dates are
  stored as real dates, so opening the app on a new day before syncing shows the
  system's "today" with missing values as zero or dashes. Downloads happen only over an unmetered connection, so a sync never
  spends mobile data. The top bar's sync control replaces the Sync tab: it only
  opens the Sync page on every tap, regardless of sync status or availability;
  starting a sync is the explicit Sync now button on that page. The icon is
  active ink when a run can start, grey when it cannot, and spins while a run is
  in flight. While a sync is running, pressing Back opens a
  confirmation explaining that exiting stops the run, that the next sync waits
  for the sync cooldown, and that saved offline data stays intact for the
  next sync cycles; "Exit app" closes the app, while "Return to app" or tapping
  outside dismisses the dialog. If the sync finishes while the dialog is open,
  its message changes to "Sync has finished" and it closes after three seconds if
  the user does nothing. The unconsolidated-data refresh is hidden behind a
  five-second hold on the Sync page's **Sync now** button (the same hidden
  gesture as the top-bar reset). After the red confirmation dialog (not
  recommended for daily use; at most once a day), it unmarks the open 65-day
  window plus one overlap day so the next sync re-downloads that range's daily
  workbooks, daily royalties, title estimates and monthly workbook rollup;
  existing rows stay visible until refreshed. The dialog explains that currency
  fluctuations, Amazon-side caching and similar edge cases can cause small
  differences from the KDP dashboard, and that after 65 days Amazon finalizes
  royalties and the data is settled anyway, so no action is required.
- Book covers come from Amazon's image CDN by ASIN. They download during sync and
  are read from disk afterwards, so they work offline and never spend mobile data.
  Existing covers are checked against the CDN at most once every 24 hours (a
  missing cover is still fetched on sync); a check compares the CDN's
  `Last-Modified` with the cached file's timestamp and downloads only a strictly
  newer cover. The last check time is stored separately, because an unchanged
  cover's local file timestamp is not rewritten. Tapping a cover enlarges it to
  the full window over the dimmed page; another tap closes it.
- The sync also reads Author Central's historical Sales Rank for every ASIN in the
  local catalogue, storing both the best paid and best free ranks. New ASINs ask
  for the full history once; later checks refresh a rolling 65-day window, widened
  back to the last successful check (with one day of overlap) after a longer gap,
  and the actual rank fetch runs at most once every 24 hours. A full reset clears the
  local database, so the next sync performs the full-history pass again. The Log view
  appends the best paid rank to the date's title as `#…` and tapping it shows the
  day that rank was reached; when Author Central has no paid history for that
  edition, nothing is appended. Ever Visual shows paid BSR on the first line and
  free BSR on the second; both lines are links that open one popover listing
  "Highest paid BSR on …" and "Highest free BSR on …" with the stored dates. The actual endpoints and payloads behind Author Central
  — including the title catalogue, bindings and the deferred series-metadata
  findings — are documented in `ARCHITECTURE.md` §2.10.
- Every Amazon source file is kept verbatim in the app's private files directory:
  the daily and monthly workbooks, plus the royalties-page JSON. A rebuilt database
  can replay them without downloading history again.
- Royalty figures are KDP's own estimates, as they are on the royalties page. They
  include an estimated KENP rate and are converted to the account's base currency;
  the Month Visual carousel ranks titles by the summed daily per-title
  base-currency values. The cards still show the native per-currency amounts,
  because those indicate regional performance. The sync fetches daily royalties
  first, one day at a time: today
  every sync, and the recent open days until each is consolidated. A day is
  marked consolidated only after a successful fetch once it is three days old, so
  late updates and time-zone differences have time to land; with that setting a
  fetch on 17 December consolidates 14 December and leaves 15 December open.
  Missing days are backfilled newest-first but never further back than 65 days
  (the same settlement cutoff), and each day settled after 65 days while its
  daily rows remain. The Log workbook days follow the same marker rule: today
  is always fetched, any recent unconsolidated day is fetched next, and a
  consolidated day is left alone until the 65-day settlement pass.
  Monthly marketplace totals are summed locally from those daily rows instead of
  being fetched as a monthly aggregate, and the Month Detail tables sum the daily
  activity and royalty rows directly. The current month's per-storefront title
  snapshots are refreshed after the daily pass for the Visual carousel, and its
  ranking sums the current month's daily `chart/tooltip/titles` values per title.
  Data older than the 65-day cutoff is settled with daily granularity: old days
  are fetched one at a time into the daily marketplace table, and old months get
  their daily per-title histogram. Older active months that never completed a
  monthly title-estimate fetch are caught up after the old daily settlement,
  so a long gap recovers the missing monthly native snapshots as well.
  A failed request is retried by the next sync rather than waiting for the daily refresh. KDP's royalty JSON is live, while the
  Orders/KENP workbook is cached per identical report request range, so very
  quick successive syncs can briefly show newer royalties than the Log/KENP rows.
  If an optional category fails while the rest of the sync succeeds, the Sync
  page still shows a calm "Sync complete" message, names the categories that
  could not be updated (daily royalties, monthly title estimates, sales ranks or
  book covers), and notes that they will be attempted again automatically with
  the next sync.

## Priorities

Battery use is a first-class constraint. Embers is meant to sit idle without network
or background work: every screen reads the local Room database, and network traffic
happens only during a manual sync or the opt-in foreground **Sync on app start**
run. Do not add
polling, periodic wake-ups, background workers, long-lived connections, or a
foreground service. For comparison, the previous app was observed draining roughly
35–40% more battery overnight than the next-highest app; Embers must stay far below
that.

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

Build both signed release artifacts from the same codebase and signing config
(no flavors or functional difference between them):

```sh
./gradlew :app:assembleRelease
./gradlew :app:bundleRelease
```

- Signed APK: `app/build/outputs/apk/release/app-release.apk`
- Signed AAB for Google Play: `app/build/outputs/bundle/release/app-release.aab`
- Current version: `0.1.0 (11)`.

The APK/AAB contain no native code. Compose transitively brings
`androidx.graphics:graphics-path:1.1.0`, whose AAR includes the upstream
stripped `libandroidx.graphics.path.so` for API < 34 path iteration. Embers
never calls `Path.iterator()` (or `PathEasing`/`PathHitTester`/`PathSvg`), so
`app/build.gradle.kts` excludes that native payload from packaging; the Play
Console's advisory missing-debug-symbols warning is therefore gone. The Kotlin
classes remain, so the platform API 34+ path iterator is still available. If a
future feature calls path iteration on API 29–33, the dependency or native
payload must be restored (or a pure-Kotlin approximation added). See
`play-store/debug symbols warning.md` for the investigation. The libraries pass
the 16 KB zipalign check (`zipalign -c -P 16 -v 4`).

Stage both in the Nextcloud `Apps/` folder as
`LogophiliaEmbers-<version>.apk` and `LogophiliaEmbers-<version>.aab`. Play
requires the AAB for new apps and updates; `versionCode` must increase every
release. Play App Signing may re-sign the installed Play app with Google's app
signing key; if that certificate differs from the local release keystore,
moving between the sideloaded APK and Play requires an uninstall and reinstall
(local app data is lost). Release signing reads `keystore.properties` from the
repository root. The actual keystore and password file live outside the repo,
next to Hermes' (in `Documents/keystores/`):

- `embers-release.keystore`
- `embers-release-KEYSTORE-PASSWORD.txt`

`keystore.properties` is git-ignored and points at those files with an absolute
path. Back up the keystore and password together. Without them the release
builds still assemble but are unsigned.

All user-facing copy lives in
`app/src/main/res/values/strings.xml`; edit it there rather than in Kotlin.

## Local emulator

Use the **Android 10** system image for development: Embers has `minSdk 29`
(Android 10), aligned with Hermes. The Android 36 AVD remains available for
extra compatibility checks; the Android 37 image crashes on this machine.

- AVD: `medium_phone_29` (API 29, `google_apis`, x86_64)
  - System image: `system-images;android-29;google_apis;x86_64`
- Start it **in GUI mode** (do not add `-no-window`) and leave it running between
  sessions so the app and its database stay in place. Start it **detached** so it
  is not tied to the terminal or tool timeout that launched it and stays running
  until manual shutdown:

  ```sh
  nohup setsid ~/Android/Sdk/emulator/emulator -avd medium_phone_29 -gpu auto \
    >/tmp/opencode/emulator-gui.log 2>&1 < /dev/null &
  ```

  A plain foreground start (or a background job owned by a command with a
  timeout) is killed when that timeout expires. Confirm it is still running with
  `pgrep -af qemu-system-x86_64` and `~/Android/Sdk/platform-tools/adb devices`.
  Shut it down manually by closing the emulator window or running
  `~/Android/Sdk/platform-tools/adb -s emulator-5554 emu kill`.

- `adb` is at `~/Android/Sdk/platform-tools/adb`; the emulator is usually
  `emulator-5554`.
- The app is already installed there with local test data: `medium_phone_29` was
  seeded from the local sales database, archives, covers and settings of the old
  `medium_phone_36` AVD. The old WebView profile was not copied, and the
  Keystore-bound Amazon session cannot decrypt on the new AVD, so the first
  **Connect KDP** there is expected; the sales data is intact. `medium_phone_36`
  keeps its original data and is stopped.
- Do not wipe or uninstall the app unless you have backed up what you need;
  `connectedDebugAndroidTest` uninstalls the app and deletes its database (see
  Tests).
- If the emulator is not running, start it before installing a new build. Install
  with `adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk`.

## Project conventions

- **Read `AGENTS.md` first.** It is the short orientation for every session and
  states the authority order: the current user instruction, then the code and
  tests (ground truth for current behaviour), then these documents.
- Do **not** change `versionCode` or `versionName` except on direct instruction,
  when a release is being wrapped up and cut. Ordinary changes keep the current
  version.

## First run

1. Tap **Connect KDP** and sign in on Amazon inside the app.
2. The first sync walks **backwards** from today in 90-day daily windows and stops
   at the **first empty 90-day window** — one empty window, not a count of empty
   months; it can span up to three calendar months. It then seeds the monthly
   history (about two minutes here; this account's data begins in August 2024).
   A publication gap longer than 90 days before the first sale would end the walk
   early.
3. Later syncs always fetch today and any recent day not yet consolidated
   (a day is consolidated by a successful fetch once it is three days old, back
   to the 65-day settlement cutoff), then re-fetch each day once when it is 65
   days old. Sync now is disabled on mobile data; use an unmetered connection.

When the first sync finishes, Month opens in **Detail** with the monthly tables
(current and projected). The **Royalties** row leads with the month's total in the
account's base currency — KDP's own converted figure, orders plus KENP — and then
lists the native per-currency amounts below it. Its **Visual** side starts with
**Overview**, showing the current month's converted Royalties (base currency in
parentheses), total paid+free Orders and KENP pages as three large right-aligned
EB Garamond numbers beneath small section labels; the widest is fitted to 75%
of the card width and the same size is used for all three. Next is
**Royalties**, a rolling 30-day chart of the daily converted base-currency
royalty total computed from the existing daily snapshots (the y-axis is
labelled with the account's base currency in lowercase; tapping or swiping a
day lists that day's native local-currency amounts in the popover). Below it is a carousel
of this month's titles, ranked by KDP's base-currency estimate (orders plus KENP).
The native per-currency amounts under each cover are in alphabetical currency order, display-only, and do not affect the
order; they are the royalties page's own storefront totals, including KENP, so a
KENP-only title still shows the dollars and pounds it earned. Below the carousel
is **Book trends**, three normalised 30-day lines for Kindle+ pages, paid orders
and free orders, filled translucently so overlaps stay readable. Tap or swipe
across the chart to read a day's exact values in a small popover. Below that are
two pies: **Top marketplaces**, the same month's royalty estimates by region,
and **Royalty sources**, splitting them into Kindle+ reads and order sales, both
summed directly from the daily marketplace snapshots, each with percentages and
labels in the legend. Top marketplaces bundles slices below 1% into one final
legend entry listing the included countries. If KDP has not sent this month's
royalty estimate yet, the pies stay hidden and a line under the view toggle says
so; the next sync asks again rather than showing an invented zero. A grabber at
the top-right of every
card lets you drag it into a new order, which is remembered across launches.
Log shows the daily document; the compact "How entries read" line above it opens
a popover explaining the badges, and tapping an orders or KENP badge expands it
into paid orders, free orders and KENP reads; tapping anywhere else or the
popover itself puts it away. The gear opens Settings, where the theme and the
startup view can be changed.

The first tap on the tick before Amazon finishes signing in shows a short hint;
the capture also happens automatically when the reports page loads.

## Tests

```sh
./gradlew :app:testDebugUnitTest          # parsers, sync planner, home maths, covers
./gradlew :app:connectedDebugAndroidTest  # ingestion grain split (needs a device)
```

Parser tests read the real workbooks in `app/src/test/resources/seed/` when they
are present and skip otherwise. Those files are git-ignored local fixtures. No
sales data ships in any build: the database starts empty and only sync fills it.

`connectedDebugAndroidTest` uninstalls the app after the run, which deletes its
local database. Back up any emulator data you want to keep before running it.

## Layout

- `data/auth` — encrypted cookie store
- `data/kdp` — report client, workbook/royalty parsers, and the source-file archive
- `data/cover` — ASIN-derived cover downloads, cached on disk
- `data/net` — unmetered-connection gate for downloads
- `data/settings` — local theme, startup-view and automatic-sync preferences
- `data/sync` — resumable backfill engine and date planner
- `data/db` — Room entities and DAOs
- `ui/day`, `ui/ever`, `ui/home`, `ui/log`, `ui/login`, `ui/settings`, `ui/sync` — Compose screens
- `ui/components` — metric chips, number formatting, and the reusable
  `BinarySwitch` used for left/right view choices
- `LOGIN.md` — the full Amazon sign-in and session lifecycle: hosts, cookies,
  capture, post-capture validation, encryption, rotation, expiry, redirect
  scoping, security and live evidence
- `ARCHITECTURE.md` — protocol notes, schema, palette and decisions

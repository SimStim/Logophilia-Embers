# Logophilia Embers — build plan

A small Android app that replaces Publisher Champ for reading KDP sales data.
No accounts, no cloud, no telemetry. Local data only, with each publisher's own
KDP session; the app ships no personal or sales data.

Status: **milestones 1–5 largely complete; 6 (retries) open; release signing in
place.** Version is `0.0.1 (1)`. The full history was live-verified on
2026-12-14; the first sync now walks backwards for general distribution.

---

## 1. Scope

### In scope (milestone 1)

- Sign in to KDP Reports in an in-app WebView; never see or store the Amazon password.
- Capture the resulting Amazon session cookies and keep them encrypted on-device.
- Download KDP report workbooks directly (no browser automation at runtime).
- Parse and store **all** data locally: daily activity, monthly activity, royalties,
  per-title/marketplace detail, and the monthly summary.
- Show one screen: a newest-first daily log of orders and KENP pages per title.

### Explicitly out of scope (for now)

- Royalty dashboards, charts, comparisons, forecasts.
- Publishing data from other retailers.
- Notifications, background sync, widgets.
- Any server, account, telemetry, or analytics.
- Play Store distribution **for now** (release signing and the business account are
  not in place; the backfill and packaging already assume other publishers).

### Non-goals that are actually design constraints

- **Never** store the Amazon password. Only the post-login cookies.
- **Never** show a missing day as an error. KDP sheets are sparse; absent = zero.
- **Never** sum royalties across currencies.
- **Never** use local time to decide what "day" a row belongs to. Trust the dates
  printed in the workbook (KDP uses Pacific time).
- **Never** store deltas. Store absolute daily values and upsert when KDP revises them.
- **Never** commit sales data, session cookies, keystores, or HAR files.

---

## 2. Verified KDP protocol

All of this was confirmed against the live account on 2026-12-14, using a throwaway
Chromium profile. Every step below was then repeated with a plain HTTP client and a
single `Cookie` header, so it does not depend on a browser at runtime.

### 2.1 Sign-in

WebView opens:

```
https://kdpreports.amazon.com/reports/orders
```

which redirects through `www.amazon.com/ap/signin` (and possibly `/ax/claim`) and lands
on `https://kdpreports.amazon.com/reports/...` when the session is valid. The app treats
"URL host is `kdpreports.amazon.com`, path starts with `/reports`, and we have a non-empty
cookie for that host" as signed in.

### 2.2 Request a report

```
POST https://kdpreports.amazon.com/download/report/orders/en_US/ordersReport.xslx
Content-Type: application/json
Accept: application/json, text/plain, */*
Cookie: <captured Amazon cookies>
```

Body:

```json
{
  "reportStartDate": "2026-12-01T00:00:00Z",
  "reportEndDate": "2026-12-13T23:59:59Z",
  "reportGranularity": "DAY",
  "reportType": "sales",
  "authors": null,
  "asins": null,
  "formats": null,
  "marketplaces": null,
  "pricing": null,
  "distribution": null
}
```

Response (HTTP 200):

```json
{
  "requested": "Mon Dec 14 03:29:42 UTC 2026",
  "available": false,
  "url": "https://kars-generated-reports-prod-...s3.amazonaws.com/KDP_Orders-<uuid>.xlsx?X-Amz-...",
  "status": "COMPLETED"
}
```

### 2.3 Async generation

A cold range returns:

```json
{ "available": false, "status": "SCHEDULED" }
```

Poll by **re-posting the identical body** every ~5 s until `url` is present (observed
~20 s for a fresh 90-day range). `status` values seen: `COMPLETED`, `SCHEDULED`, `ERROR`.
**`available` is always `false` and is not a signal** — presence of `url` is.

- HTTP 400 / `status: "ERROR"` means the request is invalid (see limits below).
- Give up after ~4 minutes and surface a retry.

### 2.4 Download the workbook

`GET` the pre-signed `url` **with no cookies and no extra headers**. It is signed for
`host` only and expires after 48 h (`X-Amz-Expires=172800`). S3 deletes the object after
roughly 3 days, so download immediately after the URL appears.

Redirect handling: OkHttp may follow from `kdpreports.amazon.com`; the cookie jar must be
**host-scoped** so Amazon cookies are never sent to `*.s3.amazonaws.com`.

### 2.5 The one weird trick

The `orders` and `kenpRead` endpoints return the **same 10-sheet workbook**. Verified two
ways:

- The lifetime `Orders` and `KENP Read` exports are byte-identical except
  `docProps/core.xml` (the generation timestamp).
- A `reportType: "sales"` API download of "this month" is byte-identical to the seed
  `KDP_Orders` file across **all 18 ZIP parts**, and identical to the seed `KDP_KENP_Read`
  file except `core.xml`.

So the app makes **one request per window**, not two. The workbook always contains the
`KENP` sheet even when requested via the `orders` endpoint.

### 2.6 Limits

| Granularity | Max span | Notes |
|---|---|---|
| `DAY`   | **90 days inclusive** | 91 days → HTTP 400 / `ERROR`. |
| `MONTH` | at least 2.5 years   | Tested 2024-01-01 → now; 36 monthly rows. |

- Daily data exists far beyond 90 days: a `DAY` request for 2025-01-15 → 2025-04-14
  returned real daily rows. So daily history is reconstructable window by window.
- A `MONTH` request from **2024-01-01** returns 36 Summary rows: January–July 2024 are
  present but **zero**, and the first month with any activity is **2024-08**.
- This account's data begins in **August 2024**. The app does not hard-code that date:
  the first sync walks backwards from today and stops at the first 90-day window with
  no activity, which is how it must work for other publishers with unknown start dates.
- Report generation is per-account; don't hammer it. Pace requests and retry with backoff.

### 2.7 Workbook shape (Apache POI output)

XLSX = ZIP of XML. 10 sheets, fixed names:

1. `Report Definitions`
2. `Summary` — one row per month
3. `Combined Sales`
4. `eBook Royalty`
5. `Paperback Royalty`
6. `Hardcover Royalty`
7. `Audiobook Retail Royalty`
8. `Orders Processed`
9. `eBook Orders Placed`
10. `KENP`

Parsing facts:

- `xl/sharedStrings.xml` is empty; all text is inline strings (`<is><t>`).
- Dates are plain text (`YYYY-MM` or `YYYY-MM-DD`), not Excel serials.
- `numFmts count=0`.
- Read columns **by header text**, never by position.
- Some numeric cells contain the text `N/A` (e.g. `KOLL Borrows`, audiobook ASIN).
- `Summary` reconciles exactly with the detail sheets — use it as a checksum.

**Grain follows the request, not the string shape.** In a `MONTH` report:

- `Orders Processed.Date` and `eBook Royalty.Royalty Date` are `YYYY-MM`.
- **`KENP.Date` is the first of the month (`YYYY-MM-01`) but represents the whole month.**
  Never load a monthly KENP row into the daily table, or day 1 will be wildly wrong.
- In a `DAY` report every date is `YYYY-MM-DD` and is genuinely that day.

Grain detection for imported files: if any `Orders Processed.Date` matches `^\d{4}-\d{2}$`
→ monthly; if it matches `^\d{4}-\d{2}-\d{2}$` → daily. Fall back to the royalty sheets,
then to `Summary` row count.

**Canonical orders = `Orders Processed`** (`Paid Units` + `Free Units`). Ignore
`eBook Orders Placed` for the log; keep both if we ever want the distinction.

---

## 3. Data model

Room (SQLite), two grains. Every table is upsert-only; a re-sync replaces values for a
key rather than accumulating.

### 3.1 Dimensions

`title`

| column | type | notes |
|---|---|---|
| `asin` | TEXT PK | eBook ASIN, else audiobook ASIN |
| `title` | TEXT | latest seen |
| `author` | TEXT | |
| `updatedAt` | INTEGER | epoch ms |

`marketplace` — kept as plain text; no lookup table needed yet.

**Counting note.** One ASIN is one row in `title`; a book with two ASINs counts
twice. The live account currently has **28 distinct titles but 29 ASINs**, because
*Snow on a Summer Night* exists as both `B0G4XT5299` (Idoru Toei) and `B0H34QQ8L9`
(Eduard Pech), and both have activity. Publisher Champ's "28 books" and the app's
"29 titles" are therefore the same data counted by different keys, not a sync gap.
The Settings line currently reports the ASIN count.

### 3.2 Daily grain (used by the log view)

`activity_day`

| column | type | notes |
|---|---|---|
| `date` | TEXT | `YYYY-MM-DD` as printed |
| `asin` | TEXT | |
| `title` | TEXT | denormalised for fast display |
| `marketplace` | TEXT | |
| `paidUnits` | REAL | |
| `freeUnits` | REAL | |
| `pagesRead` | REAL | `Kindle+ Pages Read` |
| `pagesListened` | REAL | `Kindle+ Pages Listened` |
| **PK** | | `(date, asin, marketplace)` |

`royalty_day` (for future views; populated now so history is complete)

| column | type | notes |
|---|---|---|
| `date` | TEXT | |
| `asin` | TEXT | |
| `marketplace` | TEXT | |
| `royaltyType` | TEXT | `35%`, `70%` |
| `transactionType` | TEXT | `Standard`, `Free - Promotion`, … |
| `currency` | TEXT | one of 8 |
| `unitsSold` | REAL | |
| `unitsRefunded` | REAL | |
| `netUnits` | REAL | |
| `royalty` | REAL | **never summed across currencies** |
| **PK** | | `(date, asin, marketplace, royaltyType, transactionType, currency)` |

### 3.3 Monthly grain (seed / totals / revisions)

`activity_month` — same columns as `activity_day` but keyed on `YYYY-MM`.
`royalty_month` — same columns as `royalty_day` but keyed on `YYYY-MM`.

Keeping the grains separate is what prevents the monthly `KENP` "first of month" row from
colliding with a real day-1 row.

`summary_month` — one row per month, mirroring the `Summary` sheet:

| column | type |
|---|---|
| `month` | TEXT PK |
| `paidUnitsEbook`, `freeUnitsEbook` | REAL |
| `netUnitsPaperback`, `netUnitsHardcover`, `netUnitsAudiobook` | REAL |
| `kollBorrows` | REAL (nullable) |
| `kenp` | REAL |
| `royaltyJson` | TEXT — `{ "USD": 6.88, "GBP": 0.27, … }` |

Used for checksums and for a future "month at a glance" header.

### 3.4 Sync state

`sync_state` (single row)

| column | type | notes |
|---|---|---|
| `id` | INTEGER PK = 1 | |
| `lastSyncAt` | INTEGER | epoch ms; enforces the 1-hour minimum |
| `oldestDayFetched` | TEXT | `YYYY-MM-DD` or null |
| `newestDayFetched` | TEXT | `YYYY-MM-DD` or null |
| `backfillComplete` | INTEGER | 0/1 |
| `lastMonthlySyncAt` | INTEGER | |
| `sessionCookieCount` | INTEGER | diagnostics only |
| `schemaVersion` | INTEGER | |

---

## 4. Parsing rules

A single `KdpWorkbookParser` reads a `File`/`InputStream` and emits typed rows.

1. Open the ZIP; read `xl/workbook.xml` + `xl/_rels/workbook.xml.rels` to map sheet
   **name → worksheet XML path**. Do not assume `sheet1.xml`…`sheet10.xml` order.
2. Stream each sheet with `XmlPullParser` (platform, no Apache POI).
3. Build a column-letter → index map from the first non-empty row.
4. For every data row, map values by **cell reference** (`r="C7"`), because empty cells
   are omitted. A sequential parser will silently shift columns.
5. Decode: `t="inlineStr"` → concatenated `<t>` text; `t="s"` → shared-string lookup
   (defensive; currently unused); otherwise numeric `<v>`.
6. Trim; treat `""`, `N/A`, `-` as null.
7. Normalise ASINs; keep the raw title string.
8. Detect grain once per workbook (see §2.7) and route rows to the day or month tables.
9. Import is transactional per workbook. On any parse exception, roll back the whole file
   so a corrupt download cannot half-update the database.

Everything is idempotent: importing the same workbook twice changes nothing except
`updatedAt`.

---

## 5. Sync and backfill

Manual only. No scheduler, no background worker.

### 5.1 UI states

`NotSignedIn → Idle → Fetching(report N of M) → Downloading → Parsing → Done | Failed`

Show: last successful sync time, next eligible sync time, backfill progress
("June 2025 → now, 4 of 9 windows" when the total is known, or just the current
range during the first backwards walk), and a retry button on failure.

### 5.2 Eligibility

- Sync runs automatically **once per app open** iff:
  - a session is stored, and
  - either the backfill is unfinished or `now - lastSyncAt >= 1 hour`.
- While the cooldown runs, "Sync now" is **disabled** and the screen counts down:
  "Next sync available in MM:SS" (H:MM:SS if ever needed), updated once a second.
  The button re-enables when the countdown reaches zero, without a reload.
  A partial backfill may always resume.

### 5.3 A sync run

**Step A — day walk (backwards on the first sync, resumable).**

- A new user's first sale date is unknown, so the first sync starts with a 90-day
  window **ending today** and walks backwards.
- Each window is fetched, parsed, ingested, and its cursor persisted as
  `backfillNext = window.start - 1 day`. A killed process resumes at that cursor.
- The walk stops at the **first 90-day window with no detail rows** (orders, KENP
  or royalties). That window is older than the first sale; it adds no rows and
  does not move the stored bounds. `backfillComplete` flips there.
- `2007-01-01` is a safety stop only, so a malformed response can never loop
  forever.
- The log fills **newest-first**; the first window alone makes the current month
  usable. Measured on this account: 11 windows, about two minutes.
- Caveat: a publication gap longer than 90 days before the first sale would end
  the walk early. That is the accepted "until no data found" heuristic; it can be
  revisited if a real account ever hits it.

Once the backfill is complete, later syncs walk **forward** from
`min(newestDayFetched + 1 day, today - 7 days)`: a seven-day overlap picks up
Amazon's revisions and any gap longer than the overlap is filled window by window.
Both directions split at **90 days inclusive**, the API limit.

**Step B — monthly seed (once, then refreshed when older than a day).**

Runs after the day walk so it can use the discovered start rather than a
hard-coded floor. Backwards **12-month chunks** of the `MONTH` report, from today
to the month of the oldest active day, populate `activity_month`,
`royalty_month` and `summary_month`. Chunking keeps the request span bounded for
old accounts; a brand-new account asks for one month. The daily refresh re-reads
the previous month.

**Step C — ingest.**

Each workbook is parsed and merged on `Dispatchers.IO`. Orders and KENP share a
key and are combined into one `activity_day` row (absolute values, upsert), so
re-syncing a window is idempotent.

A DAY workbook's `Summary` sheet is scoped to the requested range: its edge
months are partial (e.g. 1–17 October). Only the MONTH report writes
`summary_month`; the day walk would otherwise replace whole-month totals with
fragments. This is guarded by an instrumented test.

### 5.4 Pacing and retries

- Poll every 5 s for `SCHEDULED`, up to 72 polls (~6 minutes).
- A missing network or malformed response fails the run without touching stored
  rows; the next run resumes from the last saved cursor.
- Deferred hardening: inter-window pause, exponential backoff on 5xx, automatic
  retry.

### 5.5 Checksums

Comparing parsed detail to `Summary` catches grain mistakes immediately:

- `sum(activity_day.units)` for a month == `summary_month.paidUnitsEbook + freeUnitsEbook`
  (plus paperback/hardcover/audiobook where present).
- `sum(activity_day.pagesRead)` for a month == `summary_month.kenp`.

These are enforced in `KdpWorkbookParserTest` against real workbooks (including a
full 90-day window). Runtime diagnostics are deferred; the parser already fails
closed on a missing sheet or unrecognised grain.

Known-good seed values for tests:

| Month | KENP | Net units |
|---|---|---|
| 2026-12 | 1441 | 48 (10 paid + 38 free) |
| 2025-12 | 6775 | 99 |

Seed dataset shape: 28 titles / 29 ASINs, 12 marketplaces (8 currencies), 0 refunds;
transaction types `Standard`, `Free - Promotion`, `Kindle Countdown Deals`, `Pre Order`;
royalty types `35%`, `70%`.

---

## 6. Login and cookies

### 6.1 WebView

- Compose `LoginScreen` hosting a `WebView`, opened from Settings or the empty log.
- `javaScriptEnabled`, `domStorageEnabled` on; file and content access off; mixed
  content never allowed; popups disabled.
- No password/form autofill touching: the app never reads the fields.
- A `WebViewClient` watches for the post-login URL and captures
  `CookieManager.getInstance().getCookie("https://kdpreports.amazon.com")`, which
  includes the parent-domain `.amazon.com` cookies.
- Detection is the same check the desktop Chrome probes used: the page has landed on
  `/reports` **and** the cookie string contains `at-main=` or `sess-at-main=` plus
  `session-id=`. The app reads the WebView's own cookie jar, so there is deliberately
  no "paste cookies" screen: a bearer session in the clipboard would add a leak path
  for no benefit.
- If the page lands on `/reports` with a usable cookie, capture and close. The top-bar
  tick is a manual fallback; tapping it before sign-in shows a short hint.
- The WebView is destroyed when the screen leaves composition. Cookies are left in
  place so a later connect is instant; sign-out clears them.

### 6.2 Storage

- Cookies are sensitive bearer credentials: an AES-GCM blob (random IV) in private
  `SharedPreferences`, encrypted with a device-bound Android Keystore key.
  `security-crypto` is not used.
- No password, no username, no email is ever read or stored.
- "Sign out" wipes the cookie blob and clears WebView cookies; local log data stays.

### 6.3 HTTP client

- OkHttp. The captured cookie string is sent as a raw `Cookie` header **only** on the
  report POST; there is no global interceptor and no shared jar.
- The presigned S3 GET is built as a separate request with no headers, so the session
  can never leak there.
- Redirects allowed; timeouts 30 s connect / 60 s read / 30 s write.
- Verified with a plain HTTP client: no browser UA or special headers are required.

### 6.4 Expiry

- A 200 that is HTML instead of JSON (Amazon's sign-in page) means signed out.
- The session is cleared and the UI asks to reconnect; the last-good data stays.

---

## 7. UI / UX

### 7.1 Navigation

Three bottom-bar destinations, mirroring Hermes:

- **Home** (default) — the dashboard (placeholder for now; contents to be designed).
- **Logs** — the daily document.
- **Sync** — connection state, sync now, disconnect, and local-data summary.

About lives in a modal opened by tapping the wordmark/name in the top bar.

### 7.2 The Log screen (milestone deliverable)

- Top bar: "Logophilia Embers" (the long name, since the logo does not fit there) and
  the tagline; tapping it opens About.
- Each tab is titled by its own bottom-bar label, so the page body has no repeated
  heading: content starts directly under the top bar.
- A **month pager**: the selected month is centred, with **Oldest** flush left and
  **Newest** flush right, both aligned to the day cards' edges rather than the screen
  edge. One chevron sits just inside each edge label, so the month in the middle
  stays uncluttered. Tapping the month opens a year selector plus a 3×4 month grid
  for direct jumps; the edge labels jump to the first and last stored month, and
  months with no activity are disabled in the grid. This replaces the old
  horizontal chip row, which needed a lot of swiping and would not scale to accounts
  with years of history.
- **Continuous history**: reaching the bottom of the list appends the next older month
  in place, and repeats until the first stored month. A small spinner marks the
  boundary; the pager stays anchored to the month that was selected, and **Newest**
  (enabled once older months are loaded) returns to the top.
- A scrolling **document**: one section per day, **newest first**.
  - Sticky date header, e.g. `Friday 13 December` + a small `2026` / weekday.
  - Under it, one row per title that had activity that day.
  - Row: title (2 lines max, ellipsis), then badges.
  - **Orders badge**: copper chip, dark ink text, paid+free units: `4+0`.
  - **KENP badge**: cobalt chip, white text, pages only: `327`.
  - If a title had both, show both chips side by side.
  - Row value aligned right in a tabular-figure font (or `FontFeatureSetting("tnum")`).
  - Titles sorted by combined activity desc, then alphabetically.
- Days with no activity are simply absent (never a "no data" error row).
- Empty state (no data yet): a single card explaining "Sign in to KDP and sync".
- Pull-to-refresh triggers the same eligibility check.
- One screen, no charts, no totals clutter. A subtle footer: "Updated 14:05 · next sync
  after 15:05".

Typography is deliberately large: day header 24–28 sp, body (book titles, status lines,
paragraphs) 18 sp, badge 14–15 sp, minimum touch target 48 dp.

### 7.3 Sync sheet

- The connection status ("Connected" / "Not connected") is a heading in Comfortaa;
  the supporting line stays body copy.
- Progress: "Generating report 2 of 5…", "Downloading…", "Reading 1,441 pages of data…".
- Honest copy about what is happening; cancellable between windows.
- On failure: plain-language cause (session expired / Amazon busy / bad range) + Retry.

---

## 8. Design system

Brand-derived, not a copy of the website. Both light and dark themes. Contrast checked
numerically against WCAG 2.1.

### 8.1 Palette

Use Material 3 **colour roles** everywhere (no raw hex in composables), so light/dark
switch automatically and components stay semantically correct. Roles are derived from the
brand palette but adjusted to pass WCAG AA. Verified ratios in the last column.

| M3 role | Light | Dark | Checked |
|---|---|---|---|
| `primary` | Deep PMS265 `#6F43A8` | Light PMS265 `#C3ABE6` | on background **5.50** / **4.85** |
| `onPrimary` | `#FFFFFF` | `#2A0A4A` | on primary **6.90** / **8.29** |
| `primaryContainer` | `#E9DDFF` | `#4B2A73` | |
| `onPrimaryContainer` | `#2A0A4A` | `#E9DDFF` | **13.10** / **8.65** |
| `secondary` (KENP) | Cobalt `#416392` | Light cobalt `#9DBBE4` | on background **4.89** / **5.02** |
| `onSecondary` | `#FFFFFF` | `#0B2440` | on secondary **6.13** |
| `secondaryContainer` | `#D7E3F7` | `#1F3C5C` | |
| `onSecondaryContainer` | `#0B2440` | `#D7E3F7` | **12.10** / **8.72** |
| `tertiary` (orders text) | Deep copper `#7A4A2E` | Light copper `#E0B49B` | on background **5.88** / **5.26** |
| `onTertiary` | `#FFFFFF` | `#3A1B0C` | **7.38** / **8.32** |
| `tertiaryContainer` | `#F6D9C8` | `#4A2A1A` | |
| `onTertiaryContainer` | `#2E1406` | `#F6D9C8` | **12.86** |
| `error` | Deep rhodamine `#A81F5E` | `#FFB1CE` | on background **5.54** / **5.86** |
| `onError` | `#FFFFFF` | `#4A0025` | **6.95** / **9.43** |
| `background` | Pearled Ivory `#F0E4D2` | Douglas Fir `#36482E` | |
| `onBackground` | Ink `#1C1B1F` | Ivory `#F0E4D2` | **13.65** / **7.88** |
| `surface` | `#FAF4EA` | `#2C3B26` | |
| `onSurface` | `#1C1B1F` | `#F0E4D2` | **15.66** / **9.50** |
| `surfaceVariant` | `#E7DCCB` | `#465841` | |
| `onSurfaceVariant` | `#5F5A53` | `#C9C5BD` | **6.24** / **6.93** |
| `outline` | `#8A8075` | `#9A948A` | 3.54 / 3.29 (UI only) |
| `outlineVariant` | `#D6C8B4` | `#5A6B54` | |

Metric chips encode data, so they keep fixed colours in both themes rather than swapping
roles:

- **KENP chip** — fill `secondary` (`#416392`), text `#FFFFFF` (**6.13**). In dark mode
  the chip is low-contrast against the background, so add a 1 dp `secondary`-tinted border
  or use `secondaryContainer` with `onSecondaryContainer` for the chip.
- **Orders chip** — fill Orders Copper `#C47E5A`, text `#24211C` (**4.95**). This is a
  custom token, not `tertiary` (which is the darker text colour).
- **Free-units marker** — Rich Gold `#C8B273` fill with `#24211C` text (**7.69**), used
  only when a title has free units and we need to distinguish them.

Rules that fall out of the numbers:

- Brand PMS265 `#9063CD` stays a **fill** (logo/hero/large heading). White on it is 4.33,
  so never small text.
- `tertiary` is the dark copper for **text**; `#C47E5A` is the chip fill. Don't swap them.
- `#E44C9A` (bright rhodamine) is a dark-theme accent only and never carries small text.
- Gold is a fill, never text on ivory (1.66).

Material 3 component conventions to follow throughout:

- Standard M3 top app bar, filled/tonal buttons, `FilterChip`-style chips, `ListItem`-like
  rows, `ModalBottomSheet` for sync, `FloatingActionButton` only if it earns its place.
- Dynamic colour **off** (keep the brand identity), `dynamicColor = false`.
- Use `MaterialTheme.colorScheme` and `MaterialTheme.typography`; no hard-coded colours
  or font sizes outside the theme.
- Respect `WindowInsets`, predictive-back where available, and system dark mode.

### 8.2 Shape and feel

- 12 dp card radius, 999 dp chips, 1 dp hairline dividers.
- Generous vertical rhythm (16–24 dp between day sections).
- No shadows in dark mode; use surface tint + divider instead.
- Badges are small but high-contrast, colour-coded by metric, never by title.
- Motion: simple fade/slide for day sections; no bouncing.

### 8.3 Type

- Brand fonts, shared with Hermes: **Comfortaa** for headings and navigational labels,
  **EB Garamond** for body copy. Both are bundled as variable fonts (OFL, licences in
  `app/src/main/assets/licenses/`), so sideloaded builds do not depend on the device.
- Body copy has one size: **18 sp / 26 sp line**. Book titles, status lines, paragraphs
  and notes all use it; no mixing of body sizes.
- The small label tier (11–14 sp) is reserved for navigation and decoration: the
  Oldest/Newest jumps, weekday, chips, section labels and the privacy footnote.
- Headings: display 32 sp, day header 24 sp, screen title 22 sp.
- Numeric values use tabular figures.

---

## 9. Architecture

```
app/
  data/
    db/            Room entities, DAOs, migrations
    kdp/           KdpClient (OkHttp), KdpReportApi, CookieStore
    xlsx/          KdpWorkbookParser, SheetReader, ColumnMap
    sync/          SyncEngine, BackfillPlanner, ChecksumVerifier
    repo/          ActivityRepository, SyncStateRepository
  ui/
    theme/         Color, Type, Theme (light/dark)
    home/          HomeScreen (dashboard placeholder)
    log/           LogScreen, LogViewModel, DaySection, ActivityRow
    login/         LoginScreen (WebView), LoginViewModel
    sync/          SyncScreen, SyncViewModel, SyncScreenViewModel
    AboutDialog.kt
    EmbersApp.kt
  MainActivity.kt
```

Stack:

- Kotlin, Jetpack Compose (Material 3), single activity.
- Room for persistence; KSP for the compiler.
- OkHttp for HTTP; no Retrofit needed (two endpoints).
- Kotlin coroutines + `StateFlow`; no DI framework — a small manual container.
- DataStore (or a single SharedPreferences) for non-secret settings.
- Cookie blob encrypted with AES-GCM using a device-bound Android Keystore key.
- `minSdk 33` (the older backup phone is Android 13), `targetSdk` current.
- Version catalog (`gradle/libs.versions.toml`); Gradle wrapper pinned.
- Package `eu.logophilia.embers`.

The parser and sync engine are pure Kotlin/JVM wherever possible so they can be unit
tested without an emulator.

---

## 10. Testing

### 10.1 Tests

JVM:

- `KdpWorkbookParserTest` — real captured workbooks: grain detection, totals,
  KENP `-01` normalisation, no placeholder values, plus a full 90-day DAY window.
  Reads `app/src/test/resources/seed/` and skips when it is absent.
- `SyncPlannerTest` — 90-day forward windows, 90-vs-91 edge, single day,
  backwards windows clamped at the 2007 safety stop, incremental overlap and
  long-gap resume.

Instrumented (in-memory Room):

- `ReportIngestorTest` — a DAY workbook must never write `summary_month` (its
  Summary sheet is range-scoped and would store a partial month); a MONTH
  workbook must. Run with `connectedDebugAndroidTest`.

Planned:
- Synthetic XLSX fixtures (no real sales data) for parser edge cases.
- More ingestion merge cases (orders + KENP into one activity row).

### 10.2 Local-only workbook fixtures (not committed)

`app/src/test/resources/seed/` holds copies of the real exports and is git-ignored;
those files are never packaged in any APK. When present, the parser test asserts:

- 2026-12 KENP == 1441; units == 48 (10 paid + 38 free).
- 2025-12 KENP == 6775; net units == 99.
- 12 marketplaces, 8 currencies, 0 refunds, 28 titles / 29 ASINs.
- Lifetime `Orders` and `KENP Read` workbooks differ only in `docProps/core.xml`.

Delete the folder and the tests skip, so CI/other machines are clean. The old
top-level `seed/` folder and the debug `SeedData` import were removed: live sync
is the only data path, and no build variant seeds the database.

### 10.3 Manual acceptance for milestone 1

1. Fresh install → login screen → sign in with 2FA → cookie captured, password not
   stored anywhere.
2. First sync walks backwards from today until a window has no data (this account:
   2 Aug 2024); progress is visible; app survives process death and resumes.
3. Log shows today's (and prior days') titles with the right badges and values.
4. Compare 3 random days against the KDP website; values match.
5. Airplane mode → sync fails gracefully; existing data still visible.
6. Wait <1 h → Sync now is disabled and a live countdown shows time remaining;
   wait ≥1 h → the button enables and the sync runs.
7. Sign out → cookie wiped, WebView cookies cleared, data retained.
8. Month pager: Oldest/Newest jump to the ends, arrows step one month, the label
   opens the year/month grid, and months without data are disabled.
9. Scroll to the bottom of the log: the previous month appends, again at each new
   bottom, until 2 Aug 2024; Newest then returns to the top of December 2026.
10. App opens on Home; About shows the wordmark with **Embers** beneath it.

Verified on the emulator on 2026-12-14: items 2–4 and 6–7, except process-death
resume (the live run used a real captured session imported for testing; the WebView
sign-in page itself was exercised up to Amazon's credential prompt).

---

## 11. Milestones

| # | Deliverable | Done when | State |
|---|---|---|---|
| 1 | Project skeleton + theme + empty Log screen | Builds and runs on both phones | ✅ builds and runs on the emulator |
| 2 | XLSX parser + Room schema + import from file picker | Seed files import; checksums pass | ✅ parser/schema verified; picker and debug seed import were removed, live sync is the only data path |
| 3 | WebView login + cookie storage + `KdpClient` | Live report downloads; S3 fetch works | ✅ live-verified 2026-12-14 (report POST, poll, S3 workbook); WebView sign-in tested to Amazon's credential prompt |
| 4 | Sync engine + backfill + progress UI | Backwards walk finds the first sale on any account; full history here | ✅ live-verified: 11 windows, 614 days, 2 Aug 2024 – 13 Dec 2026; backwards walk re-verified by tests (session expired before a live rerun) |
| 5 | Polished Log view | Matches design; large type; both themes | ◐ day cards, chips, month pager, both themes done; pull-to-refresh pending |
| 6 | Hardening | Retries, expiry, empty states, sign-out, release APK | ◐ expiry, sign-out, empty/error states and signed release APK done; retries pending |
| 7 | Distribution readiness | Sideloadable signed release; no personal data in the package; works for unknown start dates | ◐ no seed in any build ✓, backwards backfill ✓, release signing ✓; Play/business account pending |

---

## 12. Decisions

1. **Stack** — **Kotlin + Jetpack Compose + Room**, following **Material 3**
   guidelines for components, colour roles, type scale, insets and motion.
   Android-only; the WebView/cookie integration is native.
2. **"Orders" meaning** — show **paid + free units** separately as `x+y`, which
   matches KDP's canonical Orders Processed total when added. (Dec 2026 = 48:
   10 paid + 38 free.) The chip is number-only; colour identifies the metric.
3. **Initial backfill** — walk **backwards from today in 90-day windows until a
   window has no data**, because a new user's first sale date is unknown (this
   account's data starts 2024-08). Resumable cursor; safety stop at 2007-01-01.
   If the app is ever offered to other publishers, no personal data ships in the
   package: release builds contain no seed sales data.
4. **Day labels** — trust the workbook date and render it as-is (no timezone
   conversion). Weekday is computed from the printed date at noon UTC to avoid off-by-one.
5. **Repo/package** — `eu.logophilia.embers`, app name **Logophilia Embers**.
6. **Dynamic colour** — off. The brand palette is the identity; M3 roles are derived
   from it, not from the wallpaper.
7. **Distribution** — the app may later be offered to other publishers, so nothing
   personal ships in the package: no seed data in any build, sync is the only data
   path, and the backfill discovers each account's own start date. Release signing
   and the Play/business account are external steps, not code.
8. **Book counts** — internal identity is the **ASIN**, because orders and KENP are
   reported per ASIN. One book with two ASINs counts twice: this account has 28
   distinct titles / 29 ASINs. The Settings line reports the ASIN count.
9. **App names** — `Logophilia Embers` is the long name for prose, the launcher
   label, and the top bar (where the logo does not fit). `Embers` is the short name
   used next to the Logophilia wordmark, e.g. the About dialog. The rule: short name
   beside the logo; long name when naming the app without it.

---

## 13. Security and privacy checklist

- [ ] No Amazon password ever read, logged, or persisted.
- [ ] Cookie blob encrypted; excluded from backups where possible
      (`android:allowBackup="false"` or a backup rule that excludes it).
- [ ] `*.xlsx`, `*.csv`, `*.har`, `.kdp-session/` stay git-ignored.
- [ ] No analytics, crash reporting, or network calls except Amazon + S3.
- [ ] OkHttp logging disabled in release; redact `Cookie` and `Set-Cookie` if enabled.
- [ ] S3 URLs (which embed temporary credentials) never logged or stored.
- [x] Release build signed with a local keystore kept outside the repo
      (`Documents/keystores/embers-release.keystore` plus its password file,
      pointed at by git-ignored `keystore.properties`).
- [ ] "Sign out" and "Clear local data" both wipe the right things and nothing more.

---

## Appendix A — discovery artifacts (local only)

The capture scripts live in `/tmp/opencode/pw/` (throwaway):

- `capture.js`, `capture2.js`, `kenp3.js` — Playwright network captures.
- `plainfetch.js` — proves the whole flow with a single `Cookie` header.
- `rangetest.js`, `polltest.js` — 90-day/day and lifetime/month behaviour.
- `ninety-day.xlsx`, `lifetime-month.xlsx`, `jan-apr-2025.xlsx` — validation workbooks.

None of this is needed at runtime and none of it is committed.

The Playwright profile under `/tmp/opencode/pw/profile` was useful for discovery but
its Amazon session has since expired. Do not build on it: the supported path is the
in-app WebView login.

---

## Appendix B — session log

Chronological notes from the discovery and live-verification sessions, so a fresh
context does not have to rediscover them.

**Desktop Chrome / Playwright (2026-12-13–14)**

- The reports flow is a plain authenticated JSON POST, a short poll, then a presigned
  S3 GET. No browser is needed at runtime.
- The `orders` endpoint returns the same 10-sheet workbook for orders and KENP; the
  filename is misleading.
- `DAY` requests are capped at **90 days inclusive**; `MONTH` accepted a 2.5-year span
  and returns the same Summary rows.
- The S3 GET must be sent **without** the Amazon cookies; it is signed for its host.
- Authentication shows up as `at-main` / `sess-at-main` plus `session-id` in the
  `kdpreports.amazon.com` cookie string. That is exactly what the WebView checks.
- A DAY workbook's `Summary` sheet is scoped to the requested range, so its edge
  months are partial. Comparing it with the month report exposed the October 2025
  mismatch (1,464 vs 5,548 KENP) and led to writing `summary_month` only from MONTH
  workbooks.
- The browser profile expired before it could fetch pre-2010 range probes; don't rely
  on it for future live checks.

**Live app backfill (2026-12-14)**

- 11 DAY windows filled 614 active days, 2 Aug 2024 – 13 Dec 2026, 29 ASINs.
- Progress, the disabled-button cooldown countdown ("Next sync available in MM:SS")
  and sign-out were verified; sign-out cleared the encrypted cookie and WebView
  cookies but kept the log.
- The dataset lives in the emulator and was restored from a copy after an
  instrumentation run wiped app data.

**Distribution pass (2026-12-14)**

- First sync changed to walk backwards until a window has no activity; monthly seed
  now follows the discovered start in 12-month chunks.
- Removed the debug seed import and all seed assets; no build variant seeds the
  database. Only git-ignored parser fixtures remain for tests.
- Confirmed 29 ASINs vs Publisher Champ's 28 books: *Snow on a Summer Night* has two
  ASINs, both active.

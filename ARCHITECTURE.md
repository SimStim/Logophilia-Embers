# Logophilia Embers — architecture and build notes

> **Authority:** the current user instruction outranks this document, and the
> code and tests outrank it for current behaviour. If this text and the code
> disagree, the code is right and this text is stale. See `AGENTS.md`.

A small Android app that replaces the previous app for reading KDP sales data.
No accounts, no cloud, no telemetry. Local data only, with each publisher's own
KDP session; the app ships no personal or sales data.

Status: **milestones 1–6 and the added Month and unmetered-sync milestones are
complete; 7 is code-complete but the Play/business account is external.** Version is
`0.1.0 (11)`. The full history was live-verified on
2026-12-14; the first sync walks backwards for general distribution. Month carries
the two monthly-stat tables (current and projected), Day compares the last three
days, and the log is the daily document.
Sync downloads only over unmetered connections.

---

## 1. Scope

### In scope (current build)

- Sign in to KDP Reports in an in-app WebView; never see or store the Amazon password.
- Capture the resulting Amazon session cookies and keep them encrypted on-device.
- Download KDP report workbooks directly (no browser automation at runtime).
- Parse and store **all** data locally: daily activity, monthly activity, royalties,
  per-title/marketplace detail, and the monthly summary.
- Show a newest-first daily log of orders and KENP pages per title, a Month dashboard
  of monthly statistics, a Day card for the last three days, and a Sync screen.
- Theme (light/dark/system), startup-view and opt-in foreground automatic-sync
  settings, stored on-device.
- Download only over unmetered connections, so a sync never spends the user's data.

### Explicitly out of scope

- Per-title dashboards and charts beyond the Visual view's Book trends overlay.
  The monthly comparison and its linear projection are the only forecast, and
  they are in scope.
- Pull-to-refresh and a cancel button. The Sync screen, reached from the top-bar
  control, is the only refresh path, and a
  run is small enough to let finish; the app stays navigable.
- Publishing data from other retailers. Amazon Ads would be a separate, future plan.
- Notifications and background sync: nothing syncs while the app is backgrounded.
  The opt-in **Sync on app start** setting only starts a foreground run on
  start/resume when the normal eligibility checks pass.
- Any server, account, telemetry, or analytics. Privacy is absolute.
- Play Store distribution **for now**: release signing is ready, but the Play/business
  account is not in place.

### Non-goals that are actually design constraints

- **Battery first.** No polling, no scheduled or background sync, no long-lived
  connections, and no foreground service. The UI reads Room only; network work
  happens only during an explicit sync. This is a high-priority
  constraint, not an optimisation to add later.
- **Never** store the Amazon password. Only the post-login cookies.
- **Never** show a missing day as an error. KDP sheets are sparse; absent = zero.
- **Never** sum royalties across currencies.
- **Never** use local time to decide what "day" a row belongs to. Trust the dates
  printed in the workbook (KDP uses Pacific time). The sync query's **today**
  follows the device system date so it matches the views; workbook row dates are
  still stored verbatim.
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
cookie for that host" as a **capture**, not as proof that Amazon accepts it. Before the
login screen closes, it makes one authenticated `GET /royalties`; only a reports shell
(not a sign-in/challenge page) counts as validated.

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
- Give up after ~4 minutes and surface an error.

### 2.4 Download the workbook

`GET` the pre-signed `url` **with no cookies and no extra headers**. It is signed for
`host` only and expires after 48 h (`X-Amz-Expires=172800`). S3 deletes the object after
roughly 3 days, so download immediately after the URL appears.

Redirect handling: OkHttp may follow from `kdpreports.amazon.com`. `AmazonCookieInterceptor`
is a network interceptor, so it runs on every redirect hop: it sends only the target API
host's own header and removes `Cookie` entirely for `*.s3.amazonaws.com`, `www.amazon.com`,
`kdp.amazon.com` and any third party. If a report POST redirect chain goes through
`/ax/claim`, the original POST became a GET; the client retries the POST once, then raises
`ClaimRequired`, and the UI refreshes the session through the existing WebView jar during
the manual sync before resuming.

**Cached report reuse.** KDP reuses a previously generated Orders/KENP workbook when
the exact same report body (dates, granularity, type and filters) is POSTed again.
Observed 2026-12-18: a request at 08:19 UTC for `2026-12-17`..`2026-12-18` returned
`requested: Fri Dec 18 06:52:38 UTC 2026`, `status: COMPLETED`, and the workbook had
`docProps/core.xml` creation `06:52:39Z`, S3 `Last-Modified: 06:52:40Z`, and KENP 24
for 18 December. Requesting a different range (`2026-12-18`..`2026-12-18`) produced a
fresh `SCHEDULED` job and a new workbook created at `08:16:08Z` with KENP 27.

- No report-reuse expiry was exposed in the response headers. The report POST returned
  `Edge-Cache-Control: no-store,no-cache,stale-if-error=0,stale-while-revalidate=0`
  and CloudFront `X-Cache: Miss` (so this is server-side report-job reuse, not HTTP
  caching). The S3 object carried
  `x-amz-expiration: expiry-date="Mon, 21 Dec 2026 00:00:00 GMT"` (about three days
  later), which is S3 lifecycle cleanup, not a freshness TTL; `Last-Modified` matched
  the workbook generation time. The report response's `requested` field also stays at
  the original job's timestamp when a cached report is returned.
- The royalty JSON endpoints (§2.9) are live/synchronous and are not cached this way.
  Consequently, **quick successive syncs can legitimately diverge**: royalties can
  update (e.g. €0.13 → €0.15) while the Log/KENP rows still come from the cached
  Orders workbook (e.g. 24 instead of 27 pages) until KDP refreshes or a different
  report range is used. This is a KDP behaviour, not an app calculation error; the app
  does not alter request ranges to bypass it.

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
- Report generation is per-account; don't hammer it. Pace requests. The app adds no
  retry loop of its own; a failed run is retried when the user taps Sync now.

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

**Granularity note.** KDP's finest underlying sales data is **daily**; a `MONTH`
report is an aggregation of the same days. "Grain" here means the shape of the
workbook that was requested and returned, not the finest data KDP holds. A `DAY`
request always yields daily rows; a `MONTH` request yields monthly rows, including
the first-of-month KENP convention above. The `DAY` fallback in `detectGrain()` is
only for a workbook with no dated rows and does not imply that a monthly report
contains daily data.

**Canonical orders = `Orders Processed`** (`Paid Units` + `Free Units`). Ignore
`eBook Orders Placed` for the log; keep both if we ever want the distinction.

### 2.8 Covers

Amazon's image CDN serves a cover for any ASIN without a session or a product-page
lookup: `https://m.media-amazon.com/images/P/<ASIN>.01.LZZZZZZZ.jpg` (313×500 JPEG,
25–50 KB). Nothing needs to be searched or scraped. 313×500 is the publisher's
uploaded art — Amazon asks for 1600×2560 — rounded to the same 1:1.6 ratio, so
`LZZZZZZZ` is the largest copy the CDN has; asking for a bigger modifier returns the
identical bytes.

- An ASIN with no cover still answers `200`, but with a 43-byte transparent GIF.
  The HEAD response exposes that size, so it is skipped without downloading a body
  and without needing a marker file.
- Publishers replace covers, so a cached cover is not final. Existing covers are
  checked at most once every 24 hours; a missing local cover is still fetched on a
  sync immediately. The last completed check time is stored in
  `files/covers/.last-cover-check`, because an unchanged cover's local file
  timestamp is only updated when the file is written and therefore cannot record
  a check. When a check is due, it sends a HEAD request per ASIN and reads the
  CDN's `Last-Modified` header (there is no `ETag`). That timestamp is compared
  with the local file's timestamp:
  - no local file and a usable JPEG on the CDN → download;
  - CDN timestamp strictly newer than the local file → download;
  - anything else → leave the file alone.
- The local timestamp is when the cover was written, which is later than the
  `Last-Modified` of the version it holds. An unchanged cover therefore never
  downloads twice; a newly uploaded cover gets a newer CDN timestamp and replaces it.
- Checking costs one bodyless HEAD per ASIN per day (a few hundred bytes each);
  only a missing or genuinely newer cover transfers image data. A metered stop
  does not advance the check marker so the next unmetered sync can finish it.
- Covers are checked in the finishing phase of a sync, four at a time. A sync runs
  only unmetered, so covers never spend mobile data and the UI never touches the
  network.

### 2.9 Royalties page JSON (base currency, includes KENP)

Unlike the Orders/KENP workbook (§2.3, cached by identical report request body), these
JSON endpoints answer synchronous, live data and can therefore be fresher than the Log
workbook during the same sync cycle.

The royalties estimator workbook is **not** a source of per-title KENP money. Its
10 sheets mirror the orders report: the order royalties are per title, the KENP
sheet is pages only, and `Summary` carries one KENP-inclusive total per currency
for the whole month. The per-title split exists only in the JSON behind
`https://kdpreports.amazon.com/royalties`.

#### Endpoint inventory

All of these are called with the session cookie and `X-Csrf-Token`. They are
synchronous JSON, not the asynchronous workbook download.

| Endpoint | Body | Response | Grain | Fetched by the app |
|---|---|---|---|---|
| `POST /reports/royalties/marketplaceOverviewV2` | `startDate`, `endDate`, `preferredCurrency`, `kenpRate`, `filterBy` | `histogram.data[]`, one row per marketplace | Range aggregate | **Yes** |
| `POST /reports/royalties/marketplaceHistogramV2` | same as overview | `nestedHistogram.histogramList[]`, one histogram per day, marketplace rows | **Daily** | No |
| `POST /reports/royalties/table/titles` | overview body + `catalogSize` | `histogram.data[]`, one row per title/format | Range aggregate | **Yes** |
| `POST /reports/royalties/chart/tooltip/titles` | table body | `nestedHistogram.histogramList[]`, one histogram per day, title rows | **Daily** | **Yes** (current month, for carousel ranking) |
| `POST /reports/royalties/view/compare` | table body | comparison histogram | Range aggregate | No |
| `POST /download/report/royaltiesestimator/{vendorCode}/royaltiesEstimatorReport.xslx` | report request | async report path, presigned workbook | as requested | No |

The estimator download uses the vendor code from `GET /metadata/customer/accountInfo`
(`0RAMPNJIQ0WE` on this account) and the same async/presigned path as the orders
workbook. It is a native-currency report, not the source of the page's converted
totals.

#### Session and preferences

The page shell embeds a CSRF token in its bootstrap JSON:

```html
<script id="__data__" type="application/json">
  {"csrftoken": {"token": "..."}, ...}
</script>
```

The token is sent as `X-Csrf-Token` on the JSON calls (it is not a cookie). The
account's own preferences then give the base currency and pages-read adjustment:

```
GET /api/v2/reports/customerPreferences
X-Csrf-Token: <token>

{"royaltiesEstimatorSettings":{"currency":"EUR","pprAdjustmentRate":1}}
```

`currency` is the KDP user's base currency (EUR for this Estonian account). It is
not assumed to be USD. `GET /metadata/customer/accountInfo` supplies `catalogSize`;
it is optional because `0` also works.

#### The table endpoint

The table endpoint is synchronous — no poll, no presigned URL:

```
POST /reports/royalties/table/titles
Cookie: <session>
X-Csrf-Token: <token>
Content-Type: application/json

{
  "startDate": "2026-12-01T00:00:00Z",
  "endDate": "2026-12-31T23:59:59Z",
  "preferredCurrency": "EUR",
  "kenpRate": 1.0,
  "filterBy": {},
  "catalogSize": 30
}
```

Response:

```json
{
  "histogram": {
    "data": [
      {
        "bin": "DIGITAL=B0GPXTV979:::",
        "values": {
          "TotalRoyalties": 5.77,
          "DigitalRoyalties": 0.0,
          "PagesReadRoyalties": 5.77
        }
      }
    ],
    "props": {
      "preferredCurrency": "EUR",
      "IsPPREstimated": "true"
    }
  }
}
```

- `bin` is colon-separated format slots:
  `DIGITAL=<asin>:PRINT=<asin>:HARDCOVER=<asin>:TANDEM=<asin>`. Usually only one
  slot is filled; the leading non-empty one identifies the row.
- `TotalRoyalties` is the converted row total. `PagesReadRoyalties` is the KENP
  share. The order share is `TotalRoyalties - PagesReadRoyalties`, which keeps
  print/audio/tandem money intact instead of assuming the row is an eBook.
- `IsPPREstimated` is `true` for the current month and the month Amazon has not
  finalised; `false` once final. This is the same policy every KDP user knows:
  anything newer than about a month is estimated.
- A `TANDEM=<id>` slot can carry a different ASIN for a paired edition. The app
  attributes the row to the first non-empty slot; aggregating by title is the goal,
  not reconstructing every edition pairing.
- Metadata-integration accounts use bracketed internal title ids in `bin` rather
  than ASINs. Those rows are ignored rather than guessed, because they cannot be
  joined to the workbook's ASIN titles.
- Amazon rotates `session-token` through `Set-Cookie`. Every Amazon response is
  merged back into the stored cookie header, so a long backfill does not die on a
  rotation.

#### Granularity

`marketplaceOverviewV2` and `table/titles` are **range aggregates**. A request for
one day returns that day; a request for a month returns the month. The app uses
one-day `marketplaceOverviewV2` requests for daily marketplace rows and monthly
per-storefront `table/titles` requests for the current month's native per-title
display. The `granularity: "DAY"` property in the response is the page's chart
setting and does not add a date dimension to these payloads.

`marketplaceHistogramV2` and `chart/tooltip/titles` are the **daily** endpoints. One
request for a month returns a `histogramList` with one entry per day. The app uses
`chart/tooltip/titles` monthly to store daily per-title converted rows; it does
not fetch `marketplaceHistogramV2` (its response lacks the native currency fields
needed for daily marketplace settlement).

Live check (2026-12-15): `table/titles` for 14 December returned one title at
€0.17; the same title for 1–15 December returned €3.13. `marketplaceOverviewV2`
behaves the same way. The daily histogram's totals agree with the overview for the
same range (€14.21).

#### What the app fetches today

`SyncEngine.syncRoyalties` **runs the daily snapshots first** and refreshes the
current month's per-storefront title snapshots afterwards.

Daily snapshots:

- `marketplaceOverviewV2` with a **one-day** range → `marketplace_estimate_day`
  (`date`, `marketplace`, `currency`, `amount`, `orderAmount`, `pagesReadAmount`,
  `nativeAmount`, `nativeOrderAmount`, `nativePagesReadAmount`, `updatedAt`).
  A one-day request returns that day's KENP-inclusive total in both the account
  base currency and each storefront's native currency. Today is requested by
  every sync; the recent open days are refreshed until a successful fetch made
  when a day is at least three days old
  (`DailyConsolidationPolicy.CONSOLIDATE_AFTER_DAYS = 3`) marks it finalized.
  Missing or unfinalized days are backfilled newest-first, and each contiguous
  missing run older than the consolidation window also requests one day before
  its start. Backfilling is hard-capped at
  `SettlementPolicy.settledThrough(today)` (`today - SETTLE_AFTER_DAYS`, 65 days):
  no request is ever planned before that date, and the overlap guard cannot cross
  it. A day at the cap is fetched once more and marked settled in
  `royalty_day_state`, while its rows stay in place. Older activity days still
  lacking their settled daily rows are fetched by the separate daily settlement
  pass (`planDailyRoyaltySettlement`), one day at a time with the same one-day
  `marketplaceOverviewV2` request, so their native and converted daily values
  are stored in `marketplace_estimate_day` before being marked settled.
- Each day ingested rolls up into `marketplace_estimate_month` as a local
  fallback/archive; the Visual pies and Month Detail tables sum
  `marketplace_estimate_day` directly, and counts sum `activity_day` directly, so
  they never depend on a potentially stale monthly aggregate. No monthly
  `marketplaceOverviewV2` request is made. Because the values use the per-day
  figures rather than Amazon's monthly aggregate, a month can differ by a few
  cents from an older monthly snapshot (typically because the monthly snapshot
  was fetched earlier or because per-day values round independently).

Monthly title snapshots:

- `table/titles` filtered once per storefront → `title_marketplace_estimate_month`
  (`month`, `asin`, `marketplace`, `currency`, `amount`, `orderAmount`,
  `pagesReadAmount`, `convertedAmount`, `updatedAt`). These carry the native
  per-title amounts the Visual carousel displays. They are refreshed for the
  current month, plus any older active month whose completion marker is missing
  or predates the month end (catch-up after a long gap or failed fetch); older
  completed months keep the snapshot captured while current.
- `chart/tooltip/titles` for the current month, and for any older month that
  has activity days before the settlement cutoff or an incomplete completion
  marker → `title_estimate_day`
  (`date`, `asin`, `format`, `currency`, `orderRoyalty`, `pagesReadRoyalty`,
  `totalRoyalty`, `updatedAt`). One month request returns a `histogramList`
  with one title histogram per day. The carousel rank is the sum of these daily
  `totalRoyalty` rows per ASIN; the monthly per-storefront `convertedAmount` sum
  is only a fallback when daily title rows are absent, followed by
  `royalty_estimate_month` for older archived snapshots. Old months are marked
  settled in `estimate_month_state` once the whole month is past the 65-day
  cutoff (`SettlementPolicy.settleable`); a partial old month is fetched once
  when its daily rows are missing, then refreshed at the final settlement.
- The unfiltered `table/titles` request is no longer made.
- Existing `marketplace/YYYY-MM.json` archive files and
  `marketplace_estimate_month` snapshots from older builds are kept; the v12
  migration and archive replay rebuild months with daily coverage from the daily
  rows. New monthly `marketplaceOverviewV2` responses are no longer archived.

`marketplaceHistogramV2` is **not** fetched. `chart/tooltip/titles` is fetched
for the current month (to rank the Month Visual carousel and feed Ever's
all-time royalty totals) and for old months during settlement (daily per-title
rows). The app's workbook daily tables (`activity_day`, `royalty_day`) still come
from the orders workbook and are native-currency/order-only: Day counts read
`activity_day`, and the Day card's native royalties read
`marketplace_estimate_day`, not `royalty_day`. The Day card's Royalties row also
shows the daily converted base-currency total from
`marketplace_estimate_day.amount`, matching Month Detail's Total column.

#### Field semantics

`marketplaceOverviewV2` and `marketplaceHistogramV2` use the same value names:

- `TotalRoyaltiesInPreferredCurrency` — base currency, orders + KENP. This is the
  page's headline and the pie's slice size.
- `TotalMarketplaceRoyalties` — native currency, orders + KENP.
- `MarketplaceDigitalRoyalties` — native order component.
- `MarketplacePagesReadRoyalties` — native KENP component.
- `MarketplaceDigitalRoyaltiesInPreferredCurrency` and
  `MarketplacePagesReadRoyaltiesInPreferredCurrency` — the converted components.

`table/titles` and `chart/tooltip/titles` use:

- `TotalRoyalties` — base currency, orders + KENP.
- `PagesReadRoyalties` — base-currency KENP share.
- `TotalMarketplaceRoyalties` — native currency total.
- `DigitalRoyalties` — native order component.

Do not sum `TotalMarketplaceRoyalties` across marketplaces: it is native and mixes
currencies. Use the `InPreferredCurrency` value (overview/histogram) or
`TotalRoyalties` (table/tooltip). Zero bins are present and meaningful: a
marketplace or title with a tiny page read appears at 0.00.

#### Live verification (2026-12-15)

Session: base currency EUR, `pprAdjustmentRate` 1.0, `catalogSize` 30.

For 1–15 December 2026:

| Source | Value |
|---|---|
| `marketplaceOverviewV2` total | €14.21 |
| US / UK / DE / ES / IN | €12.56 / €1.58 / €0.07 / €0.00 / €0.00 |
| `marketplaceHistogramV2` total | €14.21 (matches the overview) |
| `table/titles` sum | €14.13 (cents-level difference from rounding/scope) |
| Orders workbook (native) | USD 6.88 + GBP 0.27 |

The US overview row is the clearest proof that these are different metrics:
native `MarketplaceDigitalRoyalties` 6.88 + `MarketplacePagesReadRoyalties` 6.60 =
`TotalMarketplaceRoyalties` 13.48, converted to €12.56. The Detail table now uses
that native total. The orders workbook only has the 6.88 digital-retail component,
so it remains the fallback for months captured before the native columns existed.
The UK is 0.27 orders + 1.04 KENP = 1.31 native, €1.58 converted; the workbook has
only 0.27.

The estimator workbook's `Summary` row is 6.88 / 0.27, the same native order
figures. The page's €14.21 is not in that workbook; it comes from the JSON
endpoints, which apply KDP's own exchange rate and KENP estimate.

### 2.10 Author Central (`author.amazon.com`)

Author Central is a separate host that shares the Amazon/KDP session; the app
stores no second credential. Only `/api/v3/salesRank` is used today. The rest of
this section records what was verified against the live account on 2026-12-14/15,
including endpoints and payloads that no current milestone uses, so a future
feature does not have to rediscover them.

#### Identity and session

`GET https://author.amazon.com/marketingAndReports/salesRank` returns the page
shell. Its bootstrap is a JSON `<script id="__data__">` block (the same pattern as
KDP) with these top-level keys, observed live:

`a2c_config`, `account`, `author`, `csrftoken`, `domain`, `i18n`, `preferences`,
`sitewide_notification`, `tld_marketplace`, `weblabs`.

- `author` is an object keyed by author id. Each value contains `amazonAuthorId`,
  `asin` (the author page's ASIN), `iridiumId`, `name`, `localizedNames`,
  `deceased`.
- `account.claims` is an array of author identities. Each claim carries
  `amazonAuthorId`; the page marks one `current`, and older ones may be
  `approved`. Use the `current` claim, falling back to the first `approved` one.
  Do not merge multiple claims: linked pseudonyms are deliberately treated as
  separate authors.
- `account` also carries `customerId`, `createdAt`, `locale`,
  `isEmailConfirmed`, `acceptedTerms`.
- `csrftoken` exists in this bootstrap and is required by the KDP royalties
  calls, but **not** by `/api/v3/salesRank`.
- The observed author-id shape is
  `amzn1.amazonauthor.author.v1.<opaque lowercase suffix>`. Parse it from the
  page every sync; never hard-code it.

The cookie header captured for KDP works as-is for `author.amazon.com`; visiting
Author Central only adds host-specific bookkeeping cookies. Requests send
`Accept: application/json, text/plain, */*`, an `en-US` `Accept-Language`, the
sales-rank page as `Referer`, and a desktop Chrome user agent.

A missing or expired session is not reliably signalled by the status code: the
client follows a redirect to `www.amazon.com/ap/signin` and receives **HTML with
HTTP 200**. Treat a body whose first non-space character is `<` as
`SessionExpired`. `401` and `403` also mean the session is gone. Merge
`Set-Cookie` back into that host's stored header, because Amazon rotates
`session-token`; skip the merge when the response is a sign-in or challenge page,
because those cookies can reset the authenticated values. See `LOGIN.md` §9.

#### Endpoints found

| Endpoint | Method | Purpose |
|---|---|---|
| `/marketingAndReports/salesRank` | GET | Page shell and `__data__` identity bootstrap |
| `/api/v3/salesRank` | GET | Daily paid/free Sales Rank history per ASIN; used by the app |
| `/api/titlesetsFaceout` | GET | All author titles with display titles and cover URLs |
| `/api/titleset/bindings/{titleSetAsin}` | GET | Detail for one title set: bindings, authors, reviews |
| `/api/profileImage/{amazonAuthorId}` | GET | Author profile image; not used |

All endpoints are plain `GET`s with the session cookie; none of the ones used so
far needs a CSRF token or a JSON body.

#### Sales Rank history

```
GET /api/v3/salesRank
  ?amazonAuthorId=<id>
  &marketplaceId=ATVPDKIKX0DER
  &startDate=2009-10-01T00:00:00Z
  &endDate=2026-12-14T23:59:59Z
  &bookAsins=B0...&bookAsins=B0...
```

- `bookAsins` is **repeated** once per ASIN. A comma-separated list is not
  accepted.
- `startDate`/`endDate` are UTC calendar days; the end date uses `23:59:59Z`.
- `FULL_HISTORY_START` is Author Central's own `2009-10-01` floor for "All
  Available".
- A batch of 28 ASINs worked in one request (528 KB for full history). The app
  chunks at 50. The true maximum was not probed.
- The app asks full history only for ASINs with no `title_bsr` row or
  `fetchedAt == 0`. Checked ASINs normally refresh a rolling
  `SalesRankPolicy.REFRESH_WINDOW_DAYS` (65-day) window; if the last successful
  check is older, the start widens to that check date minus one overlap day so
  a long sync gap is recovered. The whole rank phase runs at most once per
  `SalesRankPolicy.CHECK_INTERVAL_MS` (24 hours), gated by
  `sync_state.lastRankCheckAt`. An ASIN key omitted from a non-empty response
  keeps its old `fetchedAt` and leaves the check incomplete for retry.

Response:

```json
{
  "data": {
    "B0GPXTV979": {
      "dataPoints": [
        {"date": "2026-02-28T00:00:00Z", "historicalSalesRank": 15968, "salesRankType": "FREE"},
        {"date": "2026-03-01T00:00:00Z", "historicalSalesRank": 223822, "salesRankType": "PAID"}
      ]
    }
  }
}
```

- One point per day. `date` is an ISO instant at midnight UTC; only the first ten
  characters are the calendar day.
- `salesRankType` was observed as `PAID` or `FREE`. Free-promotion days use a
  different scale (the example above ranks *better* than the paid days), so the
  best-paid calculation must filter to `PAID` and the best-free calculation to
  `FREE`; they are stored separately and never mixed.
- An unknown, unclaimed or not-yet-published ASIN is not an error: HTTP 200 with
  `{"data":{"<asin>":{"dataPoints":[]}}}`. That is an authoritative "no points".
- In the account's full-history response the oldest point was 2024-10-05, even
  though the request started at the 2009 floor: the books did not exist earlier.
- The `data` object is keyed by ASIN. Do not assume response order or that every
  requested ASIN appears.
- A parse failure should be treated as a failed request, not as "no data".
  `SalesRankParser` returns an empty map for malformed JSON, and the sync guards
  against marking never-fetched ASINs as checked in that case.

#### Title catalogue (`titlesetsFaceout`)

```
GET /api/titlesetsFaceout
  ?amazonAuthorId=<id>
  &marketplace=ATVPDKIKX0DER
  &sort=popularity
```

Returns a JSON array, one row per book/title set (not one per format):

```json
{
  "asin": "B0DFJ2RNBC",
  "title": "The Pitch Science Fiction 4Q2024 (The Pitch Science Fiction 2024 Book 3)",
  "titleSetAsin": "B0DFMCNLPV",
  "image": {"src": "https://m.media-amazon.com/images/I/....jpg", "width": 313, "height": 500, "isPlaceholder": false},
  "authors": null,
  "uniqueAuthorNames": null,
  "isbn13": null,
  "binding": null,
  "bindingType": "kindle_meta_binding",
  "format": null,
  "fileSize": null,
  "numPages": null,
  "language": null,
  "publisher": null,
  "publicationDate": {"millis": 1727740800000, "precision": "SECOND"},
  "runtime": null,
  "salesRank": 448348,
  "glProductGroupType": "gl_digital_ebook_purchase"
}
```

- `title` is the **Amazon display title**, not necessarily the KDP report title.
  It may append a generated `(<series> Book <n>)` or `(<series>)` suffix, and it
  may omit it entirely. See the series notes below.
- Most metadata fields are null in this listing; use the bindings endpoint for
  authors, format, pages, publisher and reviews.
- `titleSetAsin` identifies the title set used by the bindings endpoint. It is
  per book/format group, **not** a series id.
- `salesRank` here is a current snapshot, not the historical series.
- The Author Central catalogue and the local KDP title set need not match. Join
  by ASIN (10 alphanumeric characters); skip `title:` KENP placeholders and
  13-digit ISBNs.

#### Title-set bindings

```
GET /api/titleset/bindings/{titleSetAsin}?marketplace=ATVPDKIKX0DER
```

- The path takes `titleSetAsin`, not the product ASIN. Passing a product ASIN
  returns **404**; read `titleSetAsin` from `titlesetsFaceout` first.

Response:

```json
{
  "books": {
    "B0DFJ2RNBC": {
      "asin": "B0DFJ2RNBC",
      "marketplace": "ATVPDKIKX0DER",
      "title": "The Pitch Science Fiction 4Q2024 (The Pitch Science Fiction 2024 Book 3)",
      "titleSetAsin": "B0DFMCNLPV",
      "image": {"src": "https://m.media-amazon.com/images/I/....jpg", "width": 313, "height": 500, "isPlaceholder": false},
      "authors": [
        {"asin": "B0F6L351SY", "name": "Eduard Pech", "role": "author"},
        {"name": "Frederik Pohl", "role": "author"},
        {"asin": "B0F6L351SY", "name": "Eduard Pech", "role": "editor"}
      ],
      "uniqueAuthorNames": ["Eduard Pech", "Frederik Pohl", "..."],
      "isbn13": null,
      "binding": null,
      "bindingType": "kindle_meta_binding",
      "format": "mobipocket_ebook",
      "fileSize": "3924",
      "numPages": "610",
      "language": "english",
      "publisher": "Logophilia",
      "publicationDate": {"millis": 1727740800000, "precision": "SECOND"},
      "runtime": null,
      "reviews": {"numReviews": 1, "avgReview": 3.0},
      "salesRank": 448348,
      "salesRankTypeFreeOrPaid": "PAID",
      "glProductGroupType": "gl_digital_ebook_purchase"
    }
  },
  "sortedBindingList": ["B0DFJ2RNBC"]
}
```

- One title set can contain several bindings (Kindle, paperback, hardcover);
  `books` is keyed by product ASIN and `sortedBindingList` gives their order.
- `authors` includes roles such as `author`, `illustrator` and `editor`; a name
  may appear more than once with different roles. Some entries have their own
  `asin`, others do not.
- Numeric-looking fields (`fileSize`, `numPages`) arrive as strings.
- No payload exposes a series name or series id. `titleSetAsin` is not it.

#### Profile image

`GET /api/profileImage/{amazonAuthorId}` returns the author image. Not used;
covers are fetched from the image CDN by book ASIN instead.

#### Adjacent Amazon signal

The public product page `https://www.amazon.com/dp/<asin>` sometimes contains a
`Part of: <series> (N books)` widget (desktop HTML also carries
`seriesTitleContainer`). Example: `B0H11ZYBHT` shows
`Part of: The Pitch Science Fiction 2026 (5 books)`. This is the closest thing to
an authoritative series statement found, but:

- it is not an Author Central endpoint;
- it needs one request per ASIN and is brittle to page-layout changes;
- the block is absent on some titles even when the Author Central display title
  still carries a series suffix, so absence is not proof of "not in a series".

#### Series metadata, as observed

The series suffix is generated for the Amazon display title; it is not a field in
any of the JSON payloads above. The local `title` table comes from KDP reports
and does **not** contain the suffix:

| Source | Example |
|---|---|
| KDP report / local DB | `The Pitch Science Fiction 4Q2024` |
| Author Central `title` | `The Pitch Science Fiction 4Q2024 (The Pitch Science Fiction 2024 Book 3)` |

On the 28-title Author Central catalogue:

- 14 titles end with a parenthetical.
- 11 describe 3 real series: `The Pitch Science Fiction 2024` (3 books),
  `The Pitch Science Fiction 2025` (4 books) and `The Pitch Science Fiction
  2026` (4 titles).
- 3 are edition labels, not series: `Carmilla (Illustrated)`,
  `Der Tunnel (German Edition)`, `Buch der Tatsachen für Erwachsene (German
  Edition)`.
- `Book n` is inconsistent: the 2024 quarterlies carry `Book 1`–`Book 3`, the
  2025 quarterlies `Book 1`–`Book 4`, while all four 2026 quarterlies say only
  `(The Pitch Science Fiction 2026)`.
- The annuals are bare: `The Pitch Science Fiction 2024`, `…2025`, `…2026` have
  no suffix in Author Central. The 2026 annual is nonetheless shown by Amazon
  as part of `The Pitch Science Fiction 2026 (5 books)`, so a suffix parser
  misses it.
- Series membership can change. `The Pitch Science Fiction 4Q2024` still has the
  Author Central suffix, but its product page currently has no `Part of` widget.
- `Panopticon: Lensmen Series Unexpurgated` names a series in its subtitle but has
  no parenthetical at all.

A conservative parser would therefore: take the last balanced parenthetical,
strip a trailing `Book|Vol.|Volume|Episode|Part <n>` marker (capturing the index),
reject a denylist of edition phrases (`Illustrated`, `Annotated`, `German
Edition`, `Large Print`, `Unabridged`, `Box Set`, `Omnibus`, …), and store the raw
parenthetical alongside the parsed name and its source. It should be treated as a
best-effort attribute, refreshed on the daily check like Sales Rank, never as
authoritative data. If series ever becomes a first-class feature, first look for
the KDP series-management API behind the bookshelf's series UI; the bookshelf page
contains series-management UI and GraphQL configuration, but its internal calls
were not explored. Amazon's `Part of` widget is the fallback.

The series idea was considered and explicitly deferred on 2026-12-15; it is not
part of the current milestones.

#### Practical reproduction

For a one-off probe, capture the browser's cookie header while signed in to
Author Central, then call any endpoint directly. No CSRF token or referer chain
is needed for these GETs beyond the headers above:

```sh
curl -sS \
  -H "Cookie: <captured header>" \
  -H 'Accept: application/json, text/plain, */*' \
  -H 'Referer: https://author.amazon.com/marketingAndReports/salesRank' \
  'https://author.amazon.com/api/v3/salesRank?bookAsins=B0...&amazonAuthorId=<id>&marketplaceId=ATVPDKIKX0DER&startDate=2024-01-01T00:00:00Z&endDate=2026-12-14T23:59:59Z'
```

#### Gotchas

- The author id belongs to the current claim. Linked accounts/pseudonyms have
  their own ids, so the page's `current` claim is the only reliable choice; do
  not merge claims.
- `marketplaceId` is fixed to the US (`ATVPDKIKX0DER`) today. Other marketplaces
  will need their own ids, and localized display titles use localized volume
  words (`Band 3`), so any title parsing is marketplace-specific.
- Do not infer a missing Author Central catalogue from an empty response; an
  empty `dataPoints` list is valid data.
- Keep full-history requests batched and infrequent. They are small enough for
  this catalogue but grow with the number of books and the number of days.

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
(Eduard Pech), and both have activity. The previous app's "28 books" and this
app's "29 titles" are therefore the same data counted by different keys, not a sync
gap.
The local-data summary reports the ASIN count.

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

`royalty_day` (native order-royalty detail from the Orders workbook; the Day card's royalties now come from `marketplace_estimate_day`)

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

`summary_currency` — one row per month and currency:

| column | type | notes |
|---|---|---|
| `month` | TEXT | part of PK |
| `currency` | TEXT | part of PK |
| `royalty` | REAL | native-currency total from `Summary` |

Used for checksums and as a fallback for months without daily rows. The Month
Detail tables' KENP and order counts are summed directly from `activity_day`.

### 3.4 Converted estimates (Visual ranking and pies)

`royalty_estimate_month` — KDP's base-currency snapshot behind the royalties page:

| column | type | notes |
|---|---|---|
| `month` | TEXT | `YYYY-MM`; part of PK |
| `asin` | TEXT | leading format slot; part of PK |
| `format` | TEXT | `DIGITAL`, `PRINT`, …; part of PK |
| `currency` | TEXT | account base currency, e.g. `EUR`; part of PK |
| `orderRoyalty` | REAL | `TotalRoyalties − PagesReadRoyalties` |
| `pagesReadRoyalty` | REAL | KENP share |
| `totalRoyalty` | REAL | `orderRoyalty + pagesReadRoyalty` |
| `kenpRate` | REAL | `pprAdjustmentRate` used |
| `updatedAt` | INTEGER | epoch ms |

This is deliberately separate from `royalty_month`: those rows are the native order
detail used for display, while these rows are the converted estimate used for
ranking. The unfiltered `table/titles` response is no longer fetched; this table
is retained for archived or older snapshots captured before the per-storefront
table existed, and replay still imports those files. A month with no rows but an
archived JSON is a legitimate zero-royalty month.

`marketplace_estimate_month` — the monthly marketplace rollup in the account
base currency, used as a fallback when a month has no daily rows:

| column | type | notes |
|---|---|---|
| `month` | TEXT | `YYYY-MM`; part of PK |
| `marketplace` | TEXT | storefront id, e.g. `Amazon.co.uk`; part of PK |
| `currency` | TEXT | account base currency from the response |
| `amount` | REAL | `TotalRoyaltiesInPreferredCurrency` (orders + KENP) |
| `orderAmount` | REAL | `MarketplaceDigitalRoyaltiesInPreferredCurrency` share |
| `pagesReadAmount` | REAL | `MarketplacePagesReadRoyaltiesInPreferredCurrency` share |
| `nativeAmount` | REAL | `TotalMarketplaceRoyalties`, the storefront's own total; null before v7 |
| `nativeOrderAmount` | REAL | `MarketplaceDigitalRoyalties` native share |
| `nativePagesReadAmount` | REAL | `MarketplacePagesReadRoyalties` native share |
| `updatedAt` | INTEGER | epoch ms |

The value is the same `TotalRoyaltiesInPreferredCurrency` the royalties dashboard
uses, but the rows are now summed per month from the one-day
`marketplaceOverviewV2` snapshots (`marketplace_estimate_day`), not fetched as a
monthly aggregate. Every day ingest rewrites its month in the same transaction;
`MIGRATION_11_12` performs the initial rebuild for existing databases. Zero days
contribute nothing, and a marketplace that appears with a tiny page read keeps
its row. Exactly zero rows are omitted from the pie and legend; a tiny nonzero
estimate is drawn even when KDP rounds it to 0.00. Older archived monthly
responses and snapshots for months without daily coverage remain as captured.

`orderAmount` and `pagesReadAmount` are the two shares of `amount`. Both Visual
pies now sum the daily `marketplace_estimate_day` rows directly for the month:
**Top marketplaces** sums `amount` per marketplace, and **Royalty sources** sums
`orderAmount` and `pagesReadAmount`, so their totals agree exactly without going
through the monthly rollup. The monthly rollup remains the fallback when a month
has no daily rows. KDP omits a component that is zero, so the parser fills the
missing side from the total. A row that carries only a total falls back to a
proportional split by the native components, or order-only when those are absent
too.

`nativeAmount` is the same marketplace total in its own currency, including print
and KENP. The Detail table sums `marketplace_estimate_day` directly by currency
for each month (falling back to this monthly rollup only when the month has no
daily rows), which reproduces the royalties dashboard's per-currency totals
exactly; the per-title rows are rounded per title and lose a few cents when
summed. Native columns are nullable because snapshots captured before v7 did not
have them. When a month has no native data, Detail falls back to the workbook's
`summary_currency` (digital-retail only); a month with captured native zeros is a
genuine zero and does not fall back.

`title_marketplace_estimate_month` — the per-title native amounts under the Visual
carousel:

| column | type | notes |
|---|---|---|
| `month` | TEXT | `YYYY-MM`; part of PK |
| `asin` | TEXT | part of PK |
| `marketplace` | TEXT | storefront id, e.g. `Amazon.com`; part of PK |
| `currency` | TEXT | the storefront's native currency, e.g. `USD` |
| `amount` | REAL | `TotalMarketplaceRoyalties` (orders + KENP) |
| `orderAmount` | REAL | `MarketplaceDigitalRoyalties` share |
| `pagesReadAmount` | REAL | `MarketplacePagesReadRoyalties` share |
| `convertedAmount` | REAL | `TotalRoyalties`, the same row in the base currency |
| `updatedAt` | INTEGER | epoch ms |

Sourced from `POST /reports/royalties/table/titles` once per marketplace, with
`filterBy: {"MARKETPLACE": ["Amazon.com"]}`. The unfiltered table mixes native
currencies, so it cannot label a per-title figure; the filtered response gives
the storefront's own `TotalMarketplaceRoyalties` and its KENP share. This is what
the royalties page shows under a title, and it is the only source that can give a
KENP-only title a native amount (`USD 5.08` and `GBP 0.86` for one book) instead
of a converted estimate. Rows are replaced per marketplace on re-sync; one failed
storefront does not erase the others. Zero rows are kept in the snapshot and
filtered by the read query.

`marketplace_estimate_day` — the one-day `marketplaceOverviewV2` snapshot that
the Day card reads:

| column | type | notes |
|---|---|---|
| `date` | TEXT | `YYYY-MM-DD`; part of PK |
| `marketplace` | TEXT | storefront id, e.g. `Amazon.com`; part of PK |
| `currency` | TEXT | account base currency from the response |
| `amount` | REAL | `TotalRoyaltiesInPreferredCurrency` (orders + KENP) |
| `orderAmount` | REAL | converted order share |
| `pagesReadAmount` | REAL | converted KENP share |
| `nativeAmount` | REAL | `TotalMarketplaceRoyalties`, the storefront's own total |
| `nativeOrderAmount` | REAL | `MarketplaceDigitalRoyalties` native share |
| `nativePagesReadAmount` | REAL | `MarketplacePagesReadRoyalties` native share |
| `updatedAt` | INTEGER | epoch ms |

Same fields and parser as `marketplace_estimate_month`, but requested with
`startDate` and `endDate` on the same day. The endpoint aggregates over the
requested range, so this is that day's total including KENP. Rows are replaced
per day and immediately rolled up into their month's `marketplace_estimate_month`.
The Day card's Royalties heading row shows `SUM(amount)`, the converted
base-currency total, while the lines beneath group `nativeAmount` by the
marketplace's native currency and never sum across currencies. A small note
below the table names the base currency, matching Month Detail.

`title_estimate_day` — daily converted per-title estimates from
`chart/tooltip/titles`, used to rank the Visual carousel:

| column | type | notes |
|---|---|---|
| `date` | TEXT | `YYYY-MM-DD` from the histogram entry's `title`; part of PK |
| `asin` | TEXT | leading format slot; part of PK |
| `format` | TEXT | `DIGITAL`, `PRINT`, …; part of PK |
| `currency` | TEXT | account base currency from the response |
| `orderRoyalty` | REAL | `TotalRoyalties - PagesReadRoyalties` |
| `pagesReadRoyalty` | REAL | KENP share |
| `totalRoyalty` | REAL | `orderRoyalty + pagesReadRoyalty` |
| `updatedAt` | INTEGER | epoch ms |

Sourced from `chart/tooltip/titles`; each day's histogram rows are stored
separately. The Month Visual carousel ranks by summing `totalRoyalty` per ASIN
for the month, and Ever's royalty carousel/totals sum them across all months.

Each response is written to the database **before** its archive file. The archive
is therefore a resume marker that never claims a month is complete before the
commit; a process death between the two causes a harmless refetch, not a gap.
Replay is per storefront, not per month: a month that already has some stores
still gets an archived storefront whose ingest never committed. The database row
count is the test, so an already-committed storefront is not overwritten by an
older archive. Daily snapshots are archived one file per day and replayed the
same way when a day has neither stored rows nor a fetch state. The daily
per-title histograms are archived one file per month under `title-days/` and
replayed when the month has no `title_estimate_day` rows.

`marketplace_estimate_day` is the day-grain marketplace table fetched via one-day
`marketplaceOverviewV2` requests; `marketplace_estimate_month` is its monthly
rollup. `title_estimate_day` is the day-grain converted per-title table from the
current month's `chart/tooltip/titles` request; the Visual carousel ranks titles
by summing its daily `totalRoyalty` rows. `title_marketplace_estimate_month`
remains the monthly per-storefront native display snapshot, and
`royalty_estimate_month` remains month-grain for archived or older snapshots.
`marketplaceHistogramV2` is still not stored (see §2.9). The existing
`activity_day` and `royalty_day` tables are daily but native and order-only; they
are the workbook detail, not the page's converted estimate.

### 3.5 Sync state

`sync_state` (single row)

| column | type | notes |
|---|---|---|
| `id` | INTEGER PK = 1 | |
| `lastSyncAt` | INTEGER | epoch ms of the run's **finish**; with the duration, arms the minimum interval between runs |
| `lastSyncDurationMs` | INTEGER | how long that run took; diagnostics only |
| `oldestDayFetched` | TEXT | `YYYY-MM-DD` or null |
| `newestDayFetched` | TEXT | `YYYY-MM-DD` or null |
| `backfillComplete` | INTEGER | 0/1 |
| `backfillNext` | TEXT | `YYYY-MM-DD` resume cursor while the backwards walk is incomplete |
| `dailySettledThrough` | TEXT | newest day whose DAY report has had its final fetch; null means the stored history has not been settled |
| `monthlySeedDone` | INTEGER | 0/1 |
| `lastMonthlySyncAt` | INTEGER | |
| `schemaVersion` | INTEGER | |
| `lastRankCheckAt` | INTEGER | epoch ms of the last completed Sales Rank check; gates the 24-hour rank fetch (Room v18) |

`estimate_month_state` — per-month marker for the daily title settlement. A
month with old activity days is fetched through `chart/tooltip/titles` and
marked here once the whole month is past the 65-day cutoff. Room v14 clears the
legacy rows that previously meant the removed monthly marketplace overview was
settled.

| column | type | notes |
|---|---|---|
| `month` | TEXT PK | `YYYY-MM` |
| `settledAt` | INTEGER | epoch ms of the final daily title settlement fetch |

`title_estimate_sync_state` — successful completion timestamps for the two
monthly title-estimate request families, added by Room v19 (`MIGRATION_18_19`):

| column | type | notes |
|---|---|---|
| `month` | TEXT PK | `YYYY-MM` |
| `titleDailyFetchedAt` | INTEGER, nullable | epoch ms of the last successful `chart/tooltip/titles` fetch |
| `titleMarketplaceFetchedAt` | INTEGER, nullable | epoch ms of the last successful complete per-storefront `table/titles` pass |

A month counts as catch-up complete only once a successful fetch landed after
the month ended (`TitleEstimateSyncPolicy`); a legacy row present at migration
is marked complete at the migration timestamp so upgrading does not re-fetch the
whole history.

`royalty_day_state` — per-day progress for the daily royalty snapshots:

| column | type | notes |
|---|---|---|
| `date` | TEXT PK | `YYYY-MM-DD` |
| `fetchedAt` | INTEGER | epoch ms of the last successful request |
| `finalizedAt` | INTEGER | epoch ms of the consolidated fetch; null until fetched once the day is at least three days old |
| `settledAt` | INTEGER | epoch ms of the 65-day settlement fetch; null until settled |

The state row records progress only. The marketplace rows are kept after both
markers, so settled days remain available to the Day card.

`log_day_state` — per-day progress for the daily Log workbooks (orders, KENP
and order royalties). Room v16 adds it via `MIGRATION_15_16`; the table starts
empty so the next sync checks the recent unfinalized window once.

| column | type | notes |
|---|---|---|
| `date` | TEXT PK | `YYYY-MM-DD` |
| `fetchedAt` | INTEGER | epoch ms of the last successful DAY request covering the day |
| `finalizedAt` | INTEGER | epoch ms of the consolidated fetch; null until fetched once the day is at least three days old |
| `settledAt` | INTEGER | epoch ms of the 65-day settlement fetch; null until settled |

The workbook rows in `activity_day` and `royalty_day` are kept after both
markers; the markers exist so a finalized day is not requested again until its
settlement.

### 3.6 Best paid and free Sales Rank

`title_bsr` — one row per ASIN, refreshed by the sync from Author Central:

| column | type | notes |
|---|---|---|
| `asin` | TEXT PK | |
| `bestPaidRank` | INTEGER, nullable | lowest paid historical rank seen |
| `bestPaidDate` | TEXT, nullable | `YYYY-MM-DD` of that rank |
| `bestFreeRank` | INTEGER, nullable | lowest free-promotion rank seen (separate scale) |
| `bestFreeDate` | TEXT, nullable | `YYYY-MM-DD` of that free rank |
| `fetchedAt` | INTEGER | epoch ms of the last successful Author Central response |

New ASINs fetch Author Central's full history (`2009-10-01` onward) once; ASINs
already present in this table normally refresh a rolling 65-day window, widened
back to the last successful rank-check date minus one overlap day when that
check is older, and the rank phase runs at most once every 24 hours (stored in
`sync_state.lastRankCheckAt`).
A full reset clears `title_bsr`, so the next sync fetches full history again. A
title with no paid history keeps a null rank and the Log view appends nothing.
Tapping a rank shows the date on which that best paid rank was reached.
Free-promotion days are kept in the separate free columns because their rank
scale is different. Room v15 adds those columns and resets `fetchedAt` to 0 so
the next sync refreshes each existing title's full history once, filling the
free rank without losing the paid rank. Room v18 adds `lastRankCheckAt` to
`sync_state` via `MIGRATION_17_18`.

### 3.7 View snapshots

`summary_snapshot` — precomputed, screen-ready view data, added by Room v17
(`MIGRATION_16_17`):

| column | type | notes |
|---|---|---|
| `kind` | TEXT PK | `month` or `ever` |
| `computedAt` | INTEGER | epoch ms when the snapshot calculation finished |
| `payload` | TEXT | JSON-encoded `MonthSnapshotPayload` or `EverSnapshotPayload` |

The Month payload holds one `MonthSnapshot` per stored `YYYY-MM` (totals, title
royalties, marketplace pie rows and royalty split), plus the last fetched
`coverageEnd`, base currency and every dated daily activity total for the Book
trends window. The rolling Royalties chart is computed on demand from the
existing daily `marketplace_estimate_day` rows over its 31-day window instead of
duplicating those values into the snapshot. The Ever payload holds the all-time totals, BSR/KENP/royalty carousel
lists, marketplace pie rows and royalty split. Keys are real dates/months, never
"today"; the views call `LocalDate.now()` when loading and select the current and
previous system month and last 31 days. Opening the app on a new day/month before
syncing therefore shows missing values as zero/dash instead of freezing yesterday
as "today".

No Room observer flows remain in the screens. Source writes (report ingests and
BSR updates) set a data-change flag; after a manual sync attempt the hook in
`SyncViewModel` calls `EmbersRepository.rebuildSnapshotsIfNeeded()` only when
that flag is set. The builder runs all Month/Ever queries once inside a single
Room transaction and replaces both snapshot rows atomically; it then advances one
in-memory `snapshotVersion` trigger. The ViewModels reload once from that trigger
(Home/Day also reload on resume for the date window). A sync that writes no data
does not run the builder or trigger; a partial sync that wrote some data does,
leaving the views as reliable as the stored data until the next completed sync.
On first launch after migration (or when the snapshot table is missing) the
startup archive replay is followed by one seed build from the existing source
tables, which is the one-time migration path. `DayViewModel` and `LogViewModel`
do not snapshot aggregates: Day still reads its three daily windows and title
rows, and Log still reads its raw daily rows and groups them, but both are
one-shot loads triggered by the same snapshot version (initial load and post-sync
only), not live observers.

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
9. Import is transactional per workbook and replaces the covered slice: a DAY
   workbook deletes `activity_day`/`royalty_day` rows in the requested date range
   before upserting, and a MONTH workbook deletes the covered
   `activity_month`/`royalty_month`/`summary_month`/`summary_currency` slices
   first. Rows removed by a corrected report therefore disappear instead of
   lingering, and a process killed mid-import rolls the whole replacement back.
   On any parse exception nothing is changed.

Importing the same workbook twice changes nothing except `updatedAt`.

---

## 5. Sync and backfill

Manual by default; the opt-in foreground **Sync on app start** setting can also
start the same run on app start/resume. No scheduler, no background worker.

### 5.1 UI states

`NotSignedIn → Idle → Fetching(report N of M) → Downloading → Parsing → Done | Failed`

Show: last successful sync time, next eligible sync time, backfill progress
("June 2025 → now, 4 of 9 windows" when the total is known, or just the current
range during the first backwards walk), and a plain-language failure message that
says the saved data is safe and the next sync fills the gap. Sync
now re-enables after a failure; there is no separate Retry button.

The top bar carries the same state as a sync control between the theme toggle and
Settings; it replaces the former bottom-bar Sync destination. Every tap only
opens the Sync page, regardless of sync status or availability — starting a run
is the explicit "Sync now" button on that page. The icon uses active ink
(purple in light, gold in dark) when a sync can be started from the page and grey
ink when no run can start; while a run is in flight it rotates anti-clockwise,
with its arrows. This includes a run started by the Sync page's own button,
since both share the same view model. A successful run stops it and the sync
cooldown leaves it grey; a failed run leaves it active again at once, because
the failure does not arm the cooldown.

While a sync is in flight, the system Back action is captured by `BackHandler`
in `EmbersApp`, so it opens `SyncExitDialog` instead of finishing the activity.
The modal explains that the sync will stop before finishing, that the next sync
waits for the cooldown, and that saved offline data stays intact and will be
completed by the next sync cycle(s); the cooldown sentence is its own plural
resource (`sync_exit_timeout` in `strings.xml`), formatted from the build's
`SYNC_COOLDOWN_MINUTES`. "Exit app" finishes the activity,
while "Return to app", tapping outside the dialog or Back while the dialog is
open dismisses it. If the sync finishes while the dialog is open, its title and
main text switch to a short "Sync finished" message (replacing the warning) and
the dialog closes itself after three seconds unless the user reacts first.

### 5.2 Eligibility

- Sync requires a **validated, unmetered** active network.
  On a metered connection "Sync now" is disabled and the screen says why; offline it
  is disabled without extra copy. Nothing is ever downloaded over mobile data.
- Manual sync is the default: nothing syncs on app open or after sign-in until
  the user presses "Sync now" on the Sync page; the top-bar sync control only
  opens that page. The opt-in **Sync on app start** setting (`autoSyncOnStart`,
  default off) makes a foreground app start or resume start the same run only
  when a connected session is present, the network is unmetered and the cooldown
  has elapsed. It never runs in the background and uses the same claim-refresh
  and snapshot hooks as a manual run.
- While the cooldown runs, "Sync now" is **disabled** and the screen counts down:
  "Next sync available in MM:SS" (H:MM:SS if ever needed), updated once a second.
  The button re-enables when the countdown reaches zero, without a reload.
  A partial backfill may always resume.
- The cooldown is armed as the **last action of a successful run**, when the
  finish time is written to `lastSyncAt`, and lasts the full minimum interval
  from there: the countdown starts at the full cooldown interval when the run
  ends (1 minute in debug builds, 10 minutes in release builds, via
  `BuildConfig.SYNC_COOLDOWN_MINUTES`; see `AGENTS.md`), not at whatever the
  run's length would have consumed. The run's own duration is
  recorded in `lastSyncDurationMs` for diagnostics but does not shorten the
  wait. "Last sync" therefore names the moment the data was complete, not the
  moment the run began.
- A failed run does **not** update `lastSyncAt`, so it does not arm the
  cooldown: Sync now is available again immediately.

### 5.3 A sync run

**Step A — day walk (backwards on the first sync, resumable).**

- A new user's first sale date is unknown, so the first sync starts with a 90-day
  window **ending today** and walks backwards.
- Each window is fetched, parsed, ingested, and its cursor persisted as
  `backfillNext = window.start - 1 day`. A killed process resumes at that cursor.
- The walk stops at the **first 90-day window with no detail rows** (orders, KENP
  or royalties). That is exactly one empty window, not a count of empty calendar
  months; a 90-day window can span up to three months. The window is older than the
  first sale, adds no rows and does not move the stored bounds. `backfillComplete`
  flips there.
- `2007-01-01` is a safety stop only, so a malformed response can never loop
  forever.
- The log fills **newest-first**; the first window alone makes the current month
  usable. Measured on this account: 11 windows, about two minutes.
- Caveat: a publication gap longer than 90 days before the first sale would end
  the walk early. That is the accepted "until no data found" heuristic; it can be
  revisited if a real account ever hits it.

Once the backfill is complete, later syncs walk **forward** using the
`log_day_state` per-day markers. Today is always requested, even when it is
already stored, because its orders, KENP and order royalties keep arriving until
the day is over. Every day in the recent window after the settlement cutoff
(`SettlementPolicy.settledThrough(today) + 1` through yesterday) that has no
finalized marker is also requested, grouped into contiguous ranges. A day gets
its consolidated marker only after a successful fetch made once the day is at
least `DailyConsolidationPolicy.CONSOLIDATE_AFTER_DAYS` (3) days old, so a fetch
made while the day is current or fewer than three days old leaves it unmarked;
on 17 December the fetch consolidates 14 December and leaves 15 December
unfinalized. A marked
day is not requested again until settlement. A gap of several unsynced days is
therefore filled over the whole unmarked window, not only from the newest stored
day. Today's fetch leaves today unmarked so the next sync checks it again. Both
directions split at **90 days inclusive**, the API limit.

A day gets one final fetch when it is **65 days old**. The engine stores
`dailySettledThrough` in `sync_state`, starts at the oldest fetched day on the
first run, fetches the settled range in 90-day DAY windows, and advances the
watermark after each window, so a killed run resumes at the next window. The
same fetch sets the day's `settledAt` marker in `log_day_state`. Days newer than
the cutoff keep the value they had while current until their consolidated fetch;
that is the accepted temporary inaccuracy.

**Step B — monthly seed (once, then refreshed when older than a day).**

Runs after the day walk so it can use the discovered start rather than a
hard-coded floor. Backwards **12-month chunks** of the `MONTH` report, from today
to the month of the oldest active day, populate `activity_month`,
`royalty_month` and `summary_month`. Chunking keeps the request span bounded for
old accounts; a brand-new account asks for one month. The daily refresh re-reads
the previous month; after a longer gap, `MonthlyWorkbookPolicy` widens the start
to the month of `sync_state.lastMonthlySyncAt`, and queued invalidation months
can widen it further.

**Step C — daily royalties and monthly title estimates (every sync, independent of the monthly seed).**

After the seed, `syncRoyalties` runs the two remaining request families on one
royalty session, daily first:

1. `planDailyRoyalties` fetches one-day `marketplaceOverviewV2` requests for
   `marketplace_estimate_day`, newest first. Today is requested every sync; the
   recent open days are refreshed until a successful fetch made when a day is at
   least three days old marks it finalized (so a day is normally requested
   today and each day through its third day after); missing or unfinalized days with
   workbook activity are backfilled, and each contiguous missing run older than
   the consolidation window adds one day before its start as an overlap guard.
   Backfilling is hard-capped at
   `SettlementPolicy.settledThrough(today)` — the same `SETTLE_AFTER_DAYS`
   variable as the 65-day settlement functions — so a first-install sync never
   requests days older than the cap. A day at the cap gets one final fetch and a
   `settledAt` marker in `royalty_day_state`, but its rows stay in place. A day
   with no workbook activity is not requested. Each ingested day immediately
   rewrites its month's `marketplace_estimate_month` rollup.
2. `planEstimates` refreshes the current month's per-storefront `table/titles`
   snapshots (`title_marketplace_estimate_month`) for the Visual carousel's
   native per-title amounts, then fetches `chart/tooltip/titles` for the same
   month into `title_estimate_day`; the carousel rank sums those daily
   `totalRoyalty` rows. Older months queued by manual data invalidation
   (`estimate_month_state.settledAt IS NULL`) are included until their refresh
   succeeds, covering month rollover. Successful completion of each family is
   stamped in `title_estimate_sync_state`. The unfiltered `table/titles` and
   `marketplaceHistogramV2` requests are not made.
3. Settlement for 65+ old data keeps daily granularity: `planDailyRoyaltySettlement`
   fetches each old activity day one at a time into `marketplace_estimate_day`
   (native and converted values), and `syncSettledTitleMonths` fetches old
   months' `chart/tooltip/titles` daily histograms into `title_estimate_day`.
   Old title months are marked settled in `estimate_month_state` once
   `SettlementPolicy.settleable(month, today)` is true; a partial old month is
   fetched once when missing, then refreshed at the final settlement. Any other
   active month except the current one that has no daily title rows (for example
   the previous month after this feature arrives) is also fetched once so the
   all-time aggregate is complete. Months without orders or reads are skipped.
4. After the old daily settlement succeeds, `planTitleEstimateCatchUp` schedules
   older active months whose `title_estimate_sync_state` family is missing or
   predates the month end. Catch-up monthly snapshots wait for the daily
   settlement so the storefront list is populated; if an old day failed, catch-up
   is deferred to the next sync. Completed old months keep their existing
   snapshot and are not re-requested.

The session opens only when there is either daily or monthly title work. These
steps deliberately sit **outside** the 24-hour monthly-seed gate: a run whose
requests failed (expired session, network, a changed endpoint) is retried by the
very next sync instead of waiting for the daily monthly refresh. There is no
estimate refresh gate of its own: every manual sync runs the current-day
snapshot and current-month title refresh. The walk is best-effort: an API error
leaves the already-ingested workbook data alone and the next sync retries.

The estimates API is the one endpoint family that is not a file download, and it
rejects requests that do not look like the web app's own XHR calls: a bare GET
returns **400 with an empty body**. Every JSON call therefore sends
`X-Csrf-Token`, `X-Requested-With: XMLHttpRequest`, `Referer` (the royalties
page) and `Origin`, not just the cookie and CSRF token. A 400 here is silent by
design and used to leave the estimate tables empty while the workbook data
looked complete.

**Step D — ingest.**

Each workbook is parsed and merged on `Dispatchers.IO` in one Room transaction
that first deletes the covered day or month range. Orders and KENP share a key
and are combined into one `activity_day` row (absolute values, upsert), so
re-syncing a window replaces it atomically and removes rows that disappeared
from the fresh report.

A DAY workbook's `Summary` sheet is scoped to the requested range: its edge
months are partial (e.g. 1–17 October). Only the MONTH report writes
`summary_month`; the day walk would otherwise replace whole-month totals with
fragments. This is guarded by an instrumented test.

Every workbook is also written byte-for-byte to the app's private archive before
it is parsed, and the raw estimate and marketplace JSON is archived next to it. On
app start, any archived estimate month, daily marketplace snapshot, daily title
histogram or title marketplace file missing from the database is replayed; this
is both the local-test seed path and the first step of rebuilding after
corruption. Replaying is idempotent.

### 5.4 Source archive

```
files/kdp/
  estimates/2026-12.json
  marketplace/2026-12.json
  marketplace-days/2026-12-15.json
  title-days/2026-12.json
  title-marketplaces/2026-12/Amazon.com.json
  orders/month-2026-11-01_2026-12-14.xlsx
  orders/day-2026-09-16_2026-12-14.xlsx
```

- Files are stored exactly as received; nothing is recompressed or transformed.
- Order files are named by grain and requested range. Re-fetching the same range
  overwrites it; historical months are never downloaded again once the backfill
  is complete.
- Daily marketplace snapshots are named by day under `marketplace-days/`; daily
  per-title histograms live under `title-days/<month>.json`, and monthly
  per-storefront title snapshots under `title-marketplaces/<month>/`. The
  monthly `marketplace/` and unfiltered `estimates/` files are legacy archives
  from earlier builds and are still replayed when present; new syncs no longer
  write them.
- A few MB per year covers all families. The point is to allow a future parser
  or view formula to be re-derived without asking Amazon to rebuild old reports.

### 5.5 Pacing and failure

- Poll every 5 s for `SCHEDULED`, up to 72 polls (~6 minutes).
- A missing network or malformed response fails the run without touching stored
  rows; the next run resumes from the last saved cursor.
- No automatic retry or backoff. A failed run leaves `lastSyncAt` untouched, so the
  cooldown is not armed and Sync now is immediately available; only
  OkHttp's connection-level retry remains. This is deliberate: a temporary ISP
  problem should not lock the user out for a whole cooldown.
- The network gate is checked before every report request, every poll and the S3
  workbook fetch. If a "temporarily not metered" link flips back mid-run, the run
  stops with `NotUnmetered`; finished windows are already saved, so the next
  unmetered sync resumes from the cursor.

### 5.6 Checksums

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

The full sign-in and session lifecycle — hosts, cookies, capture, storage,
rotation, expiry taxonomy, security analysis and live evidence — is documented
in `LOGIN.md`. This section is the short version and must not contradict it.

### 6.1 WebView

- Compose `LoginScreen` hosting a `WebView`, opened from the Sync page.
- `javaScriptEnabled`, `domStorageEnabled` on; file and content access off; mixed
  content never allowed; popups disabled.
- No password/form autofill touching: the app never reads the fields.
- A `WebViewClient` watches for the post-login URL and captures the cookie header
  for `kdpreports.amazon.com`, `author.amazon.com`, `www.amazon.com` and
  `kdp.amazon.com`. Each host's header includes the parent-domain `.amazon.com`
  cookies, but the headers are stored separately so one host cannot overwrite
  another's session values.
- Detection is the same check the desktop Chrome probes used: the page has landed on
  `/reports` **and** the cookie string contains `at-main=` or `sess-at-main=` plus
  `session-id=`. The app reads the WebView's own cookie jar, so there is deliberately
  no "paste cookies" screen: a bearer session in the clipboard would add a leak path
  for no benefit.
- If the page lands on `/reports` with a usable cookie, capture it and **validate it
  before closing**: `SyncViewModel.saveSession` stores the headers and calls
  `SyncEngine.validateSession`, which makes one authenticated `GET /royalties`
  (`KdpClient.probeSession`) outside the sync cooldown. The login screen stays open
  while this runs. A real sign-in/challenge page or `401` is shown as a hint; a
  transient page is `UnexpectedPage` and keeps the capture; a signed-in account that
  KDP refuses is `NotAuthorized`, not an expiry.
- The top-bar tick is a manual fallback; tapping it before sign-in shows a short hint.
- The WebView is destroyed when the screen leaves composition. Cookies are left in
  place so a later connect is instant; an expiry also leaves them in place, and only
  explicit **Disconnect** clears them. The jar is the device-trust store, so it is not
  cleared after capture.

**Amazon account vs KDP account.** KDP uses the same credentials as an Amazon
customer account, and a shopping account can sign in to KDP and receive an empty
KDP profile. There is therefore no unambiguous "this Amazon account has no KDP
account" state to detect: "never published anything" and "published but no sales in
the synced range" look the same to the app. The app deliberately does not guess.
It treats a successful report fetch with zero detail rows as a valid empty account
and shows connected-but-empty copy. An HTTP 401/403 from the report endpoint would
be an unambiguous refusal, so it is surfaced as `KdpException.NotAuthorized`; that
keeps the valid Amazon session and asks the user to disconnect and sign in with the
publishing account.

### 6.2 Storage

- Cookies are sensitive bearer credentials: a JSON object of host → header is
  encrypted as an AES-GCM blob (random IV) in private `SharedPreferences`, with a
  device-bound Android Keystore key. `security-crypto` is not used. A legacy flat
  header from 0.0.2 is migrated to both API hosts on first load.
- No password, no username, no email is ever read or stored.
- "Sign out" (Disconnect) wipes the cookie blob and clears WebView cookies; local
  log data stays. A session expiry does not.

### 6.3 HTTP client

- OkHttp. Each request sends the captured header for the host being called as a raw
  `Cookie` header. There is no shared cookie jar: KDP and Author Central cannot see each
  other's host-specific cookies.
- `AmazonCookieInterceptor` is a **network** interceptor. It runs on every request and
  every redirect hop, replaces `Cookie` with the target API host's own header, and removes
  it entirely for `www.amazon.com`, `kdp.amazon.com`, S3 and any other host. This is the
  redirect-scope guarantee, not an after-the-fact check.
- The presigned S3 GET is built as a separate request with no headers, so the session
  can never leak there.
- Redirects allowed; timeouts 30 s connect / 60 s read / 30 s write.
- Verified with a plain HTTP client: no browser UA or special headers are required.

### 6.4 Expiry

- Only a real Amazon sign-in/challenge page (by final URL, or by page content as a
  fallback) is `SessionExpired`. A report POST whose redirect chain passed through
  `/ax/claim` is retried once (OkHttp turns the redirected POST into a GET); if it still
  ends in the claim page, `KdpClient` throws `ClaimRequired`. `SyncViewModel` opens
  `LoginScreen` in automatic-refresh mode once: a WebView loads `/reports/orders` with
  the persistent jar behind a spinner, captures/validates the session and resumes the
  manual sync. A real sign-in page reveals the normal login UI; a surviving claim bounce
  or cancel falls back to `SessionExpired` / Reconnect. Any other HTML page is
  `UnexpectedPage`, a transient failure that does not touch the credential.
- The post-capture probe (`GET /royalties`) is the first authenticated check and
  runs outside the cooldown, so a bad capture is reported while the WebView is
  still open.
- On expiry the stored headers and the WebView jar are **kept**, and the Sync
  screen offers **Sign in again → Reconnect**. Only explicit **Disconnect** clears
  them. Keeping the jar is what allows a password-only reconnect.
- `needsReconnect` is persisted in `CookieStore`, so a process restart shows the
  reconnect card instead of a false **Connected**. A successful validation or
  sync clears it.
- `Set-Cookie` is merged only from authenticated Amazon responses, never from a
  sign-in/challenge page, and only into the responding host's header.

---

## 7. UI / UX

### 7.1 Navigation

Four bottom-bar destinations, left to right:

- **Day** — the three-day card: today and the two days before it, with KENP
  pages and paid/free orders from the daily Log workbooks, and KENP-inclusive
  native-currency royalties from the one-day `marketplaceOverviewV2` snapshots.
  There is no projection or Change column.
- **Month** (default) — the dashboard formerly labelled Home: two monthly-stat
  tables, current and projected.
- **Ever** — all-time performance over the complete data set, with a Detail/Visual
  switch: Detail is the all-time totals table, and Visual is the five reorderable
  cards (BSR, Royalties, KENP, Top marketplaces, Royalty sources).
- **Log** — the daily document.

The Settings startup choices are Day, Month (Detail), Month (Visual), Ever
(Detail), Ever (Visual), and Log. Sync and Settings are no longer startup
choices; legacy stored names map forward (`HOME_DETAIL`/`HOME_VISUAL` to the
Month views, removed `SYNC`/`SETTINGS` values to Month Detail).

The **Sync** screen (connection state, sync now, disconnect, local-data summary,
and the unconsolidated-data invalidation card) is not a bottom-bar destination:
the top-bar sync control only opens it; the Sync now button starts a run.

About lives in a modal opened by tapping the wordmark/name in the top bar.
Holding that wordmark/name for five seconds opens the hidden reset confirmation
instead; a short tap still opens About. The reset modal explains that all sales
data, archives, covers, settings and the Amazon sign-in are permanently deleted,
and that a running sync is allowed to finish first. On confirmation the app
waits for any running sync and archive replay, clears the Room tables, all
private files and cache, resets settings, clears the cookie store and Keystore
key, clears WebView cookies/storage, drops the in-memory cover cache, and opens
a fresh `MainActivity` task; cancel or tapping outside closes the modal without
changing anything.

### 7.2 The Log screen (milestone deliverable)

- Top bar: "Logophilia Embers" (the long name, since the logo does not fit there) and
  the tagline; tapping either opens About.
- The page body starts directly under the top bar, so no screen heading is repeated.
- A **month pager**: the selected month is centred, with a **first-page** glyph
  (`|<`) flush left and a **last-page** glyph (`>|`) flush right, both aligned to the
  day cards' edges rather than the screen edge. One chevron sits just inside each edge
  glyph, separated by a 20 dp gap so the 48 dp targets cannot be confused. Tapping the
  month opens a year selector plus a 3×4 month grid for direct jumps; the edge glyphs
  jump to the first and last stored month, and months with no activity are disabled in
  the grid. This replaces the old horizontal chip row, which needed a lot of swiping
  and would not scale to accounts with years of history.
- **Continuous history**: reaching the bottom of the list appends the next older month
  in place, and repeats until the first stored month. A small spinner marks the
  boundary. The month pager follows the list: when a day from another month reaches
  the top of the viewport, the pager shows that month. The last-page glyph (enabled
  when the shown month is not the newest) returns to the top.
- A scrolling **document**: one card per day, **newest first**. The date header is
  not sticky.
  - Header: the weekday in the label tier (`SUNDAY`) above `13 December 2026` in
    `titleMedium` (18 sp).
  - Under it, one row per title that had activity that day.
  - Rows are separated by the same soft rule as the Month tables (the theme outline at
    60% alpha), including a rule under the date header.
  - Row: three top-aligned columns — a 44×70 cover thumbnail (1:1.6, the ratio
    Amazon asks for; the CDN's 313×500 rounds to it), the title (as many
    lines as it needs, no ellipsis), and the badges stacked one per line at the
    right. Badges are not centred against a wrapped title; each column starts at
    the same top edge. The cover is cached from the ASIN during sync; until then a
    quiet monogram holds the place. Tapping a cover opens it full-window over the
    dimmed page with a 24 dp inset; another tap dismisses it.
  - **Orders badge**: copper chip, dark ink text, paid+free units: `0+5`.
  - **KENP badge**: cobalt chip, page count only: `327`. Light mode uses white
    text; dark mode inverts to the website's light cobalt with deep-cobalt text.
  - If a title had both, show both chips side by side.
  - Tapping either badge opens one compact card for that title and day, one fact
    per line: `0 paid orders`, `1 free order`, `44 KENP reads` (only the groups the
    row has). The card is a non-focusable popup with no scrim, so the rest of the
    screen and the bottom bar stay usable. Tapping the open badge again leaves it
    open; tapping the row's other badge also keeps it. Any other tap closes it
    without swallowing that tap, as do scrolling and a month change. Opening
    another row's badge replaces it.
  - Rows are ordered by combined units, then KENP pages, descending.
- Days with no activity are simply absent (never a "no data" error row).
- Empty state: a simple card saying there are no log entries yet, telling the user
  to tap the top-bar Sync icon to open the Sync page and connect KDP (or import
  reports when connected), with an **Open Sync** navigation button, plus the
  privacy note. There is no wordmark, no Connect KDP button and no legend here.
- Non-empty list: starts with a single compact **How entries read** line (an
  information glyph followed by the label, no card) above the day cards. Tapping
  it opens a non-focusable popover with the legend content: sample title, the
  orders/KENP badges, and the explanation. Only one popover is open at a time.
  Tapping the line toggles it; any other tap anywhere in the app window (top bar,
  bottom bar, list or the popover itself), scrolling or a month change closes it.
  The app-root press observer closes it without consuming the tap, so a control
  tapped while it was open still performs its action. The list ends with the
  privacy note. Sync timing lives on the Sync page; there is no "updated at"
  footer.
- Pull-to-refresh is not planned; the Sync page is the only way to refresh.
- Log loads its raw rows once on initial open and after the post-sync snapshot
  trigger; it has no Room observer flows, so it does not change while a sync runs
  or after a cycle that wrote no data.
- No charts and no totals clutter in the log; the Month tab carries the monthly tables.

Typography is deliberately large: day header 18 sp, body (book titles, status lines,
paragraphs) 18 sp, badge 14–15 sp, minimum touch target 48 dp.

### 7.3 Month dashboard (formerly Home)

A left/right **Detail / Visual** switch sits centred above the content. Detail is
the two tables described below; Visual is the monthly carousel described at the end
of this section. The switch is a reusable control (§8.4), not a one-off.

Month reads its precomputed monthly snapshot once after a data-changing sync
(or on resume for the system's current/previous month) instead of observing the
source tables; see §3.7. The first overview is headed with the current month's full name (e.g.
**December**), followed by the **Current** switch, and is a four-column
comparison of the previous and current calendar months:

- Rows: KENP pages, Ebooks (paid), Ebooks (free), Royalties.
- The month columns are summed directly from the daily rows (`activity_day` for
  KENP and orders; `marketplace_estimate_day` for royalties), headed by the
  locale's short month names, uppercased (`NOV`, `DEC`). The monthly Summary
  sheet and monthly rollup are only fallbacks for months without daily rows, so
  the tables never show a stale monthly value while fresher daily data exists.
  The month title sits alone at the card's 20 dp top padding. The compact
  Current/Projected switch sits at the bottom of the card, below the royalty
  currency rows and above the footnote notes, so it is not crowded against the
  screen's Detail/Visual switch.
- The **Change** column is `current × 100 / previous`: 100% is flat, below 100%
  is a decline (red), 100% or more is growth (green). A zero previous month
  shows `—`. Each cell prints the number with the locale's percent symbol
  (`66.67%`, `66,67 %`).
- Royalties are never summed across currencies. The Royalties row is a heavier
  base-currency **Total** (the royalties dashboard's `Total` column, summed across
  marketplaces and already converted by KDP), followed by one indented line per
  native currency in alphabetical code order (`EUR`, `GBP`, `USD`, …), each with
  its own two amounts and percentage; a currency absent in a month shows `—`.
  The base-currency Total row uses the same full-width flat
  `surfaceContainerHighest` highlight as Day (and Ever Detail), with the row
  content still inset 20 dp so columns stay aligned.
- The total and its percentage are set in a semi-bold face so the converted figure
  stands out from the per-currency detail. A footnote names the base currency:
  "Royalty totals are in the account's base currency (EUR)." It is omitted only
  before any estimate has been captured, when the code is unknown.
- Every table row — labels, month values, percentages, currency codes — is set in
  body copy (EB Garamond 18 sp), the same face and size as running text elsewhere.
  Only the column headings use the small label tier (Comfortaa).
- When both months are empty, the card says there are no monthly totals yet.

The second overview, the same card with **Projected** selected, repeats the
four-column table with each month scaled to a full month: `total ÷ days covered ×
days in month`. Days covered run from the first of the month through the newest day the
sync fetched (KDP sheets are sparse and this app treats an absent day as zero,
so the requested window end is the denominator). A finished month comes back
unchanged; a month still in progress is projected. The percentage column compares
the two projections with the same rule and colours; counts are printed rounded
and royalties to two decimals. A footnote states how many days the projection
used, and is omitted when the month is already complete. The base-currency note
stays above it, because the Total row is still converted.

Per-currency lines stay the Detail view, but the Royalties heading now carries the
royalties dashboard's converted `Total` for the month, so the two months compare as
one base-currency figure. The Summary sheet lists royalties as separate
native-currency columns and carries no exchange rate, so the per-currency lines
never invent a converted total; the total is summed from the daily
`marketplace_estimate_day` snapshots (with the monthly rollup as fallback only
when no daily rows exist). The royalties page also provides converted per-title
figures — in the account's base currency and including an estimated KENP share,
summed from the per-storefront `table/titles` responses — and that converted
figure is the ranking key for the Visual carousel.

#### Overview card

The first card on a fresh install is **Overview**, with three stacked sections:
**Royalties (EUR)** (the current month's converted `royaltyTotal`, base currency
in parentheses), **Orders** (current `paidEbooks + freeEbooks`) and **KENP**
(current `kenp`). Section headers use `labelSmall` like the chart axis labels
and pie country names. The card measures the widest of the three formatted
numbers and fits it to 75% of its content width, then applies that same font
size to all three right-aligned numbers. Numbers are drawn on a Canvas via an
Android Paint using the EB Garamond resource and placed against the tight digit
text bounds (ignoring the font's taller parenthesis/accent ascent and excess
line box), so the header-to-number spacing stays compact. Missing royalties show
`—`; counts use the Detail table's rounded formatting.

#### Rolling Royalties chart

The next card on a fresh install is **Royalties**, a rolling 30-day chart using
the Book trends template. It plots the daily converted base-currency royalty
total (`SUM(amount)` from the existing `marketplace_estimate_day` rows over the
same today−30..today window, zero-filled), computed on Home load by
`EmbersRepository.royaltyTrend(today)` with no new storage or schema migration.
The y-axis label is the account's base currency in lowercase small label text
where Book trends says "units". Tapping or swiping a day opens the shared
non-focusable popover with the long-form date, then that day's native
local-currency amounts in alphabetical code order (`GBP 1.20`, `USD 6.83`, or
`—` when the day has no native rows). The card is always present, shares the
outside-tap/page-scroll dismissal with Book trends, and is reorderable like the
other cards; an existing stored order keeps its sequence and appends the new
card at the end, while the default order lists it first.

#### The Visual carousel

Visual ranks this month's titles by KDP's converted estimate and presents them as a
horizontal carousel, one card per title:

- Order is by the base-currency estimate when it has been synced: converted
  `TotalRoyalties` summed from the daily `chart/tooltip/titles` rows
  (`title_estimate_day`), with the monthly per-storefront converted sum as
  fallback when daily title rows are absent. This is the only authoritative
  cross-currency total available, and it is what makes a KENP-only title rank
  correctly. The native amounts under the cover are display-only and never
  influence the order. If a title is missing while other titles have
  estimates, it ranks last rather than mixing a native sum into the order; only a
  month with no estimates at all falls back to the absolute native sum. Ties fall
  back to the title, so the order never jitters between recompositions or syncs.
- A card is the cached cover at 1:1.6 (120×192 dp), with the month's royalties
  beneath it in body copy, one line per currency in alphabetical code order
  (`GBP 0.86`, `USD 5.08`). Native
  amounts stay split by currency, the same rule as the tables, because they
  indicate regional performance. They come from the royalties page's
  per-marketplace `table/titles` snapshot, which includes KENP, so a KENP-only
  title shows the dollars and pounds it actually earned rather than a converted
  estimate. The order workbook is only a fallback for months captured before that
  snapshot existed. Tapping the cover opens the same full-window viewer as the Log
  rows; another tap dismisses it.
- Titles with no royalty this month are left out rather than padded with zeros.
- Arrows overlay each edge while there is more to scroll and step one card at a
  time; the row is also swipeable. Both ends carry a 48 dp gutter so an arrow does
  not sit on the first or last card at rest. Arrows are held 20 dp off the screen
  edge — the same margin the rest of the app uses — so a curved display does not
  clip them, and they are pinned to the cover's centre rather than centred on the
  row, so they do not move when a two-currency card joins the viewport.
- Swipes snap to the start of a card, so the row always comes to rest on the same
  48 dp gutter the first card uses at launch; it never stops with a card half under
  an arrow.
- A month with no royalties shows one line of body copy instead of an empty row.
- Covers use the same local cache as the log; a missing file falls back to the
  placeholder tile. Nothing is fetched from the network for this view.

Below the carousel, **Book trends** overlays three daily workbook series over
the last 30 days, today included: **Kindle+** pages read, paid orders and free
orders. Days run oldest to newest; the x-axis names only -30 (at the left edge)
and -15 (at the midpoint), both left-aligned on the point they mark, with "days"
at the right. Every absent day is a real zero, so the x-axis stays continuous
and a delayed today simply reads zero. The y-axis is labelled "units" inside the
plot. Each series is divided by its own peak, so all three peaks meet the top
and the chart compares shape rather than magnitude. Fills are 20% translucent
and the lines are hairlines, drawn cobalt/copper/green (lifted in dark mode) so
overlapping areas remain readable. A single-line legend under the chart names
them. The chart is always drawn, even for a brand-new account: no row means no
sale, so a short history is an honest zero baseline rather than a reason to
hide the card. Tapping a day opens a Log-style card with a long-form date, then
Kindle+ reads, paid orders and free orders for that day; swiping horizontally
inside the plot moves the card from day to day without lifting the finger. Every
line is always present, so zero values are shown as zeros and the card always
has four lines. The card closes on a tap anywhere outside the plot (including
the card itself) or on a page scroll. The observer sits on the whole Month
screen (`HomeScreen`), so the Detail/Visual switch row above the cards counts as
outside even where a tap lands on its padding or beside its track.

Below Book trends, **Top marketplaces** shows the same month's royalty share by
marketplace as a pie chart, largest region first. The values are summed directly
from the daily `marketplace_estimate_day` snapshots — each day's
`TotalRoyaltiesInPreferredCurrency`, which is order royalties plus KENP already
converted to the account's base currency. The monthly rollup is only a fallback
when a month has no daily rows. This is the figure the royalties dashboard prints,
so the pie does not sum native order rows and understate read-heavy regions.

The card splits its content width 50/50: the pie fills the left half at a 1:1
ratio, and the legend is a left-aligned column on the right. Both cards use the
same split, so their pies are always the same size regardless of how wide a
label is. Entries are separated by the same `RowDivider` used by the Detail
tables, spanning the legend column's full width. Each row shows the region's
percentage in body Garamond at the title's size, with the country name (`United
Kingdom`, `Germany`, `Australia`) in small print beneath it, in the slice's
colour. Storefront ids are mapped to country names in the data layer.

A marketplace that KDP reports at exactly zero had no activity and is left out of
both the pie and the legend. Every marketplace below 1% of the total is bundled
into one slice whose legend label lists the included countries in percentage
order (not the word "Other"); the legend label wraps when long, and the bundled
slice is always the last legend item regardless of its combined percentage. The
whole Visual side scrolls vertically when the legend grows beyond the screen.

Below it, **Royalty sources** uses the same layout and sums the same daily
`marketplace_estimate_day` rows to split the month's royalties into **Kindle+**
(KENP pages read) and **Orders**. The two shares are the daily `orderAmount` and
`pagesReadAmount` sums (falling back to the monthly rollup only when no daily
rows exist), so this pie's total equals the marketplace pie's total exactly.
Kindle+ is listed first and Orders second, each with its percentage; an exactly
zero side is omitted like a zero marketplace.

The carousel reserves the tallest card's height, based on the largest number of
currency lines in the month, so a two-currency card entering or leaving the
viewport never pushes the pie up or down.

Every card on the Visual side — Overview, Royalties, the carousel, Book trends
and both pies — carries a grabber at its top-right: a 2×3 grid of small dots, aligned with the card's
20 dp content padding rather than hugging the border. Dragging the grabber lifts the card, follows the finger and drops it into
a new position; the other cards slide to close the gap it left and open one where
it will land. The page scrolls automatically when the finger nears either edge, so
a card can be carried across a long view. The drop slot follows the finger rather
than the dragged card's centre, so a card can be carried above the topmost card
while the finger is still inside the scroll view; cards outside the viewport are
measured from their unclipped position rather than their clipped window bounds.
The order is stored with the app's
settings and survives tab switches and restarts. A card that is hidden for the
current month (an empty carousel, a zero pie) keeps its slot and returns in the
same place. When the month has activity but KDP's royalty estimate never arrived,
the two estimate-driven pies would be hidden with no trace; a one-line note under
the view toggle says so and promises the next sync retry, so a best-effort
estimate failure is never mistaken for zero royalties. TalkBack exposes **Move up**
and **Move down** actions on the grabber for users who cannot drag.

### 7.4 Day dashboard

One card, with no Detail/Visual switch and no Current/Projected switch: the
projection has no meaning at this grain, so only the "current" table exists.

- The card is headed by today's full weekday name (e.g. **Wednesday**).
- The three numeric columns are today-2, today-1 and today, headed by the
  locale's short weekday names, uppercased (`MON`, `TUE`, `WED`). There is no
  Change column; the third column is today's own figure, not a ratio. Tapping
  anywhere in a day column — header, values, or vertical gaps — selects that
  day; the hit test uses the table's column weights and ignores the label column,
  so there are no dead gaps inside the day columns. The selected header uses the
  primary colour and semi-bold weight; today is selected by default.
- Rows: KENP pages, Orders (paid), Orders (free), Royalties.
- KENP and order figures come from `activity_day`, the daily Log workbooks,
  summed across titles and marketplaces. A day with no row is a real zero, the
  same rule as Book trends and the Log.
- Royalties come from `marketplace_estimate_day`, the one-day
  `marketplaceOverviewV2` snapshots that include KENP. The bold **Royalties**
  row carries each day's converted base-currency total (`SUM(amount)`), matching
  Month Detail's Total row; a missing day reads `—`. Like Hermes Vault's
  alternating rows, the row uses a full-width flat `surfaceContainerHighest`
  shade (no rounding or extra inset) with the normal 20 dp content padding, so
  columns stay left/right aligned; the shade is slightly stronger than Hermes'
  subtle alternation. The light/dark surface-container ladder is defined in the
  brand palette. Below it, one indented line
  per native currency in alphabetical code order groups each storefront's
  `nativeAmount`; a currency that is zero or absent on a particular day reads
  `—`. When no currency has a non-zero amount in the window, one blank currency
  line with three dashes stands in, mirroring the Month card's empty-royalty
  line. A small note below the table reads "Royalty totals are in the account's
  base currency (XXX)." when the base currency is known, matching Month Detail.
- The window always ends on today's calendar date, not on the newest stored
  day. KDP's reports lag, so the newest column may read zero and the royalty
  section may still be dashes until the next sync. That is deliberate: moving
  the window backwards would silently change what "today" means.
- A second card below the table lists every title affected on the selected day,
  without repeating the weekday or adding a card title. Each row uses the Log
  view's shared `TitleActivityRow`: cover left, title and best paid BSR middle,
  order and KENP chips right, with the same metric-details and BSR-date popups.
  Rows are sorted by combined units + pages descending, then title, matching the
  Log view. A selected day with no activity shows a muted "No book activity yet
  today." line for today or "No book activity on this day." for a past day. The
  rows come from `activity_day` for the selected date, joined with `title_bsr`
  for the round's rank and date.
- `DayViewModel` loads the three-day window and all three days' title lists
  once from the post-sync snapshot trigger (and on resume, so "today" follows the
  system date); it has no Room observer flows. Unit tests cover the three-day
  assembly and marketplace-currency grouping (`DailyOverviewTest`), the currency
  union/order and day-column hit testing (`DayMathTest`), the title row
  ordering/BSR mapping (`TitleActivityTest`) and the daily fetch planner
  (`DailyRoyaltyPlannerTest`).

### 7.5 Ever dashboard

The Ever tab follows the Month pattern with a **Detail / Visual** switch at the
top.

Visual has five reorderable cards using the same card layouts, spacing, overlay
arrows and grabber drag handle as the Month Visual page: three book carousels
followed by the **Top marketplaces** and **Royalty sources** pies. Their order is
stored in the `ever_order` setting (`EverCard.BSR`, `EverCard.ROYALTIES`,
`EverCard.KENP`, `EverCard.MARKETPLACE`, `EverCard.SOURCE`; default in that
order). The two pies
reuse the shared Month pie components and are wired to all-time sums over
`marketplace_estimate_day`: `amount` per marketplace for Top marketplaces, and
`orderAmount` / `pagesReadAmount` across all days for Royalty sources. They have
the same 20 dp card inset, positive-slice filtering and Top marketplaces <1%
country bundling as Month.

The three book carousels share a compact visible caption row above the covers:
`titleSmall` at the 20 dp left keyline, with the cover top padding tightened so
each caption costs about 18 dp of height. The captions are **Bestseller rank**,
**Royalties (<base currency>)** and **KENP**; the same labels are used for the
grabber accessibility names. The grabber uses a per-card `handleTopInset` so on
carousels its lowest dot row sits on the caption's text baseline (measured with
`TextMeasurer`, kept off punctuation descenders), while the pie cards keep their
20 dp inset. The Month Visual carousel uses the same caption component with its
existing string label.

**Bestseller rank carousel**

It lists all known titles and ranks them by the best paid Sales Rank stored in
`title_bsr`:

- Lower paid BSR ranks first. Titles with no paid BSR sort after every
  paid-ranked title and use their free BSR as the secondary key (lower free BSR
  first); titles with neither rank appear last. Equal keys fall back to title
  then ASIN. Missing ranks are never treated as zero.
- Each card shows the cached cover and two lines beneath it: paid BSR first and
  free BSR second (`#<rank>` each, or `-` when that rank is absent). Paid and
  free ranks are never swapped or omitted, so the first line is always paid and
  the second always free. Present ranks are primary-colour links; either line
  opens the same non-focusable popover with up to two lines: "Highest paid BSR on
  <date>" and "Highest free BSR on <date>" from `title_bsr`'s
  `bestPaidDate`/`bestFreeDate`. Missing ranks stay muted `-` and are not links.
  The popover closes on an outside tap or any scroll, matching the Log/Day BSR
  popover; tapping another link switches it. The outside-press observer lives at
  the `EverScreen` root, above the Detail/Visual switch, so its padding cannot
  swallow the closing tap (the same fix used on Month Visual). Tapping the cover
  still opens the shared cover viewer. Sorting still uses paid BSR only.

**KENP carousel**

It lists every known title from the `title` table with its lifetime KENP pages,
summed from `activity_day.pagesRead` with a `LEFT JOIN` so titles with no logged
reads stay in the list with `0`. It sorts by total pages descending, ties by
title then ASIN. Under each cover is one plain count (`31,993`; zero shows `0` in
the muted ink). The card uses the same carousel dimensions, arrows, cover viewer
and grabber as the other two book carousels.

**Royalties carousel**

It lists titles with positive all-time royalties, sorted by the aggregate
converted base-currency total summed from every `title_estimate_day` row
(highest revenue first; ties by title then ASIN). The base currency code is in
the caption (`Royalties (EUR)`), so each cover shows just the number. Missing
historical months' daily title rows are backfilled once by the settlement pass
so the aggregate covers the complete data set.

Detail is one card headed **Ever**, with the same metrics as the Day card
summed across every stored day:

- Two columns only: the label (`KENP pages`, `Orders (paid)`, `Orders (free)`,
  `Royalties`) and the accumulated total number, right-aligned. There is no
  projection switch and no Change column.
- KENP pages, paid orders and free orders are summed directly from every
  `activity_day` row.
- Royalties show a semi-bold converted **Total** in the account's base currency,
  followed by one indented native-currency line per storefront currency in
  alphabetical code order. Both come directly from `marketplace_estimate_day`:
  the converted total sums `amount`, and native lines group `nativeAmount` by
  currency. A footnote names the base currency when known.
- `EverViewModel` loads the precomputed `ever` snapshot once from the post-sync
  trigger instead of observing or recalculating source tables; the totals,
  BSR/KENP/royalty carousels and both pies are all built once by the snapshot
  builder after a data-changing sync (and once on migration seed). Unit tests
  cover the native-currency ordering, BSR/KENP/royalty sorting (`EverMathTest`)
  and Ever card order (`VisualOrderTest`).

### 7.6 Sync screen

- The connection status ("Connected" / "Not connected") is a heading in Comfortaa;
  the supporting line stays body copy.
- **Unmetered only.** Sync now is disabled on a metered connection, and the screen
  says "Sync only available over unmetered connections." Offline, the button is
  disabled without extra copy. The status follows network changes live; no reload.
- Progress: "Building your monthly history…", "Asking KDP for 1 Dec – 13 Dec (2 of 5)…",
  "Reading 1 Dec – 13 Dec (2 of 5)…", "Fetching daily royalties (1 of 1 days)…",
  "Fetching monthly title estimates (1 of 1 months)…", "Settling older royalties (1 of 26)…",
  "Checking sales ranks…", "Checking covers (3 of 29)…", "Almost there…". The backwards
  walk does not know the window count until it finds the first sale, so it reports an
  open range.
- Honest copy about what is happening. The sync runs while the screen is open; there is
  no cancel control, and the app stays navigable while a small run finishes.
- On success: "Sync complete" and "Your local data is complete and up to date." The
  window count is not shown; it is a request detail the reader cannot act on. When
  optional subtasks (daily royalties, monthly title estimates, sales ranks, book
  covers) could not be updated while the rest of the run succeeded, the same
  non-error success heading is kept with a detail naming those categories and a note
  that Embers will attempt them again automatically on the next sync.
- On failure: "Sync failed", the plain-language cause (session expired / Amazon busy /
  bad range), and "Nothing is lost. The next sync fetches whatever is missing." Sync
  now becomes available again immediately — a failure does not start the
  cooldown — and there is no separate Retry button.
- Disconnect sits at the end of the card, away from Sync now, as an error-coloured
  button sized to its label. It confirms first: the saved Amazon sign-in is deleted, the
  sales data stays, and reconnecting may need a password and a new verification code.
  Tapping the scrim, the back key or Cancel dismisses the dialog without disconnecting.
  There is no data-wipe action in Disconnect; the separate hidden Reset app action
  clears everything after confirmation.
- Local-data summary: number of days and ASINs, with the stored date range.
- The **Invalidate unconsolidated data** action is hidden behind a five-second
  hold on the Sync page's **Sync now** button (the same gesture pattern as the
  top-bar reset); the old visible danger card is gone. A normal tap still starts
  a sync, and the long hold opens the unchanged confirmation dialog without
  also starting a sync. It warns that all unconsolidated data (the open 65-day
  window plus one overlap day for timezone differences) will be downloaded
  again on the next sync, that exchange-rate fluctuations, Amazon-side caching
  and other edge cases can cause minor divergence from the KDP dashboard, and
  that after 65 days Amazon finalizes royalty payments and the data is settled
  anyway. It notes the action is not recommended for daily use and is limited
  to once a day. Confirming calls `SyncScreenViewModel.invalidateUnconsolidatedData()`:
  `EmbersRepository.invalidateUnconsolidatedData(today)` clears `finalizedAt` and
  `settledAt` in `log_day_state` and `royalty_day_state` for
  `SettlementPolicy.invalidationStart(today)` (`settledThrough`, giving the open
  65-day window plus one overlap day) through today, queues pending title-estimate
  refreshes for every month touched, rewinds `sync_state.dailySettledThrough` to
  the day before that range if needed, and clears `lastMonthlySyncAt` so the next
  sync refreshes the monthly workbook over the affected month range too.
  `planEstimates` includes the pending months so title estimates are refreshed
  even if the month rolls over before the next sync; existing data rows stay in
  place until replacements arrive. The usage date is persisted as
  `SettingsStore`'s `lastInvalidationDate`. On the same calendar day the dialog
  offers only Close; while a sync is running the hidden hold does not trigger.
- Optional subtasks that fail without failing the run are named in
  `SyncOutcome.Success.incomplete` (`SyncIncomplete`: daily royalties, monthly
  title estimates, sales ranks, book covers). The Sync screen keeps the calm
  success colour, lists the lagging categories, and says they will be attempted
  again automatically with the next sync; the failure is never shown as an error
  text or an error colour.

---

## 8. Design system

Brand-derived. The light theme is the warm brand palette; the dark theme follows the
website's cobalt ladder, so it no longer uses Douglas Fir as its background. Both
themes are contrast-checked numerically against WCAG 2.1.

### 8.1 Palette

Use Material 3 **colour roles** everywhere (no raw hex in composables), so light/dark
switch automatically and components stay semantically correct. Roles are derived from the
brand palette but adjusted to pass WCAG AA. Verified ratios in the last column.

| M3 role | Light | Dark | Checked |
|---|---|---|---|
| `primary` | Deep PMS265 `#6F43A8` | Rich Gold `#C8B273` | on background **5.50** / **6.19** |
| `onPrimary` | `#FFFFFF` | Deep cobalt `#1E2E46` | on primary **6.90** / **6.19** |
| `primaryContainer` | `#E9DDFF` | `#60522E` | |
| `onPrimaryContainer` | `#2A0A4A` | `#F4E4B8` | **13.10** / **6.06** |
| `secondary` (KENP) | Cobalt `#416392` | Light cobalt `#C8DEF8` | on background **4.89** / **9.38** |
| `onSecondary` | `#FFFFFF` | `#1E2E46` | on secondary **6.13** / **9.94** |
| `secondaryContainer` | `#D7E3F7` | `#355179` | |
| `onSecondaryContainer` | `#0B2440` | Rich Gold `#C8B273` | **12.10** / **3.87** (icon), **5.02** (label) |
| `tertiary` (orders text) | Deep copper `#7A4A2E` | Light copper `#E0B49B` | on background **5.88** / **6.86** |
| `onTertiary` | `#FFFFFF` | `#3A1B0C` | **7.38** / **8.32** |
| `tertiaryContainer` | `#F6D9C8` | `#4A2A1A` | |
| `onTertiaryContainer` | `#2E1406` | `#F6D9C8` | **12.86** / **9.58** |
| `error` | Deep rhodamine `#A81F5E` | `#FFB1CE` | on background **5.54** / **7.64** |
| `onError` | `#FFFFFF` | `#4A0025` | **6.95** / **9.43** |
| `background` | Pearled Ivory `#F0E4D2` | Deep cobalt `#20324E` | |
| `onBackground` | Ink `#1C1B1F` | Warm ivory `#FAF6EE` | **13.65** / **11.97** |
| `surface` | `#FAF4EA` | Cobalt `#2A4061` | |
| `onSurface` | `#1C1B1F` | `#FAF6EE` | **15.66** / **9.72** |
| `surfaceVariant` | `#E7DCCB` | Cobalt `#2A4061` | |
| `onSurfaceVariant` | `#5F5A53` | Ultimate Gray lifted `#A9ABAD` | **6.24** / **4.55** |
| `outline` | `#8A8075` | Ultimate Gray `#939597` | 3.54 / 3.49 (UI only) |
| `outlineVariant` | `#D6C8B4` | `#4C6E9E` | |

Dark mode follows the website's cobalt ladder: `#20324E` background, `#2A4061` cards and
`#355179` selected navigation container, with `#1E2E46` as the deepest container. Rich
Gold is the active/selected ink (nav icon, selected label, section labels, radio buttons,
primary buttons); Ultimate Gray is the muted-text grey, lifted slightly to `#A9ABAD` so
it still passes AA on the cobalt surfaces. Douglas Fir stays as the light theme's growth
accent.

Metric chips encode data, so their colours live in the active `EmbersThemeSpec`
rather than hard-coded branches:

- **KENP chip** — light mode: fill `secondary` (`#416392`), text `#FFFFFF`
  (**6.13**). Dark mode: fill `#C8DEF8` (the website's light cobalt) with `#1E2E46`
  text (**9.94**), because cobalt-on-cobalt would disappear on the new background.
  Custom tokens: `DarkKenpChip` / `OnDarkKenpChip`.
- **Orders chip** — fill Orders Copper `#C47E5A`, text `#24211C` (**4.95**). This is a
  custom token, not `tertiary` (which is the darker text colour).
- **CRT themes** — four complete fixed palettes, with no light/dark polarity
  field, so an explicit theme never changes with Android's system setting:
  - **Phosphor P3 / P31** — colours are generated from the single phosphor hue:
    P3 amber `h=41.41°` (`#FFB000`) and P31 green `h=120°` (`#33FF33`), with
    saturation fixed at 1.0. Surfaces use near-black shades of that hue;
    foregrounds use the base or lighter shades. Key checked ratios on
    background/surface: P3 primary 10.49, onSurface 12.91, onSurfaceVariant
    7.34, tertiary 6.75, outline 5.24; P31 primary 14.08, onSurface 13.00,
    onSurfaceVariant 9.35, tertiary 8.76, outline 6.70. KENP/Orders chips,
    marketplace pie slices (12 lightness shades), trend lines and
    error/growth roles all stay in that one hue.
  - **Commodore 64** — the exact 16-colour Pepto VIC-II palette with no shading
    or lightening, arranged around the blue BASIC 2.0 start screen. Background
    (border/chrome) Light Blue `#6C5EB5`, surface (cards) Blue `#352879`,
    onBackground/onSurface/primary White `#FFFFFF`, onSurfaceVariant/error
    Yellow `#B8C76F`, secondary/positive Light Green `#9AD284`,
    surfaceVariant/surfaceContainerHighest Dark Gray `#444444`, outline Light
    Gray `#959595`, outlineVariant/primaryContainer/secondaryContainer Light
    Blue, errorContainer Red `#68372B` with White text. Light Blue on Blue is
    only 2.26:1, so Light Blue carries the frame, dividers and containers
    while readable ink uses White/Yellow/Light Green; the palette has no
    bright red, so Yellow is also the error/decline ink. Chips are Cyan/Light
    Green on Black. Key checked ratios (background/surface): primary White
    5.38/12.13, onSurface 12.13, onSurfaceVariant 6.61/5.30, secondary
    3.05/6.89, error 2.93/6.61, onPrimaryContainer White on Light Blue 5.38,
    onErrorContainer White on Red 9.68. Charts, chips and every M3 role use
    only exact palette codes.
  - **ZX Spectrum** — the exact 15 distinct PixelSynth colours (bright black is
    still black) with no shading or lightening, arranged as a light theme from
    the start screen. Background Bright White `#FFFFFF`, onBackground/onSurface
    and primary Black `#000000`, surface (cards) normal White `#D7D7D7`,
    onSurfaceVariant Blue `#0000D7`, secondary Bright Blue `#0000FF`, selected
    nav container Bright Cyan `#00FFFF` with Black ink, surfaceVariant Cyan
    `#00D7D7`, error Red `#D70000` with Bright White text, positive Blue.
    Cards use normal White so they separate from the pure-white background.
    Primary is Black and muted ink is Blue so two-state controls
    (`BinarySwitch`) show the active option in black and the inactive option
    in blue instead of collapsing to one colour. Key checked ratios
    (background/surface): onBackground 21.00, onSurface 14.59, primary
    21.00/14.59, onSurfaceVariant 10.60/7.36, secondary 8.59/5.97,
    surfaceVariant Blue 5.91, error 5.40/3.75, selected indicator Black on
    Bright Cyan 16.75. Chips are Blue with Bright White text and Yellow with
    Black text. Charts and every M3 role use only exact palette codes.
- **Free-units marker** — Rich Gold `#C8B273` fill with `#24211C` text (**7.69**), used
  only when a title has free units and we need to distinguish them.
- **Growth text** — change percentages at or above 100% use Douglas Fir `#36482E` on
  light surfaces (**9.04**) and a lightened fir `#B9D3A9` on the dark cobalt surface
  (**6.46**). Decline uses the `error` role. Custom tokens: `LightPositive` /
  `DarkPositive`.

Rules that fall out of the numbers:

- Brand PMS265 `#9063CD` stays a **fill** (logo/hero/large heading). White on it is 4.33,
  so never small text.
- `tertiary` is the dark copper for **text**; `#C47E5A` is the chip fill. Don't swap them.
- `#E44C9A` (bright rhodamine) is a dark-theme accent only and never carries small text.
  It is also the launcher-icon background, where the wordmark is pure black (**5.8**);
  white on it would be **3.6**.
- Rich Gold is dark-mode **active ink** (6.19 on the background, 5.02 on a card) and a
  fill in light mode. Never use it for small text on ivory (1.66).

Material 3 component conventions to follow throughout:

- Standard M3 top app bar, filled/tonal buttons, `FilterChip`-style chips, `ListItem`-like
  rows. Sync is a top-bar destination reached from the sync control, not a modal sheet.
  `FloatingActionButton` only
  if it earns its place.
- Dynamic colour **off** (keep the brand identity), `dynamicColor = false`.
- Use `MaterialTheme.colorScheme` and `MaterialTheme.typography`; no hard-coded colours
  or font sizes outside the theme.
- Respect `WindowInsets`, predictive-back where available, and the chosen theme
  (light, dark, or system).

### 8.2 Shape and feel

- 20 dp card radius, 999 dp chips, 1 dp hairline dividers.
- Generous vertical rhythm: 14 dp between day cards, 12 dp between Month cards.
- No shadows in dark mode; use surface tint + divider instead.
- Badges are small but high-contrast, colour-coded by metric, never by title.
- No custom motion yet; the list and pager change without animation.

### 8.3 Type

- Brand fonts, shared with Hermes: **Comfortaa** for headings and navigational labels,
  **EB Garamond** for body copy. Both are bundled as variable fonts (OFL, licences in
  `app/src/main/assets/licenses/`), so sideloaded builds do not depend on the device.
- Body copy has one size: **18 sp / 26 sp line**. Book titles, status lines, paragraphs
  and notes all use it; no mixing of body sizes.
- The small label tier (11–14 sp) is reserved for navigation and decoration: the
  month-pager glyphs, weekday, chips, section labels and the privacy footnote.
- Headings: display 32 sp, card/section title 18 sp, top-bar app name 22 sp. The day
  header is `titleMedium` (18 sp), the same size as body copy.
- Numeric values use the body face. No tabular-figure feature is enabled; figures are
  short enough that proportional digits stay aligned in the tables.

### 8.4 Binary view switch

`ui/components/BinarySwitch.kt` is the shared control for a symmetric pair of views
(the first use is Month's **Detail / Visual**). It is deliberately not an on/off
setting:

- Labels sit on either side of the switch. The active label uses `primary` at
  semibold; the other is `onSurfaceVariant` at medium, so the side the switch points
  away from is visibly muted.
- The track always uses the "on" ink (`primary`); only the thumb position shows the
  active side. The thumb keeps one fixed 24 dp size on both sides and has no icon,
  so the control never reads as an on/off setting. The track and thumb are drawn by
  hand because Material's switch shrinks its thumb in the unchecked state.
- Both labels are tappable and select their own side, including the muted one. The
  switch itself toggles when tapped directly.
- The Month view choice is hoisted to `EmbersApp` with `rememberSaveable`, so it survives
  tab switches, rotation and process recreation.
- For accessibility the labels form a selectable radio group and the switch is
  semantics-clear, so TalkBack never describes Detail/Visual as on/off. Touch on the
  switch still works.

The template is settled. Reuse it for any two ways of looking at the same data. A
genuine on/off setting uses a plain Material switch instead.

---

## 9. Architecture

```
app/
  data/
    auth/          CookieStore, CookieCrypto (AES-GCM, Android Keystore)
    cover/         CoverStore (ASIN-derived CDN covers, cached on disk)
    db/            Room entities, DAOs, database
    kdp/           KdpClient (OkHttp), workbook + royalties parsers, ReportArchive
    net/           ConnectivityManagerGate, NetworkStatus
    settings/      SettingsStore (theme + default view + auto-sync + data-invalidation date, SharedPreferences)
    sync/          SyncEngine, SyncPlanner
    xlsx/          XlsxArchive, SheetTable
    EmbersRepository.kt, ReportIngestor.kt, MonthlyOverview.kt, DailyOverview.kt,
    SummarySnapshot.kt (precomputed view snapshots + JSON codec)
  ui/
    theme/         Color, Type, Theme (light/dark)
    day/           DayScreen, DayViewModel, DayMath
    home/          HomeScreen, HomeViewModel, HomeMath
    log/           LogScreen, LogViewModel, MonthPicker, LogUiState
    login/         LoginScreen (WebView)
    settings/      SettingsScreen
    sync/          SyncScreen, SyncViewModel, SyncScreenViewModel
    components/    BinarySwitch, MetricChips, Formats, Dividers, BookCover
    AboutDialog.kt
    EmbersApp.kt
  EmbersApplication.kt (manual container)
  MainActivity.kt
```

Stack:

- Kotlin, Jetpack Compose (Material 3), single activity.
- Room for persistence; KSP for the compiler.
- OkHttp for HTTP; no Retrofit needed (two endpoints).
- Kotlin coroutines + `StateFlow`; no DI framework — `EmbersApplication` holds the
  database, repository, cookie store, settings store, client and sync engine as
  lazy singletons.
- Settings live in a small SharedPreferences-backed store and expose a StateFlow;
  there is no settings network or cloud. `ACCESS_NETWORK_STATE`
  is used only by the unmetered gate.
- Cookie blob encrypted with AES-GCM using a device-bound Android Keystore key.
- `minSdk 29` (Android 10), `targetSdk` current.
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
  backwards windows clamped at the 2007 safety stop, settlement windows and
  long-gap resume.
- `TitleEstimateSyncStateTest` (instrumented) — the two monthly title-estimate
  completion timestamps update independently and preserve each other.
- `LogDayPlannerTest` — today always fetched, finalized days skipped,
  unfinalized and missing recent days (including the three-day consolidation
  window) grouped into ranges across skipped syncs, settlement-cutoff boundary,
  oldest-day bound, settled-day skip, empty account and the 90-day request cap.
- `SettlementPolicyTest` — the 65-day day cutoff and the month-end + 65-day
  settlement boundary.
- `DailyConsolidationPolicyTest` — the three-day consolidation boundary (a fetch
  on 17 December consolidates 14 December but not 15 December).
- `SalesRankPolicyTest` — the 65-day rank refresh window, widened catch-up start
  with one-day overlap and the once-per-24-hour rank check gate.
- `MonthlyWorkbookPolicyTest` — routine previous-month refresh, long-gap widening
  to the last successful sync month and explicit pending-month widening.
- `TitleEstimateSyncPolicyTest` — month completion requires a successful fetch
  after the month ended, with timezone-aware date comparison.
- `EstimatePlannerTest` — only the current month gets per-storefront title
  work; older months and accounts without current activity get none; catch-up
  plans only missing monthly title-estimate families for older active months.
- `DailyRoyaltyPlannerTest` — today always fetched, first-run backfill newest
  first within the hard cap, the three-day consolidation window without a spurious
  overlap fetch, one-day overlap before a missing run without crossing the cap,
  settlement at 65 days, daily settlement of old unsettled activity days
  newest-first, and skipping settled, capped-out or zero-activity days.
- `MarketplaceMonthAggregationTest` — daily rows summed per marketplace into
  the monthly snapshot, nullable native fields preserved, and empty months.
- `MarketplaceRoyaltyTest` — marketplace grouping, country names, zero/negative
  handling, and native-currency grouping for the Detail tables.

- `CoverStoreTest` — the ASIN-derived cover URL, acceptance of a real JPEG,
  rejection of the 43-byte transparent GIF and other non-covers, parsing the CDN
  `Last-Modified`, the timestamp comparison (missing, newer, equal, older,
  absent), and the once-daily check gate (missing marker, under/over 24 hours,
  clock moved backwards).

- `HomeMathTest` — change ratios (zero previous, first month, missing data), the
  100% growth boundary, royalty-currency union in alphabetical order, covered
  days, the full-month projection (including February), and the no-days/no-data
  cases.

- `DailyOverviewTest` — the three-day window ending today, sparse activity rows
  filled with zero, marketplace rows grouped into native currencies, converted
  totals per day (null when absent), royalties kept separate per day and
  currency, rows outside the window ignored, and a window crossing a month
  boundary.

- `DayMathTest` — the Day card's royalty-currency union: non-zero currencies
  across the three days, alphabetical code order, zero-only currencies dropped;
  plus day-column hit testing (label column ignored, all points across each day
  column mapped to the right index).
- `EverMathTest` — Ever's native-currency alphabetical ordering, zero filtering,
  BSR title ordering (paid ascending, then free for unranked-paid titles, both
  missing last, title/ASIN ties), and all-time royalty title ordering.
- `TitleActivityTest` — shared Log/Day title-row BSR mapping and activity
  ordering.
- `RoyaltyPieTest` — Top marketplaces sub-1% bundling, country-list label order,
  and bundled slice always last.
- `DefaultViewTest` — current default-view names and legacy value mapping.
- `VisualOrderTest` — Month and Ever card order normalisation, including the
  first-install Overview-first Month order.
- `RoyaltyTrendTest` — rolling window combining converted daily totals and
  native-currencies maps, sparse zero-filled expansion, and an empty-history
  baseline.
- `SummarySnapshotTest` — Month/Ever JSON round trips and the system-date trend
  window.

- `TitleRoyaltyTest` — native grouping in alphabetical currency order,
  converted-estimate ranking, KENP-only titles shown in the base currency, and
  the native fallback when a month has no estimate.
- `TitleDailyEstimateParserTest` — daily `chart/tooltip/titles` parsing, order
  and pages-read split, duplicate bins summed, and out-of-month or unusable
  bins skipped.

- `RoyaltyEstimateParserTest` — order/pages split, print and tandem bins, metadata
  ids skipped rather than guessed, missing `TotalRoyalties` components, and the
  session-currency fallback.

- `KdpClientParsingTest` — CSRF extraction from `__data__`, a sign-in page yielding
  no token, cookie rotation/expiry in the stored header, the API-host allow-list,
  redirect cookie scoping, and sign-in body detection without a URL.

- `ReportArchiveTest` — estimate round trip, newest-first month listing, order file
  naming, and a malformed month being rejected before it can escape the directory.

Instrumented (in-memory Room):

- `ReportIngestorTest` — a DAY workbook must never write `summary_month` (its
  Summary sheet is range-scoped and would store a partial month); a MONTH
  workbook must. Run with `connectedDebugAndroidTest`.

No synthetic fixtures are planned. The real captures cover every workbook shape seen
so far; a new edge case reported by a user is the signal to add a fixture then.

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

1. Fresh install → login screen → sign in with 2FA → cookie captured and the
   post-capture `GET /royalties` probe succeeds before the screen closes; password
   not stored anywhere.
2. First sync walks backwards from today until a window has no data (this account:
   2 Aug 2024); progress is visible; app survives process death and resumes.
3. Log shows today's (and prior days') titles with the right badges and values.
4. Compare 3 random days against the KDP website; values match.
5. Airplane mode → Sync now is disabled; existing data still visible.
6. Wait <1 h → Sync now is disabled and a live countdown shows time remaining;
   wait ≥1 h → the button enables and the sync runs.
7. Sign out → cookie wiped, WebView cookies cleared, data retained.
8. Month pager: the first-page/last-page glyphs jump to the ends, arrows step one
   month, the label opens the year/month grid, and months without data are disabled.
9. Scroll to the bottom of the log: the previous month appends, again at each new
   bottom, until 2 Aug 2024; the last-page glyph then returns to the top of December
   2026.
10. App opens on Home; About shows the wordmark with **Embers** beneath it.
11. On mobile data, Sync now is disabled and the unmetered note is visible; switching
    to Wi-Fi enables it without a reload.

Verified on the emulator on 2026-12-14: items 1 and 3–11, except process-death
resume and the full backwards walk. The live sign-in was completed through Amazon's
MFA after the session expired; the post-login sync exercised the incremental path.
The backwards walk and process-death resume will be exercised on the physical device
during daily use.

---

## 11. Milestones

| # | Deliverable | Done when | State |
|---|---|---|---|
| 1 | Project skeleton + theme + empty Log screen | Builds and runs on both phones | ✅ builds and runs on the emulator |
| 2 | XLSX parser + Room schema + import from file picker | Seed files import; checksums pass | ✅ parser/schema verified; picker and debug seed import were removed, live sync is the only data path |
| 3 | WebView login + cookie storage + `KdpClient` | Live report downloads; S3 fetch works | ✅ live-verified 2026-12-14 (report POST, poll, S3 workbook); WebView sign-in tested to Amazon's credential prompt |
| 4 | Sync engine + backfill + progress UI | Backwards walk finds the first sale on any account; full history here | ✅ live-verified: 11 windows, 614 days, 2 Aug 2024 – 13 Dec 2026; backwards walk covered by unit tests |
| 5 | Polished Log view | Matches design; large type; both themes | ✅ day cards, chips, month pager, continuous history and both themes; no pull-to-refresh by design |
| 6 | Hardening | Expiry, empty states, sign-out, release APK | ✅ expiry, sign-out, empty/error states and signed release APK; no automatic retry by design, and a failed run does not arm the cooldown |
| 7 | Distribution readiness | Sideloadable signed release; no personal data in the package; works for unknown start dates | ◐ no seed in any build ✓, backwards backfill ✓, release signing ✓; Play/business account pending |
| 8 | Month dashboard (added after the original plan) | Monthly stats compare the previous and current months; royalties stay per currency | ✅ current and projected tables, per-currency royalties, projection, light/dark verified |
| 9 | Unmetered-only sync (added after the original plan) | No report download on a metered connection; the button explains why it is disabled | ✅ validated/unmetered gate before every request, live status updates, verified on the emulator |
| 10 | Book covers (added after the original plan) | Each logged title shows its cover; covers load offline and never spend mobile data | ✅ ASIN-derived CDN URLs, fetched during unmetered sync, cached on disk, monogram fallback, shown in both themes |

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
   path, and the backfill discovers each account's own start date. Release signing is
   in place; the Play/business account is the remaining external step.
8. **Book counts** — internal identity is the **ASIN**, because orders and KENP are
   reported per ASIN. One book with two ASINs counts twice: this account has 28
   distinct titles / 29 ASINs. The local-data summary reports the ASIN count.
9. **App names** — `Logophilia Embers` is the long name for prose, the launcher
   label, and the top bar (where the logo does not fit). `Embers` is the short name
   used next to the Logophilia wordmark, e.g. the About dialog. The rule: short name
   beside the logo; long name when naming the app without it.
10. **Month dashboard** — the monthly totals are compared month-on-month. Change is
    `current × 100 / previous`: 100% is flat, below is red, 100% or more is green.
    The Royalties heading carries KDP's converted `Total` for the month in the
    account's base currency, then royalties stay in their own currencies, one
    indented line each. A second table projects each month to a full month by linear
    scaling from the days the sync has covered.
11. **Default view** — Month (Detail) by default, so the dashboard is the first
    thing seen. Settings can change it to Day, Month (Detail), Month (Visual),
    Ever (Detail), Ever (Visual), or Log; Day and Log are single radio rows,
    while Month and Ever each share a radio row with an inline Detail/Visual
    `BinarySwitch`. The last Month and Ever sub-views persist even while the
    default view is Day or Log, so returning to Month/Ever restores Visual or
    Detail rather than resetting. The choice applies on the next fresh launch.
    Sync and Settings are not startup choices.
12. **Unmetered-only sync** — report downloads require a validated, unmetered active
    network, mirroring Hermes. Sync now is disabled otherwise; on mobile data the
    Sync screen says why. The gate is re-checked before every request, so a mid-run
    switch stops the run instead of spending data.
13. **Settings** — the gear in the top app bar opens a dedicated screen with the
    theme choices and the startup view. Appearance keeps System on its own line
    and pairs Light/Dark, Phosphor P3/P31 and Commodore 64/ZX Spectrum on shared
    rows; Startup keeps Day and Log as radio rows and pairs Month/Ever with
    inline Detail/Visual switches. Settings is not a bottom tab, but the shared
    top bar and bottom navigation stay in place; tapping any bottom tab leaves
    Settings without discarding the current choices. A sun/moon action to the
    left of the gear shows the theme it will switch to (moon in Light, sun in
    Dark), toggles between those explicit themes, and persists the choice;
    System can only be selected on the Settings page.
14. **No pull-to-refresh, cancel or automatic retry** — the Sync page is the only
    refresh path, a run is small enough to let finish while the app stays navigable,
    and a failed run leaves `lastSyncAt` untouched so Sync now is immediately
    available. A temporary ISP problem must not lock the user out for a whole
    cooldown.
15. **Sign-out keeps data** — disconnecting clears the encrypted session and WebView
    cookies only. Local sales data is deliberately retained; wiping it is not part
    of disconnect.
16. **Per-currency display, base-currency ranking** — the Detail tables keep native
    currencies, because the Summary sheet has no rate. The royalties page supplies
    an authoritative per-title converted estimate (base currency, KENP included);
    the Visual carousel uses it for ordering only. No external exchange rates and
    no invented total.
17. **Forecast** — the linear full-month projection is the only forecast. Beyond the
    Visual marketplace pie and Book trends overlay, charts and per-title dashboards
    stay out; Amazon Ads, if ever added, is a separate plan.
18. **Covers by ASIN** — Amazon's image CDN is deterministic by ASIN, so no product
    search or scrape is involved. Covers are downloaded during the unmetered sync
    and cached on disk; the Log view only ever reads the cache and falls back to a
    monogram. No cover request is made from the UI, so scrolling can never spend
    mobile data or add a loading state. Existing covers are checked against the CDN
    at most once every 24 hours (the last check time is stored separately from the
    file timestamp); a check compares the CDN's `Last-Modified` with the local file
    timestamp and re-downloads only when the cover is missing or strictly newer, so
    a publisher's new art arrives without re-fetching the rest every sync.
19. **Keep the source files** — every downloaded workbook and estimate JSON is
    archived verbatim under `files/kdp/`. History is downloaded once; the archive
    lets a future parser or view formula be re-derived and lets a corrupted
    database be re-seeded without Amazon. The extra storage is a few MB per year.
20. **No estimate badge** — the current month and the previous one are estimated as
    a matter of Amazon policy, and every KDP user knows it. A per-card "est." label
    is noise; the fact belongs in the product description, not on every figure.
21. **Estimates retry on every sync, and speak the page's XHR dialect** — the
    estimates walk runs after the monthly seed but is not inside its 24-hour gate,
    so a failed run is retried immediately instead of a day later. The JSON
    endpoints require the same headers as the web app's own AJAX calls
    (`X-Csrf-Token`, `X-Requested-With`, `Referer`, `Origin`); without them Amazon
    answers 400 with an empty body, which the best-effort design would otherwise
    swallow silently.
22. **Non-destructive expiry and host-aware cookies** — a session expiry keeps
    the stored credential and the WebView jar, shows a reconnect state, and clears
    only on explicit Disconnect. Only a real sign-in/challenge page is an expiry;
    other HTML is a transient `UnexpectedPage`. Cookies are stored per host, and
    `Set-Cookie` is merged only from authenticated Amazon responses into the
    responding host. This is the difference between a password-only reconnect and
    a full email + password + OTP login. Full rationale and evidence: `LOGIN.md`.
23. **Validate the capture before closing the login screen** — after
    `saveLogin`, one authenticated `GET /royalties` runs outside the sync
    cooldown. The screen stays open and reports `SessionExpired` (retry in the
    same page), `NotAuthorized` (wrong Amazon account), or a transient
    `UnexpectedPage`/network result. Rotated cookies from the probe are
    persisted. This turns "discovered on the next launch" into "discovered while
    the WebView is still open", without making a full sync depend on the
    cooldown.
24. **Scope the cookie on every redirect hop** — `AmazonCookieInterceptor` is a
    network interceptor, not a request-time header copy. It sends only the
    target API host's header and removes `Cookie` for every other host. The
    allow-list is the two API hosts, not `*.amazon.com`; adding a host is a
    reviewed change.
25. **The WebView stays the device-trust store** — the WebView is login-only and
    is destroyed after capture, so it is not an active second API client. Its
    cookie jar is deliberately not cleared after capture, because it holds the
    device-trust cookies that make a password-only reconnect possible.
    Publisher Champ's desktop "log the browser out" trick is rejected here for
    that reason. User-agent alignment is a separate, live-tested experiment, not
    part of this change.
26. **Make re-auth cheap and honest** — local data survives expiry and
    Disconnect; the reconnect state is persisted; Reconnect is one tap and keeps
    the cookies. The app does not promise "never sign in again"; it promises
    "rarely, and without losing data". The reconnect copy points to an
    authenticator app as faster than SMS if Amazon asks for a code.
27. **Sync cooldown** — a successful run arms a wait before the next one
    (release builds 10 minutes, debug builds 1 minute; see `AGENTS.md`),
    matching the interval offered by comparable sales apps. The
    run is manual, so the cooldown only limits Amazon requests; it never
    schedules work or background traffic.
28. **Refresh an `/ax/claim` bounce through a hidden WebView** — the claim
    hand-off is an HTML page that OkHttp cannot complete with cookies alone.
    During a manual sync, `ClaimRequired` runs the existing login WebView hidden
    at 1 dp so the device jar can complete the claim, captures/validates the
    session, and resumes the sync without showing a separate screen. This keeps
    the user out of a no-input Reconnect cycle without turning the WebView into a
    general API client; a real sign-in page, timeout, validation failure or
    surviving claim shows the normal Login/Reconnect UI.

---

## 13. Security and privacy checklist

- [x] No Amazon password ever read, logged, or persisted. Only the post-login cookie
      is stored; the live WebView sign-in completed through Amazon's MFA.
- [x] Cookie blob encrypted with a device-bound Android Keystore key; excluded from
      backups (`android:allowBackup="false"`).
- [x] `*.xlsx`, `*.csv`, `*.har`, `.kdp-session/`, keystores and `keystore.properties`
      stay git-ignored.
- [x] No analytics, crash reporting, or network calls except Amazon + S3.
- [x] No OkHttp logging interceptor. Release builds have no logging; debug builds
      enable `SessionTrace`, which logs only hosts, paths, response shapes and
      cookie **names**, never values. See `LOGIN.md` §12.4.
- [x] The post-capture check is one authenticated `GET /royalties`; it does not
      store or read the password and does not add a login automation path.
- [x] `AmazonCookieInterceptor` sends `Cookie` only to `kdpreports.amazon.com` and
      `author.amazon.com`; every redirect to another host, including S3, carries
      none.
- [x] S3 URLs (which embed temporary credentials) are used in memory only and never
      logged or stored.
- [x] Release build signed with a local keystore kept outside the repo
      (`Documents/keystores/embers-release.keystore` plus its password file,
      pointed at by git-ignored `keystore.properties`).
- [x] Sign out clears the encrypted cookie and all WebView cookies and deliberately
      keeps the local sales data. Disconnect has no "Clear local data" action;
      wiping everything is only the separate hidden Reset app confirmation.
- [x] Report downloads require a validated, unmetered network (`ACCESS_NETWORK_STATE`);
      nothing is fetched over mobile data.
- [x] Cover requests go only to `m.media-amazon.com`, carry no cookies, and happen
      only during an unmetered sync. The ASIN is already Amazon's own identifier, and
      nothing is sent anywhere else.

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
- Confirmed 29 ASINs vs the previous app's 28 books: *Snow on a Summer Night* has two
  ASINs, both active.

**Home dashboard (2026-12-14)**

- Added the two monthly-stat tables: current actuals and a linear full-month
  projection. Both compare the previous calendar month with the current one.
- Royalties stay per currency; the workbook's Summary sheet has no exchange rate or
  converted total, so no base-currency figure is derivable from stored data.
- Table rows use body copy (EB Garamond 18 sp) throughout; only the column headings
  use the label tier. The projected card notes how many days it used.
- Change percentages are Douglas Fir (or the lifted dark tint) at 100% or more and
  error red below, verified by sampling rendered pixels in both themes.
- Projection coverage comes from `sync_state.newestDayFetched`, falling back to the
  newest stored day; a zero previous month yields `—`, never a division.

**Covers (2026-12-14)**

- Confirmed the CDN path by ASIN: all 29 tracked ASINs returned real 313×500 JPEGs,
  and an unknown ASIN returned the 43-byte transparent GIF. No search or scrape.
- Covers are fetched in the sync's finishing phase, four at a time, for ASINs with no
  cache and no `.miss` marker; the Log view reads only the disk cache.
- Verified the Log row layout in both themes and the monogram fallback with a cover
  removed.
- Found that the CDN exposes `Last-Modified` (no `ETag`) and answers
  `If-Modified-Since` with `304`. The chosen design is simpler: a HEAD per ASIN on
  every sync, compare `Last-Modified` with the local file timestamp, and download
  only when the cover is missing or strictly newer. No sidecar and no schedule.

**Scope trim and network gate (2026-12-14)**

- Pull-to-refresh, sync cancel, automatic retry/backoff, a
  base-currency total and synthetic fixtures are no longer planned. A failed run
  leaves `lastSyncAt` untouched, so it does not arm the hourly cooldown.
  (Superseded for ranking: the royalties page later supplied an authoritative
  base-currency estimate; Detail still shows native currencies. Settings were
  added later as a small local theme/startup store.)
- Sign-out keeps the local sales data by design; there is no data-wipe action.
- Sync now requires a validated unmetered network. The button is disabled on mobile
  data and the Sync screen explains why; the status follows network changes live.
  The gate is re-checked before every request. Verified on the emulator by disabling
  Wi-Fi, which made the emulator's cellular link the active metered network.
- The instrumentation runner uninstalled the app and wiped its database. Restored the
  pre-wipe copy (1,844 activity rows, 614 days, 2 Aug 2024 – 13 Dec 2026) and
  re-checked Home, Log and the Sync summary. The fixtures alone carry full monthly
  totals but only 90 daily days, which is why the Sync count briefly read 120 days
  from 1 Dec 2025.

**Release 0.0.1 (2026-12-14)**

- First signed release, cut after the Log row was settled as three top-aligned
  columns (cover, title, badges).
- `versionCode` 1 / `versionName` 0.0.1, minSdk 33, targetSdk 37; application label
  Logophilia Embers.
- Static gate: 37 unit tests, `assembleRelease` and `lintDebug` pass. `apksigner`
  verifies V2 with `CN=Embers Release, OU=Mobile, O=Logophilia, C=DE`.
- R8 minification follows the Hermes release configuration (`isMinifyEnabled = true`,
  no extra keep rules yet). The APK is one 2.2 MB dex instead of three unshrunk dex
  files totalling 26.8 MB; its own code was only ~0.25 MB of bytecode, the rest was
  unused or debug metadata from Compose and AndroidX.
- Staged as `Apps/LogophiliaEmbers-0.0.1.apk` (3,222,985 bytes, sha256
  `da69f0ce0a9d2c05d6923dc07588d5383134bb2e43784da91313594f6cee7b25`). The
  emulator was not touched while cutting the release; the physical device is the
  runtime check for the minified build.

**Empty-account pass and docs (2026-12-14)**

- Confirmed on the physical device that the backwards walk stopped before the
  2007 safety limit; it terminates on the **first** empty 90-day window, which can
  cover up to three empty calendar months. Documented in README and §5.3.
- Decided not to claim a "no KDP account" state: KDP shares Amazon credentials and
  a shopping account can enter KDP with an empty profile, so it is not
  distinguishable from an author with no sales. Added connected-but-empty copy for
  Home and Log, and mapped HTTP 401/403 to `KdpException.NotAuthorized`.
- Added `TODO.md` for multi-locale KDP endpoints and the non-KDP detection
  question. Added a granularity note to §2.7 and the v36 emulator workflow to
  README.

**Backwards-walk check and top bar (2026-12-14)**

- Checked the reported "1 Dec" window start. 0.0.1 has no hard-coded December
  date; the only historical fixed floor was `2024-05-01` in a pre-backwards-walk
  build, which is why the restored emulator `sync_state` still says
  `oldestDayFetched = 2024-05-01`. A fresh walk ending 2026-12-14 passes through a
  window starting 25 Dec 2024 and terminates on 30 Mar – 27 Jun 2024 for data
  beginning 2 Aug 2024. Sync progress now prints the year (`d MMM yyyy`) so a
  window cannot be mistaken for another year.
- Top bar now uses the short name `Embers` with the wordmark vector. The tagline
  string is intentionally empty; both the top bar and About omit it rather than
  reserving a line.
- Documented battery use as a high-priority constraint and the rule that the app
  version changes only when a release is cut.

**Binary view switch (2026-12-14)**

- Added reusable `BinarySwitch` (`ui/components/BinarySwitch.kt`) for a symmetric
  left/right choice. The active label uses `primary` and the other is muted; both
  labels select their side, and the switch toggles directly. The track always uses
  the "on" ink and only the thumb position changes; the thumb is a fixed 24 dp circle
  with no icon, drawn by hand so it does not shrink when on the left. The labels are
  the accessible radio group; the switch is decorative for semantics.
- Home now opens with a centred **Detail / Visual** switch above the cards. The
  choice is hoisted to `EmbersApp` and saved with `rememberSaveable`, so it survives
  tab switches and rotation. Detail shows the existing dashboard; Visual shows an
  intentionally empty page, with a `VisualOverview` slot for content to be designed
  later.
- The template is settled. Documented it in §8.4 and checked both label taps and a
  direct switch tap on the emulator, plus the Detail/Visual content switch.

**Visual carousel (2026-12-14)**

- Filled the Visual side with a carousel of the current month's titles, ranked by
  royalty. `RoyaltyDao.titleRoyaltiesForMonth` sums `royalty_month` per
  title/currency; `groupTitleRoyalties` regroups per title, orders the currencies by
  amount, and ranks titles by the absolute sum. The sum exists only as a sort key:
  no conversion, and the card prints each currency separately.
- The carousel (`ui/home/VisualOverview.kt`) is a `LazyRow` of 120 dp cards: 1:1.6
  cover plus one body-copy line per currency. Edge arrows step one card while that
  direction can scroll, and the row stays swipeable; a 48 dp gutter at both ends
  keeps the arrow off the first resting card.
- Zero-royalty titles are dropped in SQL (`HAVING SUM(royalty) > 0`), and an empty
  month shows a single line of copy. Covers come from the existing on-disk cache,
  so the view costs no network or battery.
- `BookCover` gained an optional `contentDescription` so a card announces its title
  rather than the raw ASIN.
- Arrows are pinned to the cover's centre (top-anchored, not centred on the row) so
  their height no longer changes when a two-currency card enters the viewport, and
  they sit 20 dp in from the edge for curved displays. Swipes snap to card starts so
  the row rests on the same gutter as the launch state.
- Added `TitleRoyaltyTest` for grouping and the tie-break; unit tests, lint and the
  emulator check pass.

**Cover frame ratio (2026-12-14)**

- The CDN's 313×500 is Amazon's 1600×2560 art rounded to 1:1.6. Both frames were
  2:3, so `ContentScale.Crop` shaved a few pixels off the top and bottom of every
  cover, in the log rows and the carousel alike.
- `BookCover` now takes only a width and derives the height from `COVER_ASPECT =
  1f / 1.6f`, so no caller can drift from the ratio. Widths are unchanged, so the
  art grew slightly taller instead of narrower: 44×70.4 dp in the log and 120×192 dp
  in the carousel.
- Checked on the emulator: the carousel card measures 315×504 px at density 2.625
  (exactly 0.625), and both views show the full art with no vertical trim.
- Unit tests and lint pass.

**Cover decode quality (2026-12-14)**

- Covers are now decoded at their native 313×500 with no `inSampleSize`, and drawn
  with `FilterQuality.High`. The old sampler targeted ~250 px for a 66 dp thumbnail,
  which left the 120×192 dp carousel card upscaling about 2×.
- The bitmap cache is sized by bytes (64 MB) instead of 24 entries. A full-size
  cover is ~626 KB, so the current library (29 covers, ~18 MB) stays resident and
  scrolling never re-decodes; 64 MB holds about 100 covers, and beyond that the
  least-recently-used ones are evicted and re-decoded on demand.
- With every cover decoded the emulator process shows ~16 MB native heap PSS and
  scrolls smoothly. Unit tests and lint pass.

**Royalty estimates and base currency (2026-12-14)**

- Confirmed the estimator workbook is not a per-title KENP source: same 10 sheets as
  the orders report, KENP as pages only, and one monthly KENP-inclusive total per
  currency in `Summary`.
- Found the per-title split in the royalties page's JSON: CSRF token in `__data__`,
  `customerPreferences` base currency (EUR here) and `pprAdjustmentRate`, then
  `POST /reports/royalties/table/titles`. Each row splits into order and pages-read
  money, already converted to the base currency.
- Added `royalty_estimate_month` and a 1→2 migration. The existing database
  migrated in place on the emulator with all 614 days and 29 titles intact.
- Sync now walks months with activity backwards, fetches missing estimate months,
  refreshes the current and previous month, and archives the raw JSON. Every
  workbook is archived too, so history is downloaded once.
- The Visual carousel ranks by the converted estimate (order + pages read) but
  keeps native per-currency amounts on the cards. A KENP-only title now leads the
  December carousel at EUR 5.77; the next two cards still show USD 1.97 and
  USD 1.48.
- Captured Sep–Dec 2026 EUR JSON was pushed into the app's archive and replayed on
  start, exercising the same import path a rebuild uses. Unit tests, lint, build and
  the on-device migration pass.

**Visual marketplace pie (2026-12-15)**

- Added **Top marketplaces** beneath the Visual carousel. The data comes from
  `POST /reports/royalties/marketplaceOverviewV2`, whose
  `TotalRoyaltiesInPreferredCurrency` is order royalties plus KENP already
  converted to the account base currency. That matches the royalties dashboard, so
  the pie includes read-heavy regions instead of understating them with native
  order rows.
- New `MarketplaceEstimateParser` reads the histogram; zero bins are kept so a
  region with only a tiny page read still shows at 0%. `marketplace_estimate_month`
  (Room version 4) stores one row per month and marketplace, replaced on re-sync.
  The archive keeps the raw JSON under `files/kdp/marketplace/` and replays it on
  start, alongside the title estimates.
- `groupMarketplaceRoyalties` merges duplicate rows, drops negative totals, and
  orders largest first with a name tie-break. `marketplaceCountryName` maps
  storefront ids such as `Amazon.co.uk` to `United Kingdom` for the legend.
- The pie is a Compose `Canvas` of `drawArc` slices with a thin outline. A fixed
  twelve-colour palette keeps each region's colour stable across recompositions;
  the dark variant is lifted for the cobalt surface. The two-column legend shows
  the percentage in large type with the country name in small print beneath it.
- Visual now scrolls vertically so a long legend stays reachable. The carousel
  reserves the tallest card's height (cover, spacing and the month's maximum number
  of currency lines), so a two-currency card scrolling in and out no longer changes
  the page height.
- Added `MarketplaceRoyaltyTest` and `MarketplaceEstimateParserTest` for grouping,
  ordering, zero retention, currency fallback and country mapping. Unit tests,
  lint, debug build and the emulator check (light and dark) pass.

**Marketplace pie layout (2026-12-15)**

- Percentages now use body Garamond at the title's 18 sp instead of the larger
  Comfortaa `titleLarge`; country names keep their small label size.
- The pie and legend are side by side in a fixed 50/50 split, so every pie renders
  at the same size. The legend is left-aligned, and its entries are separated by
  the same `RowDivider` used in the Detail tables.
- Marketplaces whose estimate is exactly zero are dropped before drawing, so Spain
  and India disappear while Germany's EUR 0.07 (rounded to 0.00 by KDP in places)
  remains. The data layer still stores every bin, including zeros.

**Royalty sources pie (2026-12-15)**

- Added a second pie beneath **Top marketplaces**, with the same card layout and
  legend: **Kindle+** (KENP pages read) first and **Orders** second.
- `marketplace_estimate_month` now also stores `orderAmount` and
  `pagesReadAmount`, parsed from `MarketplaceDigitalRoyaltiesInPreferredCurrency`
  and `MarketplacePagesReadRoyaltiesInPreferredCurrency`. Room version 5 adds the
  columns via `MIGRATION_4_5`; existing rows start at zero and the archive replay
  backfills them from the stored JSON.
- The parser fills a missing component from the total (KDP omits zero sides) and
  falls back to a proportional native split when a response carries only a total.
- Both pies read the same rows, so their totals agree exactly; `monthlyRoyaltySplit`
  sums the two shares for the current month. `RoyaltyPieCard` is now shared by both
  cards, and the "Royalty estimates in your base currency." note was removed.
- Tests cover the component split, the omitted-side case and the proportional
  fallback. Unit tests, lint, debug build and the emulator check (light and dark)
  pass.

**Carousel ranking audit (2026-12-15)**

- Confirmed the Visual carousel already sorts by KDP's per-title converted
  estimate (`table/titles` → `royalty_estimate_month`), not by the orders
  workbook. The cards' native per-currency amounts are display-only and never
  decide the order. (They were later changed from order-only workbook rows to the
  royalties page's KENP-inclusive native totals; see the entry below.) Example
  from the stored month: the second card showed USD 1.97 but ranked above the USD
  1.48 card because its EUR estimate was 3.13 versus 1.38.
- Tightened the one mixed case: when a month has estimates but a particular title
  is missing from that response, the title now ranks last instead of being ranked
  by its native-currency sum. A month with no estimates at all still falls back
  to the native sum. Added a test with a large CAD native amount below a small
  EUR estimate.

**Native carousel amounts (2026-12-15)**

- The Visual carousel now displays the royalties page's native per-title amounts,
  including KENP, instead of the order workbook's order-only figures. The first
  card shows `USD 5.08` and `GBP 0.86` rather than `EUR 5.77`; a mixed title shows
  `USD 3.37` rather than `USD 1.97`.
- `table/titles` is fetched once per marketplace with
  `filterBy: {"MARKETPLACE": [...]}`. The filtered response carries
  `TotalMarketplaceRoyalties`, `MarketplaceDigitalRoyalties` and
  `MarketplacePagesReadRoyalties` in that storefront's currency, plus
  `TotalRoyalties` converted.
- Room version 6 adds `title_marketplace_estimate_month` via `MIGRATION_5_6`.
  The raw responses are archived under `files/kdp/title-marketplaces/<month>/`
  and replayed on start. Each storefront's rows are replaced independently, so a
  failed request cannot erase the others.
- The unfiltered converted estimate remains the ranking key. Display falls back to
  the order workbook only when a month has no per-marketplace snapshot, and to the
  converted estimate when a title has neither.
- New `TitleMarketplaceEstimateParser` tests cover the native total, an omitted
  zero component, format aggregation, a components-only row and a converted-only
  row that is skipped. Unit tests, lint, debug build and the emulator check pass.
- Resume is now gap-free: each response is ingested before its archive file is
  written, and replay is per storefront rather than per month. A process death
  between download and commit therefore causes a refetch, and an older archive
  can no longer make a month look complete while one storefront is missing.
  Instrumentation tests cover the per-storefront replay and independent
  storefront replacement.

**Royalties page data-source audit (2026-12-15)**

- Re-opened the live royalties page with the stored session and queried the same
  endpoints the page's JavaScript calls. Base currency EUR, `pprAdjustmentRate` 1.0,
  `catalogSize` 30.
- The page is backed by four JSON endpoints plus the estimator download:
  `marketplaceOverviewV2` (range aggregate, per marketplace),
  `marketplaceHistogramV2` (daily, per marketplace), `table/titles` (range
  aggregate, per title/format), `chart/tooltip/titles` (daily, per title), and
  `view/compare` (range comparison). The estimator workbook is native order detail,
  not the converted total.
- `marketplaceOverviewV2` and `table/titles` are range aggregates, not daily: a
  one-day request returns that day, a month request returns the month. The
  `granularity: "DAY"` prop is the page's chart setting. The app fetches both per
  calendar month and stores them in `marketplace_estimate_month` and
  `royalty_estimate_month`.
- The daily endpoints are not fetched. `marketplaceHistogramV2` and
  `chart/tooltip/titles` return a whole month of days in one request, so adding
  daily converted royalties later is one extra request per month plus a day-grain
  table.
- Live numbers for 1–15 December 2026: overview total €14.21 (US €12.56, UK €1.58,
  DE €0.07, ES/IN €0.00); histogram total €14.21; table sum €14.13
  (rounding/scope); orders workbook USD 6.88 + GBP 0.27. The US overview row is
  6.88 orders + 6.60 KENP = 13.48 native, €12.56 converted. Detail showed only the
  6.88 order part at this point; the fix is recorded below.
- Confirmed the live single-day and month calls: `table/titles` for 14 December
  returned €0.17 for a title; 1–15 December returned €3.13 for the same title.
- Documented the endpoint inventory, granularity, field semantics and live
  verification in §2.9; noted the month-grain gap in §3.4 and §5.3, and the daily
  option in TODO.

**Detail royalties source (2026-12-15)**

- Home/Detail's royalty lines were reading `summary_currency`, the estimator
  workbook's digital-retail column. They now read the same
  `marketplaceOverviewV2` snapshot as the pies, summing each storefront's
  `TotalMarketplaceRoyalties` by native currency, so print and KENP are included.
  The unit rows above them (KENP, orders paid, orders free) still come from the
  workbook, which is their only source.
- Room version 7 adds nullable `nativeAmount`, `nativeOrderAmount` and
  `nativePagesReadAmount` to `marketplace_estimate_month` via `MIGRATION_6_7`.
  Snapshots captured before v7 fall back to the workbook rather than showing a
  false zero; a captured native zero is a real zero and does not fall back.
- Re-fetched and ingested November and December 2026 live. Detail now shows USD
  66.71 → 13.48 (20.21%), GBP 1.15 → 1.31 (113.91%) and EUR 0.10 → 0.07 (70%),
  matching the royalties dashboard. December's Spain and India rows stay hidden
  because they are zero.
- `MarketplaceEstimateParser` tests cover the native total and shares, a missing
  native block and a genuine native zero. `ReportIngestorTest` covers the native
  Detail totals and the workbook fallback. Unit tests, lint, debug build and the
  emulator (Detail and Visual) pass.

**Book trends chart (2026-12-15)**

- Added **Book trends** between the Visual carousel and the marketplace pie. It
  overlays Kindle+ pages read, paid orders and free orders for the last 30 days,
  today included, taken from the same daily `activity_day` workbook rows as the
  Log view and matching the first three Detail metrics.
- Each series is normalised to its own peak, so all three shapes meet the chart
  top. Fills are translucent (20%) and lines are hairlines, allowing overlapping
  areas to remain visible. The legend is one horizontal line; no peak values are
  printed on the chart.
- The x-axis names -30 and -15, left-aligned on their points, with "days" at
  the right; the y-axis caption "units" sits inside the plot.
- The chart is always drawn. A delayed today, a short history or a brand-new
  account is just zeros, because no workbook row means no sale; sparse days fill
  as zeros so the x-axis stays continuous.
- Tapping a day opens a non-focusable Log-style card anchored above the plot:
  a long-form date (matching the Log's BSR card), then Kindle+ reads, paid
  orders and free orders, always all four lines including zeros. A horizontal
  swipe inside the plot moves the card from day to day without lifting the
  finger; a tap anywhere outside the plot, including on the card itself, or a
  page scroll closes it.
- All displayed dates and times now use the system locale's own formats instead
  of custom patterns: long dates in the Log and the chart popover, medium dates
  on the Sync screen, short month names in the Home headers, a locale-ordered
  month/year in the Log pager, and the system clock format for the last sync.
- No schema change or sync change was needed: the new DAO reads
  `activity_day.dailyTotals` and `observeLastUpdate`, and the Home view model
  recomputes when that table changes. New pure tests cover normalisation and
  zero-filling. Unit tests pass.

**Visual card reordering (2026-12-15)**

- Every Visual card now has a grabber at its top-right: a 2×3 dot grid aligned
  with the card's 20 dp content padding, on the carousel, Book trends, Top
  marketplaces and Royalty sources alike. Dragging the grabber lifts the card, follows the finger and
  drops it into the new order; the other cards slide by its height to close the
  gap and open the drop slot, and the page auto-scrolls near either edge.
- The order is stored as `visualOrder` in `AppSettings`, persisted in the
  existing SharedPreferences store and normalised so every card appears exactly
  once. A card hidden for the current month keeps its slot and returns there.
- TalkBack gets **Move up** and **Move down** custom actions on each grabber.
- Fixed dropping a card above the topmost card. The insertion index now uses the
  finger's position and each card's unclipped position: clipped
  `boundsInWindow()` reported an off-screen card's centre at zero, which pinned
  the target below the first slot, and the dragged card's centre could only pass
  the top card by moving the finger out of the scroll area.
- Added `VisualOrderTest` for normalisation and duplicates; unit tests, lint,
  debug build and the emulator (drag up/down, auto-scroll, restart persistence)
  pass.

**Top-bar sync control (2026-12-15)**

- Added a sync control to the top app bar, left of the theme toggle. It shows the
  same eligibility as the Sync screen's button: active ink when a tap starts a
  sync, grey when one cannot start. A grey tap opens the Sync page so the user can
  connect, read the reason or retry, rather than doing nothing.
- The icon rotates anti-clockwise while a run is in flight, following the arrows;
  a sync started from the Sync page's own button spins it too, since both paths
  call the same `SyncViewModel`. `SyncViewModel` now exposes `syncing`
  (true from the tap until the engine returns, covering phases with no progress
  yet) and `failed` (true until the next attempt). A failure opens the Sync page
  automatically with its message and leaves the control grey; a success stops the
  spinner, and the hourly cooldown keeps it grey until the next window.
- Extracted `syncIndicatorState` into `ui/sync/SyncIndicator.kt` so the rules are
  testable; `SyncIndicatorTest` covers ready, in-flight, no session, metered,
  progress, cooldown and failure. The top bar uses an on/off `cooldownActive`
  helper that recomposes once when the wait ends instead of ticking every second
  in the root composable.
- Checked the grey and active inks on the emulator (grey and gold in dark, grey in
  light), grey-tap navigation, rotation, and a forced failure that opened the Sync
  page. Unit tests, lint and the debug build pass.

**Manual sync only; the top-bar control replaces the Sync tab (2026-12-15)**

- Removed every automatic run: the once-per-open sync in `SyncViewModel.init` and
  the post-login sync after a captured session. A sync now starts only from the
  user: the top-bar control or the Sync page's own button.
- The top-bar sync control replaces the bottom-bar Sync destination, which is gone
  from the navigation bar (Home and Log remain). Every tap opens the Sync page;
  when the icon is in active ink the tap also starts the run, exactly like the
  page's Sync button.
- `SyncIndicatorState` no longer takes `failed`: a failure does not arm the hourly
  cooldown, so the Sync button is immediately available and the control returns to
  active ink at once instead of staying grey. It now takes `needsReconnect`, so an
  expired session shows grey (the page offers Reconnect, not Sync now) and a tap
  only opens the page. The automatic navigation to the Sync page on failure went
  away with it, since every tap already lands there.
- Updated the indicator unit test, README and this document. Unit tests and the
  debug build pass.

**Book-trends popover dismissal covers the Home switch (2026-12-15)**

- Moved the outside-press observer from `VisualOverview` to `HomeScreen`. The
  Detail/Visual switch row sits above `VisualOverview`, so a tap on its padding
  or in the gap beside the track never reached the observer and left the
  popover open; only taps on the labels or the track worked, because those
  changed the view. Tapping the already-selected option had the same gap.
- The popover state is hoisted to `HomeScreen` and passed into `VisualOverview`;
  it is cleared when switching to Detail so a stale popover does not return.
  Plot taps still move the card and a page scroll still closes it.
- Verified on the emulator: switch padding, selected label, switch track, a plot
  tap and a page scroll. Unit tests and the debug build pass.

**Detail royalties total (2026-12-15)**

- The Royalties heading row now carries the month's converted total: the
  royalties dashboard's `Total` column (`TotalRoyaltiesInPreferredCurrency`,
  orders plus KENP) summed across marketplaces. Both months print their total and
  the usual month-on-month percentage, in a semi-bold face so the figure stands
  out from the native-currency detail below.
- Totals come from the existing `marketplace_estimate_month` snapshot, not from
  the Summary sheet, which has no exchange rate. `MonthlyTotals.royaltyTotal` is
  null when KDP has no estimate for the month, so "missing" prints `—` and is
  never mistaken for a zero month; projection scales the total like every other
  figure.
- Replaced the "Royalties stay in their own currencies" footnote with "Royalty
  totals are in the account's base currency (XXX).", using the newest captured
  estimate's currency. The note is omitted only while no estimate exists.
- Verified on the emulator against December/November 2026 data (base currency
  EUR); unit tests and the debug build pass.

**Cooldown armed at the end of a run (2026-12-15)**

- `lastSyncAt` was captured before the work began, so "Last sync" named the start
  and a long run consumed part of the hourly cooldown. It is now written as the
  last action of a successful run, after ranks and covers, so the timestamp is
  the finish time.
- The run also stores `lastSyncDurationMs` for diagnostics, but the wait is the
  full `MIN_INTERVAL_MS` from the finish. The countdown therefore starts at 1:00
  when the run ends (00:59 after the first tick), instead of 1:00 minus the run's
  length.
- Shared helper `nextSyncAt(state)` in `data/sync/SyncCooldown.kt` now drives the
  engine's gate, the top-bar ink and the Sync screen countdown, so all three
  agree. Schema 8 adds the duration column (`MIGRATION_7_8`); existing rows
  default to zero.
- Added `SyncCooldownTest`; unit tests and the debug build pass, and the version-7
  database on the emulator migrated and opened cleanly.

**Royalty sync settlement (2026-12-15)**

- Later syncs request today plus any missing days; the seven-day overlap is gone.
  Each day gets one final DAY fetch at 65 days, tracked by `dailySettledThrough`.
  The first run after the upgrade settles the stored history in 90-day windows,
  saving the watermark after each window so a killed run resumes at the next one.
- Royalty estimates refresh the current month on every sync. A non-current month
  is fetched once if it has no marketplace snapshot, then once at month end + 65
  days and marked settled in `estimate_month_state`; the previous month is no
  longer refreshed on every run.
- Room version 10 adds the watermark and the settlement table. The version-8
  database on the emulator migrated in place; a version-9 database from the
  abandoned build is rebuilt without its `lastEstimateFetchAt` gate column. All
  1,846 daily rows, 26 settled months and every estimate row survived.
- Verified on the emulator: the first sync imported 11 windows (today plus ten
  settlement windows) in 71 s and refreshed only December; the second sync
  imported 1 window in 10 s, refreshed December again and left November untouched.
  Home totals were unchanged before and after.

**Sync outcome copy, Disconnect placement, top-bar order, icon colour (2026-12-16)**

- A finished sync now reports the outcome, not the request count: "Sync complete" with
  "Your local data is complete and up to date." A failure says "Sync failed", the
  plain-language cause, and "Nothing is lost. The next sync fetches whatever is
  missing." The window count remains a debug trace (`sync complete windows=N`).
- Disconnect moved from beside Sync now to the end of the Sync card, after the
  local-data summary, as an error-coloured button sized to its label. It now confirms
  first: the saved Amazon sign-in is deleted, the sales data stays, and reconnecting
  may need a password and a new verification code. The scrim, the back key and Cancel
  all dismiss the dialog without disconnecting.
- The top bar order is now theme toggle, sync control, Settings.
- The launcher icon is rhodamine `#E44C9A` with the wordmark in pure black
  (`app_logo_ink`, 5.8:1), replacing the fir-green background and Rich Gold wordmark.
  The in-app top bar and About dialog keep their purple/gold wordmarks.
- Verified on the emulator: success and failure copy, the confirmation dialog, scrim
  cancel keeping the session connected, the button in light and dark, and the new
  launcher icon. Unit tests, lint and the debug build pass.

**Ten-minute production cooldown (2026-12-16)**

- The documented production sync cooldown changes from 60 minutes to 10 minutes,
  matching the interval offered by comparable sales apps. The debug build keeps
  the `TEMP TEST` 1-minute value until the release setting is restored.
- README, `LOGIN.md` §6.4, §10.5, §17.3, §20 and the current-behaviour passages
  of this document were updated; historical session-log entries keep the
  intervals that applied when they were written.
- No runtime change in this pass: `SyncEngine.MIN_INTERVAL_MS` is still
  `60_000L`. The release task is recorded in `TODO.md`.

**Bottom-bar Day, Month, Ever, Log (2026-12-16)**

- The bottom bar is now Day, Month, Ever, Log, left to right. Home became
  **Month** and stays second; **Day** (first) and **Ever** (third) are new and
  hold only a centred "Coming soon" line until their views are designed. Log
  stays fourth and keeps the existing daily document.
- `EmbersSection` now follows that order. `DefaultView.HOME_DETAIL` and
  `HOME_VISUAL` still map to Month, so the default startup view is unchanged.
- The Settings page is deliberately untouched: its startup choices still read
  Home (Detail), Home (Visual), Log, Sync and Settings. Both Home choices open
  Month. Renaming them is deferred to the release wrap-up as requested.
- Added Material Symbols `calendar_today`, `calendar_month` and `all_inclusive`
  for the three time-range tabs. Verified on the emulator in light mode: tab
  order and selection, both placeholders, the Month dashboard, the unchanged
  Settings page, and Log. Unit tests and the debug build pass.

**Day dashboard (2026-12-16)**

- The Day tab now shows a single detail card headed by today's full weekday
  name. Its three numeric columns are today-2, today-1 and today, headed by the
  locale's short weekday names; the Month card's Change column is gone, and
  there is no Detail/Visual or Current/Projected switch.
- KENP pages and paid/free orders come from `activity_day`, the daily Log
  workbooks, summed per day across titles and marketplaces. Royalties come from
  `royalty_day`, the order-royalty rows in the daily Orders workbook, kept per
  native currency. The `/royalties` page's daily KENP-inclusive histogram is not
  fetched yet, so these rows are order-only. The Month card's
  converted base-currency Total row is deliberately absent: the daily report
  has no converted figure, and native amounts are never summed together.
- Added `DayViewModel`, `DayScreen`, the `royalty_day` daily query and
  `EmbersRepository.dailyOverview`. The Ever tab keeps the "Coming soon"
  placeholder. Added `DailyOverviewTest` and `DayMathTest`.
- Verified on the emulator in light and dark mode: the Day card, tab switching,
  Month, Log and the untouched Settings page. The stored royalty rows currently
  end on 13 Dec, so the 14–16 Dec columns showed dashes; the currency-row
  rendering is covered by the unit tests. Unit tests, lint and the debug build
  pass.

**Daily KENP-inclusive royalties (2026-12-16)**

- The Day card's royalties now come from one-day `marketplaceOverviewV2`
  requests (`marketplace_estimate_day`) instead of the workbook's order-only
  `royalty_day` rows. Each request covers a single day, so KDP returns that
  day's total including KENP in both native and base currency; the Day card
  groups the native totals by currency and still never shows a converted total.
- `planDailyRoyalties` decides the day list. Today is fetched every sync;
  yesterday is fetched by the current-day request until its one post-end fetch
  marks it finalized. Missing or unfinalized days with workbook activity are
  backfilled newest-first, each contiguous missing run also requests one day
  before its start, and days at the 65-day settlement cutoff get one final fetch
  and a settled marker in `royalty_day_state`. Rows remain after settlement.
- Room version 11 adds `marketplace_estimate_day` and `royalty_day_state` via
  `MIGRATION_10_11`; raw daily responses are archived under
  `files/kdp/marketplace-days/` and replayed on start when a day is missing.
  The sync screen has a `SyncPhase.DAILY_ROYALTIES` progress line.
- Live verification on the emulator: the first sync backfilled 616 days; the
  daily native sums for 1–15 December match the monthly overview exactly
  (US 13.61, UK 1.34, DE 0.07), and the Day card shows the 14 Dec and 15 Dec
  columns with their amounts while 16 Dec stays `—`. Unit tests, lint and the
  debug build pass.

**Daily royalties first and local monthly rollup (2026-12-16)**

- Confirmed from archive timestamps that the first daily backfill ran
  newest-first (Aug–Dec 2026 written at 02:01, Aug–Oct 2024 at 02:06); the
  progress counter increases while the requested dates decrease.
- `syncRoyalties` now runs daily royalties before monthly work, and the monthly
  progress line reads "Fetching monthly title estimates".
- Removed the monthly `marketplaceOverviewV2` and unfiltered `table/titles`
  requests. `marketplace_estimate_month` is rolled up locally from
  `marketplace_estimate_day` on every day ingest, with `MIGRATION_11_12`
  rebuilding existing months from their daily rows. The Visual carousel rank
  uses the sum of the per-storefront converted amounts; `royalty_estimate_month`
  stays for archived or older snapshots.
- Live emulator check: the v12 migration rebuilt November/December monthly rows
  from daily sums; the next sync updated the daily and title archive files while
  the legacy monthly marketplace and unfiltered-estimate files kept their old
  timestamps. Detail, Visual and Day still render. Unit tests, lint and the debug
  build pass.

**Daily royalty backfill hard cap (2026-12-16)**

- `planDailyRoyalties` now never plans a day before
  `SettlementPolicy.settledThrough(today)`. The same `SETTLE_AFTER_DAYS` cutoff
  drives the settlement paths and the monthly `settleable` check, so changing it
  moves both the cap and settlement together. The overlap guard also cannot
  cross the cap.
- First-install daily royalty backfill is therefore limited to the last 65 days
  instead of walking the whole history; days before the cap are left to the
  existing settlement paths. Existing stored rows are untouched.
- Updated `DailyRoyaltyPlannerTest` for the cap, the cap day's one-time
  settlement and the cap-equals-settlement invariant. Unit tests, lint and the
  debug build pass.

**Month Detail tables from daily rows (2026-12-16)**

- `EmbersRepository.monthlyOverview` now sums KENP, paid and free counts directly
  from `activity_day` per month, instead of reading `summary_month`. The monthly
  Summary remains only as a fallback for months with no daily activity rows.
- Royalty native lines and the converted Total are summed directly from
  `marketplace_estimate_day`; the monthly `marketplace_estimate_month` rollup and
  `summary_currency` remain only as fallbacks when daily rows are absent.
- `HomeViewModel` also observes the daily marketplace table's update flow so the
  Detail table refreshes when a daily royalty ingest commits. Added
  `groupNativeRoyalties` and its unit test. Unit tests, lint and the debug build
  pass.

**Day current-day book list (2026-12-16)**

- Added a second card to Day with the current day's affected titles in the Log
  row layout: cover left, title with `#BSR` middle, order and KENP chips right.
  The card has no heading or weekday; an empty day shows "No book activity yet
  today." The rows come from a date-filtered `activity_day` query joined with
  `title_bsr`.
- Extracted `TitleActivity`/`TitleActivityRow` and their metric/BSR popups into
  a shared component used by both Log and Day, keeping ordering identical.
  `DayViewModel` observes the BSR table as well and recomputes the list with the
  daily tables. Added `TitleActivityTest`; unit tests, lint and the debug build
  pass.

**Ever detail dashboard (2026-12-16)**

- The Ever tab now has the Month-style Detail/Visual switch. Detail showed a
  single **Ever** card with two columns and no projection or Change column:
  KENP/paid/free counts and royalties summed from every stored daily row.
  Royalties display the semi-bold base-currency Total and native currencies
  below, plus the base-currency note. Visual keeps the "Coming soon" placeholder.
- Added `AllTimeTotals`, the all-time DAO queries, `EmbersRepository.allTimeTotals`,
  `EverViewModel`, `EverScreen`, `EverMath` and `EverMathTest`. Verified on the
  emulator against the stored sums (147,939 KENP, 129 paid, 1,258 free, base total
  708.12, native currencies matching the storefront groups). Unit tests, lint and
  the debug build pass.

**Alphabetical royalty currency order (2026-12-16)**

- Native royalty currency rows are no longer sorted by numerical amount (which
  put high-denomination codes like INR on top). Day, Month Detail, Ever Detail
  and the Visual carousel's per-title amounts now sort alphabetically by currency
  code. Updated `DayMath`, `HomeMath`, `EverMath`, `TitleRoyalty` and their tests,
  plus the current-behaviour docs. Unit tests, lint and the debug build pass.

**Carousel ranking from daily title values (2026-12-16)**

- Checked the Visual carousel rank: it was already reading the current month's
  per-storefront `table/titles` `convertedAmount` sum, not the old
  `royalty_estimate_month`, but that is still a monthly aggregate. There was no
  daily per-title converted table.
- Added `chart/tooltip/titles` for the current month into a new Room v13
  `title_estimate_day` table via `MIGRATION_12_13`, archived under
  `title-days/<month>.json` and replayed on start. The carousel now ranks by the
  sum of daily `totalRoyalty` per ASIN; the monthly per-storefront sum and old
  unfiltered table remain fallbacks. `marketplaceHistogramV2` stays unfetched.
- Live check: the endpoint returns one daily histogram per active day (14 days
  in December) under `nestedHistogram.histogramList`; its per-title daily sum
  matches the current monthly per-title sum (14.29 base currency) while the
  marketplace daily aggregate differs by cents from per-title rounding (14.34).
  Verified the v13 migration, archive replay and a live sync on the emulator;
  Visual still renders and ranks the titles. Unit tests, lint and the debug build
  pass.

**Daily-granularity settlement for old royalties (2026-12-16)**

- `planDailyRoyaltySettlement` now fetches old unsettled activity days (strictly
  before the 65-day cutoff) one day at a time with the same one-day
  `marketplaceOverviewV2` request, saving native and converted rows in
  `marketplace_estimate_day` and marking them settled in `royalty_day_state`.
  This is the exact daily settlement for old marketplace royalties; the
  `marketplaceHistogramV2` endpoint was tested and only returns preferred-currency
  fields, so it cannot replace the native values needed by Day/Ever.
- `syncSettledTitleMonths` fetches `chart/tooltip/titles` for any old month with
  activity before the cutoff and stores daily rows in `title_estimate_day`;
  `estimate_month_state` is reused for the final month marker, with Room v14
  (`MIGRATION_13_14`) clearing its legacy monthly-overview rows. Partial old
  months are refetched until `SettlementPolicy.settleable(month, today)`.
- Added `SyncPhase.SETTLEMENT` ("Settling older royalties…") and tests for the
  settlement planner. Verified on the emulator: migration 13→14, 26 old months
  settled via 27 archived `title-days` files, and a live sync completed with the
  settlement progress. Unit tests, lint and the debug build pass.

**Visual pies from daily rows (2026-12-16)**

- Checked the Visual pies: both read `marketplace_estimate_month`, which was
  already rolled up from daily rows on each ingest, but it was still an
  intermediate monthly table. `monthlyMarketplaceRoyalties` and
  `monthlyRoyaltySplit` now sum `marketplace_estimate_day` directly for the month
  (`amount`, `orderAmount`, `pagesReadAmount`), with the monthly rollup only as a
  fallback when daily rows are absent. Book trends is unchanged and still reads
  only the daily workbook activity. Unit tests, lint and the debug build pass.

**Ever BSR carousel (2026-12-16)**

- Added the Ever Visual book carousel using the Month carousel dimensions,
  spacing, snap behaviour and shared overlay arrows. It lists all known titles
  ranked by best paid `title_bsr` ascending, with missing BSRs treated as
  `Long.MAX_VALUE` and sorted last (ties by title then ASIN). Cards show the
  cover and plain `#BSR` text underneath (or `-` when absent), with no link,
  click action or popup. Extracted `CarouselArrow` into shared components.
  Verified on the emulator with the current catalogue (19 ranked titles first,
  unranked titles last); unit tests, lint and the debug build pass.

**Free BSR display (2026-12-16)**

- `SalesRankParser` now exposes both `bestPaid()` and `bestFree()`; `title_bsr`
  stores `bestFreeRank` and `bestFreeDate` alongside the paid pair via Room v15
  `MIGRATION_14_15`. Existing rows have `fetchedAt` reset to 0 so the next sync
  fetches their full history once and fills the free rank while preserving the
  paid rank. `SyncEngine.mergeBsr` merges both scales independently.
- Ever Visual cards show paid BSR on the first line and free BSR on the second,
  each as `#rank` or `-`. Sorting uses paid BSR first, then free BSR as the
  secondary key for titles with no paid BSR; titles with neither rank come last.
  Unit tests, lint and the debug build pass.

**Ever reorderable royalty carousel (2026-12-16)**

- Extracted the reorderable card column and grabber into a shared generic
  component used by Month Visual and Ever Visual. Added `EverCard` order setting
  (`ever_order`) with `BSR` and `ROYALTIES` cards.
- Added the second Ever carousel: all-time per-title royalties sorted by the sum
  of daily converted base-currency values (`title_estimate_day`) high to low,
  displaying the summed native currency amounts under each cover in alphabetical
  order. Missing historical title-daily months (such as the previous month after
  this feature arrives) are backfilled once; on the emulator November was filled
  and all 29 months are present.
- Verified on the emulator: both carousels render with their grabbers, BSR cards
  show paid/free lines, and the royalty carousel is ordered by base revenue
  (top title `B0DK26Z5B2` at 119.83). Unit tests, lint and the debug build pass.

**Ever royalty carousel total line (2026-12-16)**

- The royalties carousel card now shows one line under the cover: the same
  base-currency aggregate total used for sorting (`<currency> <amount>`), rather
  than separate native-currency lines. Sorting and tie-break are unchanged.
  Added an `EverMathTest` ordering case; unit tests, lint and the debug build
  pass.

**Ever Visual pies (2026-12-16)**

- Extracted the Month pie components (`MarketplacePie`, `RoyaltySourcePie`,
  `RoyaltyPieCard`, `RoyaltyPie`, `PieLegendItem`) into shared UI components and
  reused them on Ever Visual.
- Added `EverCard.MARKETPLACE` and `EverCard.SOURCE` to the reorderable Ever
  order, with all-time DAO sums over `marketplace_estimate_day`: per-marketplace
  `amount` for Top marketplaces and total `orderAmount` / `pagesReadAmount` for
  Royalty sources. Both are wired in `EverViewModel` and `EmbersRepository`.
  Unit tests, lint and the debug build pass.

**Top marketplaces small-slice bundling (2026-12-16)**

- `MarketplacePie` now bundles marketplaces below 1% of the total into one
  slice; its legend label lists the included countries in percentage order
  instead of saying "Other". Legend labels wrap instead of ellipsizing. The
  bundled slice is always last in the legend. Added `RoyaltyPieTest`; unit
  tests, lint and the debug build pass.

**Settings startup views (2026-12-16)**

- `DefaultView` now offers Day, Month (Detail), Month (Visual), Ever (Detail),
  Ever (Visual), and Log, matching the bottom navigation and the Detail/Visual
  choices. Sync and Settings were removed as startup choices; legacy stored
  values map forward (HOME_DETAIL/HOME_VISUAL to the Month views, removed
  SYNC/SETTINGS values to Month Detail). Added `DefaultViewTest`; unit tests,
  lint and the debug build pass.

**Log workbook per-day fetch markers (2026-12-16)**

- The daily Log workbook import now follows the same per-day marker workflow as
  the daily royalty snapshots. Room v16 adds `log_day_state` via
  `MIGRATION_15_16` (`LogDayStateEntity`, `LogDayStateDao`), with monotonic
  `fetchedAt` / `finalizedAt` / `settledAt` markers written by
  `EmbersRepository.markLogDaysFetched`.
- Replaced `SyncPlanner.incrementalStart` with `planLogDays`: today is always
  requested, and every day after `SettlementPolicy.settledThrough(today)` that
  has no finalized marker is requested too, grouped into contiguous ranges of at
  most 90 days. A fetch during the day leaves that day unfinalized, so the next
  sync checks it again; once finalized it is skipped until the 65-day settlement
  pass. The same fetch marks days at or before the cutoff settled.
- `walkForward` plans from the markers instead of `newestDayFetched`;
  `walkBackward` and `settleDays` write the same markers for their fetched
  ranges. `newestDayFetched` still tracks coverage for the monthly projection.
- Added `LogDayPlannerTest`; removed the obsolete `incrementalStart` tests from
  `SyncPlannerTest`. Unit tests, lint, debug build and AndroidTest compilation
  pass.
- Emulator verification: v15→v16 migrated in place with an empty marker table;
  the next live sync downloaded the 65-day recent window
  (`day-2026-10-13-2026-12-16.xlsx`), marked Oct 13–Dec 15 finalized, left
  Dec 16 unfinalized, and filled Dec 16's missing KENP (47 pages, new book
  `B0GYGDPCRQ`) so the Day card now shows WED `47` with royalties `0.27` and
  `activity_day` covers 617 days, matching `marketplace_estimate_day`.
  `royalty_day_state` was untouched apart from its normal Dec 16 fetched marker.

**Back-press guard during sync (2026-12-16)**

- While `SyncViewModel.syncing` is true, `EmbersApp` captures the system Back
  action with `BackHandler` and opens `SyncExitDialog` (`ui/sync`) instead of
  finishing the activity. The dialog explains that the sync stops, the next sync
  waits for the cooldown, and saved offline data is safe and will be completed by
  the next sync cycle(s). The cooldown sentence is a dedicated string,
  `sync_exit_timeout` in `strings.xml`, so its wording/value can be changed
  without touching code.
- "Exit app" finishes the host activity; "Return to app", tapping outside and
  Back while the dialog is open dismiss it. If the sync finishes while the dialog
  is open, its warning is replaced with "Sync has finished" and the dialog
  auto-closes after three seconds unless the user reacts first.
- Unit tests, lint and the debug build pass. Emulator check: starting a sync and
  pressing Back showed the full dialog; "Return to app" closed it while the sync
  continued to completion. A second live run kept the dialog open until finish:
  its warning was replaced by "Sync has finished", and the dialog auto-closed
  after the delay. The outside-tap and Exit app paths were not separately
  exercised; they use the standard AlertDialog dismiss request and activity
  `finish()`.

**Active-development 1-minute sync cooldown (2026-12-16)**

- `AGENTS.md` now records the active-development rule: keep
  `SyncEngine.MIN_INTERVAL_MS` at 1 minute while developing and restore the
  10-minute production value only when cutting a release. The constant is set
  to `1L * 60L * 1000L` and the editable `sync_exit_timeout` string in
  `strings.xml` matches it.
- `SyncExitDialog` keeps its finished message for three seconds before closing
  automatically instead of two.

**Day column selection (2026-12-16)**

- The Day overview card's three day columns are now selectable by tapping
  anywhere in a column (header, values, or gaps), using the same column weights
  as the table layout; the label column is ignored. The selected header is
  highlighted in the primary colour and semi-bold; today is selected by default.
- `DayViewModel` now loads the Log-style title rows for all three days into
  `DayUiState.titlesByDate`, so the activity card switches to the selected day
  without a new query. Past empty days show "No book activity on this day.";
  today keeps "No book activity yet today." Added day-column hit-test coverage
  to `DayMathTest`.
- Unit tests, lint and debug build pass. Emulator check: tapping the MON column
  in a vertical gap switched the card to 32 pages; tapping the TUE header
  switched it to 21 pages and highlighted TUE; tapping the label column left the
  selection unchanged.

**Day converted royalty total (2026-12-16)**

- `DailyTotals` now carries `royaltyTotal` from the one-day
  `marketplace_estimate_day.amount` sum, and `DailyOverview` carries the base
  currency. The Day card's bold **Royalties** row prints each day's converted
  total in the same heavier face as Month Detail's Total row; missing days show
  `—`.
- The native-currency lines remain beneath it, and the card ends with the same
  "Royalty totals are in the account's base currency (XXX)." note as Month.
  `MarketplaceEstimateDayDao.dailyRoyaltyTotals` supplies the three days'
  converted sums. Added `DailyOverviewTest` coverage.
- The row uses the Hermes Vault pattern instead: a full-width flat
  `surfaceContainerHighest` shade (no rounded `primaryContainer` pill or extra
  padding) spanning the card width while the row content keeps the normal 20 dp
  inset, so text stays aligned with every other row. Brand light/dark
  surface-container tokens were added; contrast against the card surface is
  about 1.17:1 in both themes, slightly stronger than Hermes' Vault alternating
  shade. Text stays Bold `onSurface`.
- Emulator screenshots confirmed both light (warm sand band) and dark (lighter
  cobalt band); column-tap selection still works.
- Emulator check: Day showed Royalties totals `0.17 / 0.11 / 0.25` (EUR) above
  native `USD 0.18 / 0.12 / 0.27`, with "Royalty totals are in the account's
  base currency (EUR)." beneath. Unit tests, lint and debug build pass.

**Top-bar sync control opens Sync page only (2026-12-16)**

- Tapping the top-bar sync icon no longer starts a manual sync, even when a run
  is available; it only opens the Sync page. Starting a run is the explicit
  Sync now button there, so the previous outcome message is not cleared by a
  navigation tap.
- The icon still shows availability (active ink), unavailability (grey) and a
  spinning state while a run is in flight; its available-state accessibility
  label is now "Open Sync".
- Unit tests, lint and debug build pass. Emulator check: tapping the active
  top-bar icon opened the Sync page without starting a run or clearing the last
  message; Sync now remained available.

**Ever KENP carousel (2026-12-16)**

- Added the third Ever Visual book carousel for lifetime KENP pages per title.
  `TitleDao.allWithKenp` sums `activity_day.pagesRead` over a `LEFT JOIN` from
  the `title` table so unread titles appear with `0`; `sortEverKenpTitles` sorts
  descending, then title and ASIN. Cards show the formatted count under the
  cover, with zero in muted ink.
- `EverCard.KENP` was inserted after `ROYALTIES` in the default order; persisted
  older orders append it at the end through normalisation. Added the `KENP
  titles` label and updated `EverMathTest` and `VisualOrderTest`.
- Emulator check: the carousel showed `31,993`, `14,005`, `13,834` at the top,
  matching the summed `activity_day` query, and scrolled to the zero-read
  titles showing `0`. Unit tests, lint and debug build pass.

**Compact carousel captions and royalty numbers (2026-12-16)**

- Added shared `CarouselCaption`/`carouselCaptionBlockHeight` components
  (`titleSmall`, 20 dp left keyline, 2 dp top and gap) and applied them to the
  Month Visual carousel ("Titles") and all three Ever Visual carousels.
- Ever captions are **Bestseller rank**, **Royalties (<base currency>)** and
  **KENP** (with the same names on the grabbers). The royalty caption falls back
  to "Royalties" if no base currency is known. Under each royalty cover only
  the amount is printed; the currency code moved to the caption.
- Carousel arrows recentre on the covers below the caption; the caption cost is
  about 18 dp per carousel. Grabbers on carousel cards now use a per-card
  `handleTopInset` whose top is computed from the caption's measured text
  baseline (`TextMeasurer`) minus the handle height, so the lowest dot row sits
  on the baseline rather than on the line-box centre/parenthesis descender; pie
  cards keep the 20 dp inset. Verified on the emulator in Ever Visual and Month
  Visual; unit tests, lint and debug build pass.

**Ever BSR links and date popover (2026-12-16)**

- `EverTitle` now carries `bsrDate`/`freeBsrDate`, read from `title_bsr` by
  `TitleBsrDao.allWithBsr`; the two BSR lines in the Bestseller rank carousel are
  primary-colour links (matching the Log view) and both open one shared
  non-focusable popover listing the highest paid and highest free BSR dates.
  Missing ranks stay muted `-` and are not clickable; only dates present in the
  store are shown.
- Popover dismissal matches Log/Day: outside press in the visual area and
  vertical/horizontal scrolling close it; tapping another BSR link switches to
  that title. The popover state and outside-press observer were hoisted into
  `EverScreen`, above the Detail/Visual switch, so taps on the switch padding
  (which previously swallowed the dismissal) now close the popover too; the
  switch to Detail also clears it. Verified on the emulator with `The Pitch
  Science Fiction 2024` (February 7, 2025 / August 16, 2025), switching to the
  2025 card, and closing by tapping the switch padding. Unit tests, lint and
  debug build pass.

**Hidden app reset (2026-12-16)**

- Replaced the top-bar wordmark/name clickable with a small pointer gesture +
  accessibility `onClick`: a short tap still opens About, while holding for five
  seconds opens `ResetDialog` immediately while the finger is still down (the
  remaining pointer events are drained/consumed so the release does not open
  About or dismiss the modal). The modal explains the permanent
  deletion of sales data, archives, covers, settings and the Amazon session,
  notes that a running sync will be allowed to finish, and offers Reset app /
  Cancel; confirmation switches to a non-dismissible progress state.
- `EmbersApplication.requestFactoryReset` runs in an application coroutine: it
  joins `SyncViewModel`'s startup archive replay and active sync job (without
  cancelling), calls `EmbersDatabase.clearAllTables()`, deletes all children of
  `filesDir`/`cacheDir` (including `kdp/` archives and `covers/`), resets
  `SettingsStore` and `CookieStore`, deletes the `embers.session.v1` Keystore
  key, clears WebView cookies/storage (awaiting `removeAllCookies` + flush) and
  evicts the cover memory cache, then starts a fresh `MainActivity` with
  `NEW_TASK | CLEAR_TASK`.
- Unit tests, lint and debug build pass. Emulator check: short tap opened About;
  a 5.5 s hold opened the reset modal with the full copy; Cancel closed it and
  left the data/session untouched. The confirmed reset itself was not fired on
  the shared emulator because it would delete the preserved test session/data.

**Log empty state and filled legend (2026-12-16)**

- Removed the old wordmark card (large logo with no app name), its duplicate
  **Connect KDP** button, and the badge legend from the empty Log. The empty
  state is now one small card: "No log entries yet", a sentence pointing to the
  top-bar Sync icon to open the Sync page and connect KDP, an **Open Sync**
  navigation button, and the privacy note. Authentication/connection stays only
  on the Sync page (`LoginScreen` is no longer opened from Log).
- Moved the **How entries read** legend card to the top of a filled Log's lazy
  list (above the day cards), so it is available whenever entries exist.
  `LogScreen` no longer takes `onConnect`; the `connected` flag remains only to
  choose the connected-empty copy, and previews were updated.
- Verified on the reset emulator: empty Log showed the new card/Open Sync button
  and no legend or Connect KDP button; Open Sync navigated to the Sync page.
  After restoring the pre-reset backup, the filled Log opened with the legend
  card above the day cards and all data intact. Unit tests, lint and debug build
  pass.

**Log legend as a compact popover (2026-12-16)**

- Replaced the full **How entries read** card at the top of the filled Log with
  a single 48 dp tap line: an outlined information (`i`) icon followed by the
  label in the primary colour, without a card. Tapping it opens a compact
  non-focusable popover (same surface, shadow and border as the other Log
  popovers) containing the old card's content: heading, sample title, `0+5` /
  `327` badges, and explanation.
- Added `ic_info.xml` (Material Symbols outlined `info`). The legend popover is
  part of the Log's single-open-popover state: opening a chip or BSR popover
  closes it; tapping the line toggles it; scrolling or a month change closes it.
  Its position provider opens below the line and falls back above, clamped inside
  the window.
- Verified on the emulator (light theme): the line replaced the card, tapping
  opened the popover with all four content pieces, tapping the line again closed
  it, an outside tap in the Log content closed it, and scrolling closed it. Unit
  tests, lint and debug build pass.

**Log legend dismisses on any tap (2026-12-16)**

- Hoisted `legendOpen` and the line's window bounds to `EmbersApp` and added an
  app-root `PointerEventPass.Initial` observer around the `Scaffold`. When the
  legend is open, any press except one on the line itself sets `legendOpen =
  false` without consuming the event: top-bar and bottom-bar controls still
  perform their action (theme toggle, Settings, About, tab navigation) on the
  same tap. The popup surface also observes taps (`detectTapGestures`) to close
  when the popover itself is tapped. The popup stays non-focusable.
- Verified on the emulator with screenshot comparisons: tap inside popover, top
  bar blank, top-bar theme toggle, Settings, wordmark/About, bottom-bar Day,
  and the line itself all close the popover; theme toggle, Settings, About and
  Day navigation still completed on that same tap. The chip/BSR popover switch
  and scroll dismissal still work. Unit tests, lint and debug build pass; light
  theme and Log top state restored afterward.

**KDP claim hop `/ax/claim` (2026-12-16)**

- Emulator observation with debug-only tracing captured a real claim bounce on
  the first Sync attempt: report POST to `kdpreports.amazon.com/download/report/...`
  returned `302 Location: www.amazon.com/ap/signin`, OkHttp followed to
  `GET www.amazon.com/ax/claim` → 200 with `Cookie` stripped (`cookie=none`), and
  the challenge response's `Set-Cookie` was skipped. The stored `www.amazon.com`
  header existed with the same cookie names as the KDP header but was never sent.
  A read-only `/royalties` diagnostic probe also ended at `/ax/claim`, so both
  report and royalties were in the claim-needed state. Tapping Reconnect loaded
  `kdpreports.amazon.com/reports/orders` in the WebView directly (~0.37 s, no
  password/OTP); after capture the `/royalties` probe was 200 and the report POST
  succeeded, with the same cookie names (values not logged).
- Implemented the claim-hop fix: `CookieStore.exactHeaderFor` and
  `AmazonCookieInterceptor`/`scopedCookie` now send only the exact stored
  `www.amazon.com` header on `www.amazon.com` hops (never the KDP header, no
  parent fallback); all other non-API hosts still get no `Cookie`. In
  `KdpClient.download`, a response chain that passed through `/ax/claim` (checked
  through `priorResponse`) closes that response and retries the original report
  POST once with the same body; a second claim bounce still becomes
  `SessionExpired`. Debug builds also trace each report/sign-in/claim hop and
  claim retry using metadata/cookie names only.
- Added unit tests for the exact `www.amazon.com` cookie rule and claim-hop
  detection in redirect chains. Unit tests, lint and debug build pass. The
  overnight physical-device observation after the fix was still pending at the
  time of writing; the debug trace instrumentation remains debug-only.

**Release 0.0.4 (2026-12-16)**

- Cut `versionCode` 4 / `versionName` 0.0.4, minSdk 33, targetSdk 37. Includes
  everything since 0.0.3: expanded Day with selectable columns, Ever KENP
  carousel and compact captions, BSR link popovers, top-bar sync opening only
  the Sync page, the compact Log legend popover with app-wide tap dismissal,
  the hidden factory reset, claim-hop handling, and the restored production
  10-minute sync cooldown (`SyncEngine.MIN_INTERVAL_MS`,
  `sync_exit_timeout`).
- Static gate: 177 unit tests, `lintDebug` and `assembleRelease` pass.
  `apksigner` verifies V2 with `CN=Embers Release, OU=Mobile, O=Logophilia,
  C=DE`.
- Staged as `Apps/LogophiliaEmbers-0.0.4.apk` (3,696,797 bytes, sha256
  `b16ee7fd98bddb721ebd5165abd937f30021e816ead19e9db4aa89642cb42ce9`). The
  emulator was not touched while cutting the release; it keeps the debug
  instrumentation build for the planned overnight claim-hop cycle.

**Android 10 development floor (2026-12-16)**

- Lowered `minSdk` from 33 to 29 (Android 10) for post-0.0.4 development,
  aligned with Hermes. No code or API changes were needed: `java.time` is API
  26+, Android Keystore AES-GCM is API 23+, the WebView cookie/storage calls
  are older, and the only API 30+ reference
  (`NET_CAPABILITY_TEMPORARILY_NOT_METERED`) is already guarded by
  `Build.VERSION_CODES.R`. `android:enableOnBackInvokedCallback="true"` stays:
  Android 10–12 ignore it and use the legacy back path, while Android 13+ keeps
  the newer routing.
- `versionCode`/`versionName` remain `0.0.4 (4)`; the published 0.0.4 APK is
  still minSdk 33. Active-development cooldown was restored to 1 minute in
  `SyncEngine.MIN_INTERVAL_MS` and `sync_exit_timeout` per `AGENTS.md`.
- Installed `system-images;android-29;google_apis;x86_64` and created AVD
  `medium_phone_29` (Medium Phone, API 29). The old `medium_phone_36` AVD and
  its data were stopped without wiping and remain available. README updated
  for the Android 10 development setup.
- Seeded `medium_phone_29` from the `medium_phone_36` local app data:
  databases, settings, archives and covers were copied; the Android 16 WebView
  profile was excluded to avoid carrying a newer Chromium profile under
  Android 10's older WebView. The Keystore-bound Amazon session cannot decrypt
  on the new AVD, so it shows **Not connected** until a fresh Connect KDP; the
  Month totals and Sync local-data summary (617 days, 29 titles through
  2026-12-16) were verified intact on Android 10.
- Verification: unit tests, `lintDebug` and `assembleDebug` pass; the debug APK
  reports minSdk 29 / version 0.0.4 (4), installs and launches on the Android
  10 emulator, and renders the initial Month screen. KDP sign-in and sync on
  Android 10 remain to be tested next session.

**Claim-hop follow-up: automatic WebView refresh (2026-12-17)**

- Live reproduction showed the 0.0.4 exact-www-cookie attempt did not work:
  sending `www.amazon.com`'s header to `/ap/signin` rendered a 200 sign-in page
  instead of redirecting through `/ax/claim`, and `/ax/claim` returned 200 HTML
  with or without that header; the one-time POST retry still ended in
  `SessionExpired`. Reverted the cookie allow-list to the two API hosts only.
- `KdpException.ClaimRequired` now marks a report chain that passed through
  `/ax/claim` after the bounded POST retry. `SyncViewModel` requests one
  automatic WebView refresh per manual Sync tap; `LoginScreen(hidden = true)`
  runs a 1 dp invisible WebView loading `/reports/orders` with the persistent
  jar while the Sync screen stays visible, captures and validates the session,
  then resumes the manual sync. A non-reports page, timeout or validation
  failure shows the normal login UI; a user cancel or a claim that survives
  the refresh falls back to Reconnect.
- Debug tracing now also logs request failures, cookie-name value changes,
  Set-Cookie Domain attributes, and stored-vs-WebView jar diffs (names only; no
  values). A real claim hop on the Android 10 emulator at 00:24 showed: claim
  hop detected -> WebView direct `/reports/orders` -> capture validation ok ->
  report POST 200 -> sync complete without Reconnect. A forced claim path with
  the final hidden WebView at 00:31 kept the UI on the Sync screen at 0.6 s and
  2.6 s and then completed sync. Unit tests, `lintDebug` and `assembleDebug`
  pass; version remains `0.0.4 (4)` and no new release was cut.

**Month and Ever royalty total row highlight (2026-12-17)**

- Extended Day's full-width flat `surfaceContainerHighest` shade behind the
  base-currency **Royalties** total row to the Month Detail and Ever Detail
  tables. The card bodies now keep vertical padding on the outer column and use
  horizontal-padded inner sections around the full-bleed Royalties row and its
  native-currency lines, preserving the 20 dp content inset, column weights,
  semi-bold totals and 10 dp row rhythm.
- Verified on the Android 10 emulator in light theme: Month and Ever Detail show
  the same edge-to-edge warm sand band behind the Royalties total, with native
  currency rows, switches and base-currency notes still aligned to 20 dp. Unit
  tests, `lintDebug` and `assembleDebug` pass; version remains `0.0.4 (4)`.

**Rhodamine launch window (2026-12-17)**

- The solid screen seen when opening the app or returning from the task manager
  is the activity's starting/launch window from `Theme.Embers`, not a blend of
  the adaptive icon. It was `@color/embers_ivory` in `values/themes.xml` and
  `@color/embers_fir` in `values-night/themes.xml` (hence the Douglas Fir green
  on a dark-theme phone).
- Changed both the light and night `android:windowBackground` and added
  `android:windowSplashScreenBackground` (with `tools:targetApi="31"`) to
  `@color/embers_rhodamine` (`#E44C9A`). Verified with a cold-start screen
  recording on the Android 10 emulator: the starting frames are rhodamine before
  the app content appears. Unit tests, `lintDebug` and `assembleDebug` pass.
- Added the centred Logophilia wordmark to the launch screen. Android 10/11 use
  `@drawable/splash_background` (a layer-list of rhodamine plus the black
  `app_logo_ink` wordmark inset to 160 dp) as `windowBackground`. Android 12+
  use `windowSplashScreenAnimatedIcon = @drawable/splash_wordmark`, an inset of
  `app_logo_ink` (22% all sides) so the wordmark fits inside the system's
  circular splash-icon mask without clipping. Verified by cold-start screen
  recordings on the Android 10 emulator and the Android 16 AVD: both show the
  centred black wordmark over rhodamine and transition cleanly to the app.

**Keep Sync controls disabled through hidden refresh (2026-12-17)**

- `SyncScreen` now takes the `syncing` state and disables **Sync now** (and
  **Disconnect**) while it is true, not only while `progress != null`. During
  the hidden WebView claim refresh `progress` is null, so the button had briefly
  returned to its enabled colour between the claim bounce and the resumed sync.
  The top-bar indicator already stayed in its rotating `SYNCING` state.
- Verified with a forced hidden-refresh cycle on the Android 10 emulator:
  at 0.7 s into the refresh, the screenshot shows Sync now and Disconnect greyed
  out while the top-bar sync icon spins, and the resumed sync continues. No
  temp test hooks remain; unit tests, `lintDebug` and `assembleDebug` pass.

**Release 0.0.5 (2026-12-17)**

- Cut `versionCode` 5 / `versionName` 0.0.5, minSdk 29 (Android 10), targetSdk
  37. Includes everything since 0.0.4: Android 10 minimum, the hidden-WebView
  automatic claim refresh with Sync now/Disconnect disabled through the hidden
  phase, Month/Ever Detail royalties total highlighting, the Rhodamine launch
  window with the centred Logophilia wordmark on Android 10/11 and Android 12+,
  and debug-only hop/cookie/jar tracing.
- Restored the production 10-minute sync cooldown
  (`SyncEngine.MIN_INTERVAL_MS`, `sync_exit_timeout`) for the release.
- Static gate: 177 unit tests, `lintDebug` and `assembleRelease` pass.
  `apksigner` verifies V2 with `CN=Embers Release, OU=Mobile, O=Logophilia,
  C=DE`.
- Staged as `Apps/LogophiliaEmbers-0.0.5.apk` (3,780,641 bytes, sha256
  `11c6dea54336520209361fa0117e4a1b8f3fbe237bdc687a509a116d371d5d55`). The
  emulator was left running on Android 10 with the debug instrumentation build
  (active-development 1-minute cooldown) for subsequent verification.

**Active-development cooldown (2026-12-17)**

- Set `SyncEngine.MIN_INTERVAL_MS` back to 1 minute (`1L * 60L * 1000L`) and
  updated `sync_exit_timeout` to say 1 minute, per `AGENTS.md` active-development
  rules. Unit tests and `assembleDebug` pass; reinstalled on the Android 10
  emulator with `adb install -r` (data preserved).

**Snapshot-based view refresh (2026-12-17)**

- Replaced all Room observer flows in the ViewModels (`observeLastUpdate`,
  `observeDayTitles`, `observeMonths`, `observeBsr`, `sync_state.observe`) with
  one-shot loads driven by a single `EmbersRepository.snapshotVersion` trigger.
  Month and Ever calculations move into `EmbersRepository.rebuildSnapshotsIfNeeded()`,
  which runs after a manual sync attempt for the post-sync hook; `ReportIngestor`
  and `upsertBsr` set a data-change flag on source writes, so a cycle with no data
  writes (or a failure before any write) runs no calculations and emits no trigger.
  Failed cycles that already committed partial rows do rebuild, per the agreed
  definition that any data point updated counts as a successful cycle for this
  purpose.
- Added `summary_snapshot` (Room v17, `MIGRATION_16_17`) with JSON-encoded `month`
  and `ever` payloads. Month is keyed by `YYYY-MM` and stores all dated daily
  totals; views select the system's current/previous month and last 31 days at load
  time, and Day uses the system's today for its three-day window. Exact snapshot
  reads and writes happen in one Room transaction; the trigger advances only after
  commit. Startup archive replay is followed by a one-time seed build when the
  snapshot table is missing, carrying existing data across the migration.
- Day and Log still fetch raw daily rows on load, but only once per trigger (or
  resume for Day's date window) rather than live; Sync state and the Sync screen's
  library summary are loaded once too. Verified on the Android 10 emulator:
  `adb install -r` migrated v16 → v17 and seeded snapshots from the existing data
  (Month/Day/Ever/Log rendered), then one live manual sync rebuilt the snapshots
  (computedAt advanced after the run) and showed Sync complete. Unit tests
  (including new snapshot codec/date-selection tests), `assembleDebug` pass.

**Two-day daily consolidation (2026-12-17)**

- Added `DailyConsolidationPolicy` with `CONSOLIDATE_AFTER_DAYS = 2` and
  `consolidatedThrough(today)`; a successful fetch on 17 December now marks
  15 December consolidated (`finalizedAt`) and leaves 16 December open for late
  updates/time-zone differences. Both the Log workbook markers and daily
  royalty markers use this same policy (`SyncEngine` archive replay, live
  daily fetch, and Log day markers).
- `planDailyRoyalties` treats the two-day window as routine open days rather
  than a missing gap, so it no longer re-fetches the already-finalized day
  before the window as an overlap guard. Existing markers written under the
  previous one-day rule are left as they are; new consolidations follow the
  two-day boundary.
- Added `DailyConsolidationPolicyTest` and planner coverage; unit tests, lint,
  `assembleDebug` pass. Installed on the Android 10 emulator with
  `adb install -r` (data preserved).

**Daily cover checks (2026-12-17)**

- Confirmed the local cached-cover file timestamp is only updated when a cover is
  actually written; an unchanged CDN check does not touch the file, so it cannot
  represent the last check time.
- `CoverStore` now stores the last completed check timestamp in
  `files/covers/.last-cover-check` and checks existing covers at most once per
  `COVER_CHECK_INTERVAL_MS` (24 hours). Missing local covers are still fetched on
  a sync even when the check is not due; a metered stop does not advance the
  marker. `SyncEngine` is unchanged and still calls `syncCovers` in the finishing
  phase.
- Added once-daily gate tests to `CoverStoreTest`; unit tests, lint,
  `assembleDebug` pass. Installed on the Android 10 emulator with
  `adb install -r` (data preserved).

**Opt-in foreground sync on app start (2026-12-17, 0.0.6)**

- Added `AppSettings.autoSyncOnStart` (default off, persisted in
  SharedPreferences) and a **Sync on app start** switch in Settings.
  `SyncViewModel.autoSyncIfAllowed()` runs on activity `ON_RESUME`, waits for
  startup archive replay, and starts the normal sync path only when the setting
  is on, a connected session exists without `needsReconnect`, the network is
  unmetered and the 10-minute cooldown has elapsed (`AutoSyncPolicy`). No
  background work or polling is added.
- Added `AutoSyncPolicyTest` and `AppSettingsTest` (default off); verified the
  Settings card and one automatic foreground sync on the Android 10 emulator,
  then restored the option to off. The card's caption/title/body spacing was
  aligned with the Startup card. Unit tests, lint and `assembleDebug` pass.

**Sync "today" follows the system timezone (2026-12-18)**

- Diagnosed a missing-today report after local midnight: the sync completed and
  wrote snapshots, but `SyncEngine.today()` was fixed to
  `America/Los_Angeles`. At 01:34 EST on 18 December that was still 22:34 PST
  on 17 December, so the day workbook, daily royalties and snapshots only
  covered through 17 December while the views used the system date (18 December).
  Downloads and calculations had both succeeded; the date selection missed.
- `SyncEngine.today()` now uses `LocalDate.now(clock)` (system timezone by
  default), matching the views' `LocalDate.now()`. Workbook row dates are still
  trusted verbatim. Added `SyncDateTest` covering the date boundary difference;
  200 unit tests, lint and debug/release builds pass. Re-staged the unpublished
  0.0.6 APK.
- Live-verified on the Android 10 emulator at 01:44 EST on 18 December: the sync
  requested the day workbook for 2026-12-16 through 2026-12-18, ingested 24 KENP
  and EUR 0.13 for 18 December, rebuilt the snapshots and the Day card showed
  Friday 18 December with that data. (The extra 65-day settlement day and the
  rank/cover gates were unaffected.)

**Per-build sync cooldown (2026-12-18)**

- Added `buildConfigField("int", "SYNC_COOLDOWN_MINUTES", ...)` to the debug
  (`1`) and release (`10`) build types in `app/build.gradle.kts`;
  `SyncEngine.MIN_INTERVAL_MS` reads the build-specific value. The
  `sync_exit_timeout` string became a plural resource formatted with the same
  cooldown minutes, so debug always says/formats 1 minute and release 10 minutes.
- `AGENTS.md`, README and the Architecture current-behaviour passages now record
  that no manual cooldown edit is needed when cutting a release. Added a debug
  BuildConfig assertion to `SyncCooldownTest`. Generated BuildConfig verified:
  debug `1`, release `10`; 201 unit tests, lint and debug/release builds pass.
  Installed the debug 0.0.6 build on the Android 10 emulator (data preserved).

**Sync page empty-state copy (2026-12-18)**

- The empty-database Sync page reused `legend_body` ("One row per title, per
  day…"), which belongs to the Log view's legend; it now renders only the
  `settings_no_data` title. `SettingRow` accepts a nullable detail and omits the
  second line when absent. Unit tests, lint and debug/release builds pass;
  0.0.6 APK re-staged and debug build installed on the Android 10 emulator.

**65-day, once-daily Sales Rank checks (2026-12-17)**

- Added `SalesRankPolicy` with `REFRESH_WINDOW_DAYS = 65` and
  `CHECK_INTERVAL_MS = 24h`. Checked ASINs now ask Author Central for
  `today - 65 days` through today instead of a full year; new/unchecked ASINs
  still ask for full history from `2009-10-01` once.
- Room v18 (`MIGRATION_17_18`) adds `sync_state.lastRankCheckAt`. The rank phase
  skips its author-id page call and requests entirely when that timestamp is
  under 24 hours old; the timestamp advances only after every planned rank chunk
  completes successfully. Incomplete/failed checks leave it unchanged so the
  next sync retries. A full reset clears `sync_state` and `title_bsr`, restoring
  the full-history pass for all titles.
- Added `SalesRankPolicyTest`; unit tests, lint and `assembleDebug` pass.

**Release 0.0.6 (2026-12-17)**

- Cut `versionCode` 6 / `versionName` 0.0.6, minSdk 29 (Android 10), targetSdk
  37. Includes everything since 0.0.5: snapshot-based view refresh with one
  post-sync trigger, system-date snapshot keys, two-day daily consolidation,
  once-daily cover checks, 65-day once-daily Sales Rank checks, the opt-in
  **Sync on app start** setting (default off), sync "today" following the
  device system timezone, and Room v17/v18 migrations (`summary_snapshot`,
  `sync_state.lastRankCheckAt`).
- Sync cooldown is configured per build type (`BuildConfig.SYNC_COOLDOWN_MINUTES`:
  debug 1 minute, release 10 minutes), with the exit-dialog plural derived from
  the same value.
- Added `CHANGELOG.md`, starting after 0.0.5, with the 0.0.6 release section.
- Static gate: 201 unit tests, `lintDebug` and `assembleRelease` pass.
  `apksigner` verifies V2 with `CN=Embers Release, OU=Mobile, O=Logophilia,
  C=DE`.
- Staged as `Apps/LogophiliaEmbers-0.0.6.apk` (3,798,141 bytes, sha256
  `8b01aec4fd00db4887ec0c3d42389b3b872bd30ade990621bd60d077417aab47`). The
  emulator was left running on Android 10 with the 0.0.6 debug build (debug
  1-minute cooldown; database migrated to v18 and data preserved). Verified
  the new Settings toggle and one automatic foreground sync with the setting
  enabled, then restored the setting to its default off state; Settings card
  spacing now matches the Startup card.

**Release 0.0.7 (2026-12-18)**

- Cut `versionCode` 7 / `versionName` 0.0.7, minSdk 29 (Android 10), targetSdk
  37. Includes the post-0.0.6 changes: sync "today" following the device system
  timezone, per-build sync cooldown (`BuildConfig.SYNC_COOLDOWN_MINUTES`), and
  the Sync page empty-state copy fix.
- Split `CHANGELOG.md` so 0.0.6 stays the released feature set and the
  post-release fixes/config live under 0.0.7; recorded in `AGENTS.md` and the
  changelog header that later changes must go into a new version section.
- Static gate: 201 unit tests, `lintDebug` and `assembleRelease` pass.
  `apksigner` verifies V2 with `CN=Embers Release, OU=Mobile, O=Logophilia,
  C=DE`.
- Staged as `Apps/LogophiliaEmbers-0.0.7.apk` (3,798,141 bytes, sha256
  `1aa2950165557a680b6303a9389b1b8e07c3b25c63b1de7525b0fa012e7e1be2`). The
  emulator was left running on Android 10 with the 0.0.7 debug build (debug
  1-minute cooldown; database/data preserved).

**KDP report cache finding (2026-12-18)**

- Investigated a sync where Dec 18 royalties updated from €0.13 to €0.15 while
  KENP stayed at 24 instead of 27. The archived Orders workbook's internal
  `docProps/core.xml` timestamp was `06:52:39Z` even though it was downloaded at
  `08:19Z`, matching an earlier identical-range request; a manual fetch confirmed
  KDP returns the cached workbook for the same date-range body. A different
  range (`2026-12-18`..`2026-12-18`) generated a fresh workbook at `08:16:08Z`
  with 27 KENP.
- Report POST headers showed `Edge-Cache-Control: no-store,no-cache,…` and
  CloudFront `X-Cache: Miss`; the only expiry header was S3
  `x-amz-expiration: expiry-date="Mon, 21 Dec 2026 00:00:00 GMT"` (~3-day S3
  lifecycle cleanup, not a report freshness TTL). The report JSON `requested`
  timestamp also stayed at the original cached job time. Royalty JSON endpoints
  are live/synchronous and can be fresher than the cached workbook; documented
  in §2.3 and §2.9 and README without changing app behaviour.

**Eight-day daily consolidation (2026-12-19)**

- Increased `DailyConsolidationPolicy.CONSOLIDATE_AFTER_DAYS` from 2 to 8;
  a successful fetch on 17 December now consolidates 9 December and leaves
  10 December open. Both the Log workbook markers and daily royalty markers
  use this same policy.
- Updated `DailyConsolidationPolicyTest`, `LogDayPlannerTest` and
  `DailyRoyaltyPlannerTest` for the eight-day boundary, plus comments and
  README/ARCHITECTURE current-behaviour prose. Existing consolidation markers
  are unchanged; future consolidations follow the eight-day boundary. Unit
  tests (201) and `assembleDebug` pass; not re-verified on the emulator.

**Current-month invalidation action (2026-12-19)**

- Added the Sync page's last card with a danger-styled **Invalidate <month>
  data** button and confirmation modal. The modal explains re-download on the
  next sync, possible causes of minor KDP dashboard divergence (currency
  fluctuations, Amazon-side caching, other edge cases), the 65-day consolidation
  fallback, and the once-a-day / not-for-daily-use restriction.
- Confirming calls `EmbersRepository.invalidateMonth`: it clears `finalizedAt`
  in `log_day_state` and `royalty_day_state` for that month, clears the month's
  `estimate_month_state.settledAt` marker (a marker row only, not royalty rows),
  and clears `lastMonthlySyncAt` so the next sync refreshes daily workbooks,
  daily royalties, title estimates and the monthly workbook rollup. Existing
  rows stay until replaced. The usage date is saved in
  `SettingsStore.lastMonthInvalidationDate`; on the same day the dialog omits the
  confirm action and offers only Close with a used-today note.
- Added once-a-day unit tests to `AppSettingsTest`. Verified on the emulator:
  button and modal render, Cancel leaves markers untouched, confirming clears all
  December `finalizedAt` markers and saves today's date, and reopening shows only
  Close. Restored the pre-test database and settings afterwards. Unit tests
  (203), lint and `assembleDebug` pass.
- Documented detached emulator startup (`nohup setsid ... &` with redirected
  output) in README so the emulator is not tied to a command/tool timeout and
  stays running until manual shutdown; the `estimate_month_state` marker is
  cleared with `settledAt = NULL` rather than deleting its row.

**Release 0.0.8 (2026-12-19)**

- Cut `versionCode` 8 / `versionName` 0.0.8, minSdk 29 (Android 10), targetSdk
  37. Includes everything since 0.0.7: eight-day daily consolidation and the
  Sync page's current-month invalidation action.
- Static gate: 203 unit tests, `lintDebug` and `assembleRelease` pass.
  `apksigner` verifies V2 with `CN=Embers Release, OU=Mobile, O=Logophilia,
  C=DE`.
- Staged as `Apps/LogophiliaEmbers-0.0.8.apk` (3,801,077 bytes, sha256
  `f236f679a54299c2b4a2f2093b8e6a1a6f5982b865ec79f458fd753daf589c07`), plus
  `Apps/LogophiliaEmbers-0.0.8.aab` (4,664,115 bytes, sha256
  `600e71cd27eddf84ea4103701292d8fe0dfa1e4d88aa1dea7d1f13d46767c8d0`) from
  the same signed source/config for Google Play verification. The emulator was
  left running on Android 10 with the 0.0.8 debug build (debug 1-minute
  cooldown; database/data preserved).

**Post-0.0.8 invalidation and robustness changes (2026-12-19)**

- Changed the Sync-page invalidation action from the current calendar month to
  the unconsolidated range: `SettlementPolicy.invalidationStart(today)` is the
  settlement cutoff (`settledThrough`), giving the open 65-day window plus one
  overlap day for timezone differences. `invalidateUnconsolidatedData` clears
  `finalizedAt`/`settledAt` markers in both day-state tables for that range,
  rewinds `dailySettledThrough` when needed, widens the monthly workbook refresh
  to the affected months, and queues `estimate_month_state` pending rows so
  `planEstimates` refreshes title estimates for every affected month (including
  after month rollover). The button is disabled once used on the current day
  and while syncing; settings now use `lastInvalidationDate` (same persisted
  key). Added planner/policy unit tests for the range and pending months.
- DAY and MONTH workbook ingestion now deletes the covered date/month range in
  the same Room transaction before upserting, so vanished/corrected rows cannot
  linger and a mid-write kill rolls back. Failure anywhere in a royalty phase
  now returns `SyncOutcome.Success(royaltiesIncomplete = true)`, and the Sync
  screen shows **Sync finished with warnings** with a retry note. A sync also
  captures `today` once for all phases and the monthly refresh threshold is now
  `>= 24h`.
- Documented the Play Store AAB build strategy in README/AGENTS: signed
  `assembleRelease` APK and `bundleRelease` AAB come from the same code/signing
  config and both stage in `Apps/` (no functional flavors needed). Updated
  TODO with the invalidation Room-test item, clarified that full archive rebuild
  is not currently performed, and recorded the user's physical-device claim-hop
  feedback. `AUDIT.md` stores the pre-fix audit snapshot unchanged.
- Verified on the Android 10 emulator with the new debug build: the button is
  disabled when today's usage date is set; with yesterday's date it opens the
  new modal, and confirming clears Oct 15–Dec 19 markers (leaving older markers
  intact), writes pending rows for Oct–Dec, sets `dailySettledThrough` to
  Oct 14 and clears `lastMonthlySyncAt`; restored the pre-test database/settings
  afterwards. Unit tests (206), `lintDebug`, `assembleDebug` pass. These
  changes are in the 0.0.9 changelog section; version/build remain 0.0.8 and the
  staged 0.0.8 artifacts are unchanged.

**Three-day daily consolidation (2026-12-19)**

- Changed `DailyConsolidationPolicy.CONSOLIDATE_AFTER_DAYS` from 8 to 3. The
  sync still re-fetches every unfinalized or missing day in the recent window;
  only the age at which a successful fetch can mark a day consolidated changes.
  With the three-day setting, a fetch on 17 December consolidates 14 December
  and leaves 15 December open. Existing markers are unchanged.
- Updated `DailyConsolidationPolicyTest`, `LogDayPlannerTest`,
  `DailyRoyaltyPlannerTest`, code comments, current-behaviour README/ARCHITECTURE
  prose and the 0.0.9 changelog section. Unit tests (206), `lintDebug` and
  `assembleDebug` pass; emulator updated with the debug build.

**Catch-up completion markers and per-step catch-up (2026-12-21)**

- Added Room v19 (`MIGRATION_18_19`) with `title_estimate_sync_state`, storing
  `titleDailyFetchedAt` and `titleMarketplaceFetchedAt` per month. Existing rows
  are backfilled as legacy-complete at migration time so upgrades do not refetch
  historical months. Successful monthly title-estimate calls stamp the relevant
  family; failed or partial storefront passes leave the marker unset.
- Added `TitleEstimateSyncPolicy`: a month counts as catch-up complete only after
  a successful fetch landed after that month ended. `planTitleEstimateCatchUp`
  schedules only missing families for older active months, skips months already
  planned/pending or handled by daily title settlement, and runs after old daily
  settlement succeeds so storefront lists are populated.
- `MonthlyWorkbookPolicy` widens the routine MONTH workbook refresh from the
  previous month back to the month of `lastMonthlySyncAt` after a long gap,
  preserving pending-invalidation widening.
- `SalesRankPolicy.refreshStart` widens checked-ASIN BSR history requests from
  the rolling 65-day window back to the last successful rank check minus one
  overlap day. BSR responses that omit an ASIN key no longer advance that row's
  `fetchedAt` and leave the check incomplete for retry; `lastRankCheckAt` is the
  per-phase anchor (not global `lastSyncAt`).
- Added `MonthlyWorkbookPolicyTest`, `TitleEstimateSyncPolicyTest`,
  `SalesRankPolicyTest` and `EstimatePlannerTest` catch-up coverage, plus
  `TitleEstimateSyncStateTest` (instrumented marker independence). Schema 19
  generated; unit tests, `lintDebug`, `compileDebugAndroidTestKotlin` and
  `assembleDebug` pass.
- Added per-category partial-result reporting to the Sync screen: optional
  subtasks report via `SyncIncomplete` (daily royalties, monthly title
  estimates, sales ranks, book covers); `SyncOutcome.Success.incomplete` feeds a
  calm success message naming lagging categories and promising automatic retry.
  `CoverStore.syncCovers` now returns completion and only advances its daily
  check marker when no cover request failed. Emulator `medium_phone_29` was
  started detached in GUI mode and the updated debug build installed with data
  preserved; connected instrumented tests were not run because they uninstall
  the app.
- Removed the visible **Unconsolidated data** danger card from the Sync page.
  Its unchanged confirmation modal and once-a-day function now open from a
  five-second hold on **Sync now**, using the same touch-slop/timeout gesture
  as the hidden top-bar reset and suppressing the button's normal click on a
  completed hold. Updated README/ARCHITECTURE and removed the obsolete
  section/button strings. Unit tests, `lintDebug` and `assembleDebug` pass.
- Excluded the stripped prebuilt `libandroidx.graphics.path.so` from packaging
  via `packaging.jniLibs.excludes`. Compose's `Path` use in Embers is limited
  to constructing/drawing simple paths (Book trends); no runtime dependency
  invokes `PathIterator`, so dropping the API < 34 JNI payload removes Play's
  advisory missing-debug-symbols warning while leaving the Kotlin classes and
  API 34+ platform path iterator available. Verified release APK/AAB contain no
  `.so`, debug build runs on API 29 emulator including Month Visual/Book
  trends, and unit tests/lint/`assembleDebug`/`assembleRelease`/`bundleRelease`
  pass. Details are in `play-store/debug symbols warning.md` and README.

**Release 0.0.9 (2026-12-21)**

- Cut `versionCode` 9 / `versionName` 0.0.9, minSdk 29 (Android 10), targetSdk
  37. Includes everything since 0.0.8: three-day daily consolidation,
  unconsolidated-data invalidation across the open window hidden behind a
  five-second hold on Sync now, per-step catch-up markers/planners and BSR
  window widening (Room v19), partial-result transparency on the Sync success
  message, and exclusion of the stripped `graphics-path` native payload that
  caused Play's advisory debug-symbols warning.
- Test suite reviewed: 222 JVM tests across 36 suites, 0 failures, 0 errors, 0
  skipped. Instrumented test sources compiled
  (`:app:compileDebugAndroidTestKotlin`); connected tests were not run because
  they uninstall the shared emulator's app data. `:app:lintDebug`,
  `:app:assembleRelease` and `:app:bundleRelease` pass; release APK/AAB contain
  no `.so` or spreadsheet fixtures and pass the 16 KB zipalign check.
- `apksigner` verifies V2 with `CN=Embers Release, OU=Mobile, O=Logophilia,
  C=DE` (certificate SHA-256
  `980767174f476b7d9d901b0c9cd80a767d38421d7f3cd44566b10aea606ef0b2`).
- Staged as `Apps/LogophiliaEmbers-0.0.9.apk` (3,763,780 bytes, sha256
  `f07c5e799c10fa43b18c35d4a93ac41ae6a05b5064434862b3dca2b0758e533f`) and
  `Apps/LogophiliaEmbers-0.0.9.aab` (4,671,554 bytes, sha256
  `1dbef50341870bb7d5d1101191cd2a4e8d77ac7e1ce7ba2b43c2cebe20c2e465`).
- The Play submission is deliberately held until the release is observed on the
  physical device for a few days; the shared emulator remains on the debug build
  with data preserved.

**Rolling 30-day Royalties card (2026-12-22)**

- Added `RoyaltyTrend` data and `EmbersRepository.royaltyTrend(today)`, which
  computes the rolling 30-day chart directly from the existing
  `marketplace_estimate_day` range queries (`dailyRoyaltyTotals` and
  `nativeRows` -> the existing storefront-currency grouping). No Room schema
  migration, new table, or extra snapshot payload field was introduced; the
  chart is just ~31 day additions per Home load from data already stored.
- Added `RoyaltyTrendsCard` as the first `VisualCard` enum entry on fresh install
  (existing stored orders keep their sequence and append it). It reuses the
  Book trends chart template with a single normalised line, lowercase
  base-currency y-axis label, shared popover positioning/outside-tap/scroll
  dismissal, and a popover listing the selected day's native currencies
  alphabetically (`—` if none). HomeScreen tracks separate plot bounds per chart
  and one shared `TrendSelection` so only one day popover is open.
- Added `RoyaltyTrendTest`, extended `VisualOrderTest`. Built debug, installed on
  `medium_phone_29` preserving data, and verified the card renders on Month
  Visual (existing stored order places it at the end); unit tests, `lintDebug`
  and `assembleDebug` pass.

**Overview card (2026-12-22)**

- Added `VisualCard.OVERVIEW` as the first default card on a fresh install and
  `OverviewCard`: current-month converted Royalties (base currency in
  parentheses), paid+free Orders and KENP from `MonthlyTotals`, with
  `labelSmall` headers and right-aligned EB Garamond numbers. The widest
  formatted number is fitted to 75% of the card content width and the same font
  size is used for all three. Numbers are drawn via Android Paint against the
  tight digit bounding box (not the font's full ascent/line box), keeping the
  header-to-number spacing compact.
- Added `HomeMathTest` coverage for the Overview formatting; updated
  `VisualOrderTest` for Overview-first defaults. Verified on the API 29
  emulator that the card shows Royalties (EUR) / Orders / KENP with compact
  section boxes and right-aligned numbers; unit tests, `lintDebug` and
  `assembleDebug` pass.

**Theme order, palette catalogue and splash decision (2026-12-22)**

- Reordered `ThemeMode` to `SYSTEM, LIGHT, DARK`; Settings renders the enum
  entries directly, so System is first and future themes can be appended after
  it without changing stored preference names. Added `AppSettingsTest` coverage.
- Replaced the binary `darkTheme: Boolean` / `LocalEmbersDarkTheme` model with
  `EmbersThemeSpec`: a Material `ColorScheme` plus that theme's marketplace
  chart palette, trend chart palette, KENP chip colours and growth colour.
  `EmbersThemes.resolve(mode, systemDark)` resolves only `SYSTEM` against the
  Android setting; explicit themes are complete fixed palettes with no
  polarity. `LocalEmbersTheme` exposes the active spec. The top-bar sun/moon
  control now picks the Light/Dark alternatives from the active background's
  luminance and still only switches between explicit Light and Dark; system
  bar icon contrast uses the same derived luminance. The in-app wordmark uses
  one `app_logo_ink` asset tinted with the theme's `onBackground` ink value.
  Previews use `EmbersThemes.Light/Dark`; added `ThemeTest` for resolution.
- Splash decision: dynamic per-theme splash background was dropped. The launch
  window remains the fixed rhodamine/black-wordmark XML because it is drawn
  before Compose/Settings load and API 31+ reads
  `windowSplashScreenBackground` from the manifest theme; no runtime/alias
  workaround is justified.
- Added **Amber (Standard)** (`#FFB000`, P3) and **Green (Classic/IBM)**
  (`#33FF33`, P31) to `ThemeMode` after Dark, with `phosphorTheme` generating
  every scheme/chart/chip shade from the base hue (orders-chip token added to
  `EmbersThemeSpec` so data chips stay monochrome too). Theme strings added;
  `ThemeTest` checks explicit resolution and exact base phosphor values.
  Unit tests, `lintDebug` and `assembleDebug` pass.
- Added CRT cover rendering for the two phosphor themes only:
  `EmbersThemeSpec.coverPhosphor` is null for Light/Dark and the base phosphor
  for Amber/Green. `BookCover` and `CoverViewerDialog` apply
  `phosphorCoverFilter` (Rec. 709 luminance -> phosphor RGB ColorMatrix) to the
  Image at draw time plus `Modifier.crtScanlines` (0.25-alpha black hairlines at
  2.5 dp spacing). Cached bitmaps are untouched; theme switching is immediate.
  Unit tests/lint/build pass.
- Renamed the two phosphor themes to **Phosphor P3** and **Phosphor P31**
  (`ThemeMode.PHOSPHOR_P3` / `PHOSPHOR_P31`); `parseThemeMode` migrates the
  short-lived stored names `AMBER`/`GREEN`, and Settings labels use the new
  names. Added **Commodore 64** (`COMMODORE_64`) and **ZX Spectrum**
  (`ZX_SPECTRUM`) using the exact PixelSynth research codes: 16 Pepto VIC-II
  colours for C64 and 15 distinct codes for ZX Spectrum (the page's bright
  black equals black), with no generated shading/lightening in any role, chart
  or chip. `ThemeTest` checks the exact RGB lists and palettes; `ThemeMode`
  test covers the new order and migration.
- Extended covers for palette themes without touching files: added
  `EmbersThemeSpec.coverPalette` (null on Light/Dark/phosphor themes; exact
  lists on C64/ZX Spectrum). `quantizePixelsToPalette` in `CrtCover.kt` maps
  each pixel to the nearest palette colour by squared sRGB distance (alpha
  preserved); `quantizeImageToPalette` creates an in-memory copy.
  `CoverCache` keys the quantized bitmap by `asin|palette=<argb list>` in the
  same 64 MB LRU as originals, so theme switching never rewrites cached source
  bitmaps or JPEGs. `BookCover` and `CoverViewerDialog` draw the quantized
  bitmap with `Modifier.crtScanlines`, just like the two phosphor themes.
  Added `CrtCoverTest` for exact mapping, nearest-match, palette-only output
  and alpha preservation. Unit tests, `lintDebug` and `assembleDebug` pass.
- Retuned the C64 and ZX Spectrum palettes and limited cover scanlines:
  `EmbersThemeSpec.usesCrtScanlines` is now derived from `coverPhosphor !=
  null`, so only Phosphor P3/P31 draw `crtScanlines`; C64/ZX Spectrum keep
  their quantized covers crisp and scanline-free like emulator output on a
  modern display. C64 now follows the BASIC 2.0 start screen: Light Blue
  `#6C5EB5` border/background, Blue `#352879` cards, White primary/body ink,
  Yellow muted/error ink and Light Green secondary/positive; Light Blue on
  Blue is only 2.26:1, so Light Blue stays on the frame, dividers, selected
  nav container and containers while text uses high-contrast palette ink.
  ZX Spectrum is now the light start-screen theme: Bright White `#FFFFFF`
  background, Black ink, cards in normal White `#D7D7D7`, Blue muted ink,
  Bright Cyan selection, Yellow chips and Red error (3.75:1 on cards,
  5.40:1 on white). Every role remains an exact palette code; `ThemeTest`
  checks the new backgrounds/surfaces, scanline scope and palette-only roles.
  Unit tests pass; verified C64, ZX Spectrum and Light themes on the API 29
  emulator (crisp covers, no palette scanlines).
- Fixed ZX Spectrum's `BinarySwitch`: the first light mapping used Blue for
  both `primary` and `onSurfaceVariant`, so active and inactive option labels
  looked identical. `primary` is now Black (21.00:1 on white, 14.59:1 on the
  normal-white card) while `onSurfaceVariant` stays Blue (10.60:1/7.36:1);
  active labels/track are black with a white thumb and inactive labels are
  blue. Added a `ThemeTest` guard that every theme's `primary` differs from
  `onSurfaceVariant`. Verified the ZX Spectrum Detail/Visual switch on the
  emulator.
- Compacted Settings: Appearance keeps System as a full-width radio row and
  renders the remaining themes in three two-column rows (`ThemePairRow` +
  `CompactChoice`): Light/Dark, Phosphor P3/P31, Commodore 64/ZX Spectrum.
  Startup keeps Day and Log as radio rows and replaces the four separate
  Month/Ever Detail/Visual rows with two `StartupPairRow`s, each combining the
  base radio selection with a compact `BinarySwitch` (`Detail`/`Visual`). The
  base row defaults to Detail only when neither variant was selected; tapping
  an already-selected Month/Ever row no longer resets Visual to Detail.
  Removed the now-unused `settings_default_*` strings in favour of the existing
  tab/Detail/Visual strings. All settings radio rows share the same 12 dp
  `ChoiceLabelGap` between the radio button and label. Unit tests, lint and
  `assembleDebug` pass; verified the compact layout in Settings on the
  emulator.
- Made the Month/Ever Detail/Visual choices sticky in `AppSettings`:
  `monthVisual` and `everVisual` store the last sub-view independently of
  `defaultView`, persisted as `month_visual`/`ever_visual` in SharedPreferences.
  `withDefaultView` updates the matching flag only when a Month/Ever variant is
  selected and leaves both flags alone for Day/Log; existing installs without
  the new keys derive the flags from `default_view`. Startup switches now bind
  to those flags, tapping a Month/Ever base row restores its remembered
  variant, and `EmbersApp` initialises its home/ever view from them (so
  Month/Visual → Day → Month restores Visual without resetting). Added
  `AppSettingsTest` coverage for default derivation and stickiness; verified
  the round-trip on the emulator via the stored preferences.
- Added `EmbersThemeSpec.switchOff` (`EmbersSwitchColors`) to let a theme
  supply muted unchecked colours for Material `Switch`. ZX Spectrum uses
  `ZxBlack` at 38% alpha for the thumb/border and `ZxBrightWhite` at 55%
  alpha for the track, because its default unchecked roles (`outline` Black
  and `surfaceContainerHighest` Bright White) looked as strong as the checked
  black track/white thumb. Other themes keep Material defaults. Verified the
  Sync on app start off switch reads muted in ZX Spectrum on the emulator.
- Corrected ZX Spectrum's off switch to use only exact palette codes: the
  alpha blend produced a gray not present in the 15-colour palette. Unchecked
  thumb/border are now `ZxBlue` `#0000D7` and the track is normal `ZxWhite`
  `#D7D7D7` (all fully opaque), while the checked state stays primary Black
  with a Bright White thumb. `ThemeTest` now asserts the exact opaque switch
  colours; verified the off state reads as muted on the emulator and uses no
  off-palette shade.

**Release 0.0.10 (2026-12-22)**

- Cut `versionCode` 10 / `versionName` 0.0.10, minSdk 29 (Android 10), targetSdk
  37. Includes everything since 0.0.9: the Overview card and rolling 30-day
  Royalties chart on Month/Visual, the `EmbersThemeSpec` palette catalogue,
  compact sticky Settings layout, Phosphor P3/P31 CRT themes with cover
  tint/scanlines, Commodore 64 and ZX Spectrum exact palettes with crisp
  quantized covers, explicit ZX Spectrum switch-off colours, and the static
  splash updated to Ultimate Gray with the Rhodamine Red wordmark.
- Test suite reviewed: 243 JVM tests across 39 suites, 0 failures, 0 errors, 0
  skipped. Instrumented test sources compiled
  (`:app:compileDebugAndroidTestKotlin`); connected tests were not run because
  they uninstall the shared emulator's app data. `:app:lintDebug`,
  `:app:assembleRelease` and `:app:bundleRelease` pass; release APK/AAB contain
  no `.so` or spreadsheet fixtures and pass the 16 KB zipalign check.
- `apksigner` verifies V2 with `CN=Embers Release, OU=Mobile, O=Logophilia,
  C=DE` (certificate SHA-256
  `980767174f476b7d9d901b0c9cd80a767d38421d7f3cd44566b10aea606ef0b2`, the same
  release key as 0.0.9); the AAB is signed with the same key.
- Staged as `Apps/LogophiliaEmbers-0.0.10.apk` (3,801,772 bytes, sha256
  `60e71d494361da4ce7f32e6b9e588b62c42f3916a5bc88d6f48e37a90492399b`) and
  `Apps/LogophiliaEmbers-0.0.10.aab` (4,723,472 bytes, sha256
  `84a69db6ff55cd882cc04e4080fb02829a014ce570179350f7480f73b10c60de`).
- The shared emulator remains on the debug build with data preserved. Play
  submission is deliberately held until the release is observed on the
  physical device for a few days.

**Splash palette update (2026-12-22)**

- Updated the fixed static splash to the company palette: Ultimate Gray
  `#939597` background and Rhodamine Red `#E44C9A` Logophilia wordmark.
  `colors.xml` adds `embers_ultimate_gray`; both `values/themes.xml` and
  `values-night/themes.xml` use it for `windowSplashScreenBackground`;
  `splash_background.xml` (Android 10/11) layers the new
  `app_logo_rhodamine.xml` (same paths as `app_logo_ink`, fill `#E44C9A`) over
  Ultimate Gray; `splash_wordmark.xml` (Android 12+) insets the same Rhodamine
  wordmark. The launcher icon remains Rhodamine Red with black ink. Kept
  `versionCode` 10 / `versionName` 0.0.10 as instructed.
- Verified a cold-start screen recording on the API 29 emulator shows the
  centred Rhodamine wordmark on Ultimate Gray before the app content appears.
  Unit tests (243 across 39 suites), `:app:lintDebug`,
  `:app:compileDebugAndroidTestKotlin`, `:app:assembleRelease` and
  `:app:bundleRelease` pass; rebuilt APK/AAB were re-staged in `Apps/` with the
  sizes and hashes above (APK still signed with the same release certificate
  and passes the 16 KB zipalign check).

**Pre-submission polish (2026-12-22, version unchanged at 0.0.10)**

- Abbreviated the Settings label for Commodore 64 to **C=64**
  (`settings_theme_commodore64`) so it stays on one line on narrow physical
  displays. The theme, palette and documentation name remain Commodore 64.
- Extended `EmbersThemeSpec` with `trendGrid`, `trendBaseline` and
  `trendFillAlpha`. `TrendChart` uses those opaque colours/tokens when set;
  otherwise it keeps the previous `outlineVariant`/`outline` alpha grid and
  `0.20` translucent fills. Commodore 64 uses `C64Purple` grid,
  `C64LightBlue` baseline and no fill; ZX Spectrum uses `ZxCyan` grid,
  `ZxBlue` baseline and no fill. All plot strokes, grid and baseline colours
  are exact palette codes, and the shaded area is omitted rather than blended.
  Added `ThemeTest` assertions for the exact opaque chart colours and
  `trendFillAlpha == 0`.
- Version remains `0.0.10 (10)` until the Play Store submission bump; no
  release artifacts were rebuilt for this polish pass.

**Play Store screenshot refresh (2026-12-23, version unchanged at 0.0.10)**

- Replaced the earlier raw emulator captures in `play-store/screenshots/` with
  29 designed 1080×1920 (9:16) 24-bit RGB PNGs, using the same Pearled Ivory,
  deep cobalt and copper palette and Comfortaa/EB Garamond typefaces as the
  feature graphic. Each capture has a brand eyebrow, a view or palette-matched
  theme pill, a headline and a one-line description above a rounded cobalt
  device frame.
- `play-store/screenshots/features/` holds 11 Dark-theme captures: Day,
  Month/Detail, Month/Visual, Ever/Detail, Ever/Visual, Log, Sync and Settings
  (a complete eight-shot listing tour), plus Month/Detail projected,
  Month/Visual Book trends/Top marketplaces and the Log legend popover.
  `play-store/screenshots/themes/` holds 18 captures: Settings, Month/Visual
  and Log for Light, Dark, Phosphor P3, Phosphor P31, C=64 and ZX Spectrum.
- Captured fresh on the API 29 emulator with its locally seeded data at a
  temporary 1080×1920 display size (restored to 1080×2400 afterwards). Every
  Settings capture now shows the current **C=64** label, replacing the old
  Commodore 64 string. Updated `play-store/README.md`,
  `store-listing.md`, `submission-checklist.md` and the reviewer notes for the
  new folder layout, captions and C=64 naming.

**Launcher icon palette update (2026-12-23, version unchanged at 0.0.10)**

- Swapped the adaptive launcher icon to match the splash palette: both
  `mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml` now use
  `@color/embers_ultimate_gray` (`#939597`) as the background, and
  `ic_launcher_foreground.xml` uses `@drawable/app_logo_rhodamine` (`#E44C9A`)
  instead of `app_logo_ink`. The 25% foreground inset and vector paths are
  unchanged, so only the colours changed. Updated comments in the logo
  drawables, `ic_launcher_foreground.xml`, `play-store/README.md`,
  `submission-checklist.md` and the current 0.0.10 changelog bullet.
- Regenerated `play-store/graphics/app-icon-512.png` from the same wordmark
  paths at 512×512 RGBA (32-bit, opaque alpha) on Ultimate Gray with Rhodamine
  Red ink. Built and installed the debug APK on the API 29 emulator and
  confirmed the launcher icon renders with the new palette; unit tests pass.
  Version remains `0.0.10 (10)` and no release artifacts were rebuilt.

**Release 0.1.0 (2026-12-23)**

- Cut `versionCode` 11 / `versionName` 0.1.0, minSdk 29 (Android 10), targetSdk
  37. Maintenance version with no new core behaviour: raised the version so
  existing sideloaded APK installs upgrade cleanly, and packages the current
  0.0.10 codebase with the launch/icon palette (Ultimate Gray background,
  Rhodamine Red wordmark), C=64 Settings label, exact palette chart
  grid/baseline polish and Play Store assets for the submission build.
- Test suite reviewed: 244 JVM tests across 39 suites, 0 failures, 0 errors, 0
  skipped. Instrumented test sources compiled
  (`:app:compileDebugAndroidTestKotlin`); connected tests were not run because
  they uninstall the shared emulator's app data. `:app:lintDebug` passed (0
  errors); `:app:assembleRelease` and `:app:bundleRelease` pass. Release APK/AAB
  contain no `.so` or spreadsheet fixtures, and the APK passes the 16 KB
  zipalign check (`zipalign -c -P 16 -v 4`).
- `apksigner` verifies V2 with `CN=Embers Release, OU=Mobile, O=Logophilia,
  C=DE` (certificate SHA-256
  `980767174f476b7d9d901b0c9cd80a767d38421d7f3cd44566b10aea606ef0b2`, the same
  release key as 0.0.10); `jarsigner -verify` confirms the AAB is signed with
  the same key and DN. `aapt`/`apkanalyzer` confirm package
  `eu.logophilia.embers`, versionCode 11, versionName 0.1.0.
- Staged as `Apps/LogophiliaEmbers-0.1.0.apk` (3,802,384 bytes, sha256
  `d1d6fd604bc3eb859945790497b87129921fba100af45208ed44a4ee940c4c8d`) and
  `Apps/LogophiliaEmbers-0.1.0.aab` (4,724,864 bytes, sha256
  `5a369dc4e7dbefce449d13955f71823d7c4a985f01ed08d1f83fccf391afbe52`).
- Updated `README.md` (current version), `CHANGELOG.md` (0.1.0 section), and
  the Play Store docs (`README.md`, `store-listing.md`, `data-safety.md`,
  `submission-checklist.md`) to version 0.1.0 / versionCode 11 and the new AAB
  path. The shared emulator remains on the debug build with its data preserved;
  the release artifacts were not installed there.

**Hidden offline demo data loader (2026-12-23, version unchanged at 0.1.0)**

- Added a hidden five-second hold on the Sync page's **Connect KDP**/Reconnect
  button (`ConnectButton` in `SyncScreen`). A short tap still opens the Amazon
  login; a completed hold opens `DemoLoadDialog`, a warning modal explaining
  that loading demo data permanently wipes existing local data and that the
  app must be fully reset (five-second wordmark hold) before connecting a real
  KDP account. Cancel leaves everything untouched.
- `DemoDataLoader` ships a gzip-compressed SQLite snapshot from the seeded
  emulator data in `assets/demo/embers-demo.bin` (242,374 bytes; 1,486,848
  bytes decompressed, ~238 KB in the APK). The snapshot contains only the Room
  database with `summary_snapshot` and `sync_state` empty; no covers, archives,
  settings or session cookies are included. On confirm the loader clears
  app-owned files/covers/cache and database tables, imports all demo tables
  into Room matched by column name (the old seeded DB has a different
  `title_bsr` column order), clears stale summaries/sync state, and adds
  synthetic activity/marketplace/title-estimate rows for any missing dates in
  the three-day window ending today (per-title historical active-day averages
  with deterministic date-seeded jitter; existing dates are preserved).
- After the import and synthetic days, `rebuildSnapshotsIfNeeded()` rebuilds
  the Month and Ever snapshots from the imported raw tables, then
  `CoverStore.syncCovers(repository.trackedAsins())` fetches the 29 covers from
  Amazon's public image CDN best-effort when unmetered/online, bounded by a
  20-second timeout. The Activity task is restarted fresh; settings and the
  Amazon session are deliberately untouched. No sync planning behavior was
  changed; the modal warns that a full reset is required before connecting a
  real account. Added `demo_*` strings and updated
  `play-store/app-access-reviewer-notes.md`, `submission-checklist.md` and
  `play-store/README.md` for the reviewer demo instructions.
- Verified on a disposable API 29 emulator (main shared emulator untouched):
  modal Cancel leaves data unchanged; short tap still opens Amazon login; an
  online load imported the database, rebuilt both snapshots, created the
  synthetic day and fetched all 29 covers; an offline load (airplane mode +
  Wi-Fi/data off) still loaded the database/snapshots with placeholder covers;
  and setting the test device date to 2027-01-05 created Jan 3–5 demonstration
  days with working Day/Month snapshots. Unit tests and lint pass.
- The bundled snapshot is the user's local sales data kept as a hidden
  reviewer demo by explicit request; it contains no session cookies or source
  archives. Version remains 0.1.0 (11); release artifacts were not rebuilt or
  re-staged.

**Demo data moved to Cloudflare Pages CDN (2026-12-23, version unchanged at 0.1.0)**

- Removed `app/src/main/assets/demo/embers-demo.bin` from the APK/AAB; the
  242,374-byte gzip-compressed SQLite snapshot now lives at
  `website/static/files/embers-demo.bin` and is expected at
  `https://logophilia.eu/files/embers-demo.bin` (Cloudflare Pages). The
  offline-demo guarantee is deliberately dropped so the demo snapshot can be
  refreshed on the website without cutting a new Play Store release.
- `DemoDataLoader` now checks the unmetered gate, downloads the URL with a
  short-timeout OkHttp client before touching local data, accepts either the
  gzipped `.bin` or a transparently decompressed SQLite response, enforces
  download/decompressed size limits, validates the `SQLite format 3` header,
  then clears local files and imports the database as before. A download or
  validation failure leaves existing local data intact. Synthetic days,
  snapshot rebuild and best-effort cover fetch are unchanged.
- Updated the demo strings, reviewer notes, Play Store README/checklist,
  privacy policy and data-safety notes for the network requirement and the
  `logophilia.eu` static host. Rebuilt the Hugo site locally so
  `website/public/files/embers-demo.bin` is present for deployment. Version
  remains 0.1.0 (11); release artifacts were not rebuilt or re-staged.

**Final 0.1.0 Play Store release with CDN demo loader (2026-12-23)**

- Re-cut `0.1.0` (`versionCode` 11) without a version bump for the first Play
  Store submission. The build now includes the hidden five-second hold on
  **Connect KDP**, the warning modal, the CDN-fetched demonstration dataset
  from `https://logophilia.eu/files/embers-demo.bin` (live, HTTP 200), the
  three synthetic days and public-CDN cover fetch. Updated `CHANGELOG.md`
  (0.1.0 section now lists the demo feature and first-Play-release packaging)
  and `README.md` (hidden demo loader description). The earlier 0.1.0 release
  entry above records the previous staging before the demo feature.
- Test suite reviewed: 244 JVM tests across 39 suites, 0 failures, 0 errors, 0
  skipped. Instrumented test sources compiled
  (`:app:compileDebugAndroidTestKotlin`); `:app:lintDebug` passed with 0 errors,
  41 warnings and 3 hints; `:app:assembleRelease` and `:app:bundleRelease`
  pass. Release APK/AAB contain no `.so` libraries, spreadsheet fixtures or
  bundled demo asset; the APK passes the 16 KB zipalign check
  (`zipalign -c -P 16 -v 4`).
- `apksigner` verifies V2 with `CN=Embers Release, OU=Mobile, O=Logophilia,
  C=DE` (certificate SHA-256
  `980767174f476b7d9d901b0c9cd80a767d38421d7f3cd44566b10aea606ef0b2`, the same
  release key); `jarsigner -verify` confirms the AAB is signed with the same
  key and DN.
- Staged as `Apps/LogophiliaEmbers-0.1.0.apk` (3,829,464 bytes, sha256
  `bb892382e2cf36478c6ef2f7f64101ca7461603bc9500cff5d3397812a0eec89`) and
  `Apps/LogophiliaEmbers-0.1.0.aab` (4,750,512 bytes, sha256
  `f5bb5219f271ed42c27f8925ea3e2c8e9fd5e381c5673b65156adcc702621235`),
  replacing the earlier 0.1.0 staged artifacts. The shared emulator remains on
  its debug build with the user's restored real data.

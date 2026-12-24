# Changelog

All notable changes to Logophilia Embers are recorded here.

The changelog starts after **0.0.5**, the first version considered reliable and
useful. Once a release has been cut, later changes belong in a new version
section, never mixed into an existing release section.

## 0.1.0 — 2026-12-23

### Added

- **Hidden demonstration data for Play Store review:** holding **Connect KDP**
  on the Sync page for five seconds opens a warning modal. Confirming it wipes
  local sales data, covers and summaries, downloads the compressed
  demonstration database from `https://logophilia.eu/files/embers-demo.bin` over
  an unmetered connection, adds three near-average demonstration days ending
  today, rebuilds the Month and Ever summaries, and fetches the 29 covers from
  Amazon's public image CDN. The modal warns that the app must be fully reset
  before connecting a real Amazon KDP account; normal sync behavior is
  unchanged.

### Changed

- **Version 0.1.0:** bumped to `0.1.0` (`versionCode` 11) for the first Play
  Store release and to let existing sideloaded APK installs upgrade cleanly.
  Packages the launch/icon palette, C=64 Settings label, exact-palette chart
  polish and the demo loader with the Play Store submission.

## 0.0.10 — 2026-12-22

### Changed

- **Brand launch palette:** the launch window and launcher icon now use the
  company-default Ultimate Gray `#939597` background with the Logophilia
  wordmark in Rhodamine Red `#E44C9A`.
- **Settings and chart polish:** the Settings theme option is abbreviated to
  **C=64** so it fits narrow devices on one line. Month/Visual's Book trends and
  Royalties charts use exact opaque palette colours for their grid and
  baseline in Commodore 64 and ZX Spectrum, with the shaded area omitted there
  (transparent) instead of blending off-palette shades; other themes keep their
  translucent fills.
- **Theme choice order:** Settings lists **System**, **Light**, **Dark** instead
  of Light, Dark, System so System stays distinguishable at the top and future
  explicit themes can be added below it. Stored theme names are unchanged.
- **Theme palette catalogue:** replaced the binary `darkTheme` flag and
  `LocalEmbersDarkTheme` with a resolved `EmbersThemeSpec` carrying each theme's
  Material `ColorScheme` plus its chart/data tokens (marketplace pie palette,
  trend lines, KENP chip, growth colour). Explicit themes ignore Android's
  system setting; only `System` resolves to Light/Dark. The top-bar sun/moon
  toggle remains a Light/Dark quick switch, and the in-app wordmark uses the
  theme's ink colour. Splash remains the fixed brand launch screen.
- **Compact Settings layout:** Appearance keeps System on its own line and
  pairs Light/Dark, Phosphor P3/P31 and Commodore 64/ZX Spectrum on shared
  rows. Startup keeps Day and Log as radio rows and puts Month and Ever on one
  row each with an inline Detail/Visual binary switch, reducing Startup from
  six rows to four. The Month and Ever switches remember their last
  Detail/Visual state across changes to the default view (for example,
  Month/Visual → Day → Month restores Visual).

### Added

- **Phosphor CRT themes:** Settings adds **Phosphor P3** (`#FFB000`, P3) and
  **Phosphor P31** (`#33FF33`, P31). Both are monochrome dark palettes derived
  from the single base hue: CRT-black tinted surfaces, base or lightened
  foregrounds and containers, same-hue chart palettes, KENP/Orders chips and
  error/growth roles. No foreign hue is mixed into either theme. Covers are
  rendered through a draw-time phosphor-luminance colour matrix with subtle
  horizontal scanlines (full-screen viewer included); Light/Dark keep
  full-colour covers, and the cached cover bitmaps are never modified.
- **Commodore 64 and ZX Spectrum themes:** Settings adds **Commodore 64**
  (the exact 16-colour Pepto VIC-II palette) and **ZX Spectrum** (the exact 15
  distinct PixelSynth colours; bright black is still black). Every app role,
  chart palette and chip uses only exact source codes; no colour is shaded or
  lightened. C64 follows the blue BASIC 2.0 start screen (light-blue border
  background, blue cards, white/yellow/green ink). ZX Spectrum is a light
  theme based on the start screen: pure black primary/body ink on a white
  background, Spectrum blue for muted ink, light cards in normal Spectrum
  white and bright Spectrum accents; the off state of the auto-sync Switch
  uses exact palette Blue and normal White so it reads as muted like the
  other themes without introducing off-palette shades. Covers in these
  two themes are reduced in memory to the nearest exact palette colour per
  pixel (squared sRGB distance) and drawn crisp without scanlines, like an
  emulator on a modern display, including the full-screen viewer; the source
  cover files and full-colour bitmaps are untouched.
- **Overview card on Month/Visual:** the first card on a fresh install shows the
  current month's converted **Royalties (EUR)** (base currency in parentheses),
  combined paid+free **Orders** and **KENP** pages, each with a small label
  header and a large right-aligned EB Garamond number. The widest number is
  sized to 75% of the card content width and that font size is shared by all
  three; numbers are placed by their tight digit bounding box so heading spacing
  stays compact.
- **Rolling 30-day Royalties chart on Month/Visual:** a new **Royalties** card
  using the Book trends chart template plots the daily converted base-currency
  royalty total over the last 30 days (today included), computed from the
  existing `marketplace_estimate_day` daily rows with no new storage or schema
  migration. The y-axis label is the account base currency in lowercase;
  tapping or swiping the chart opens a popover with the long-form date and that
  day's native local-currency amounts. It is the first card on a fresh install
  and persists in the reorderable Visual order.

## 0.0.9 — 2026-12-21

### Changed

- **Three-day daily consolidation:** `DailyConsolidationPolicy.CONSOLIDATE_AFTER_DAYS`
  changed from 8 to 3 days (on 17 December, 14 December is consolidated and
  15 December stays open). All unfinalized/missing days are still re-fetched as
  before; only the age at which a successful fetch may mark them consolidated
  changed. Existing consolidation markers remain; future consolidations use the
  three-day boundary.
- **Unconsolidated data invalidation:** the Sync page's danger action no longer
  targets only the current calendar month. It now unmarks every daily marker
  from the settlement cutoff (`SETTLE_AFTER_DAYS` = 65 days, plus one overlap
  day for timezone differences) through today, rewinds the daily settlement
  watermark if needed, queues title-estimate refreshes for all affected months,
  and widens the monthly workbook refresh across the affected month range. This
  removes the month-rollover gap. The button is disabled once the action has
  been used today (and while syncing), so the once-a-day limit is visible in the
  UI.
- **Workbook range replacement:** DAY and MONTH workbooks now delete the covered
  date/month slice before upserting, inside the same Room transaction. Rows
  removed by a corrected KDP report no longer linger, and an interrupted write
  rolls back atomically.
- **Hidden unconsolidated-data refresh:** the danger card on the Sync page is
  removed; the same existing confirmation dialog and once-a-day invalidation
  function now open from a five-second hold on **Sync now** (the same hidden
  gesture pattern as the top-bar reset). A normal tap still starts a sync.
- **No stripped native payload:** Compose's transitive `graphics-path` AAR
  supplied a prebuilt, stripped `libandroidx.graphics.path.so` for API < 34
  path iteration, which caused Play's advisory missing-debug-symbols warning.
  Embers does not call `Path.iterator()`, so that native library is excluded
  from packaging; no `.so` ships in the APK/AAB and the warning is gone. The
  Kotlin classes and API 34+ platform path iterator remain available.
- **Partial-result transparency:** if an optional subtask fails while the rest
  of the sync succeeds, the Sync page keeps the calm **Sync complete** message
  but names the lagging categories (daily royalties, monthly title estimates,
  sales ranks or book covers) and says they will be attempted again
  automatically with the next sync. It is not shown as an error.
- **Release packaging for Play Store:** signed release APK and AAB are produced
  from the same code and signing config (`assembleRelease` and `bundleRelease`)
  and both are documented for staging in `Apps/`; no functional flavor split is
  needed.

### Fixed

- The monthly workbook refresh threshold now uses `>= 24h` rather than strict
  `> 24h`, and one sync run captures today's date once for all phases.

### Added

- **Per-step catch-up after long sync gaps:** monthly title-estimate completion
  timestamps (Room v19 `title_estimate_sync_state`) let a later sync find older
  active months whose per-storefront native snapshots or daily title histograms
  never completed, instead of silently keeping partial/missing history. The
  monthly workbook refresh widens back to the last successful monthly sync, and
  checked-ASIN BSR history widens back to the last successful rank check with a
  one-day overlap. Failed or partial requests leave the relevant marker unset
  so the next sync retries; BSR responses that omit an ASIN key no longer mark
  that row fetched.

## 0.0.8 — 2026-12-19

### Added

- **Invalidate current month data:** a new last card on the Sync page offers a
  danger-styled **Invalidate <month> data** button with a confirmation modal.
  Confirming unmarks the current month's daily Log and royalty markers, clears
  its settled title-estimate marker, and forces the next sync to re-download the
  month's workbooks, daily royalties and monthly rollup; existing data stays
  visible until then. The dialog explains that small
  divergence from the KDP dashboard can come from currency fluctuations, Amazon
  caching or other edge cases, that data is settled after 65 days anyway,
  and that the action is not recommended for daily use and can only be used once
  a day. Once used today, the dialog only offers Close.

### Changed

- **Eight-day daily consolidation:** `DailyConsolidationPolicy.CONSOLIDATE_AFTER_DAYS`
  increased from 2 to 8 days. Log workbook and daily royalty markers now
  consolidate a day only after a successful fetch made when the day is at least
  eight days old (on 17 December, 9 December is consolidated and 10 December
  stays open for late updates and time-zone differences), and the daily royalty
  planner treats that eight-day window as routine rather than a gap to re-fetch.

## 0.0.7 — 2026-12-18

### Changed

- **Per-build cooldown:** debug builds always use the 1-minute sync cooldown and
  release builds 10 minutes, via `BuildConfig.SYNC_COOLDOWN_MINUTES`; the exit
  dialog plural derives its wording from the same value. No cooldown edits are
  needed when cutting a release.

### Fixed

- **Today's data just after local midnight:** sync "today" now follows the
  device's system timezone, matching the views, instead of being fixed to
  `America/Los_Angeles`. A sync after local midnight now requests the new
  calendar day's report and royalties instead of repeating Pacific-yesterday and
  leaving today blank until the timezone catches up. KDP workbook row dates are
  still stored verbatim.
- **Sync empty-state copy:** an empty database on the Sync page now shows only
  "No data stored yet"; the Log legend sentence ("One row per title, per day…")
  no longer appears there.

## 0.0.6 — 2026-12-17

### Added

- **Sync on app start (Settings):** opt-in option, off by default. When enabled,
  a foreground app start or resume checks for a connected session, an unmetered
  connection and an elapsed sync cooldown, then starts a normal sync. With the
  option off, behaviour is unchanged; no background sync or polling is added.

### Changed

- **View refresh / battery:** views no longer observe Room tables or recompute
  live during a sync. Source writes set a data-change flag; after a sync attempt
  that changed data, Month and Ever calculations run once in a single transaction
  and commit precomputed snapshots, then one trigger refreshes the screens.
  A cycle that wrote no data runs no calculations and emits no trigger.
- **Snapshot-driven dashboards:** Month and Ever read stored snapshots
  (`summary_snapshot`) instead of aggregating source tables in ViewModels. Day and
  Log fetch their rows once on the same trigger (Month and Day also reload on
  resume) rather than observing updates continuously.
- **System date is always "today":** snapshots and daily rows are keyed by real
  dates (`YYYY-MM-DD`, `YYYY-MM`) rather than a frozen "today". Opening the app on
  a later day or in a new month before syncing shows zero/dash for missing values.
- **Two-day daily consolidation:** Log workbook and daily royalty markers now
  consolidate a day only after a successful fetch made when the day is at least
  two days old (on 17 December, 15 December is consolidated and 16 December stays
  open for late updates and time-zone differences). The daily royalty planner
  treats that two-day window as routine rather than a gap to re-fetch.
- **Daily cover checks:** existing cached covers are checked against Amazon's CDN
  at most once every 24 hours, tracked in `files/covers/.last-cover-check`
  because an unchanged cover's local file timestamp is not rewritten. Missing
  covers are still fetched immediately; a metered stop does not advance the check
  marker.
- **65-day, once-daily Sales Rank checks:** already-checked ASINs now refresh a
  rolling 65-day window from Author Central instead of a one-year window, and the
  rank phase runs at most once every 24 hours. New/unchecked ASINs still get the
  one-time full-history pass from 2009-10-01; incomplete or failed checks do not
  advance the timestamp. A full app reset clears the data stores and restores the
  full-history pass for every title.

### Database

- **Room v17 (`MIGRATION_16_17`):** adds `summary_snapshot` for precomputed
  Month/Ever payloads. Existing history is seeded once on first launch after the
  migration.
- **Room v18 (`MIGRATION_17_18`):** adds `sync_state.lastRankCheckAt` to gate the
  24-hour Sales Rank check.

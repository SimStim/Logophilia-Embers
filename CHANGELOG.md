# Changelog

All notable changes to Logophilia Embers are recorded here.

The changelog starts after **0.0.5**, the first version considered reliable and
useful. Once a release has been cut, later changes belong in a new version
section, never mixed into an existing release section.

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

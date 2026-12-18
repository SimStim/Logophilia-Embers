# Snapshot-based view refresh plan (2026-12-17)

Agreed direction from the discussion:

- **Calculations once per data-changing sync cycle.** A sync cycle counts as
  successful for this purpose when at least one data point was written to the
  local database. A flag set by data writes drives a post-sync hook; if no data
  changed, no calculations and no view trigger run.
- **One trigger.** No Room observers or invalidation flows remain in the
  ViewModels. After the post-sync calculations commit, one in-memory snapshot
  version trigger tells the ViewModels to reload their already-calculated data.
  Screens reload once on resume as well so the system date is always used as
  "today".
- **Store screen-ready results.** Month and Ever calculations move out of the
  ViewModels into a snapshot builder run after the sync hook (and once on first
  launch/migration to seed existing data). The views fetch the stored result
  instead of aggregating the source tables.
- **Dates are stored as dates/timestamps, never as "today".** Monthly snapshots
  are keyed by `YYYY-MM`, daily inputs by `YYYY-MM-DD`; the views select the
  system's current/previous month and last three days at load time. Opening the
  app on a new day without syncing shows the new day's missing values as zero or
  dash.
- **Failed/partial cycles.** An incomplete data set can make the views
  unreliable until the next successful sync reports completion; no per-view
  warning triangles are added.
- **Day and Log.** Neither needs new aggregates: Day keeps fetching its three
  daily windows, Log keeps fetching its day rows and grouping them on load. Both
  lose their live Room flows and reload only from the single post-sync trigger
  (or on resume).
- **Storage.** One new `summary_snapshot` Room table with one JSON payload row
  each for `month` and `ever`. A v16 → v17 migration creates it; existing data is
  seeded into snapshots once on first launch after the update.
- **Sync cycle unchanged.** The sync itself is not rewritten; only a data-write
  flag is recorded and a post-sync hook checks it.

## Milestones

1. **Schema and storage.** Add `SummarySnapshotEntity`, DAO, migration
   `MIGRATION_16_17`, snapshot models and JSON codec; remove Room observer
   queries once no longer used. — Done.
2. **Calculation and flag.** Add the data-change flag to repository/ingestor
   writes, the snapshot builder (Month/Ever payloads + all daily totals),
   atomic snapshot replacement, one-shot snapshot readers and the snapshot
   version trigger. — Done.
3. **Hook and seeding.** Call the hook after every manual sync attempt (success
   or failure) when the flag is set, seed snapshots on startup/migration after
   archive replay, and reload sync state once. — Done.
4. **Views.** Rewrite Home, Ever, Day, Log and Sync-screen view models to
   one-shot loads fed by the single trigger/resume; remove Room Flow
   collection; keep UI selection/scroll state intact. — Done.
5. **Verification and docs.** Unit tests for codec/date selection, schema
   migration on the emulator with data preserved, manual sync verification,
   and documentation updates. — Done; see `ARCHITECTURE.md` session log.

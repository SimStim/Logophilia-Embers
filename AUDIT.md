# Embers audit snapshot — 2026-12-19

This file is a timestamped dump of the high-level audit performed after cutting
release 0.0.8. It is a snapshot only and is not updated as issues are addressed.

## High-level review findings

1. **Month-rollover gap in invalidation (highest new-feature edge case).**
   Invalidation only unmarked daily Log/royalty markers and made the next sync
   refresh the monthly workbook. Title-estimate downloads
   (`title_estimate_day`, `title_marketplace_estimate_month`) were refreshed
   only for the current month or 65-day settlement. If someone invalidated on
   the last day of a month and synced the next day, the old month's daily
   workbooks/royalties refreshed, but its title estimates could remain stale.
   Suggested solution: persist the invalidated month/year range and have
   `planEstimates` include it until its title refresh succeeds.

2. **Workbook ingestion upserts but never removes vanished rows.**
   `ReportIngestor.ingestDays`/`ingestMonths` only upsert rows. If a
   re-downloaded KDP workbook drops a title/day/month row or corrects a value to
   zero by omission, old rows remain in `activity_day`, `royalty_day`,
   `activity_month`, or `royalty_month`. The Dec 1–2 case worked because values
   changed in place, but full invalidation is not strictly a replacement.
   Suggested solution: replace rows for the fetched date/month range in one
   transaction (delete covered range, then insert) or diff-remove missing keys.

3. **Play Store release logistics.**
   Code-wise the signed release was healthy, and `bundleRelease` succeeded, but
   Play Console requires an AAB/upload key setup (or Play App Signing), store
   listing assets, privacy/data-safety declarations, and secure backup of the
   local release keystore/password. The current `Apps/` staging step only
   handled the APK.

4. **Documented functional limitations worth knowing before wider
   distribution.**
   - KDP report/login endpoints are hard-coded to `en_US` /
     `kdpreports.amazon.com`, so non-US KDP report sites are not supported yet
     (`TODO.md`).
   - Archive recovery replays estimate JSON but not archived order workbooks,
     so a full database rebuild from archives is incomplete.
   - Login claim-hop recovery is verified on the emulator, with physical-device
     overnight persistence being observed. (User feedback later: one brief
     WebView appearance on the first day after implementation, none since, and
     no KDP reconnect since.)

5. **Minor operational issues.**
   - The invalidation button was available even while disconnected or with no
     data for the month, and still recorded "used today"; consider disabling it
     unless connected and data exists. (Later refined: disable only when it has
     already been used today, not for connectivity/data reasons.)
   - Daily royalty overlap guard can also refetch the day before an invalidated
     month (e.g. Nov 30 for December); harmless, just an extra request.
   - Individual royalty/estimate sub-phases catch errors and continue, so the UI
     may report "Sync complete" after a partial royalties failure; missing
     markers should retry next sync, but a partial-failure note could be
     clearer.
   - The new invalidation SQL and month-refresh behavior had unit coverage for
     once-a-day gating and manual emulator verification, but no automated Room
     test yet; worth adding one for regression safety.

## Additional code-audit findings

### Real bugs / correctness issues

1. **Month invalidation can be lost or partially undone by a concurrent sync.**
   `invalidateCurrentMonth()` starts an asynchronous `viewModelScope` job but
   sets no state that disables Sync now, so a manual or automatic sync can start
   while invalidation is in flight. `SyncEngine` holds an in-memory
   `SyncStateEntity` loaded at the start and later saves whole-row copies in
   `walkForward`, `seedMonthlyIfNeeded`, `settleDays` and at the end of `sync()`;
   a stale save can overwrite `lastMonthlySyncAt = null`. Marker writes are
   read-then-write (`markLogDaysFetched` reads all states then upserts;
   `markRoyaltyDayFetched` reads then saves), so a sync can resurrect cleared
   `finalizedAt`. `awaitIdleForReset()` also does not await the invalidation
   job.
   Suggested fix: serialize invalidation and sync through a shared mutex/gate,
   block sync while invalidation is pending, use transactional/CAS marker
   updates and a persisted pending-refresh marker, and make reset await
   invalidation.

2. **Invalidation cannot bypass KDP report-job reuse for identical workbook
   ranges.** KDP reuses a previously generated workbook when the exact same
   report body is POSTed again. Early in a month the DAY range is already
   `month start..today`, and the monthly refresh is usually the same
   `previous month..today` body as the earlier sync, so KDP may return the
   cached workbook. Daily royalty JSON is live and unaffected.
   Suggested fix: make an invalidation-triggered sync use a deliberately
   different request shape at least once (split range, request first affected
   day separately, etc.), or explicitly document that invalidation cannot
   bypass KDP report-job reuse for identical ranges.

3. **Archive replay marks archived snapshots finalized/settled using today's
   date, not the capture date.** Replayed daily snapshots are marked
   `finalized = DailyConsolidationPolicy.canConsolidate(day, today)` and
   `settled = !day.isAfter(settleThrough)` using the current sync date, but
   archives store only response bytes with no capture timestamp. A stale
   archived young-day snapshot replayed after a DB rebuild can be permanently
   treated as final and skipped; the same applies to
   `archivedTitleDayMonths()` marked settled when settleable today.
   Suggested fix: persist fetch timestamps for archived files and only set
   finalized/settled when captured after the threshold, or leave replayed
   periods unfinalized/unsettled so live settlement refreshes them. Add an
   archive-replay test for a stale archived file older than 65 days.

4. **Snapshot rebuild flag has a lost-update race; process death also leaves
   snapshots stale.** `markDataChanged()` increments `dataGeneration` then sets
   `dataChanged = true`; `rebuildSnapshotsIfNeeded()` reads generation, rebuilds,
   then `if (dataGeneration == generation) dataChanged.set(false)`. A writer
   landing between the check and `set(false)` loses its dirty signal. Also
   `dataChanged`/`dataGeneration` are memory-only; process death after source
   commits but before the finally-block rebuild leaves existing snapshots
   un-rebuilt on next launch because `missing == false` and `dataChanged ==
   false`.
   Suggested fix: use the generation as source of truth and/or guard with a
   mutex/CAS; persist a dirty marker in the database with snapshot writes so a
   killed process triggers rebuild on start.

5. **Date rollover can invalidate the wrong month / label the wrong month;
   month-boundary sync skips title-estimate invalidation.** `SyncScreen`
   computes `LocalDate.now()` during composition with no refresh across
   midnight; the dialog can say December while the ViewModel computes January.
   Even with a correct UI, invalidating Dec 31 and syncing Jan 1 means
   `planEstimates()` only plans January; December's
   `title_marketplace_estimate_month` and `title_estimate_day` are not
   refreshed until the 65-day settlement pass.
   Suggested fix: lifecycle-aware date state refreshed on `ON_RESUME`/midnight,
   pass displayed period into confirm and validate; persist pending
   invalidation months/range for title estimates and have `planEstimates`
   include them after rollover.

### Lower-priority findings

6. **Once-a-day guard reads a `stateIn` value that may still be default.**
   `invalidateCurrentMonth()` checks `state.value.lastMonthInvalidationDate`,
   but `state` is `stateIn(... WhileSubscribed(5_000))` with initial default
   `null`. Before first settings emission (or after losing subscribers) it can
   allow a duplicate attempt. Check `settingsStore.settings.value` directly or
   use a mutex/transaction; consider eager state.

7. **SyncEngine evaluates "today" several separate times during one sync.**
   `sync()` captures `today`, then `walkDays()` and `seedMonthlyIfNeeded()` call
   `today()` again. A run crossing midnight can plan/finalize under different
   dates. Compute `val today = today()` once and pass it through.

8. **Invalidation of an arbitrary old month would leave settlement markers
   set.** `invalidateMonth(month)` cleared `finalizedAt` but not `settledAt` in
   `log_day_state` / `royalty_day_state`; unreachable from current-month UI but
   contrary to the method contract if reused for old ranges.

9. **8-day policy does not retroactively reopen days finalized under the old
   2-day rule.** Existing `finalizedAt` markers are trusted; documented as a
   known tradeoff rather than an accidental bug. If freshness of recently
   finalized days matters, a one-time migration/reopening of markers near the
   boundary would address it.

10. **Daily royalty overlap guard reaches one day before an invalidated
    month.** Harmless extra request within the 65-day cap.

11. **Monthly workbook refresh uses strict `> 24h` against `startedAt`.**
    A daily sync starting a few seconds earlier than the previous day's start
    can skip the monthly refresh until the next day. Use `>=` or compare
    calendar dates.

12. **Invalidation failures are silent.** Exceptions from `invalidateMonth` are
    swallowed after the dialog closes; consider surfacing failure state.

13. **Tests gap.** No test covered `EmbersRepository.invalidateMonth` followed by
    sync/planner behavior, invalidation races, or invalidation across a month
    boundary. Only `AppSettingsTest` covered the once-per-day predicate. Add
    repository/instrumented tests for marker clearing + next-sync plan, archive
    replay interaction, and stale-row replacement.

## Release 0.0.8 snapshot context

- Cut `versionCode` 8 / `versionName` 0.0.8; staged
  `Apps/LogophiliaEmbers-0.0.8.apk`
  (3,801,077 bytes; sha256
  `f236f679a54299c2b4a2f2093b8e6a1a6f5982b865ec79f458fd753daf589c07`).
- Static gate at that time: 203 unit tests, `lintDebug`, `assembleRelease`,
  `bundleRelease`; V2 release signature verified.

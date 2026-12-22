package eu.logophilia.embers.data.sync

import eu.logophilia.embers.BuildConfig
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.author.AuthorCentralClient
import eu.logophilia.embers.data.author.AuthorCentralException
import eu.logophilia.embers.data.author.SalesRankHistory
import eu.logophilia.embers.data.cover.CoverStore
import eu.logophilia.embers.data.db.SyncStateEntity
import eu.logophilia.embers.data.db.SyncStateDao
import eu.logophilia.embers.data.db.TitleBsrEntity
import eu.logophilia.embers.data.kdp.Grain
import eu.logophilia.embers.data.kdp.KdpClient
import eu.logophilia.embers.data.kdp.KdpException
import eu.logophilia.embers.data.kdp.ReportArchive
import eu.logophilia.embers.data.kdp.RoyaltySession
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class SyncPhase {
    MONTHLY,
    ESTIMATES,
    DAILY_ROYALTIES,
    SETTLEMENT,
    DOWNLOADING,
    READING,
    RANKS,
    FINISHING,
    COVERS,
}

data class SyncProgress(
    val phase: SyncPhase,
    val step: Int = 0,
    val steps: Int = 0,
    val start: LocalDate? = null,
    val end: LocalDate? = null,
)

/** Optional sync subtasks that can lag without failing the whole cycle. */
enum class SyncIncomplete {
    DAILY_ROYALTIES,
    MONTHLY_TITLE_ESTIMATES,
    SALES_RANKS,
    BOOK_COVERS,
}

sealed interface SyncOutcome {
    data class Success(
        val windows: Int,
        val incomplete: Set<SyncIncomplete> = emptySet(),
    ) : SyncOutcome
    data class TooSoon(val eligibleAt: Long) : SyncOutcome
    data object NotUnmetered : SyncOutcome
}

private data class SalesRankSyncResult(
    val lastCheckAt: Long?,
    val failed: Boolean = false,
)

/**
 * First sync walks KDP day windows *backwards* from today until a window has
 * no activity, because the first sale date of an unknown user is not known.
 * The cursor is persisted after each window so a killed process resumes where
 * it stopped instead of restarting.
 *
 * Later syncs walk forward from the daily Log workbook markers: today is
 * always fetched, any recent day without a post-end finalized marker is fetched
 * too, and each day is fetched one last time when it is old enough to settle.
 * The monthly report is seeded for the same history in calendar-year chunks,
 * then refreshed daily.
 */
class SyncEngine(
    private val repository: EmbersRepository,
    private val client: KdpClient,
    private val stateDao: SyncStateDao,
    private val coverStore: CoverStore? = null,
    private val authorClient: AuthorCentralClient? = null,
    private val archive: ReportArchive? = null,
    private val networkGate: () -> Boolean = { true },
    private val clock: Clock = Clock.systemDefaultZone(),
) {

    private val mutex = Mutex()

    /** Separate from [mutex] so the start-up import can run while a sync is queued. */
    private val archiveMutex = Mutex()

    private val _progress = MutableStateFlow<SyncProgress?>(null)
    val progress: StateFlow<SyncProgress?> = _progress.asStateFlow()

    /**
     * Replays archived estimate files for months the database does not have,
     * or has only the pre-split marketplace rows for. This is the rebuild path
     * after corruption, and how a local test install can pick up captured files
     * without talking to Amazon. It is idempotent: months that already have
     * complete rows are skipped.
     */
    suspend fun importArchivedEstimates() = archiveMutex.withLock {
        val archive = archive ?: return@withLock
        for (month in archive.archivedEstimateMonths()) {
            currentCoroutineContext().ensureActive()
            if (repository.hasEstimates(month)) continue
            val body = archive.readEstimate(month) ?: continue
            try {
                repository.ingestEstimate(month, body)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A bad file must not stop the other months or the app start.
            }
        }
        for (month in archive.archivedMarketplaceEstimateMonths()) {
            currentCoroutineContext().ensureActive()
            if (repository.hasMarketplaceEstimates(month) &&
                repository.hasMarketplaceComponents(month)
            ) {
                continue
            }
            val body = archive.readMarketplaceEstimate(month) ?: continue
            try {
                repository.ingestMarketplaceEstimate(month, body)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Same tolerance as the title estimates: one bad file is skipped.
            }
        }
        // Daily snapshots are one file per day. A day that already has rows is
        // left alone; a missing one is replayed and marked with the same
        // finalisation/settlement rules as a live fetch.
        val today = today()
        val settleThrough = SettlementPolicy.settledThrough(today)
        for (date in archive.archivedMarketplaceDays()) {
            currentCoroutineContext().ensureActive()
            if (repository.hasMarketplaceDayEstimate(date) ||
                repository.hasRoyaltyDayState(date)
            ) {
                continue
            }
            val body = archive.readMarketplaceDay(date) ?: continue
            try {
                val report = repository.ingestMarketplaceDayEstimate(date, body)
                if (report.currency.isNotBlank()) {
                    val day = LocalDate.parse(date)
                    repository.markRoyaltyDayFetched(
                        date = day,
                        at = clock.millis(),
                        finalized = DailyConsolidationPolicy.canConsolidate(day, today),
                        settled = !day.isAfter(settleThrough),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // One bad file must not block the other days.
            }
        }
        // Daily per-title histograms are one file per month. Replay a month
        // whose daily title rows never committed; ranking falls back to the
        // monthly per-storefront converted sums until it arrives. A settleable
        // archived month is already final, so mark it settled.
        for (month in archive.archivedTitleDayMonths()) {
            currentCoroutineContext().ensureActive()
            if (repository.hasTitleDailyEstimate(month)) continue
            val body = archive.readTitleDayEstimate(month) ?: continue
            try {
                val report = repository.ingestTitleDailyEstimate(month, body)
                val parsed = runCatching { YearMonth.parse(month) }.getOrNull()
                if (report.currency.isNotBlank()) {
                    val now = clock.millis()
                    repository.markTitleDailyFetched(month, now)
                    if (parsed != null && SettlementPolicy.settleable(parsed, today)) {
                        repository.markEstimateSettled(month, now)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // One bad file must not block the other months or the app start.
            }
        }
        // Replay per storefront, not per month. A month can already have some
        // stores while one is missing because its download was archived just
        // before the process died; skipping the whole month would make that gap
        // permanent. The database count is the test, so only a storefront whose
        // ingest never committed is replayed.
        for (month in archive.archivedTitleMarketplaceMonths()) {
            currentCoroutineContext().ensureActive()
            for (marketplace in archive.archivedTitleMarketplaces(month)) {
                if (repository.hasTitleMarketplaceEstimate(month, marketplace)) continue
                val body = archive.readTitleMarketplaceEstimate(month, marketplace) ?: continue
                try {
                    repository.ingestTitleMarketplaceEstimate(month, marketplace, body)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // One bad storefront file must not block the other months.
                }
            }
        }
    }

    /**
     * Checks a freshly captured session with one authenticated request,
     * outside the sync cooldown. Returns null when Amazon accepts it.
     *
     * This is the post-capture validation: a capture that passes the local
     * cookie check but is rejected by Amazon is discovered while the WebView is
     * still open, instead of on the next launch. The request also persists any
     * rotated cookies, so the first real sync starts from the same state.
     */
    suspend fun validateSession(): KdpException? = mutex.withLock {
        if (!networkGate()) return KdpException.NotUnmetered
        try {
            client.probeSession()
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: KdpException) {
            error
        }
    }

    suspend fun sync(): SyncOutcome = mutex.withLock {
        // Archives are local, so replay them even when the account is logged
        // out or the link is metered.
        importArchivedEstimates()

        // Downloads must never spend metered data; the UI disables Sync now,
        // and this gate also protects a run started from the top bar.
        if (!networkGate()) return SyncOutcome.NotUnmetered

        val startedAt = clock.millis()
        var state = stateDao.get() ?: SyncStateEntity()

        // The cooldown is armed when a run finishes; the wait is the full
        // minimum interval from there. See [nextSyncAt].
        nextSyncAt(state)?.let { eligibleAt ->
            if (startedAt < eligibleAt) return SyncOutcome.TooSoon(eligibleAt)
        }

        try {
            // Days first: on a fresh account this finds the first sale and
            // fills the log newest-first, and the monthly seed can then use the
            // discovered start instead of a hard-coded floor. Capture today
            // once so a run crossing midnight still plans every phase against
            // the same calendar date.
            val today = today()
            val (walked, dayWindows) = walkDays(state, today)
            // A day is fetched once while it is current and once more when it
            // is old enough to be final. The first run after this feature
            // arrives settles the whole history, window by window.
            val (settled, settlementWindows) = settleDays(today, walked)
            state = seedMonthlyIfNeeded(settled, startedAt, today)
            // Monthly estimates feed Month; the one-day snapshots feed Day and
            // are backfilled newest-first. Both share one royalty session.
            val incomplete = linkedSetOf<SyncIncomplete>()
            incomplete += syncRoyalties(today)
            val windows = dayWindows + settlementWindows

            // Sales Rank is auxiliary: a missing Author Central session, an
            // unclaimed book, or a page change must never fail the KDP sync.
            try {
                val result = syncSalesRanks(state.lastRankCheckAt)
                if (result.failed) incomplete += SyncIncomplete.SALES_RANKS
                if (result.lastCheckAt != null) {
                    state = state.copy(lastRankCheckAt = result.lastCheckAt)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the successful report sync; the next run retries ranks.
                incomplete += SyncIncomplete.SALES_RANKS
            }
            _progress.value = SyncProgress(SyncPhase.FINISHING)

            // Covers are best-effort: they are already deterministic by ASIN,
            // and a failure here must never fail a successful report sync —
            // which would also show a failure next to an armed cooldown.
            try {
                val coversComplete = coverStore?.syncCovers(repository.trackedAsins()) { done, total ->
                    _progress.value = SyncProgress(SyncPhase.COVERS, step = done, steps = total)
                } ?: true
                if (!coversComplete) incomplete += SyncIncomplete.BOOK_COVERS
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the successful report sync; the next run retries covers.
                incomplete += SyncIncomplete.BOOK_COVERS
            }

            // Arm the cooldown as the very last action, so the full minimum
            // interval starts when the data is complete and "last sync" names
            // the finish time rather than the start.
            val finishedAt = clock.millis()
            state = state.copy(
                lastSyncAt = finishedAt,
                lastSyncDurationMs = (finishedAt - startedAt).coerceAtLeast(0L),
            )
            stateDao.save(state)

            return SyncOutcome.Success(
                windows = windows,
                incomplete = incomplete,
            )
        } catch (_: KdpException.NotUnmetered) {
            // The link turned metered mid-run. The cursor is already saved, so
            // the next unmetered sync resumes without redoing finished windows.
            return SyncOutcome.NotUnmetered
        } finally {
            _progress.value = null
        }
    }

    /**
     * Fetches the best paid and free historical Sales Rank for every ASIN the
     * app knows, at most once per 24 hours.
     *
     * New ASINs, and existing rows whose `fetchedAt` is zero after the v15
     * migration, ask for Author Central's full history once. ASINs already in
     * `title_bsr` with a successful fetch ask only for the rolling
     * [SalesRankPolicy.REFRESH_WINDOW_DAYS]-day window. A full reset clears the
     * database, so new rows get the full-history pass again when the user wants
     * to recover gaps beyond that window. The already-stored best is never lost.
     *
     * Returns the timestamp to store as the last successful check, or
     * [lastCheckAt] unchanged when skipped or incomplete.
     */
    private suspend fun syncSalesRanks(lastCheckAt: Long?): SalesRankSyncResult {
        val author = authorClient ?: return SalesRankSyncResult(lastCheckAt)
        val due = SalesRankPolicy.isCheckDue(lastCheckAt, clock.millis())
        if (!author.hasSession()) {
            return SalesRankSyncResult(lastCheckAt, failed = due)
        }
        if (!networkGate()) {
            return SalesRankSyncResult(lastCheckAt, failed = due)
        }
        if (!due) return SalesRankSyncResult(lastCheckAt)

        val asins = repository.rankedAsins()
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter(::looksLikeAsin)
            .distinct()
        if (asins.isEmpty()) return SalesRankSyncResult(lastCheckAt)

        val previous = repository.bsrByAsin()
        val unchecked = asins.filter { asin ->
            val row = previous[asin]
            row == null || row.fetchedAt == 0L
        }
        val checked = asins.filter { it !in unchecked }

        _progress.value = SyncProgress(SyncPhase.RANKS)

        val authorId = try {
            author.authorId()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return SalesRankSyncResult(lastCheckAt, failed = true)
        } ?: return SalesRankSyncResult(lastCheckAt, failed = true)

        val today = today()
        val checkedSet = checked.toSet()
        val lastSuccess = lastCheckAt?.let(::epochDate)
            ?: previous.values
                .filter { it.asin in checkedSet && it.fetchedAt > 0L }
                .minOfOrNull { it.fetchedAt }
                ?.let(::epochDate)
        val groups = buildList {
            if (unchecked.isNotEmpty()) {
                add(unchecked to AuthorCentralClient.FULL_HISTORY_START)
            }
            if (checked.isNotEmpty()) {
                add(checked to SalesRankPolicy.refreshStart(lastSuccess, today))
            }
        }
        val steps = groups.sumOf { (group, _) ->
            (group.size + MAX_ASINS_PER_REQUEST - 1) / MAX_ASINS_PER_REQUEST
        }
        var step = 0
        var completed = true

        for ((group, start) in groups) {
            for (chunk in group.chunked(MAX_ASINS_PER_REQUEST)) {
                currentCoroutineContext().ensureActive()
                if (!networkGate()) return SalesRankSyncResult(lastCheckAt, failed = true)
                _progress.value = SyncProgress(SyncPhase.RANKS, step + 1, steps)
                try {
                    val histories = author.fetchSalesRank(chunk, authorId, start, today)
                    // An empty map means the response shape changed or the
                    // request was not really answered. Do not turn a
                    // never-fetched title into a permanently "checked" one.
                    // An omitted ASIN key is the same failure for that row, so
                    // leave its stored fetchedAt/ranks untouched and retry.
                    val returned = if (histories.isNotEmpty()) {
                        chunk.filter { histories.containsKey(it) }
                    } else {
                        emptyList()
                    }
                    if (returned.size != chunk.size) completed = false
                    if (returned.isNotEmpty()) {
                        val fetchedAt = clock.millis()
                        repository.upsertBsr(
                            returned.map { asin ->
                                mergeBsr(asin, histories.getValue(asin), previous[asin], fetchedAt)
                            },
                        )
                    }
                } catch (expired: AuthorCentralException.SessionExpired) {
                    // The KDP session works, but Author Central rejected it.
                    // Leave the stored ranks alone and let the next sync retry.
                    return SalesRankSyncResult(lastCheckAt, failed = true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep the other chunks; the next sync retries this one.
                    completed = false
                }
                step++
            }
        }
        _progress.value = SyncProgress(SyncPhase.RANKS, step, steps)
        return if (completed) {
            SalesRankSyncResult(clock.millis(), failed = false)
        } else {
            SalesRankSyncResult(lastCheckAt, failed = true)
        }
    }

    private fun mergeBsr(
        asin: String,
        history: SalesRankHistory,
        previous: TitleBsrEntity?,
        fetchedAt: Long,
    ): TitleBsrEntity {
        val previousPaid = previous?.bestPaidRank
        val paid = history.bestPaid()
            ?.takeIf { previousPaid == null || it.rank < previousPaid }
        val previousFree = previous?.bestFreeRank
        val free = history.bestFree()
            ?.takeIf { previousFree == null || it.rank < previousFree }

        return TitleBsrEntity(
            asin = asin,
            bestPaidRank = paid?.rank ?: previousPaid,
            bestPaidDate = paid?.date?.toString() ?: previous?.bestPaidDate,
            bestFreeRank = free?.rank ?: previousFree,
            bestFreeDate = free?.date?.toString() ?: previous?.bestFreeDate,
            fetchedAt = fetchedAt,
        )
    }

    /** Real ASINs are ten alphanumerics; skip KENP's `title:` placeholders and ISBN-13s. */
    private fun looksLikeAsin(value: String): Boolean =
        value.length == 10 && value.all { it.isLetterOrDigit() }

    private suspend fun seedMonthlyIfNeeded(
        state: SyncStateEntity,
        now: Long,
        today: LocalDate,
    ): SyncStateEntity {
        val stale = state.lastMonthlySyncAt == null || now - state.lastMonthlySyncAt >= DAY_MS
        if (state.monthlySeedDone && !stale) return state

        _progress.value = SyncProgress(SyncPhase.MONTHLY)
        currentCoroutineContext().ensureActive()

        if (state.monthlySeedDone) {
            // Routine refresh covers the previous month, widening to the month
            // of the last successful refresh after a long gap. An invalidation
            // that queued older unconsolidated months widens it further.
            val pendingMonths = repository.pendingEstimateMonths()
                .mapNotNull { month -> runCatching { YearMonth.parse(month) }.getOrNull() }
            val start = MonthlyWorkbookPolicy.refreshStart(
                today = today,
                lastSuccessfulSyncDate = state.lastMonthlySyncAt?.let(::epochDate),
                pendingMonths = pendingMonths,
            )
            _progress.value = SyncProgress(SyncPhase.READING, start = start, end = today)
            val bytes = client.downloadMonth(start, today)
            archive?.writeOrder(Grain.MONTH, start, today, bytes)
            repository.ingest(
                bytes.inputStream(),
                replaceMonths = YearMonth.from(start)..YearMonth.from(today),
            )
        } else {
            // First seed: cover exactly the history the backwards day walk
            // found, in 12-month chunks, so an old account never asks for a
            // decade-long range in one request and a new account asks for one
            // month.
            val oldest = state.oldestDayFetched
                ?.let { LocalDate.parse(it).withDayOfMonth(1) }
                ?: today.withDayOfMonth(1)
            var chunkEnd = today
            while (!chunkEnd.withDayOfMonth(1).isBefore(oldest)) {
                currentCoroutineContext().ensureActive()
                val chunkStart = maxOf(
                    oldest,
                    chunkEnd.withDayOfMonth(1).minusMonths(MONTH_CHUNK_MONTHS - 1),
                )
                _progress.value = SyncProgress(SyncPhase.READING, start = chunkStart, end = chunkEnd)
                val bytes = client.downloadMonth(chunkStart, chunkEnd)
                archive?.writeOrder(Grain.MONTH, chunkStart, chunkEnd, bytes)
                repository.ingest(
                    bytes.inputStream(),
                    replaceMonths = YearMonth.from(chunkStart)..YearMonth.from(chunkEnd),
                )
                chunkEnd = chunkStart.minusDays(1)
            }
        }

        // The workbook has now supplied the titles; syncRoyalties fills in the
        // converted estimates for every month and the one-day snapshots.

        return state.copy(
            monthlySeedDone = true,
            lastMonthlySyncAt = now,
        ).also { stateDao.save(it) }
    }

    /**
     * Daily royalty snapshots and the monthly per-storefront title snapshots
     * share one session.
     *
     * Daily snapshots run first: they feed Day and are summed locally into the
     * monthly marketplace totals the Month dashboard reads, so no monthly
     * `marketplaceOverviewV2` request is needed. Each day is requested one at a
     * time; the endpoint aggregates over the requested range, so a one-day
     * range is that day's KENP-inclusive total in both native and converted
     * currency.
     *
     * [planDailyRoyalties] decides which days still need a request: today, the
     * previous day until it is finalized, missing or unfinalized history, and
     * each day once at the 65-day settlement cutoff. Daily rows are kept after
     * settlement.
     *
     * After the daily walk, the current month's per-storefront `table/titles`
     * snapshots refresh the Visual carousel's native per-title amounts. Older
     * months are not re-requested; they keep the snapshot captured while
     * current.
     *
     * A missing session or API error is not fatal: these estimates are an
     * addition to the authoritative workbook data, and the next sync retries
     * them. Each response is ingested before it is archived, so the archive
     * never claims a period is complete before the database commit.
     */
    private suspend fun syncRoyalties(today: LocalDate): Set<SyncIncomplete> {
        val archive = archive ?: return emptySet()
        val active = repository.monthsWithActivity()
            .mapNotNull { month -> runCatching { YearMonth.parse(month) }.getOrNull() }
            .toSet()
        val pendingMonths = repository.pendingEstimateMonths()
            .mapNotNull { month -> runCatching { YearMonth.parse(month) }.getOrNull() }
            .toSet()
        val inactivePending = pendingMonths - active
        inactivePending.forEach { repository.clearPendingEstimateRefresh(it.toString()) }
        val activePending = pendingMonths.intersect(active)
        if (active.isEmpty()) return emptySet()

        val monthly = planEstimates(
            today = today,
            activeMonths = active,
            pendingMonths = activePending,
        )

        val activityDates = repository.activityDays()
            .mapNotNull { day -> runCatching { LocalDate.parse(day) }.getOrNull() }
            .toSet()
        val states = repository.royaltyDayStates()
        val stateDates = states
            .mapNotNull { state -> runCatching { LocalDate.parse(state.date) }.getOrNull() }
            .toSet()
        val settledDays = states
            .mapNotNull { state ->
                state.settledAt?.let {
                    runCatching { LocalDate.parse(state.date) }.getOrNull()
                }
            }
            .toSet()
        val daily = planDailyRoyalties(
            today = today,
            activityDays = activityDates,
            fetchedDays = repository.marketplaceDayDatesWithRows() + stateDates,
            finalizedDays = states
                .mapNotNull { state ->
                    state.finalizedAt?.let {
                        runCatching { LocalDate.parse(state.date) }.getOrNull()
                    }
                }
                .toSet(),
            settledDays = settledDays,
        )
        val settlementDays = planDailyRoyaltySettlement(
            today = today,
            activityDays = activityDates,
            settledDays = settledDays,
        )
        val settleThrough = SettlementPolicy.settledThrough(today)
        val oldActivityMonths = activityDates
            .filter { it.isBefore(settleThrough) }
            .map { YearMonth.from(it) }
            .toSet()
        val currentMonth = YearMonth.from(today)
        val settledMonths = repository.settledEstimateMonths()
        val monthsWithoutTitleDaily = active
            .filter { month ->
                month != currentMonth && !repository.hasTitleDailyEstimate(month.toString())
            }
            .toSet()
        val settlementMonths = active
            .filter { month ->
                month !in activePending &&
                    month.toString() !in settledMonths &&
                    (month in monthsWithoutTitleDaily ||
                        (month in oldActivityMonths &&
                            SettlementPolicy.settleable(month, today)))
            }
            .sorted()

        val titleSyncStates = repository.titleEstimateSyncStates().values
        val dailyCompleteMonths = titleSyncStates.mapNotNull { row ->
            val month = runCatching { YearMonth.parse(row.month) }.getOrNull()
                ?: return@mapNotNull null
            month.takeIf {
                TitleEstimateSyncPolicy.isMonthComplete(
                    it,
                    row.titleDailyFetchedAt,
                    clock.zone,
                )
            }
        }.toSet()
        val marketplaceCompleteMonths = titleSyncStates.mapNotNull { row ->
            val month = runCatching { YearMonth.parse(row.month) }.getOrNull()
                ?: return@mapNotNull null
            month.takeIf {
                TitleEstimateSyncPolicy.isMonthComplete(
                    it,
                    row.titleMarketplaceFetchedAt,
                    clock.zone,
                )
            }
        }.toSet()
        val catchUp = planTitleEstimateCatchUp(
            activeMonths = active,
            currentMonth = currentMonth,
            dailyCompleteMonths = dailyCompleteMonths,
            marketplaceCompleteMonths = marketplaceCompleteMonths,
            alreadyPlannedMonths = monthly.work.map { it.month }.toSet(),
            settlementMonths = settlementMonths.toSet(),
        )

        if (monthly.work.isEmpty() && catchUp.work.isEmpty() && daily.isEmpty() &&
            settlementDays.isEmpty() && settlementMonths.isEmpty()
        ) {
            return emptySet()
        }

        val incomplete = linkedSetOf<SyncIncomplete>()
        val hasDailyWork = daily.isNotEmpty() || settlementDays.isNotEmpty()
        val hasMonthlyWork = monthly.work.isNotEmpty() || catchUp.work.isNotEmpty() ||
            settlementMonths.isNotEmpty()
        currentCoroutineContext().ensureActive()
        val session = try {
            client.openRoyaltySession()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (hasDailyWork) incomplete += SyncIncomplete.DAILY_ROYALTIES
            if (hasMonthlyWork) incomplete += SyncIncomplete.MONTHLY_TITLE_ESTIMATES
            return incomplete
        }

        if (daily.isNotEmpty()) {
            if (!syncDailyRoyalties(
                    daily,
                    today,
                    session,
                    archive,
                    SyncPhase.DAILY_ROYALTIES,
                )
            ) {
                incomplete += SyncIncomplete.DAILY_ROYALTIES
            }
        }
        if (monthly.work.isNotEmpty()) {
            if (!syncMonthlyTitles(
                    monthly,
                    activePending,
                    today,
                    session,
                    archive,
                )
            ) {
                incomplete += SyncIncomplete.MONTHLY_TITLE_ESTIMATES
            }
        }
        var settlementDaysComplete = true
        if (settlementDays.isNotEmpty()) {
            settlementDaysComplete = syncDailyRoyalties(
                settlementDays,
                today,
                session,
                archive,
                SyncPhase.SETTLEMENT,
            )
            if (!settlementDaysComplete) {
                incomplete += SyncIncomplete.DAILY_ROYALTIES
            }
        }
        // Catch-up monthly snapshots need old daily settlement to populate the
        // storefront list for months that were missed entirely. If an old day
        // failed, defer the catch-up to the next sync instead of stamping the
        // month complete without storefronts.
        if (settlementDaysComplete && catchUp.work.isNotEmpty()) {
            if (!syncMonthlyTitles(
                    catchUp,
                    emptySet(),
                    today,
                    session,
                    archive,
                )
            ) {
                incomplete += SyncIncomplete.MONTHLY_TITLE_ESTIMATES
            }
        } else if (!settlementDaysComplete && catchUp.work.isNotEmpty()) {
            incomplete += SyncIncomplete.MONTHLY_TITLE_ESTIMATES
        }
        if (settlementMonths.isNotEmpty()) {
            if (!syncSettledTitleMonths(settlementMonths, today, session, archive)) {
                incomplete += SyncIncomplete.MONTHLY_TITLE_ESTIMATES
            }
        }
        return incomplete
    }

    private suspend fun syncMonthlyTitles(
        plan: EstimatePlan,
        pendingMonths: Set<YearMonth>,
        today: LocalDate,
        session: RoyaltySession,
        archive: ReportArchive,
    ): Boolean {
        var allComplete = true
        for ((index, job) in plan.work.withIndex()) {
            currentCoroutineContext().ensureActive()
            val month = job.month
            val monthName = month.toString()
            _progress.value = SyncProgress(
                phase = SyncPhase.ESTIMATES,
                step = index + 1,
                steps = plan.work.size,
            )
            var jobComplete = true

            if (job.titleMarketplaces) {
                var marketplacesComplete = true
                val marketplaces = repository.marketplaceNamesForMonth(monthName)
                for (marketplace in marketplaces) {
                    currentCoroutineContext().ensureActive()
                    try {
                        val body = client.downloadMonthTitleMarketplaceEstimates(
                            month = month,
                            marketplace = marketplace,
                            session = session,
                        )
                        val report = repository.ingestTitleMarketplaceEstimate(
                            month = monthName,
                            marketplace = marketplace,
                            body = body,
                            fallbackCurrency = session.baseCurrency,
                        )
                        if (report.currency.isBlank()) {
                            jobComplete = false
                            marketplacesComplete = false
                            continue
                        }
                        archive.writeTitleMarketplaceEstimate(
                            month = monthName,
                            marketplace = marketplace,
                            body = body,
                        )
                    } catch (_: KdpException.SessionExpired) {
                        return false
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Keep the other storefronts; the next sync retries this one.
                        jobComplete = false
                        marketplacesComplete = false
                    }
                }
                if (marketplacesComplete) {
                    repository.markTitleMarketplaceFetched(monthName, clock.millis())
                }
            }
            if (job.titleDaily) {
                try {
                    val body = client.downloadMonthTitleDailyEstimates(month, session)
                    val report = repository.ingestTitleDailyEstimate(
                        month = monthName,
                        body = body,
                        fallbackCurrency = session.baseCurrency,
                    )
                    if (report.currency.isBlank()) {
                        jobComplete = false
                    } else {
                        archive.writeTitleDayEstimate(monthName, body)
                        repository.markTitleDailyFetched(monthName, clock.millis())
                    }
                } catch (_: KdpException.SessionExpired) {
                    return false
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep the other monthly work; the next sync retries this one.
                    jobComplete = false
                }
            }
            if (jobComplete && month in pendingMonths) {
                repository.markEstimateRefreshDone(monthName, clock.millis(), today)
            }
            allComplete = allComplete && jobComplete
        }
        return allComplete
    }

    /**
     * Settles old months' daily per-title estimates with one monthly-range
     * request each. The response contains one histogram per day, so the rows
     * stored in `title_estimate_day` remain daily; the month is marked settled
     * only after the ingest and archive commit.
     */
    private suspend fun syncSettledTitleMonths(
        months: List<YearMonth>,
        today: LocalDate,
        session: RoyaltySession,
        archive: ReportArchive,
    ): Boolean {
        var complete = true
        for ((index, month) in months.withIndex()) {
            currentCoroutineContext().ensureActive()
            _progress.value = SyncProgress(
                phase = SyncPhase.SETTLEMENT,
                step = index + 1,
                steps = months.size,
                start = month.atDay(1),
                end = month.atEndOfMonth(),
            )
            val monthName = month.toString()
            try {
                val body = client.downloadMonthTitleDailyEstimates(month, session)
                val report = repository.ingestTitleDailyEstimate(
                    month = monthName,
                    body = body,
                    fallbackCurrency = session.baseCurrency,
                )
                if (report.currency.isBlank()) {
                    complete = false
                } else {
                    archive.writeTitleDayEstimate(monthName, body)
                    val now = clock.millis()
                    repository.markTitleDailyFetched(monthName, now)
                    if (SettlementPolicy.settleable(month, today)) {
                        repository.markEstimateSettled(monthName, now)
                    }
                }
            } catch (_: KdpException.SessionExpired) {
                return false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the other months; the next sync retries this one.
                complete = false
            }
        }
        return complete
    }

    /**
     * Fetches the planned days one at a time, newest first. A successful
     * response is ingested and archived before its day marker is advanced, so
     * an interrupted run retries the day rather than claiming it.
     */
    private suspend fun syncDailyRoyalties(
        days: List<LocalDate>,
        today: LocalDate,
        session: RoyaltySession,
        archive: ReportArchive,
        phase: SyncPhase,
    ): Boolean {
        val settleThrough = SettlementPolicy.settledThrough(today)
        var complete = true
        for ((index, date) in days.withIndex()) {
            currentCoroutineContext().ensureActive()
            _progress.value = SyncProgress(
                phase = phase,
                step = index + 1,
                steps = days.size,
                start = date,
                end = date,
            )
            try {
                val body = client.downloadDayMarketplaceEstimates(date, session)
                val report = repository.ingestMarketplaceDayEstimate(
                    date = date.toString(),
                    body = body,
                    fallbackCurrency = session.baseCurrency,
                )
                if (report.currency.isBlank()) {
                    complete = false
                    continue
                }
                archive.writeMarketplaceDay(date.toString(), body)
                repository.markRoyaltyDayFetched(
                    date = date,
                    at = clock.millis(),
                    finalized = DailyConsolidationPolicy.canConsolidate(date, today),
                    settled = !date.isAfter(settleThrough),
                )
            } catch (_: KdpException.SessionExpired) {
                return false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the other days; the next sync retries this one.
                complete = false
            }
        }
        return complete
    }

    private suspend fun walkDays(
        initial: SyncStateEntity,
        today: LocalDate,
    ): Pair<SyncStateEntity, Int> {
        if (initial.backfillComplete) return walkForward(initial, today)

        val (state, windows) = walkBackward(initial, today)
        // A backfill that starts and finishes in this run has just fetched the
        // whole history once. Days older than the settlement cutoff were
        // already final when they arrived, so they need no second pass; only
        // the recent days are settled later. An interrupted backfill is not
        // seeded: its earlier windows may have been fetched while young.
        if (state.backfillComplete &&
            initial.backfillNext == null &&
            initial.dailySettledThrough == null
        ) {
            val seeded = state.copy(
                dailySettledThrough = SettlementPolicy.settledThrough(today).toString(),
            )
            stateDao.save(seeded)
            return seeded to windows
        }
        return state to windows
    }

    private suspend fun walkForward(
        initial: SyncStateEntity,
        today: LocalDate,
    ): Pair<SyncStateEntity, Int> {
        var state = initial
        val states = repository.logDayStates()
        val finalized = states
            .mapNotNull { row ->
                row.finalizedAt?.let { runCatching { LocalDate.parse(row.date) }.getOrNull() }
            }
            .toSet()
        val settled = states
            .mapNotNull { row ->
                row.settledAt?.let { runCatching { LocalDate.parse(row.date) }.getOrNull() }
            }
            .toSet()
        val ranges = planLogDays(
            today = today,
            oldest = state.oldestDayFetched?.let(LocalDate::parse),
            finalizedDays = finalized,
            settledDays = settled,
        )

        ranges.forEachIndexed { index, range ->
            currentCoroutineContext().ensureActive()
            val start = range.start
            val end = range.endInclusive
            val step = index + 1

            _progress.value = SyncProgress(
                phase = SyncPhase.DOWNLOADING,
                step = step,
                steps = ranges.size,
                start = start,
                end = end,
            )
            val bytes = client.downloadDay(start, end)
            archive?.writeOrder(Grain.DAY, start, end, bytes)

            _progress.value = SyncProgress(
                phase = SyncPhase.READING,
                step = step,
                steps = ranges.size,
                start = start,
                end = end,
            )
            repository.ingest(
                bytes.inputStream(),
                replaceDays = start..end,
            )
            markLogDaysFetched(start, end, today, clock.millis())

            state = state.copy(
                backfillNext = null,
                backfillComplete = true,
                oldestDayFetched = earliest(state.oldestDayFetched, start.toString()),
                newestDayFetched = latest(state.newestDayFetched, end.toString()),
            )
            stateDao.save(state)
        }

        return state to ranges.size
    }

    /**
     * Walks backwards from [today] until a 90-day window has no activity. That
     * window is older than the account's first sale, so it is the end of
     * history; [SyncPlanner.EARLIEST] is only a safety stop.
     */
    private suspend fun walkBackward(
        initial: SyncStateEntity,
        today: LocalDate,
    ): Pair<SyncStateEntity, Int> {
        var state = initial
        var end = state.backfillNext?.let(LocalDate::parse) ?: today
        var windows = 0

        while (!end.isBefore(SyncPlanner.EARLIEST)) {
            currentCoroutineContext().ensureActive()
            val range = SyncPlanner.windowEndingAt(end, SyncPlanner.EARLIEST)
            val start = range.start
            windows += 1

            _progress.value = SyncProgress(
                phase = SyncPhase.DOWNLOADING,
                step = windows,
                start = start,
                end = end,
            )
            val bytes = client.downloadDay(start, end)
            archive?.writeOrder(Grain.DAY, start, end, bytes)

            _progress.value = SyncProgress(
                phase = SyncPhase.READING,
                step = windows,
                start = start,
                end = end,
            )
            val report = repository.ingest(
                bytes.inputStream(),
                replaceDays = start..end,
            )

            if (!report.hasActivity) {
                // Nothing in this whole window: it predates the first sale.
                // The empty window adds no rows, so it must not move the bounds.
                state = state.copy(backfillComplete = true, backfillNext = null)
                stateDao.save(state)
                return state to windows
            }

            markLogDaysFetched(start, end, today, clock.millis())
            state = state.copy(
                oldestDayFetched = earliest(state.oldestDayFetched, start.toString()),
                newestDayFetched = latest(state.newestDayFetched, end.toString()),
            )

            val previousEnd = start.minusDays(1)
            if (previousEnd.isBefore(SyncPlanner.EARLIEST)) {
                state = state.copy(backfillComplete = true, backfillNext = null)
                stateDao.save(state)
                return state to windows
            }

            state = state.copy(backfillNext = previousEnd.toString())
            stateDao.save(state)
            end = previousEnd
        }

        state = state.copy(backfillComplete = true, backfillNext = null)
        stateDao.save(state)
        return state to windows
    }

    /**
     * Fetches each day's report one last time when it is old enough to be
     * final.
     *
     * The forward walk fetches a day once, while it is current; Amazon can
     * still revise it after that. A day is re-fetched once when it is
     * [SettlementPolicy.SETTLE_AFTER_DAYS] old and then never again. The
     * watermark is saved after every window, so a killed run resumes at the
     * next window instead of re-downloading the whole history.
     *
     * The watermark starts at [SyncStateEntity.oldestDayFetched], so the first
     * run after this feature arrives settles the whole history in one pass.
     */
    private suspend fun settleDays(
        today: LocalDate,
        initial: SyncStateEntity,
    ): Pair<SyncStateEntity, Int> {
        if (!initial.backfillComplete) return initial to 0
        val oldest = initial.oldestDayFetched?.let(LocalDate::parse) ?: return initial to 0
        val ranges = SyncPlanner.settlementWindows(
            dailySettledThrough = initial.dailySettledThrough?.let(LocalDate::parse),
            oldest = oldest,
            today = today,
        )
        if (ranges.isEmpty()) return initial to 0

        var state = initial
        ranges.forEachIndexed { index, range ->
            currentCoroutineContext().ensureActive()
            val start = range.start
            val end = range.endInclusive
            _progress.value = SyncProgress(
                phase = SyncPhase.DOWNLOADING,
                step = index + 1,
                steps = ranges.size,
                start = start,
                end = end,
            )
            val bytes = client.downloadDay(start, end)
            archive?.writeOrder(Grain.DAY, start, end, bytes)

            _progress.value = SyncProgress(
                phase = SyncPhase.READING,
                step = index + 1,
                steps = ranges.size,
                start = start,
                end = end,
            )
            repository.ingest(
                bytes.inputStream(),
                replaceDays = start..end,
            )
            markLogDaysFetched(start, end, today, clock.millis())

            state = state.copy(dailySettledThrough = end.toString())
            stateDao.save(state)
        }
        return state to ranges.size
    }

    /**
     * Records the Log workbook fetch markers for a successfully ingested DAY
     * range. A day becomes consolidated only after a successful fetch once it
     * is at least three days old; the most recent days stay unfinalized so the
     * next sync checks them again. Days at or before the settlement cutoff are
     * also marked settled.
     */
    private suspend fun markLogDaysFetched(
        start: LocalDate,
        end: LocalDate,
        today: LocalDate,
        at: Long,
    ) {
        val settleThrough = SettlementPolicy.settledThrough(today)
        repository.markLogDaysFetched(
            start = start,
            end = end,
            at = at,
            finalized = { date -> DailyConsolidationPolicy.canConsolidate(date, today) },
            settled = { date -> !date.isAfter(settleThrough) },
        )
    }

    private fun today(): LocalDate = currentSyncDate(clock)

    private fun epochDate(epochMillis: Long): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(clock.zone).toLocalDate()

    private fun earliest(current: String?, candidate: String): String =
        if (current == null || candidate < current) candidate else current

    private fun latest(current: String?, candidate: String): String =
        if (current == null || candidate > current) candidate else current

    companion object {
        /** Cooldown between successful syncs, set per build type (debug 1 min, release 10 min). */
        val MIN_INTERVAL_MS: Long = BuildConfig.SYNC_COOLDOWN_MINUTES * 60_000L
        private const val DAY_MS = 24L * 60L * 60L * 1000L
        private const val MONTH_CHUNK_MONTHS = 12L
        private const val MAX_ASINS_PER_REQUEST = 50
    }
}

/**
 * The calendar date the sync uses as "today". It follows the device's system
 * timezone (through [Clock.systemDefaultZone] in production), matching the
 * system date the views use; row dates themselves still come verbatim from KDP.
 */
internal fun currentSyncDate(clock: Clock): LocalDate = LocalDate.now(clock)

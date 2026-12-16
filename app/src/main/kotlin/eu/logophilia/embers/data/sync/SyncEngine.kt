package eu.logophilia.embers.data.sync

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
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class SyncPhase { MONTHLY, ESTIMATES, DOWNLOADING, READING, RANKS, FINISHING, COVERS }

data class SyncProgress(
    val phase: SyncPhase,
    val step: Int = 0,
    val steps: Int = 0,
    val start: LocalDate? = null,
    val end: LocalDate? = null,
)

sealed interface SyncOutcome {
    data class Success(val windows: Int) : SyncOutcome
    data class TooSoon(val eligibleAt: Long) : SyncOutcome
    data object NotUnmetered : SyncOutcome
}

/**
 * First sync walks KDP day windows *backwards* from today until a window has
 * no activity, because the first sale date of an unknown user is not known.
 * The cursor is persisted after each window so a killed process resumes where
 * it stopped instead of restarting.
 *
 * Later syncs walk forward from the newest stored day (re-reading the last
 * week so revisions land). The monthly report is seeded for the same history
 * in calendar-year chunks, then refreshed daily.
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
            // discovered start instead of a hard-coded floor.
            val (walked, windows) = walkDays(state)
            state = seedMonthlyIfNeeded(walked, startedAt)
            // Estimates sit outside the 24-hour monthly-seed gate: a run that
            // failed (session, network, a changed endpoint) must be retried by
            // the next sync, not only after the daily monthly refresh.
            syncEstimates(today())

            // Sales Rank is auxiliary: a missing Author Central session, an
            // unclaimed book, or a page change must never fail the KDP sync.
            try {
                syncSalesRanks()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the successful report sync; the next run retries ranks.
            }
            _progress.value = SyncProgress(SyncPhase.FINISHING)

            // Covers are best-effort: they are already deterministic by ASIN,
            // and a failure here must never fail a successful report sync —
            // which would also show a failure next to an armed cooldown.
            try {
                coverStore?.syncCovers(repository.trackedAsins()) { done, total ->
                    _progress.value = SyncProgress(SyncPhase.COVERS, step = done, steps = total)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the successful report sync; the next run retries covers.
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

            return SyncOutcome.Success(windows)
        } catch (_: KdpException.NotUnmetered) {
            // The link turned metered mid-run. The cursor is already saved, so
            // the next unmetered sync resumes without redoing finished windows.
            return SyncOutcome.NotUnmetered
        } finally {
            _progress.value = null
        }
    }

    /**
     * Fetches the best paid historical Sales Rank for every ASIN the app knows.
     *
     * New ASINs ask for Author Central's full history once. ASINs already in
     * `title_bsr` ask only for the past year, because that is enough to pick up
     * revisions and recent activity without re-downloading a decade of points.
     * A user who leaves the app unopened for longer than a year can therefore
     * miss the middle of the range; the already-stored best is never lost.
     */
    private suspend fun syncSalesRanks() {
        val author = authorClient ?: return
        if (!author.hasSession()) return
        if (!networkGate()) return

        val asins = repository.rankedAsins()
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter(::looksLikeAsin)
            .distinct()
        if (asins.isEmpty()) return

        val previous = repository.bsrByAsin()
        val unchecked = asins.filter { it !in previous }
        val checked = asins.filter { it in previous }

        _progress.value = SyncProgress(SyncPhase.RANKS)

        val authorId = try {
            author.authorId()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        } ?: return

        val today = today()
        val groups = buildList {
            if (unchecked.isNotEmpty()) {
                add(unchecked to AuthorCentralClient.FULL_HISTORY_START)
            }
            if (checked.isNotEmpty()) {
                add(checked to today.minusYears(1))
            }
        }
        val steps = groups.sumOf { (group, _) ->
            (group.size + MAX_ASINS_PER_REQUEST - 1) / MAX_ASINS_PER_REQUEST
        }
        var step = 0

        for ((group, start) in groups) {
            for (chunk in group.chunked(MAX_ASINS_PER_REQUEST)) {
                currentCoroutineContext().ensureActive()
                if (!networkGate()) return
                _progress.value = SyncProgress(SyncPhase.RANKS, step + 1, steps)
                try {
                    val histories = author.fetchSalesRank(chunk, authorId, start, today)
                    // An empty map means the response shape changed or the
                    // request was not really answered. Do not turn a
                    // never-fetched title into a permanently "checked" one.
                    if (histories.isNotEmpty()) {
                        val fetchedAt = clock.millis()
                        repository.upsertBsr(
                            chunk.map { asin ->
                                mergeBsr(asin, histories[asin], previous[asin], fetchedAt)
                            },
                        )
                    }
                } catch (expired: AuthorCentralException.SessionExpired) {
                    // The KDP session works, but Author Central rejected it.
                    // Leave the stored ranks alone and let the next sync retry.
                    return
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep the other chunks; the next sync retries this one.
                }
                step++
            }
        }
        _progress.value = SyncProgress(SyncPhase.RANKS, step, steps)
    }

    private fun mergeBsr(
        asin: String,
        history: SalesRankHistory?,
        previous: TitleBsrEntity?,
        fetchedAt: Long,
    ): TitleBsrEntity {
        val best = history?.bestPaid()
        val previousRank = previous?.bestPaidRank
        return if (best != null && (previousRank == null || best.rank < previousRank)) {
            TitleBsrEntity(
                asin = asin,
                bestPaidRank = best.rank,
                bestPaidDate = best.date.toString(),
                fetchedAt = fetchedAt,
            )
        } else {
            TitleBsrEntity(
                asin = asin,
                bestPaidRank = previousRank,
                bestPaidDate = previous?.bestPaidDate,
                fetchedAt = fetchedAt,
            )
        }
    }

    /** Real ASINs are ten alphanumerics; skip KENP's `title:` placeholders and ISBN-13s. */
    private fun looksLikeAsin(value: String): Boolean =
        value.length == 10 && value.all { it.isLetterOrDigit() }

    private suspend fun seedMonthlyIfNeeded(state: SyncStateEntity, now: Long): SyncStateEntity {
        val stale = state.lastMonthlySyncAt == null || now - state.lastMonthlySyncAt > DAY_MS
        if (state.monthlySeedDone && !stale) return state

        _progress.value = SyncProgress(SyncPhase.MONTHLY)
        currentCoroutineContext().ensureActive()

        val today = today()

        if (state.monthlySeedDone) {
            // Routine refresh: the previous month is the only one KDP can still
            // revise, and one request covers it.
            val start = today.withDayOfMonth(1).minusMonths(1)
            _progress.value = SyncProgress(SyncPhase.READING, start = start, end = today)
            val bytes = client.downloadMonth(start, today)
            archive?.writeOrder(Grain.MONTH, start, today, bytes)
            repository.ingest(bytes.inputStream())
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
                repository.ingest(bytes.inputStream())
                chunkEnd = chunkStart.minusDays(1)
            }
        }

        // The workbook has now supplied the titles; syncEstimates fills in the
        // converted estimates for every month that has activity.

        return state.copy(
            monthlySeedDone = true,
            lastMonthlySyncAt = now,
        ).also { stateDao.save(it) }
    }

    /**
     * Walks the months with activity backwards and downloads the two royalties
     * page snapshots for each one that is missing: the per-title estimates and
     * the per-marketplace overview. Old months are immutable once KDP finalises
     * them; the current and previous month are always refreshed because Amazon
     * can still revise them.
     *
     * A missing session or API error is not fatal: these estimates are an
     * addition to the authoritative workbook data, and the next sync retries
     * them. The two endpoints are fetched independently so a marketplace
     * failure cannot discard a good title estimate, or vice versa.
     */
    private suspend fun syncEstimates(today: LocalDate) {
        val archive = archive ?: return
        val current = YearMonth.from(today)
        val previous = current.minusMonths(1)

        val months = repository.monthsWithActivity()
            .mapNotNull { month -> runCatching { YearMonth.parse(month) }.getOrNull() }
            .distinct()
        if (months.isEmpty()) return

        val wantedTitles = mutableListOf<YearMonth>()
        val wantedMarketplaces = mutableListOf<YearMonth>()
        val wantedTitleMarketplaces = mutableListOf<YearMonth>()
        for (month in months) {
            val refresh = month == current || month == previous
            if (refresh || !archive.hasEstimate(month.toString())) wantedTitles += month
            if (refresh || !archive.hasMarketplaceEstimate(month.toString())) {
                wantedMarketplaces += month
            }
            val archivedStores = archive.archivedTitleMarketplaces(month.toString())
            val knownStores = repository.marketplaceNamesForMonth(month.toString())
            if (refresh ||
                !repository.hasTitleMarketplaceEstimates(month.toString()) ||
                archivedStores.isEmpty() ||
                archivedStores.size < knownStores.size
            ) {
                wantedTitleMarketplaces += month
            }
        }
        if (wantedTitles.isEmpty() &&
            wantedMarketplaces.isEmpty() &&
            wantedTitleMarketplaces.isEmpty()
        ) {
            return
        }

        currentCoroutineContext().ensureActive()
        val session = try {
            client.openRoyaltySession()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        }

        val titleMonths = wantedTitles.toHashSet()
        val marketplaceMonths = wantedMarketplaces.toHashSet()
        val titleMarketplaceMonths = wantedTitleMarketplaces.toHashSet()
        val wanted = (wantedTitles + wantedMarketplaces + wantedTitleMarketplaces)
            .distinct()
            .sorted()

        // Every response is ingested before it is archived. The archive file is
        // the resume marker, so it must not exist until the database write has
        // committed; a kill between the two then causes only a harmless refetch,
        // never a month that looks complete while a row is missing.
        for ((index, month) in wanted.withIndex()) {
            currentCoroutineContext().ensureActive()
            var sessionExpired = false
            val refresh = month == current || month == previous
            _progress.value = SyncProgress(
                phase = SyncPhase.ESTIMATES,
                step = index + 1,
                steps = wanted.size,
            )

            if (month in titleMonths) {
                try {
                    val body = client.downloadMonthEstimates(month, session)
                    repository.ingestEstimate(
                        month = month.toString(),
                        body = body,
                        fallbackCurrency = session.baseCurrency,
                        kenpRate = session.kenpRate,
                    )
                    archive.writeEstimate(month.toString(), body)
                } catch (expired: KdpException.SessionExpired) {
                    sessionExpired = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep the other months; a later sync retries this one.
                }
            }

            if (!sessionExpired && month in marketplaceMonths) {
                try {
                    val body = client.downloadMonthMarketplaceEstimates(month, session)
                    repository.ingestMarketplaceEstimate(
                        month = month.toString(),
                        body = body,
                        fallbackCurrency = session.baseCurrency,
                    )
                    archive.writeMarketplaceEstimate(month.toString(), body)
                } catch (expired: KdpException.SessionExpired) {
                    sessionExpired = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Same tolerance as the title estimate.
                }
            }

            if (!sessionExpired && month in titleMarketplaceMonths) {
                val marketplaces = repository.marketplaceNamesForMonth(month.toString())
                for (marketplace in marketplaces) {
                    currentCoroutineContext().ensureActive()
                    if (!refresh &&
                        archive.hasTitleMarketplaceEstimate(month.toString(), marketplace)
                    ) {
                        continue
                    }
                    try {
                        val body = client.downloadMonthTitleMarketplaceEstimates(
                            month = month,
                            marketplace = marketplace,
                            session = session,
                        )
                        repository.ingestTitleMarketplaceEstimate(
                            month = month.toString(),
                            marketplace = marketplace,
                            body = body,
                            fallbackCurrency = session.baseCurrency,
                        )
                        archive.writeTitleMarketplaceEstimate(
                            month = month.toString(),
                            marketplace = marketplace,
                            body = body,
                        )
                    } catch (expired: KdpException.SessionExpired) {
                        sessionExpired = true
                        break
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Keep the other storefronts; the next sync retries this one.
                    }
                }
            }

            // The whole session is gone; stop instead of failing each month.
            if (sessionExpired) return
        }
    }

    private suspend fun walkDays(initial: SyncStateEntity): Pair<SyncStateEntity, Int> {
        val today = today()
        return if (initial.backfillComplete) {
            walkForward(initial, today)
        } else {
            walkBackward(initial, today)
        }
    }

    private suspend fun walkForward(initial: SyncStateEntity, today: LocalDate): Pair<SyncStateEntity, Int> {
        var state = initial
        val cursor = SyncPlanner.incrementalStart(
            newest = state.newestDayFetched?.let(LocalDate::parse),
            today = today,
        )

        val ranges = SyncPlanner.windows(cursor, today)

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
            repository.ingest(bytes.inputStream())

            val next = end.plusDays(1)
            val done = next.isAfter(today)
            state = state.copy(
                backfillNext = if (done) null else next.toString(),
                backfillComplete = state.backfillComplete || done,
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
    private suspend fun walkBackward(initial: SyncStateEntity, today: LocalDate): Pair<SyncStateEntity, Int> {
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
            val report = repository.ingest(bytes.inputStream())

            if (!report.hasActivity) {
                // Nothing in this whole window: it predates the first sale.
                // The empty window adds no rows, so it must not move the bounds.
                state = state.copy(backfillComplete = true, backfillNext = null)
                stateDao.save(state)
                return state to windows
            }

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

    private fun today(): LocalDate = LocalDate.now(clock.withZone(ZONE))

    private fun earliest(current: String?, candidate: String): String =
        if (current == null || candidate < current) candidate else current

    private fun latest(current: String?, candidate: String): String =
        if (current == null || candidate > current) candidate else current

    companion object {
        val ZONE: ZoneId = ZoneId.of("America/Los_Angeles")
        // TEMP TEST: the production value is 60 minutes. One minute lets the
        // login/session trace exercise a sync on every launch during testing.
        const val MIN_INTERVAL_MS = 60_000L
        private const val DAY_MS = 24L * 60L * 60L * 1000L
        private const val MONTH_CHUNK_MONTHS = 12L
        private const val MAX_ASINS_PER_REQUEST = 50
    }
}

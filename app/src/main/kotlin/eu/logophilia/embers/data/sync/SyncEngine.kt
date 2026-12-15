package eu.logophilia.embers.data.sync

import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.cover.CoverStore
import eu.logophilia.embers.data.db.SyncStateEntity
import eu.logophilia.embers.data.db.SyncStateDao
import eu.logophilia.embers.data.kdp.Grain
import eu.logophilia.embers.data.kdp.KdpClient
import eu.logophilia.embers.data.kdp.KdpException
import eu.logophilia.embers.data.kdp.ReportArchive
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class SyncPhase { MONTHLY, DOWNLOADING, READING, FINISHING, COVERS }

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
     * Replays archived estimate files for months the database does not have.
     * This is the rebuild path after corruption, and how a local test install
     * can pick up captured files without talking to Amazon. It is idempotent:
     * months with rows are skipped.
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
    }

    suspend fun sync(): SyncOutcome = mutex.withLock {
        // Archives are local, so replay them even when the account is logged
        // out or the link is metered.
        importArchivedEstimates()

        // Downloads must never spend metered data; the UI disables Sync now,
        // and this gate also protects the automatic sync on app open.
        if (!networkGate()) return SyncOutcome.NotUnmetered

        val now = clock.millis()
        var state = stateDao.get() ?: SyncStateEntity()

        val lastSync = state.lastSyncAt
        if (state.backfillComplete && lastSync != null && now - lastSync < MIN_INTERVAL_MS) {
            return SyncOutcome.TooSoon(lastSync + MIN_INTERVAL_MS)
        }

        try {
            // Days first: on a fresh account this finds the first sale and
            // fills the log newest-first, and the monthly seed can then use the
            // discovered start instead of a hard-coded floor.
            val (walked, windows) = walkDays(state)
            state = seedMonthlyIfNeeded(walked, now)
            state = state.copy(lastSyncAt = now)
            stateDao.save(state)
            _progress.value = SyncProgress(SyncPhase.FINISHING)

            // Covers are best-effort: they are already deterministic by ASIN,
            // and a failure here must never fail a successful report sync.
            coverStore?.syncCovers(repository.trackedAsins()) { done, total ->
                _progress.value = SyncProgress(SyncPhase.COVERS, step = done, steps = total)
            }

            return SyncOutcome.Success(windows)
        } catch (_: KdpException.NotUnmetered) {
            // The link turned metered mid-run. The cursor is already saved, so
            // the next unmetered sync resumes without redoing finished windows.
            return SyncOutcome.NotUnmetered
        } finally {
            _progress.value = null
        }
    }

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

        // The workbook has now supplied the titles; fill in the converted
        // estimates for every month that has activity.
        syncEstimates(today)

        return state.copy(
            monthlySeedDone = true,
            lastMonthlySyncAt = now,
        ).also { stateDao.save(it) }
    }

    /**
     * Walks the months with activity backwards and downloads the royalties-page
     * estimate for each one that is missing. Old months are immutable snapshots
     * once KDP finalises them; the current and previous month are always
     * refreshed because Amazon can still revise them.
     *
     * A missing session or API error is not fatal: the estimate is an addition
     * to the authoritative workbook data, and the next sync retries it.
     */
    private suspend fun syncEstimates(today: LocalDate) {
        val archive = archive ?: return
        val current = YearMonth.from(today)
        val previous = current.minusMonths(1)

        val months = repository.monthsWithActivity()
            .mapNotNull { month -> runCatching { YearMonth.parse(month) }.getOrNull() }
            .distinct()
        if (months.isEmpty()) return

        val wanted = mutableListOf<YearMonth>()
        for (month in months) {
            val fetch = when {
                month == current || month == previous -> true
                else -> !archive.hasEstimate(month.toString())
            }
            if (fetch) wanted += month
        }
        if (wanted.isEmpty()) return

        currentCoroutineContext().ensureActive()
        val session = try {
            client.openRoyaltySession()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        }

        for (month in wanted) {
            currentCoroutineContext().ensureActive()
            try {
                val body = client.downloadMonthEstimates(month, session)
                archive.writeEstimate(month.toString(), body)
                repository.ingestEstimate(
                    month = month.toString(),
                    body = body,
                    fallbackCurrency = session.baseCurrency,
                    kenpRate = session.kenpRate,
                )
            } catch (expired: KdpException.SessionExpired) {
                // The whole session is gone; stop instead of failing each month.
                return
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the other months; a later sync retries this one.
            }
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
        const val MIN_INTERVAL_MS = 60L * 60L * 1000L
        private const val DAY_MS = 24L * 60L * 60L * 1000L
        private const val MONTH_CHUNK_MONTHS = 12L
    }
}

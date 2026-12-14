package eu.logophilia.embers.data.sync

import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.db.SyncStateEntity
import eu.logophilia.embers.data.db.SyncStateDao
import eu.logophilia.embers.data.kdp.KdpClient
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class SyncPhase { MONTHLY, DOWNLOADING, READING, FINISHING }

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
}

/**
 * Walks KDP day windows from [FLOOR] to today, persisting the cursor after each
 * successful window so a killed process resumes instead of restarting.
 *
 * The monthly report is seeded once for history, then refreshed daily. Daily
 * reports overlap the last week so KDP revisions replace stale rows.
 */
class SyncEngine(
    private val repository: EmbersRepository,
    private val client: KdpClient,
    private val stateDao: SyncStateDao,
    private val clock: Clock = Clock.systemDefaultZone(),
) {

    private val mutex = Mutex()

    private val _progress = MutableStateFlow<SyncProgress?>(null)
    val progress: StateFlow<SyncProgress?> = _progress.asStateFlow()

    suspend fun sync(): SyncOutcome = mutex.withLock {
        val now = clock.millis()
        var state = stateDao.get() ?: SyncStateEntity()

        val lastSync = state.lastSyncAt
        if (state.backfillComplete && lastSync != null && now - lastSync < MIN_INTERVAL_MS) {
            return SyncOutcome.TooSoon(lastSync + MIN_INTERVAL_MS)
        }

        try {
            state = seedMonthlyIfNeeded(state, now)
            val (walked, windows) = walkDays(state)
            state = walked.copy(lastSyncAt = now)
            stateDao.save(state)
            _progress.value = SyncProgress(SyncPhase.FINISHING)
            return SyncOutcome.Success(windows)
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
        val start = if (state.monthlySeedDone) {
            today.withDayOfMonth(1).minusMonths(1)
        } else {
            SUMMARY_FLOOR
        }

        val bytes = client.downloadMonth(start, today)
        _progress.value = SyncProgress(SyncPhase.READING, start = start, end = today)
        repository.ingest(bytes.inputStream())

        return state.copy(
            monthlySeedDone = true,
            lastMonthlySyncAt = now,
        ).also { stateDao.save(it) }
    }

    private suspend fun walkDays(initial: SyncStateEntity): Pair<SyncStateEntity, Int> {
        var state = initial
        val today = today()
        val cursor = when {
            !state.backfillComplete -> state.backfillNext?.let(LocalDate::parse) ?: FLOOR
            else -> SyncPlanner.incrementalStart(
                newest = state.newestDayFetched?.let(LocalDate::parse),
                today = today,
            )
        }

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

    private fun today(): LocalDate = LocalDate.now(clock.withZone(ZONE))

    private fun earliest(current: String?, candidate: String): String =
        if (current == null || candidate < current) candidate else current

    private fun latest(current: String?, candidate: String): String =
        if (current == null || candidate > current) candidate else current

    companion object {
        val FLOOR: LocalDate = LocalDate.of(2024, 5, 1)
        private val SUMMARY_FLOOR: LocalDate = LocalDate.of(2024, 1, 1)
        private val ZONE: ZoneId = ZoneId.of("America/Los_Angeles")
        private const val MIN_INTERVAL_MS = 60L * 60L * 1000L
        private const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}

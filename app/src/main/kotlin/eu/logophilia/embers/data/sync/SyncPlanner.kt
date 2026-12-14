package eu.logophilia.embers.data.sync

import java.time.LocalDate

/**
 * Pure date arithmetic for the sync walk. KDP rejects any DAY request longer
 * than 90 days inclusive, so these rules are load-bearing and unit tested.
 */
object SyncPlanner {

    const val WINDOW_DAYS = 90L
    const val OVERLAP_DAYS = 7L

    /**
     * KDP opened in 2007. This is only a safety stop so a malformed response
     * can never make the backwards walk run forever; the normal stop is the
     * first 90-day window with no activity.
     */
    val EARLIEST: LocalDate = LocalDate.of(2007, 1, 1)

    fun windows(from: LocalDate, to: LocalDate): List<ClosedRange<LocalDate>> {
        if (from.isAfter(to)) return emptyList()
        val result = ArrayList<ClosedRange<LocalDate>>()
        var cursor = from
        while (!cursor.isAfter(to)) {
            val end = minOf(cursor.plusDays(WINDOW_DAYS - 1), to)
            result += cursor..end
            cursor = end.plusDays(1)
        }
        return result
    }

    /**
     * One backwards window ending at [end], at most [WINDOW_DAYS] inclusive and
     * clamped at [floor]. The first sync has no known start date, so it walks
     * these from today until a window comes back empty.
     */
    fun windowEndingAt(
        end: LocalDate,
        floor: LocalDate = EARLIEST,
    ): ClosedRange<LocalDate> {
        require(!end.isBefore(floor)) { "end $end is before floor $floor" }
        return maxOf(floor, end.minusDays(WINDOW_DAYS - 1))..end
    }

    /**
     * Where to resume after a completed backfill: continue after the newest
     * stored day, but always re-read the last [OVERLAP_DAYS] so revisions land.
     * If the gap is longer than the overlap, the earlier date wins.
     */
    fun incrementalStart(newest: LocalDate?, today: LocalDate): LocalDate {
        val resume = newest?.plusDays(1) ?: today.minusDays(OVERLAP_DAYS)
        return minOf(resume, today.minusDays(OVERLAP_DAYS)).coerceAtMost(today)
    }
}

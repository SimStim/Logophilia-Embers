package eu.logophilia.embers.data.sync

import java.time.LocalDate

/**
 * Pure date arithmetic for the sync walk. KDP rejects any DAY request longer
 * than 90 days inclusive, so these rules are load-bearing and unit tested.
 */
object SyncPlanner {

    const val WINDOW_DAYS = 90L
    const val OVERLAP_DAYS = 7L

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
     * Where to resume after a completed backfill: continue after the newest
     * stored day, but always re-read the last [OVERLAP_DAYS] so revisions land.
     * If the gap is longer than the overlap, the earlier date wins.
     */
    fun incrementalStart(newest: LocalDate?, today: LocalDate): LocalDate {
        val resume = newest?.plusDays(1) ?: today.minusDays(OVERLAP_DAYS)
        return minOf(resume, today.minusDays(OVERLAP_DAYS)).coerceAtMost(today)
    }
}

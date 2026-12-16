package eu.logophilia.embers.data.sync

import java.time.LocalDate

/**
 * Pure date arithmetic for the sync walk. KDP rejects any DAY request longer
 * than 90 days inclusive, so these rules are load-bearing and unit tested.
 */
object SyncPlanner {

    const val WINDOW_DAYS = 90L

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
     * Where a routine sync resumes: the day after the newest stored day.
     *
     * Today is always requested, even when it is already stored, because a
     * day's orders keep arriving until it is over. Past days are requested
     * only when they are missing: there is no overlap, so a sync that already
     * has yesterday does not download yesterday again. A gap of several
     * missing days is filled window by window.
     */
    fun incrementalStart(newest: LocalDate?, today: LocalDate): LocalDate {
        val next = newest?.plusDays(1) ?: today
        return next.coerceAtMost(today)
    }

    /**
     * The ranges whose daily report still needs its one final fetch.
     *
     * [dailySettledThrough] is the newest day already settled and [oldest] is
     * the first day the app has fetched. A null watermark means the history
     * has never been settled, so the pass starts at [oldest]. Nothing is
     * returned until a day is [SettlementPolicy.SETTLE_AFTER_DAYS] old.
     */
    fun settlementWindows(
        dailySettledThrough: LocalDate?,
        oldest: LocalDate?,
        today: LocalDate,
    ): List<ClosedRange<LocalDate>> {
        val settleThrough = SettlementPolicy.settledThrough(today)
        val from = dailySettledThrough?.plusDays(1) ?: oldest ?: return emptyList()
        return windows(from, settleThrough)
    }
}

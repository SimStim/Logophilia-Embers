package eu.logophilia.embers.data.sync

import java.time.LocalDate

/**
 * Decides which DAY workbook requests the routine forward walk still needs.
 *
 * Today is always requested, even when a marker exists: its orders, KENP and
 * order royalties keep arriving until the day is over. A past day in the
 * recent window is requested only while it has no finalized marker (a
 * successful fetch made once the day is at least
 * [DailyConsolidationPolicy.CONSOLIDATE_AFTER_DAYS] days old). Days at or
 * before [SettlementPolicy.settledThrough] are owned by the 65-day settlement
 * pass and are never requested here.
 *
 * Missing markers are checked across the whole recent window, not only the day
 * after the newest stored day, so a user who skipped several syncs catches up
 * every unfinalized day. Each contiguous run of needed days becomes a request
 * of at most 90 days. [oldest] bounds the window on the low side; a null value
 * (an empty account before its first activity) limits the routine sync to
 * today.
 */
internal fun planLogDays(
    today: LocalDate,
    oldest: LocalDate?,
    finalizedDays: Set<LocalDate>,
    settledDays: Set<LocalDate> = emptySet(),
): List<ClosedRange<LocalDate>> {
    val recentStart = SettlementPolicy.settledThrough(today).plusDays(1)
    val start = oldest?.let { maxOf(it, recentStart) } ?: today
    val needed = mutableListOf<LocalDate>()
    if (!start.isAfter(today)) {
        var date = start
        while (date.isBefore(today)) {
            if (date !in finalizedDays && date !in settledDays) needed += date
            date = date.plusDays(1)
        }
    }
    needed += today

    val ranges = mutableListOf<ClosedRange<LocalDate>>()
    var runStart: LocalDate? = null
    var previous: LocalDate? = null
    for (day in needed) {
        val first = runStart
        if (first == null) {
            runStart = day
            previous = day
        } else if (previous?.plusDays(1) == day) {
            previous = day
        } else {
            ranges += SyncPlanner.windows(first, previous!!)
            runStart = day
            previous = day
        }
    }
    runStart?.let { ranges += SyncPlanner.windows(it, previous!!) }
    return ranges
}

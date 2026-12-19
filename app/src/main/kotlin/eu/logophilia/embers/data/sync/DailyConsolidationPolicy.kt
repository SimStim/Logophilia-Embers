package eu.logophilia.embers.data.sync

import java.time.LocalDate

/**
 * When routine daily data is considered consolidated ([finalizedAt]).
 *
 * A day is re-fetched while it is still within this window so late updates and
 * time-zone differences have time to land. Only a successful fetch made once
 * the day is at least [CONSOLIDATE_AFTER_DAYS] old may set the consolidated
 * marker. With the three-day setting, a fetch on 17 December consolidates
 * 14 December and leaves 15 December unfinalized.
 */
internal object DailyConsolidationPolicy {

    /** Days after a day's date before its routine daily values are consolidated. */
    const val CONSOLIDATE_AFTER_DAYS = 3L

    /** Newest day that a successful fetch on [today] may mark consolidated. */
    fun consolidatedThrough(today: LocalDate): LocalDate =
        today.minusDays(CONSOLIDATE_AFTER_DAYS)

    /** True when a successful fetch on [today] may consolidate [date]. */
    fun canConsolidate(date: LocalDate, today: LocalDate): Boolean =
        !date.isAfter(consolidatedThrough(today))
}

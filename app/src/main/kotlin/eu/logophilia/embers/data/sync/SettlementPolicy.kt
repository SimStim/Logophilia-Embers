package eu.logophilia.embers.data.sync

import java.time.LocalDate
import java.time.YearMonth

/**
 * When downloaded data stops changing.
 *
 * KDP keeps revising a day's orders and a month's royalties after the period
 * ends. Both are treated as final after the same cutoff, so one constant keeps
 * the daily report and the royalty estimate settlement in step.
 */
internal object SettlementPolicy {

    /** Days after a period ends before its data is final. */
    const val SETTLE_AFTER_DAYS = 65L

    /** The newest day whose report is final as of [today]. */
    fun settledThrough(today: LocalDate): LocalDate = today.minusDays(SETTLE_AFTER_DAYS)

    /** True once [month] has been closed long enough for its estimates to be final. */
    fun settleable(month: YearMonth, today: LocalDate): Boolean =
        !month.atEndOfMonth().plusDays(SETTLE_AFTER_DAYS).isAfter(today)
}

package eu.logophilia.embers.data.sync

import java.time.LocalDate
import java.time.YearMonth

/**
 * When downloaded data stops changing, and how far back daily royalty
 * backfills may reach.
 *
 * KDP keeps revising a day's orders and a month's royalties after the period
 * ends. The same cutoff keeps the daily report settlement, the monthly
 * settlement check and the daily royalty backfill hard cap in step; changing
 * [SETTLE_AFTER_DAYS] moves all of them together.
 */
internal object SettlementPolicy {

    /** Days after a period ends before its data is final. */
    const val SETTLE_AFTER_DAYS = 65L

    /** The newest day whose report is final as of [today]; also the backfill hard cap. */
    fun settledThrough(today: LocalDate): LocalDate = today.minusDays(SETTLE_AFTER_DAYS)

    /**
     * Oldest day invalidated by the manual refresh action. The routine open
     * window is `settledThrough + 1` through today (65 days); including the
     * settlement-cutoff day adds one extra day of overlap for timezone
     * differences.
     */
    fun invalidationStart(today: LocalDate): LocalDate = settledThrough(today)

    /** True once [month] has been closed long enough for its estimates to be final. */
    fun settleable(month: YearMonth, today: LocalDate): Boolean =
        !month.atEndOfMonth().plusDays(SETTLE_AFTER_DAYS).isAfter(today)
}

package eu.logophilia.embers.data

import java.time.LocalDate
import java.time.YearMonth

/** One month's dashboard totals, summed from the daily activity and royalty rows. */
data class MonthlyTotals(
    val paidEbooks: Double = 0.0,
    val freeEbooks: Double = 0.0,
    val kenp: Double = 0.0,
    /** Royalties keyed by ISO currency code. Never summed across currencies. */
    val royalties: Map<String, Double> = emptyMap(),
    /**
     * The royalties dashboard's Total column, summed across marketplaces and
     * already converted to the account's base currency. Null when KDP has no
     * estimate for the month, which is different from a zero month.
     */
    val royaltyTotal: Double? = null,
) {
    val isEmpty: Boolean
        get() = paidEbooks == 0.0 &&
            freeEbooks == 0.0 &&
            kenp == 0.0 &&
            royalties.values.all { it == 0.0 } &&
            (royaltyTotal ?: 0.0) == 0.0
}

/** A month and the one before it, ready for the Home comparison tables. */
data class MonthlyOverview(
    val currentMonth: YearMonth,
    val previousMonth: YearMonth,
    val current: MonthlyTotals,
    val previous: MonthlyTotals,
    /** Current month scaled to a whole month; null when it has no data yet. */
    val currentEstimate: MonthlyTotals? = null,
    /** Previous month scaled to a whole month; null when it has no data. */
    val previousEstimate: MonthlyTotals? = null,
    val currentDaysCovered: Int = 0,
    val previousDaysCovered: Int = 0,
    /**
     * The account's base currency for [MonthlyTotals.royaltyTotal], e.g. "USD".
     * Null when no estimate has been captured yet.
     */
    val baseCurrency: String? = null,
) {
    val isEmpty: Boolean get() = current.isEmpty && previous.isEmpty
}

/**
 * Days of [month] that the imported data covers, counted from the first of the
 * month through [coverageEnd]. A month that ends after the last imported day is
 * only partly covered; zero means no data at all.
 */
fun coveredDays(month: YearMonth, coverageEnd: LocalDate?): Int {
    if (coverageEnd == null) return 0
    if (coverageEnd.isBefore(month.atDay(1))) return 0
    val last = month.atEndOfMonth()
    return if (coverageEnd.isBefore(last)) coverageEnd.dayOfMonth else month.lengthOfMonth()
}

/**
 * Scale the totals collected so far up to the whole month: the daily average
 * multiplied by the number of days. A fully covered month comes back unchanged;
 * a month with no covered days has no estimate.
 */
fun MonthlyTotals.projectedTo(month: YearMonth, daysCovered: Int): MonthlyTotals? {
    if (daysCovered <= 0) return null
    val days = month.lengthOfMonth()
    if (daysCovered >= days) return this
    val factor = days.toDouble() / daysCovered
    return MonthlyTotals(
        paidEbooks = paidEbooks * factor,
        freeEbooks = freeEbooks * factor,
        kenp = kenp * factor,
        royalties = royalties.mapValues { (_, value) -> value * factor },
        royaltyTotal = royaltyTotal?.let { it * factor },
    )
}

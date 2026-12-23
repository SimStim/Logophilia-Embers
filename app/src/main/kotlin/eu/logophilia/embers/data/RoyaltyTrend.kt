package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.DailyRoyaltyRow
import eu.logophilia.embers.data.db.DailyRoyaltyTotalRow
import java.time.LocalDate

/**
 * One point in the rolling royalty chart. [total] is in the account's base
 * currency; [native] carries the day's local-currency amounts for the popover.
 */
data class RoyaltyTrendDay(
    val date: LocalDate,
    val total: Double,
    val native: Map<String, Double> = emptyMap(),
)

/** Rolling 30-day royalty trend, ending today, oldest first. */
data class RoyaltyTrend(
    val days: List<RoyaltyTrendDay> = emptyList(),
)

/**
 * Expands the sparse daily rows into one point per calendar day. Converted
 * totals are summed per day in the base currency; native storefront totals are
 * grouped by their local currency and never summed across codes. Absent days
 * are real zeros, so the chart stays continuous from the first install.
 */
internal fun buildRoyaltyTrend(
    start: LocalDate,
    totals: List<DailyRoyaltyTotalRow>,
    native: List<DailyRoyaltyRow>,
    count: Int = BOOK_TREND_POINTS,
): RoyaltyTrend {
    val totalByDate = totals.associate { it.date to it.amount }
    val nativeByDate = native
        .groupBy { it.date }
        .mapValues { (_, rows) ->
            rows.groupBy { it.currency }
                .mapValues { (_, currencyRows) -> currencyRows.sumOf { it.amount } }
                .filterValues { it != 0.0 }
        }
    return RoyaltyTrend(
        days = (0 until count).map { offset ->
            val date = start.plusDays(offset.toLong())
            val key = date.toString()
            RoyaltyTrendDay(
                date = date,
                total = totalByDate[key] ?: 0.0,
                native = nativeByDate[key].orEmpty(),
            )
        },
    )
}

package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.DailyActivityRow
import java.time.LocalDate

/** Book trends spans 30 days back from today, inclusive at both ends. */
const val BOOK_TREND_DAYS = 30

/** Today plus the 30 preceding days: the two labelled x-axis points are exact. */
const val BOOK_TREND_POINTS = BOOK_TREND_DAYS + 1

/** One day of workbook activity, summed across every title and marketplace. */
data class TrendDay(
    val date: LocalDate,
    val kindlePages: Double,
    val paidOrders: Double,
    val freeOrders: Double,
)

/**
 * The last [BOOK_TREND_DAYS] days for the Visual chart, ending today, so [days]
 * holds [BOOK_TREND_POINTS] points: today plus each of the 30 preceding days.
 * Days with no workbook row are real zeros, so the chart is always drawn and
 * a short or brand-new history reads as a flat baseline rather than an error.
 */
data class BookTrend(
    val days: List<TrendDay> = emptyList(),
)

/**
 * Expands the sparse workbook rows into one point per calendar day. An absent
 * day is a real zero in KDP's exports, not a missing measurement, so the chart
 * keeps the x-axis continuous.
 */
internal fun trendDays(
    rows: List<DailyActivityRow>,
    start: LocalDate,
    count: Int = BOOK_TREND_POINTS,
): List<TrendDay> {
    val byDate = rows.associateBy { it.date }
    return (0 until count).map { offset ->
        val date = start.plusDays(offset.toLong())
        val row = byDate[date.toString()]
        TrendDay(
            date = date,
            kindlePages = row?.pagesRead ?: 0.0,
            paidOrders = row?.paidUnits ?: 0.0,
            freeOrders = row?.freeUnits ?: 0.0,
        )
    }
}

package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.DailyActivityRow
import eu.logophilia.embers.data.db.DailyMarketplaceRoyaltyRow
import eu.logophilia.embers.data.db.DailyRoyaltyRow
import eu.logophilia.embers.data.db.DailyRoyaltyTotalRow
import java.time.LocalDate

/**
 * One day's Day-table totals. Orders and KENP come from the daily Log
 * workbooks; royalties come from the one-day marketplace snapshots, which
 * include KENP, in each marketplace's native currency. [royaltyTotal] is the
 * snapshot's converted total in the account's base currency, or null when no
 * snapshot exists for the day.
 */
data class DailyTotals(
    val date: LocalDate,
    val paidUnits: Double = 0.0,
    val freeUnits: Double = 0.0,
    val kenp: Double = 0.0,
    /** Royalties keyed by ISO currency code. Never summed across currencies. */
    val royalties: Map<String, Double> = emptyMap(),
    val royaltyTotal: Double? = null,
)

/** Three consecutive days ending at [currentDay], oldest first. */
data class DailyOverview(
    val currentDay: LocalDate,
    val days: List<DailyTotals>,
    /** The account's base currency for [DailyTotals.royaltyTotal], e.g. "EUR". */
    val baseCurrency: String? = null,
)

/**
 * Groups one-day marketplace totals into native currencies. A storefront whose
 * currency is unknown is skipped rather than guessed, and zero totals are left
 * out so the Day table can show a dash. Amounts in different currencies are
 * never added together.
 */
internal fun dailyRoyaltiesByCurrency(
    rows: List<DailyMarketplaceRoyaltyRow>,
): List<DailyRoyaltyRow> =
    rows.mapNotNull { row ->
        val currency = marketplaceCurrency(row.marketplace) ?: return@mapNotNull null
        if (row.amount == 0.0) return@mapNotNull null
        DailyRoyaltyRow(row.date, currency, row.amount)
    }
        .groupBy { it.date to it.currency }
        .map { (key, entries) ->
            DailyRoyaltyRow(
                date = key.first,
                currency = key.second,
                amount = entries.sumOf { it.amount },
            )
        }
        .filter { it.amount != 0.0 }

/**
 * Builds the three-day window from sparse DAO rows. A day with no activity row
 * is zero, matching how the Log treats an absent day. Royalties stay separate
 * per currency; the table never adds them together.
 */
internal fun buildDailyOverview(
    currentDay: LocalDate,
    activity: List<DailyActivityRow>,
    royalties: List<DailyRoyaltyRow>,
    convertedTotals: List<DailyRoyaltyTotalRow> = emptyList(),
    baseCurrency: String? = null,
): DailyOverview {
    val start = currentDay.minusDays(2)
    val startDate = start.toString()
    val endDate = currentDay.toString()

    val activityByDate = activity
        .filter { it.date in startDate..endDate }
        .associateBy { LocalDate.parse(it.date) }

    val royaltiesByDate = royalties
        .filter { it.date in startDate..endDate }
        .groupBy { LocalDate.parse(it.date) }
        .mapValues { (_, rows) ->
            rows.groupBy { it.currency }
                .mapValues { (_, currencyRows) -> currencyRows.sumOf { it.amount } }
                .filterValues { it != 0.0 }
        }

    val convertedByDate = convertedTotals
        .filter { it.date in startDate..endDate }
        .groupBy { LocalDate.parse(it.date) }
        .mapValues { (_, rows) -> rows.sumOf { it.amount } }

    return DailyOverview(
        currentDay = currentDay,
        days = (0L..2L).map { offset ->
            val date = start.plusDays(offset)
            val day = activityByDate[date]
            DailyTotals(
                date = date,
                paidUnits = day?.paidUnits ?: 0.0,
                freeUnits = day?.freeUnits ?: 0.0,
                kenp = day?.pagesRead ?: 0.0,
                royalties = royaltiesByDate[date].orEmpty(),
                royaltyTotal = convertedByDate[date],
            )
        },
        baseCurrency = baseCurrency,
    )
}

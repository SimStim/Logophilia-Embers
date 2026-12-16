package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.MarketplaceEstimateDayEntity
import eu.logophilia.embers.data.db.MarketplaceEstimateMonthEntity

/**
 * Sums one month's one-day marketplace snapshots back into the month-grain
 * table the Month dashboard reads. Daily rows are authoritative now; monthly
 * overview requests are no longer made.
 *
 * Native columns stay null when no day supplied a native figure, matching the
 * old monthly snapshot's "not captured" signal rather than inventing a zero.
 */
internal fun aggregateMarketplaceMonth(
    month: String,
    days: List<MarketplaceEstimateDayEntity>,
): List<MarketplaceEstimateMonthEntity> =
    days.groupBy { it.marketplace }
        .map { (marketplace, rows) ->
            MarketplaceEstimateMonthEntity(
                month = month,
                marketplace = marketplace,
                currency = rows.first().currency,
                amount = rows.sumOf { it.amount },
                orderAmount = rows.sumOf { it.orderAmount },
                pagesReadAmount = rows.sumOf { it.pagesReadAmount },
                nativeAmount = rows.sumNullable { it.nativeAmount },
                nativeOrderAmount = rows.sumNullable { it.nativeOrderAmount },
                nativePagesReadAmount = rows.sumNullable { it.nativePagesReadAmount },
                updatedAt = rows.maxOf { it.updatedAt },
            )
        }
        .sortedBy { it.marketplace }

private fun List<MarketplaceEstimateDayEntity>.sumNullable(
    selector: (MarketplaceEstimateDayEntity) -> Double?,
): Double? {
    val values = mapNotNull(selector)
    return if (values.isEmpty()) null else values.sum()
}

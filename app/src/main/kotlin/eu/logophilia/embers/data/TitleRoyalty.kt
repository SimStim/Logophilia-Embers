package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.TitleRoyaltyRow

data class CurrencyAmount(
    val currency: String,
    val amount: Double,
)

/**
 * One title in the Visual carousel.
 *
 * [amounts] are the native per-currency royalty totals, orders plus KENP, as
 * the royalties dashboard shows them. [rankAmount] is the sort key: KDP's
 * converted per-title estimate in the account's base currency.
 */
data class TitleRoyalty(
    val asin: String,
    val title: String,
    val amounts: List<CurrencyAmount>,
    val rankAmount: Double,
)

/**
 * Combines three snapshots into one entry per title.
 *
 * [native] is the preferred display source: one amount per storefront currency
 * from the royalties page's per-marketplace title table, including KENP. When a
 * month predates that table, [rows] (the native order workbook) is the display
 * fallback. A title with neither, such as a KENP-only title from an old sync,
 * falls back to its converted estimate so it is not dropped.
 *
 * Ranking always uses the converted [estimates] when the month has them. A
 * title missing from an otherwise populated estimate ranks last rather than
 * mixing a native sum into a converted order. Only a month with no estimates at
 * all falls back to the absolute native sum. Ties fall back to title so the
 * carousel order is stable.
 */
internal fun groupTitleRoyalties(
    rows: List<TitleRoyaltyRow>,
    estimates: List<TitleRoyaltyRow> = emptyList(),
    native: List<TitleRoyaltyRow> = emptyList(),
): List<TitleRoyalty> {
    val orderByAsin = rows.groupBy { it.asin }
    val nativeByAsin = native.groupBy { it.asin }
    val estimateByAsin = estimates.groupBy { it.asin }
    val estimatesAvailable = estimateByAsin.isNotEmpty()

    return (orderByAsin.keys + nativeByAsin.keys + estimateByAsin.keys)
        .mapNotNull { asin ->
            val orders = orderByAsin[asin].orEmpty()
            val nativeAmounts = nativeByAsin[asin].orEmpty()
            val estimate = estimateByAsin[asin].orEmpty()
            val display = when {
                nativeAmounts.isNotEmpty() -> nativeAmounts
                orders.isNotEmpty() -> orders
                else -> estimate
            }
            if (display.isEmpty()) return@mapNotNull null
            val title = nativeAmounts.firstOrNull()?.title
                ?: orders.firstOrNull()?.title
                ?: estimate.first().title

            TitleRoyalty(
                asin = asin,
                title = title,
                amounts = display
                    .sortedByDescending { it.amount }
                    .map { CurrencyAmount(it.currency, it.amount) },
                rankAmount = when {
                    estimate.isNotEmpty() -> estimate.sumOf { it.amount }
                    estimatesAvailable -> 0.0
                    nativeAmounts.isNotEmpty() -> nativeAmounts.sumOf { it.amount }
                    else -> orders.sumOf { it.amount }
                },
            )
        }
        .sortedWith(
            compareByDescending<TitleRoyalty> { it.rankAmount }
                .thenBy { it.title },
        )
}

package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.TitleRoyaltyRow

data class CurrencyAmount(
    val currency: String,
    val amount: Double,
)

/**
 * One title in the Visual carousel.
 *
 * [amounts] are the native per-currency order royalties, kept because they are
 * a useful region-by-region performance signal. [rankAmount] is the sort key:
 * when KDP's converted estimate exists it is orders plus pages read in the
 * account's base currency; otherwise it falls back to the absolute native sum.
 */
data class TitleRoyalty(
    val asin: String,
    val title: String,
    val amounts: List<CurrencyAmount>,
    val rankAmount: Double,
)

/**
 * Combines the native-currency order rows with the base-currency estimate rows
 * into one entry per title.
 *
 * A title that has native rows keeps showing those currencies. A KENP-only
 * title has no native rows, so its estimate (already in the base currency) is
 * what the card displays. Ranking always uses the estimate when one exists.
 * Ties fall back to title so the carousel order is stable.
 */
internal fun groupTitleRoyalties(
    rows: List<TitleRoyaltyRow>,
    estimates: List<TitleRoyaltyRow> = emptyList(),
): List<TitleRoyalty> {
    val nativeByAsin = rows.groupBy { it.asin }
    val estimateByAsin = estimates.groupBy { it.asin }

    return (nativeByAsin.keys + estimateByAsin.keys)
        .mapNotNull { asin ->
            val native = nativeByAsin[asin].orEmpty()
            val estimate = estimateByAsin[asin].orEmpty()
            val display = if (native.isNotEmpty()) native else estimate
            if (display.isEmpty()) return@mapNotNull null

            TitleRoyalty(
                asin = asin,
                title = (native.firstOrNull() ?: estimate.first()).title,
                amounts = display
                    .sortedByDescending { it.amount }
                    .map { CurrencyAmount(it.currency, it.amount) },
                rankAmount = if (estimate.isNotEmpty()) {
                    estimate.sumOf { it.amount }
                } else {
                    native.sumOf { it.amount }
                },
            )
        }
        .sortedWith(
            compareByDescending<TitleRoyalty> { it.rankAmount }
                .thenBy { it.title },
        )
}

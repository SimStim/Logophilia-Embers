package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.TitleRoyaltyRow

data class CurrencyAmount(
    val currency: String,
    val amount: Double,
)

/**
 * One title's royalties in a month, kept per currency because there is no
 * forex conversion. [total] is the absolute sum used only to rank the Visual
 * carousel; it is never shown as a converted figure.
 */
data class TitleRoyalty(
    val asin: String,
    val title: String,
    val amounts: List<CurrencyAmount>,
) {
    val total: Double = amounts.sumOf { it.amount }
}

/**
 * Groups per-currency rows into one entry per title and ranks by the absolute
 * sum. Ties fall back to title so the carousel order is stable.
 */
internal fun groupTitleRoyalties(rows: List<TitleRoyaltyRow>): List<TitleRoyalty> =
    rows.groupBy { it.asin }
        .map { (asin, titleRows) ->
            TitleRoyalty(
                asin = asin,
                title = titleRows.first().title,
                amounts = titleRows
                    .sortedByDescending { it.amount }
                    .map { CurrencyAmount(it.currency, it.amount) },
            )
        }
        .sortedWith(
            compareByDescending<TitleRoyalty> { it.total }
                .thenBy { it.title },
        )

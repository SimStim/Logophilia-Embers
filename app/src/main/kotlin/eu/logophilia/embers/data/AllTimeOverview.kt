package eu.logophilia.embers.data

import java.time.LocalDate
import java.util.Locale

/**
 * All-time performance over every stored day, summed directly from the daily
 * activity and marketplace snapshot tables. Royalties stay separate per native
 * currency; [royaltyTotal] is the converted base-currency total, or null when
 * no daily marketplace snapshot has been captured yet.
 */
data class AllTimeTotals(
    val paidEbooks: Double = 0.0,
    val freeEbooks: Double = 0.0,
    val kenp: Double = 0.0,
    val royalties: Map<String, Double> = emptyMap(),
    val royaltyTotal: Double? = null,
    val baseCurrency: String? = null,
)

/**
 * One title in Ever's BSR-ranked carousel; a null paid [bsr] sorts last.
 * [freeBsr] is display-only and never affects the ranking. The dates are the
 * respective best-rank days shown in the BSR popover.
 */
data class EverTitle(
    val asin: String,
    val title: String,
    val bsr: Int?,
    val freeBsr: Int? = null,
    val bsrDate: LocalDate? = null,
    val freeBsrDate: LocalDate? = null,
)

/** One title in Ever's all-time KENP carousel; [pages] is 0 when never read. */
data class EverKenpTitle(
    val asin: String,
    val title: String,
    val pages: Double,
)

/** One title in Ever's all-time royalty carousel, with its base-currency total. */
data class EverRoyaltyTitle(
    val asin: String,
    val title: String,
    val amount: Double,
    val currency: String,
)

/** Highest lifetime KENP pages first; ties by title then ASIN. */
internal fun sortEverKenpTitles(titles: List<EverKenpTitle>): List<EverKenpTitle> =
    titles.sortedWith(
        compareByDescending<EverKenpTitle> { it.pages }
            .thenBy { it.title.lowercase(Locale.getDefault()) }
            .thenBy { it.asin },
    )

/** Highest all-time base-currency royalties first; ties by title then ASIN. */
internal fun sortEverRoyaltyTitles(titles: List<EverRoyaltyTitle>): List<EverRoyaltyTitle> =
    titles.sortedWith(
        compareByDescending<EverRoyaltyTitle> { it.amount }
            .thenBy { it.title.lowercase(Locale.getDefault()) }
            .thenBy { it.asin },
    )

/**
 * Lower BSR is better. Paid BSR is the primary key; titles without a paid BSR
 * sort after every paid-ranked title and use their free BSR as the secondary
 * key. Titles with neither rank sort last.
 */
internal fun sortEverTitlesByBsr(titles: List<EverTitle>): List<EverTitle> =
    titles.sortedWith(
        compareBy<EverTitle> { title ->
            when {
                title.bsr != null -> 0
                title.freeBsr != null -> 1
                else -> 2
            }
        }
            .thenBy { it.bsr?.toLong() ?: it.freeBsr?.toLong() ?: Long.MAX_VALUE }
            .thenBy { it.title.lowercase(Locale.getDefault()) }
            .thenBy { it.asin },
    )

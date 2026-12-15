package eu.logophilia.embers.data

/**
 * The best paid Sales Rank the app has seen for one ASIN.
 *
 * A null [bestPaidRank] means Author Central answered but had no paid history
 * for the title; a missing [TitleBsr] means the title has not been checked yet.
 * Both add no rank to the Log view's title.
 */
data class TitleBsr(
    val asin: String,
    val bestPaidRank: Int?,
    val bestPaidDate: String?,
    val fetchedAt: Long,
)

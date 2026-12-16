package eu.logophilia.embers.data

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

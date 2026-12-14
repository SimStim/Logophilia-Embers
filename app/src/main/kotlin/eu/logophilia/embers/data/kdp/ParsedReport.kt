package eu.logophilia.embers.data.kdp

enum class Grain { DAY, MONTH }

data class ParsedOrder(
    val date: String,
    val title: String,
    val author: String,
    val asin: String,
    val marketplace: String,
    val paidUnits: Double,
    val freeUnits: Double,
)

data class ParsedKenp(
    val date: String,
    val title: String,
    val author: String,
    val asin: String,
    val marketplace: String,
    val pagesRead: Double,
    val pagesListened: Double,
)

data class ParsedRoyalty(
    val date: String,
    val title: String,
    val author: String,
    val asin: String,
    val marketplace: String,
    val format: String,
    val royaltyType: String,
    val transactionType: String,
    val unitsSold: Double,
    val unitsRefunded: Double,
    val netUnits: Double,
    val royalty: Double,
    val currency: String,
)

data class ParsedSummary(
    val month: String,
    val paidUnitsEbook: Double,
    val freeUnitsEbook: Double,
    val netUnitsPaperback: Double,
    val netUnitsHardcover: Double,
    val netUnitsAudiobook: Double,
    val kollBorrows: Double?,
    val kenp: Double,
    val royalties: Map<String, Double>,
)

data class ParsedReport(
    val grain: Grain,
    val orders: List<ParsedOrder>,
    val kenp: List<ParsedKenp>,
    val royalties: List<ParsedRoyalty>,
    val summary: List<ParsedSummary>,
    val warnings: List<String> = emptyList(),
) {
    val isEmpty: Boolean
        get() = orders.isEmpty() && kenp.isEmpty() && royalties.isEmpty() && summary.isEmpty()

    /**
     * The Summary sheet is range-scoped and may contain no rows at all for a
     * quiet range, so it cannot decide whether a range had activity. Detail
     * rows can. Used by the backwards backfill to find the first sale.
     */
    val hasActivity: Boolean
        get() = orders.isNotEmpty() || kenp.isNotEmpty() || royalties.isNotEmpty()
}

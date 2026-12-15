package eu.logophilia.embers.data.kdp

import org.json.JSONArray
import org.json.JSONObject

/**
 * One title/format bin from `POST /reports/royalties/table/titles`, already in
 * the account's base currency.
 *
 * [orderRoyalty] is everything on the row that is not pages read. KDP reports
 * the row total and the pages-read share separately, so the order share is
 * derived from those two; adding the shares back gives the exact figure the
 * royalties page displays.
 */
data class ParsedEstimate(
    val month: String,
    val asin: String,
    val format: String,
    val currency: String,
    val orderRoyalty: Double,
    val pagesReadRoyalty: Double,
) {
    val totalRoyalty: Double get() = orderRoyalty + pagesReadRoyalty
}

data class ParsedEstimateReport(
    val month: String,
    val currency: String,
    val kenpRate: Double,
    val rows: List<ParsedEstimate>,
    val warnings: List<String> = emptyList(),
)

/**
 * Parses the JSON histogram behind the KDP royalties page.
 *
 * The page groups by `bin`, which is a colon-separated set of format slots:
 * `DIGITAL=<asin>:PRINT=<asin>:HARDCOVER=<asin>:TANDEM=<asin>`. Usually only one
 * slot is filled. The leading format and ASIN identify the row; the trailing
 * empty slots are meaningless.
 */
class RoyaltyEstimateParser {

    fun parse(
        month: String,
        body: String,
        fallbackCurrency: String? = null,
        kenpRate: Double = 1.0,
    ): ParsedEstimateReport {
        val histogram = JSONObject(body).optJSONObject("histogram")
            ?: return ParsedEstimateReport(month, fallbackCurrency.orEmpty(), kenpRate, emptyList())
        val props = histogram.optJSONObject("props")
        val currency = props?.optString("preferredCurrency")
            ?.takeIf { it.isNotBlank() }
            ?: fallbackCurrency.orEmpty()

        val warnings = mutableListOf<String>()
        val rows = mutableListOf<ParsedEstimate>()
        val data = histogram.optJSONArray("data") ?: JSONArray()

        for (index in 0 until data.length()) {
            val item = data.optJSONObject(index) ?: continue
            val bin = item.optString("bin")
            val identity = estimateIdentity(bin)
            if (identity == null) {
                warnings += "Skipped royalty bin without a usable ASIN: $bin"
                continue
            }
            val values = item.optJSONObject("values") ?: JSONObject()
            val (format, asin) = identity

            val total = values.optDoubleOrNull("TotalRoyalties")
            val pages = values.optDoubleOrNull("PagesReadRoyalties") ?: 0.0
            val order = if (total != null) {
                total - pages
            } else {
                // A shape we have not seen: sum the order components we know,
                // never the marketplace-native or pages-read columns.
                ORDER_COMPONENTS.sumOf { values.optDoubleOrNull(it) ?: 0.0 }
            }

            rows += ParsedEstimate(
                month = month,
                asin = asin,
                format = format,
                currency = currency,
                orderRoyalty = order,
                pagesReadRoyalty = pages,
            )
        }

        return ParsedEstimateReport(
            month = month,
            currency = currency,
            kenpRate = kenpRate,
            rows = rows,
            warnings = warnings,
        )
    }

    companion object {
        private val KNOWN_FORMATS =
            setOf("DIGITAL", "PRINT", "KINDLE", "PAPERBACK", "HARDCOVER", "KENPC", "TANDEM")

        private val ORDER_COMPONENTS = listOf(
            "DigitalRoyalties",
            "PaperbackRoyalties",
            "HardcoverRoyalties",
            "TandemRoyalties",
            "AudiobookRoyalties",
            "AudiobookRetailRoyalties",
        )

        /**
         * The first non-empty format slot. A bracketed value means KDP has
         * metadata integration on and the value is an internal title id, not an
         * ASIN; those cannot be joined to the workbook titles, so they are
         * ignored rather than guessed.
         */
        internal fun estimateIdentity(bin: String): Pair<String, String>? {
            for (segment in bin.split(':')) {
                val equals = segment.indexOf('=')
                if (equals <= 0) continue
                val format = segment.substring(0, equals)
                if (format !in KNOWN_FORMATS) continue
                val asin = segment.substring(equals + 1)
                if (asin.isBlank() || asin.startsWith("[")) continue
                return format to asin
            }
            return null
        }
    }
}

private fun JSONObject.optDoubleOrNull(name: String): Double? =
    if (has(name) && !isNull(name)) optDouble(name) else null

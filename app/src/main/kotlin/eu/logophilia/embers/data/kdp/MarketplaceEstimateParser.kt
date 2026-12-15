package eu.logophilia.embers.data.kdp

import org.json.JSONArray
import org.json.JSONObject

/** One marketplace bin from `marketplaceOverviewV2`, in the base currency. */
data class ParsedMarketplaceEstimate(
    val marketplace: String,
    val amount: Double,
)

data class ParsedMarketplaceEstimateReport(
    val month: String,
    val currency: String,
    val rows: List<ParsedMarketplaceEstimate>,
    val warnings: List<String> = emptyList(),
)

/**
 * Parses the histogram behind the royalties dashboard's marketplace pie.
 *
 * Each bin is a marketplace id such as `Amazon.co.uk`, and the value we want is
 * `TotalRoyaltiesInPreferredCurrency`: order royalties plus KENP, already
 * converted by KDP. That is the same number the dashboard displays, so the pie
 * no longer has to sum native order rows and understate read-heavy regions.
 *
 * Zero rows are kept. KDP includes marketplaces that only had a tiny page read,
 * and the legend should show them at 0% rather than silently dropping them.
 */
class MarketplaceEstimateParser {

    fun parse(
        month: String,
        body: String,
        fallbackCurrency: String? = null,
    ): ParsedMarketplaceEstimateReport {
        val histogram = JSONObject(body).optJSONObject("histogram")
            ?: return ParsedMarketplaceEstimateReport(
                month = month,
                currency = fallbackCurrency.orEmpty(),
                rows = emptyList(),
            )
        val currency = histogram.optJSONObject("props")
            ?.optString("preferredCurrency")
            ?.takeIf { it.isNotBlank() }
            ?: fallbackCurrency.orEmpty()

        val warnings = mutableListOf<String>()
        val totals = LinkedHashMap<String, Double>()
        val data = histogram.optJSONArray("data") ?: JSONArray()

        for (index in 0 until data.length()) {
            val item = data.optJSONObject(index) ?: continue
            val marketplace = item.optString("bin").trim()
            if (marketplace.isBlank()) {
                warnings += "Skipped marketplace bin without an id"
                continue
            }
            val values = item.optJSONObject("values") ?: JSONObject()
            val amount = values.preferredCurrencyTotal()
            if (amount == null) {
                warnings += "Marketplace $marketplace had no preferred-currency total"
            }
            totals[marketplace] = (totals[marketplace] ?: 0.0) + (amount ?: 0.0)
        }

        return ParsedMarketplaceEstimateReport(
            month = month,
            currency = currency,
            rows = totals.map { (marketplace, amount) ->
                ParsedMarketplaceEstimate(marketplace, amount)
            },
            warnings = warnings,
        )
    }
}

/**
 * KDP always sends the total, but an older or partial response may only carry
 * the order and pages-read pieces. Summing those two is still the base-currency
 * estimate; never fall back to the native `TotalMarketplaceRoyalties`.
 */
private fun JSONObject.preferredCurrencyTotal(): Double? {
    optDoubleOrNull("TotalRoyaltiesInPreferredCurrency")?.let { return it }

    val digital = optDoubleOrNull("MarketplaceDigitalRoyaltiesInPreferredCurrency")
    val pages = optDoubleOrNull("MarketplacePagesReadRoyaltiesInPreferredCurrency")
    if (digital == null && pages == null) return null
    return (digital ?: 0.0) + (pages ?: 0.0)
}

private fun JSONObject.optDoubleOrNull(name: String): Double? =
    if (has(name) && !isNull(name)) optDouble(name) else null

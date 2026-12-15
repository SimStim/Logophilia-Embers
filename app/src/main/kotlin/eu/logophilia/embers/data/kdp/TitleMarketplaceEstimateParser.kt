package eu.logophilia.embers.data.kdp

import eu.logophilia.embers.data.marketplaceCurrency
import org.json.JSONArray
import org.json.JSONObject

/**
 * One title's native-currency estimate in one marketplace. Unlike
 * [ParsedEstimate], [amount] is `TotalMarketplaceRoyalties`: orders plus KENP in
 * the storefront's own currency. That is what KDP shows under the title, and it
 * is why the carousel can display `$5.08` and `£0.86` for the same book.
 */
data class ParsedTitleMarketplaceEstimate(
    val month: String,
    val asin: String,
    val marketplace: String,
    val currency: String,
    val amount: Double,
    val orderAmount: Double,
    val pagesReadAmount: Double,
    /** The same row converted to the account's base currency. */
    val convertedAmount: Double,
)

data class ParsedTitleMarketplaceEstimateReport(
    val month: String,
    val marketplace: String,
    val currency: String,
    val rows: List<ParsedTitleMarketplaceEstimate>,
    val warnings: List<String> = emptyList(),
)

/**
 * Parses `table/titles` after it has been filtered to a single marketplace.
 *
 * The unfiltered table mixes storefront native amounts, so it cannot label a
 * per-title figure with a currency. Asking KDP for one marketplace at a time
 * gives the native total (`TotalMarketplaceRoyalties`), its order and KENP
 * shares, and the converted figure (`TotalRoyalties`) side by side.
 *
 * Rows are aggregated by ASIN because one marketplace can return several
 * format bins for the same title. Zero rows are kept so a later replay can
 * rebuild the same snapshot; the display query drops them.
 */
class TitleMarketplaceEstimateParser {

    fun parse(
        month: String,
        marketplace: String,
        body: String,
        fallbackCurrency: String? = null,
    ): ParsedTitleMarketplaceEstimateReport {
        val currency = marketplaceCurrency(marketplace)
            ?: fallbackCurrency
            ?: ""
        val histogram = JSONObject(body).optJSONObject("histogram")
            ?: return ParsedTitleMarketplaceEstimateReport(
                month = month,
                marketplace = marketplace,
                currency = currency,
                rows = emptyList(),
            )

        val warnings = mutableListOf<String>()
        val totals = LinkedHashMap<String, NativeRoyalties>()
        val data = histogram.optJSONArray("data") ?: JSONArray()

        for (index in 0 until data.length()) {
            val item = data.optJSONObject(index) ?: continue
            val bin = item.optString("bin")
            val identity = RoyaltyEstimateParser.estimateIdentity(bin)
            if (identity == null) {
                warnings += "Skipped title bin without a usable ASIN: $bin"
                continue
            }
            val values = item.optJSONObject("values") ?: JSONObject()
            val royalties = values.nativeRoyalties()
            if (royalties == null) {
                warnings += "Title ${identity.second} had no native total"
                continue
            }
            val asin = identity.second
            totals[asin] = (totals[asin] ?: NativeRoyalties.ZERO) + royalties
        }

        return ParsedTitleMarketplaceEstimateReport(
            month = month,
            marketplace = marketplace,
            currency = currency,
            rows = totals.map { (asin, royalties) ->
                ParsedTitleMarketplaceEstimate(
                    month = month,
                    asin = asin,
                    marketplace = marketplace,
                    currency = currency,
                    amount = royalties.total,
                    orderAmount = royalties.orders,
                    pagesReadAmount = royalties.pagesRead,
                    convertedAmount = royalties.converted,
                )
            },
            warnings = warnings,
        )
    }
}

private data class NativeRoyalties(
    val orders: Double,
    val pagesRead: Double,
    val converted: Double,
) {
    val total: Double get() = orders + pagesRead

    operator fun plus(other: NativeRoyalties) = NativeRoyalties(
        orders = orders + other.orders,
        pagesRead = pagesRead + other.pagesRead,
        converted = converted + other.converted,
    )

    companion object {
        val ZERO = NativeRoyalties(0.0, 0.0, 0.0)
    }
}

/**
 * Reads the native total and its shares. KDP omits a component that is exactly
 * zero, so a missing side is derived from the total. When the total itself is
 * absent, the components are summed. A row with only a converted figure is not
 * a native amount and is skipped rather than relabelled.
 */
private fun JSONObject.nativeRoyalties(): NativeRoyalties? {
    val total = optDoubleOrNull("TotalMarketplaceRoyalties")
    val orders = optDoubleOrNull("MarketplaceDigitalRoyalties")
    val pages = optDoubleOrNull("MarketplacePagesReadRoyalties")
    val converted = optDoubleOrNull("TotalRoyalties") ?: 0.0

    if (total == null && orders == null && pages == null) return null

    if (total != null) {
        return NativeRoyalties(
            orders = orders ?: (total - (pages ?: 0.0)),
            pagesRead = pages ?: (total - (orders ?: 0.0)),
            converted = converted,
        )
    }

    return NativeRoyalties(
        orders = orders ?: 0.0,
        pagesRead = pages ?: 0.0,
        converted = converted,
    )
}

private fun JSONObject.optDoubleOrNull(name: String): Double? =
    if (has(name) && !isNull(name)) optDouble(name) else null

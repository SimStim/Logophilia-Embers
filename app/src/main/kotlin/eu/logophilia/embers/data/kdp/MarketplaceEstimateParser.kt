package eu.logophilia.embers.data.kdp

import org.json.JSONArray
import org.json.JSONObject

/**
 * One marketplace bin from `marketplaceOverviewV2`, in the base currency.
 *
 * [amount] is the total; [orderAmount] and [pagesReadAmount] are its order and
 * KENP (Kindle+) shares. The shares are kept so a second pie can split the same
 * month's royalties without re-fetching anything.
 */
data class ParsedMarketplaceEstimate(
    val marketplace: String,
    val amount: Double,
    val orderAmount: Double,
    val pagesReadAmount: Double,
    /** The storefront's own total, including print and KENP; null when absent. */
    val nativeAmount: Double? = null,
    val nativeOrderAmount: Double? = null,
    val nativePagesReadAmount: Double? = null,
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
 * and the view decides whether a zero belongs in the legend.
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
        val totals = LinkedHashMap<String, PreferredRoyalties>()
        val nativeTotals = LinkedHashMap<String, NativeMarketplaceRoyalties>()
        val data = histogram.optJSONArray("data") ?: JSONArray()

        for (index in 0 until data.length()) {
            val item = data.optJSONObject(index) ?: continue
            val marketplace = item.optString("bin").trim()
            if (marketplace.isBlank()) {
                warnings += "Skipped marketplace bin without an id"
                continue
            }
            val values = item.optJSONObject("values") ?: JSONObject()
            val royalties = values.preferredRoyalties()
            if (royalties == null) {
                warnings += "Marketplace $marketplace had no preferred-currency total"
            }
            totals[marketplace] = (totals[marketplace] ?: PreferredRoyalties.ZERO) + (royalties ?: PreferredRoyalties.ZERO)
            values.nativeMarketplaceRoyalties()?.let { native ->
                nativeTotals[marketplace] = (nativeTotals[marketplace] ?: NativeMarketplaceRoyalties.ZERO) + native
            }
        }

        return ParsedMarketplaceEstimateReport(
            month = month,
            currency = currency,
            rows = totals.map { (marketplace, royalties) ->
                val native = nativeTotals[marketplace]
                ParsedMarketplaceEstimate(
                    marketplace = marketplace,
                    amount = royalties.total,
                    orderAmount = royalties.orders,
                    pagesReadAmount = royalties.pagesRead,
                    nativeAmount = native?.total,
                    nativeOrderAmount = native?.orders,
                    nativePagesReadAmount = native?.pagesRead,
                )
            },
            warnings = warnings,
        )
    }
}

private data class PreferredRoyalties(
    val orders: Double,
    val pagesRead: Double,
) {
    val total: Double get() = orders + pagesRead

    operator fun plus(other: PreferredRoyalties) = PreferredRoyalties(
        orders = orders + other.orders,
        pagesRead = pagesRead + other.pagesRead,
    )

    companion object {
        val ZERO = PreferredRoyalties(0.0, 0.0)
    }
}

/**
 * The same marketplace totals in the storefront's own currency. This is the
 * number the royalties dashboard puts under "Total royalties" and the one the
 * Detail table needs; summing per-title rows instead would lose the cents that
 * KDP rounds away per title.
 */
private data class NativeMarketplaceRoyalties(
    val total: Double,
    val orders: Double,
    val pagesRead: Double,
) {
    operator fun plus(other: NativeMarketplaceRoyalties) = NativeMarketplaceRoyalties(
        total = total + other.total,
        orders = orders + other.orders,
        pagesRead = pagesRead + other.pagesRead,
    )

    companion object {
        val ZERO = NativeMarketplaceRoyalties(0.0, 0.0, 0.0)
    }
}

/**
 * Reads the base-currency total and its order and pages-read shares.
 *
 * KDP normally sends all three. When only the converted shares are present,
 * they are the total. When only the total is present, the native components
 * give a proportional split; without those, the row is treated as order-only
 * rather than guessed. Never fall back to the native
 * `TotalMarketplaceRoyalties`, which mixes currencies.
 */
private fun JSONObject.preferredRoyalties(): PreferredRoyalties? {
    val total = optDoubleOrNull("TotalRoyaltiesInPreferredCurrency")
    val orders = optDoubleOrNull("MarketplaceDigitalRoyaltiesInPreferredCurrency")
    val pages = optDoubleOrNull("MarketplacePagesReadRoyaltiesInPreferredCurrency")

    if (total == null && orders == null && pages == null) return null

    if (total != null) {
        if (orders == null && pages == null) {
            // Only the total is present. The native components give a
            // proportional split; without those, treat the row as order-only
            // rather than guess.
            val nativeOrders = optDoubleOrNull("MarketplaceDigitalRoyalties") ?: 0.0
            val nativePages = optDoubleOrNull("MarketplacePagesReadRoyalties") ?: 0.0
            val nativeTotal = nativeOrders + nativePages
            return if (nativeTotal > 0.0) {
                PreferredRoyalties(
                    orders = total * nativeOrders / nativeTotal,
                    pagesRead = total * nativePages / nativeTotal,
                )
            } else {
                PreferredRoyalties(total, 0.0)
            }
        }
        // KDP omits a component that is exactly zero, so the missing side is
        // the total minus the side that is present.
        return PreferredRoyalties(
            orders = orders ?: (total - (pages ?: 0.0)),
            pagesRead = pages ?: (total - (orders ?: 0.0)),
        )
    }

    return PreferredRoyalties(orders ?: 0.0, pages ?: 0.0)
}

/**
 * Reads `TotalMarketplaceRoyalties` and its shares. A component KDP omitted is
 * derived from the total; when the total itself is absent, the components are
 * summed. Null means the response carried no native figure at all, which is
 * different from a genuine zero and keeps old snapshots out of the native path.
 */
private fun JSONObject.nativeMarketplaceRoyalties(): NativeMarketplaceRoyalties? {
    val total = optDoubleOrNull("TotalMarketplaceRoyalties")
    val orders = optDoubleOrNull("MarketplaceDigitalRoyalties")
    val pages = optDoubleOrNull("MarketplacePagesReadRoyalties")
    if (total == null && orders == null && pages == null) return null

    val orderShare = orders ?: if (total != null) (total - (pages ?: 0.0)) else 0.0
    val pagesShare = pages ?: if (total != null) (total - (orders ?: 0.0)) else 0.0
    return NativeMarketplaceRoyalties(
        total = total ?: (orderShare + pagesShare),
        orders = orderShare,
        pagesRead = pagesShare,
    )
}

private fun JSONObject.optDoubleOrNull(name: String): Double? =
    if (has(name) && !isNull(name)) optDouble(name) else null

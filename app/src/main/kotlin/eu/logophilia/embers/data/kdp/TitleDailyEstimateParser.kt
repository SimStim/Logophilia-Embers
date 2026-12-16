package eu.logophilia.embers.data.kdp

import org.json.JSONArray
import org.json.JSONObject

/** One title/format bin's converted royalty for one day. */
data class ParsedTitleDailyEstimate(
    val date: String,
    val asin: String,
    val format: String,
    val currency: String,
    val orderRoyalty: Double,
    val pagesReadRoyalty: Double,
) {
    val totalRoyalty: Double get() = orderRoyalty + pagesReadRoyalty
}

data class ParsedTitleDailyEstimateReport(
    val month: String,
    val currency: String,
    val rows: List<ParsedTitleDailyEstimate>,
    val warnings: List<String> = emptyList(),
)

/**
 * Parses `chart/tooltip/titles`, the daily per-title histogram behind the
 * royalties page. A month-range request returns one histogram per day under
 * `nestedHistogram.histogramList[]`; each day's `title` is `YYYY-MM-DD` and its
 * `data[]` uses the same `bin` / `values` shape as `table/titles`.
 */
class TitleDailyEstimateParser {

    fun parse(
        month: String,
        body: String,
        fallbackCurrency: String? = null,
    ): ParsedTitleDailyEstimateReport {
        val nested = JSONObject(body).optJSONObject("nestedHistogram")
            ?: return ParsedTitleDailyEstimateReport(
                month = month,
                currency = fallbackCurrency.orEmpty(),
                rows = emptyList(),
            )
        val currency = nested.optJSONObject("props")
            ?.optString("preferredCurrency")
            ?.takeIf { it.isNotBlank() }
            ?: fallbackCurrency.orEmpty()

        val warnings = mutableListOf<String>()
        val totals = LinkedHashMap<Triple<String, String, String>, DailyRoyalties>()
        val days = nested.optJSONArray("histogramList") ?: JSONArray()

        for (dayIndex in 0 until days.length()) {
            val day = days.optJSONObject(dayIndex) ?: continue
            val date = day.optString("title").trim()
            if (!DATE.matches(date)) {
                warnings += "Skipped daily title histogram without a date: $date"
                continue
            }
            if (!date.startsWith("$month-")) {
                warnings += "Skipped daily title histogram outside $month: $date"
                continue
            }
            val data = day.optJSONArray("data") ?: JSONArray()
            for (index in 0 until data.length()) {
                val item = data.optJSONObject(index) ?: continue
                val bin = item.optString("bin")
                val identity = RoyaltyEstimateParser.estimateIdentity(bin)
                if (identity == null) {
                    warnings += "Skipped daily title bin without a usable ASIN: $bin"
                    continue
                }
                val values = item.optJSONObject("values") ?: JSONObject()
                val (format, asin) = identity
                val total = values.optDoubleOrNull("TotalRoyalties")
                val pages = values.optDoubleOrNull("PagesReadRoyalties") ?: 0.0
                val order = if (total != null) {
                    total - pages
                } else {
                    ORDER_COMPONENTS.sumOf { values.optDoubleOrNull(it) ?: 0.0 }
                }
                val key = Triple(date, asin, format)
                totals[key] = (totals[key] ?: DailyRoyalties.ZERO) +
                    DailyRoyalties(order = order, pagesRead = pages)
            }
        }

        return ParsedTitleDailyEstimateReport(
            month = month,
            currency = currency,
            rows = totals.map { (key, royalties) ->
                ParsedTitleDailyEstimate(
                    date = key.first,
                    asin = key.second,
                    format = key.third,
                    currency = currency,
                    orderRoyalty = royalties.order,
                    pagesReadRoyalty = royalties.pagesRead,
                )
            },
            warnings = warnings,
        )
    }

    private companion object {
        val DATE = Regex("""\d{4}-\d{2}-\d{2}""")

        val ORDER_COMPONENTS = listOf(
            "DigitalRoyalties",
            "PaperbackRoyalties",
            "HardcoverRoyalties",
            "TandemRoyalties",
            "AudiobookRoyalties",
            "AudiobookRetailRoyalties",
        )
    }
}

private data class DailyRoyalties(
    val order: Double,
    val pagesRead: Double,
) {
    operator fun plus(other: DailyRoyalties) = DailyRoyalties(
        order = order + other.order,
        pagesRead = pagesRead + other.pagesRead,
    )

    companion object {
        val ZERO = DailyRoyalties(0.0, 0.0)
    }
}

private fun JSONObject.optDoubleOrNull(name: String): Double? =
    if (has(name) && !isNull(name)) optDouble(name) else null

package eu.logophilia.embers.data.author

import java.time.LocalDate
import org.json.JSONObject

/** One daily historical Sales Rank point from Author Central. */
data class SalesRankPoint(
    val date: LocalDate,
    val rank: Int,
    val paid: Boolean,
)

/**
 * The daily history Author Central returns for one ASIN. Free-promotion days
 * carry a different rank scale, so they are kept separately and never used for
 * the paid best.
 */
data class SalesRankHistory(
    val asin: String,
    val points: List<SalesRankPoint>,
) {
    /** The best (lowest) paid rank in this history, or null when none exists. */
    fun bestPaid(): SalesRankPoint? =
        points.asSequence()
            .filter { it.paid }
            .minByOrNull { it.rank }

    /** The best (lowest) free-promotion rank, or null when none exists. */
    fun bestFree(): SalesRankPoint? =
        points.asSequence()
            .filterNot { it.paid }
            .minByOrNull { it.rank }
}

/**
 * Parses the internal Author Central response:
 *
 * ```json
 * {"data":{"<ASIN>":{"dataPoints":[{"date":"…","historicalSalesRank":123,"salesRankType":"PAID"}]}}}
 * ```
 *
 * Unknown or unclaimed ASINs are returned with an empty point list, not an
 * error. The page uses the same shape for them.
 */
internal fun parseSalesRankHistory(body: String): Map<String, SalesRankHistory> {
    val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyMap()
    val data = root.optJSONObject("data") ?: return emptyMap()

    val result = LinkedHashMap<String, SalesRankHistory>()
    val keys = data.keys()
    while (keys.hasNext()) {
        val asin = keys.next()
        val entry = data.optJSONObject(asin) ?: continue
        val rawPoints = entry.optJSONArray("dataPoints") ?: continue
        val points = ArrayList<SalesRankPoint>(rawPoints.length())

        for (index in 0 until rawPoints.length()) {
            val raw = rawPoints.optJSONObject(index) ?: continue
            val date = raw.optString("date")
                .take(10)
                .let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: continue
            val rank = raw.optInt("historicalSalesRank", 0)
            if (rank <= 0) continue
            points += SalesRankPoint(
                date = date,
                rank = rank,
                paid = raw.optString("salesRankType").equals("PAID", ignoreCase = true),
            )
        }

        result[asin] = SalesRankHistory(asin, points)
    }
    return result
}

private val BOOTSTRAP = Regex(
    """<script[^>]*\bid=["']__data__["'][^>]*>(.*?)</script>""",
    setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
)

/**
 * Reads the current Author Central identity from the page's `__data__`
 * bootstrap. The account can have more than one claim; the app deliberately
 * uses only the current/approved one, which is the page's own default.
 */
internal fun extractAuthorId(html: String): String? {
    val bootstrap = BOOTSTRAP.find(html)?.groupValues?.get(1) ?: return null
    val root = runCatching { JSONObject(bootstrap) }.getOrNull() ?: return null
    val claims = root.optJSONObject("account")?.optJSONArray("claims") ?: return null

    var fallback: String? = null
    for (index in 0 until claims.length()) {
        val claim = claims.optJSONObject(index) ?: continue
        val authorId = claim.optString("amazonAuthorId")
            .takeIf { it.isNotBlank() }
            ?: continue
        if (claim.optBoolean("current")) return authorId
        if (fallback == null && claim.optBoolean("approved")) fallback = authorId
    }
    return fallback
}

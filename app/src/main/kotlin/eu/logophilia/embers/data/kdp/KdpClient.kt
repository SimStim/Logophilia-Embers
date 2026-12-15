package eu.logophilia.embers.data.kdp

import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.auth.mergeCookieHeader
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

sealed class KdpException(message: String) : Exception(message) {
    data object NotConnected : KdpException("Connect your KDP account first")
    data object NotUnmetered : KdpException("Sync is only available over unmetered connections")
    data object SessionExpired : KdpException("The Amazon session has expired")
    data object NotAuthorized : KdpException("KDP Reports refused this Amazon account")
    data class Http(val code: Int) : KdpException("KDP responded with HTTP $code")
    data object ReportFailed : KdpException("Amazon could not build the report")
    data object Timeout : KdpException("Amazon is taking too long to build the report")
    data object NotAWorkbook : KdpException("Amazon returned something that is not a workbook")
}

/**
 * The values the royalties page itself needs: a CSRF token from the page
 * bootstrap, the account's base currency and the pages-read adjustment, plus
 * the catalogue size the page sends back on every table request.
 */
data class RoyaltySession(
    val csrfToken: String,
    val baseCurrency: String,
    val kenpRate: Double,
    val catalogSize: Int,
)

/**
 * Talks to the KDP Reports endpoints directly, with no browser.
 *
 * Two families are used:
 *
 * - `download/report/orders/...` returns a JSON envelope. While Amazon builds
 *   the file it answers `202 SCHEDULED`; once ready it carries a presigned S3
 *   URL. That URL must be fetched without any Amazon cookies: it is signed for
 *   the host only, and sending the session would leak it to a third party.
 * - `reports/royalties/table/titles` is the JSON histogram behind the royalties
 *   page. It is synchronous and needs the page's CSRF token, but it is the only
 *   source that carries the per-title KENP estimate.
 *
 * Amazon rotates `session-token` in `Set-Cookie`; every Amazon response is fed
 * back into [CookieStore] so a long backfill keeps working.
 */
class KdpClient(
    private val cookieStore: CookieStore,
    private val networkGate: () -> Boolean = { true },
    private val client: OkHttpClient = defaultClient(),
) {

    suspend fun downloadDay(start: LocalDate, end: LocalDate): ByteArray =
        download(start, end, Grain.DAY)

    suspend fun downloadMonth(start: LocalDate, end: LocalDate): ByteArray =
        download(start, end, Grain.MONTH)

    /**
     * Loads the royalties page once and reads the CSRF token, base currency and
     * pages-read rate from it. Returns [KdpException.SessionExpired] when Amazon
     * redirects to sign-in instead of serving the reports shell.
     */
    suspend fun openRoyaltySession(): RoyaltySession = withContext(Dispatchers.IO) {
        if (!networkGate()) throw KdpException.NotUnmetered
        if (cookieStore.load() == null) throw KdpException.NotConnected

        val pageRequest = amazonRequest(ROYALTIES_PAGE).get().build()
        val html = executeAmazon(pageRequest).use { response ->
            if (response.request.url.host != REPORTS_HOST) throw KdpException.SessionExpired
            if (response.code == 401 || response.code == 403) throw KdpException.NotAuthorized
            if (!response.isSuccessful) throw KdpException.Http(response.code)
            response.body.string()
        }

        val token = extractCsrfToken(html) ?: throw KdpException.SessionExpired
        val (currency, rate) = fetchPreferences(token)
        val catalogSize = fetchCatalogSize(token)

        RoyaltySession(
            csrfToken = token,
            baseCurrency = currency,
            kenpRate = rate,
            catalogSize = catalogSize,
        )
    }

    /**
     * The raw response body for one month's `table/titles` request. The caller
     * archives it verbatim and parses it separately, so a parser change can be
     * replayed without another download.
     */
    suspend fun downloadMonthEstimates(
        month: YearMonth,
        session: RoyaltySession,
    ): String = downloadRoyaltiesHistogram(
        endpoint = ESTIMATES_ENDPOINT,
        month = month,
        session = session,
        includeCatalogSize = true,
    )

    /**
     * The raw response body for one month's `marketplaceOverviewV2` request.
     * This is the royalties dashboard's marketplace pie, in the account's base
     * currency and including KENP, which the native order workbook cannot show.
     */
    suspend fun downloadMonthMarketplaceEstimates(
        month: YearMonth,
        session: RoyaltySession,
    ): String = downloadRoyaltiesHistogram(
        endpoint = MARKETPLACE_ESTIMATES_ENDPOINT,
        month = month,
        session = session,
        includeCatalogSize = false,
    )

    /**
     * One marketplace's slice of `table/titles`, in that storefront's native
     * currency. The unfiltered table mixes currencies, so this is the only way
     * to label a per-title amount correctly.
     */
    suspend fun downloadMonthTitleMarketplaceEstimates(
        month: YearMonth,
        marketplace: String,
        session: RoyaltySession,
    ): String = downloadRoyaltiesHistogram(
        endpoint = ESTIMATES_ENDPOINT,
        month = month,
        session = session,
        includeCatalogSize = true,
        filterBy = JSONObject().put("MARKETPLACE", JSONArray().put(marketplace)),
    )

    private suspend fun downloadRoyaltiesHistogram(
        endpoint: String,
        month: YearMonth,
        session: RoyaltySession,
        includeCatalogSize: Boolean,
        filterBy: JSONObject = JSONObject(),
    ): String = withContext(Dispatchers.IO) {
        if (!networkGate()) throw KdpException.NotUnmetered
        if (cookieStore.load() == null) throw KdpException.NotConnected

        val start = month.atDay(1)
        val end = month.atEndOfMonth()
        val payload = JSONObject().apply {
            put("startDate", "${start}T00:00:00Z")
            put("endDate", "${end}T23:59:59Z")
            put("preferredCurrency", session.baseCurrency)
            put("kenpRate", session.kenpRate)
            put("filterBy", filterBy)
            if (includeCatalogSize) put("catalogSize", session.catalogSize)
        }.toString()

        val request = amazonRequest(endpoint)
            .header("X-Csrf-Token", session.csrfToken)
            .header("Content-Type", "application/json")
            .header("Referer", ROYALTIES_PAGE)
            .header("Origin", BASE_URL)
            .post(payload.toRequestBody(JSON))
            .build()

        executeAmazon(request).use { response ->
            val text = response.body.string()
            if (response.code == 401 || response.code == 403) throw KdpException.SessionExpired
            if (!response.isSuccessful) throw KdpException.Http(response.code)

            val json = runCatching { JSONObject(text) }.getOrNull()
                ?: throw if (text.trimStart().startsWith("<")) {
                    KdpException.SessionExpired
                } else {
                    KdpException.ReportFailed
                }
            if (!json.has("histogram")) throw KdpException.ReportFailed
            text
        }
    }

    private suspend fun download(
        start: LocalDate,
        end: LocalDate,
        grain: Grain,
    ): ByteArray = withContext(Dispatchers.IO) {
        if (!networkGate()) throw KdpException.NotUnmetered
        if (cookieStore.load() == null) throw KdpException.NotConnected

        val payload = JSONObject().apply {
            put("reportStartDate", "${start}T00:00:00Z")
            put("reportEndDate", "${end}T23:59:59Z")
            put("reportGranularity", grain.name)
            put("reportType", "sales")
            put("authors", JSONObject.NULL)
            put("asins", JSONObject.NULL)
            put("formats", JSONObject.NULL)
            put("marketplaces", JSONObject.NULL)
            put("pricing", JSONObject.NULL)
            put("distribution", JSONObject.NULL)
        }.toString()

        var status = ""
        repeat(MAX_POLLS) {
            // A "temporarily not metered" link can flip back mid-run.
            if (!networkGate()) throw KdpException.NotUnmetered
            // Rebuild the request each poll: a rotated session-token must be
            // the one sent, not the one captured before the first 202.
            val request = amazonRequest(ENDPOINT)
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody(JSON))
                .build()
            val response = executeAmazon(request)

            response.use {
                val text = it.body.string()
                if (it.code == 400) throw KdpException.Http(400)
                // A signed-in Amazon account can still be refused by KDP. This is
                // the only unambiguous server-side signal for it, so keep it
                // distinct from an expired session and from a bad report range.
                if (it.code == 401 || it.code == 403) throw KdpException.NotAuthorized
                if (!it.isSuccessful) throw KdpException.Http(it.code)

                val json = runCatching { JSONObject(text) }.getOrNull()
                if (json == null) {
                    throw if (text.trimStart().startsWith("<")) {
                        KdpException.SessionExpired
                    } else {
                        KdpException.Http(it.code)
                    }
                }

                val url = json.optString("url")
                    .takeIf { value -> value.isNotBlank() && value != "null" }
                if (url != null) return@withContext fetchWorkbook(url)

                status = json.optString("status")
                if (status == "ERROR") throw KdpException.ReportFailed
            }

            delay(POLL_INTERVAL_MS)
        }

        throw KdpException.Timeout
    }

    private fun fetchWorkbook(url: String): ByteArray {
        if (!networkGate()) throw KdpException.NotUnmetered
        val request = Request.Builder().url(url).get().build()
        // No Amazon cookie on the presigned URL: it is signed for S3 alone.
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw KdpException.Http(response.code)
            val bytes = response.body.bytes()
            if (bytes.size < 4 || bytes[0] != 'P'.code.toByte() || bytes[1] != 'K'.code.toByte()) {
                throw KdpException.NotAWorkbook
            }
            return bytes
        }
    }

    private fun fetchPreferences(token: String): Pair<String, Double> {
        val json = getJson(PREFERENCES_ENDPOINT, token)
        val settings = json.optJSONObject("royaltiesEstimatorSettings")
            ?: throw KdpException.ReportFailed
        val currency = settings.optString("currency")
            .takeIf { it.isNotBlank() }
            ?: throw KdpException.ReportFailed
        val rate = settings.optDouble("pprAdjustmentRate", 1.0)
            .takeIf { it.isFinite() && it > 0.0 }
            ?: 1.0
        return currency to rate
    }

    /**
     * Best effort: the table endpoint works with `catalogSize = 0`, and a failed
     * metadata call must not stop the estimates.
     */
    private fun fetchCatalogSize(token: String): Int = runCatching {
        getJson(ACCOUNT_ENDPOINT, token)
            .optJSONObject("customerAccountInfoModel")
            ?.optDouble("catalogSize", 0.0)
            ?.toInt()
            ?: 0
    }.getOrDefault(0)

    private fun getJson(url: String, token: String): JSONObject {
        val request = amazonRequest(url)
            .header("X-Csrf-Token", token)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Content-Type", "application/json")
            .header("Referer", ROYALTIES_PAGE)
            .header("Origin", BASE_URL)
            .get()
            .build()
        return executeAmazon(request).use { response ->
            if (response.code == 401 || response.code == 403) throw KdpException.SessionExpired
            if (!response.isSuccessful) throw KdpException.Http(response.code)
            val text = response.body.string()
            runCatching { JSONObject(text) }.getOrNull()
                ?: throw if (text.trimStart().startsWith("<")) {
                    KdpException.SessionExpired
                } else {
                    KdpException.ReportFailed
                }
        }
    }

    private fun amazonRequest(url: String): Request.Builder =
        Request.Builder()
            .url(url)
            .header("Cookie", cookieStore.load() ?: throw KdpException.NotConnected)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("User-Agent", USER_AGENT)

    private fun executeAmazon(request: Request): Response {
        val response = try {
            client.newCall(request).execute()
        } catch (_: IOException) {
            throw KdpException.Http(0)
        }
        rememberCookies(response)
        return response
    }

    private fun rememberCookies(response: Response) {
        val setCookies = response.headers("Set-Cookie")
        if (setCookies.isEmpty()) return
        val current = cookieStore.load() ?: return
        val merged = mergeCookieHeader(current, setCookies)
        if (merged != current) cookieStore.save(merged)
    }

    companion object {
        private const val BASE_URL = "https://kdpreports.amazon.com"
        private const val REPORTS_HOST = "kdpreports.amazon.com"
        private const val ROYALTIES_PAGE = "$BASE_URL/royalties"
        private const val ENDPOINT =
            "$BASE_URL/download/report/orders/en_US/ordersReport.xslx"
        private const val ESTIMATES_ENDPOINT =
            "$BASE_URL/reports/royalties/table/titles"
        private const val MARKETPLACE_ESTIMATES_ENDPOINT =
            "$BASE_URL/reports/royalties/marketplaceOverviewV2"
        private const val PREFERENCES_ENDPOINT =
            "$BASE_URL/api/v2/reports/customerPreferences"
        private const val ACCOUNT_ENDPOINT =
            "$BASE_URL/metadata/customer/accountInfo"
        private const val MAX_POLLS = 72
        private const val POLL_INTERVAL_MS = 5_000L
        private const val USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

private val BOOTSTRAP = Regex(
    """<script[^>]*\bid=["']__data__["'][^>]*>(.*?)</script>""",
    setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
)

/** The CSRF token is embedded in the reports shell, not in a cookie. */
internal fun extractCsrfToken(html: String): String? =
    BOOTSTRAP.find(html)
        ?.groupValues
        ?.get(1)
        ?.let { runCatching { JSONObject(it) }.getOrNull() }
        ?.optJSONObject("csrftoken")
        ?.optString("token")
        ?.takeIf { it.isNotBlank() }

package eu.logophilia.embers.data.kdp

import eu.logophilia.embers.BuildConfig
import eu.logophilia.embers.data.auth.AmazonCookieInterceptor
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.auth.SessionTrace
import eu.logophilia.embers.data.auth.isAmazonHost
import eu.logophilia.embers.data.auth.isSignInOrChallenge
import eu.logophilia.embers.data.auth.looksLikeSignInPage
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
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

    /**
     * Amazon bounced a report request through `/ax/claim`. The stored session
     * may still be good in the WebView cookie jar, so the UI can refresh it
     * there before falling back to Reconnect.
     */
    data object ClaimRequired : KdpException("Amazon needs to refresh the KDP session claim")
    data object NotAuthorized : KdpException("KDP Reports refused this Amazon account")
    data class Http(val code: Int) : KdpException("KDP responded with HTTP $code")
    data object ReportFailed : KdpException("Amazon could not build the report")
    data object Timeout : KdpException("Amazon is taking too long to build the report")
    data object NotAWorkbook : KdpException("Amazon returned something that is not a workbook")

    /**
     * An HTML page that is not Amazon's sign-in page. It is a transient
     * failure, not proof that the session is gone, so it must not clear the
     * stored credential.
     */
    data object UnexpectedPage : KdpException("Amazon returned a page instead of the report")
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
    private val client: OkHttpClient = defaultClient(cookieStore),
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
        if (!cookieStore.hasSession()) throw KdpException.NotConnected

        val pageRequest = amazonRequest(ROYALTIES_PAGE)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .get()
            .build()
        val html = executeAmazon(pageRequest).use { response ->
            SessionTrace.log(
                "royalties page host=${response.request.url.host} " +
                    "path=${response.request.url.encodedPath} code=${response.code}",
            )
            if (response.request.url.host != REPORTS_HOST) throw KdpException.SessionExpired
            if (response.code == 401 || response.code == 403) throw KdpException.NotAuthorized
            if (!response.isSuccessful) throw KdpException.Http(response.code)
            response.body.string()
        }

        val token = extractCsrfToken(html) ?: run {
            // The host check above already rejected a redirect to sign-in, so
            // only the body can still identify a challenge page here.
            val signIn = looksLikeSignInPage(html)
            SessionTrace.log("royalties page has no csrf token signIn=$signIn")
            throw if (signIn) KdpException.SessionExpired else KdpException.UnexpectedPage
        }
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
     * One authenticated GET used to check a freshly captured session before
     * the login screen closes. It is deliberately cheaper than
     * [openRoyaltySession] and persists any rotated cookies through
     * [executeAmazon].
     *
     * Returns normally when Amazon serves the reports shell. Throws
     * [KdpException.SessionExpired] only for a real sign-in/challenge page or a
     * `401`; other HTML is [KdpException.UnexpectedPage] and keeps the session.
     */
    suspend fun probeSession() = withContext(Dispatchers.IO) {
        if (!networkGate()) throw KdpException.NotUnmetered
        if (!cookieStore.hasSession()) throw KdpException.NotConnected

        val request = amazonRequest(ROYALTIES_PAGE)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .get()
            .build()
        executeAmazon(request).use { response ->
            SessionTrace.log(
                "probe host=${response.request.url.host} " +
                    "path=${response.request.url.encodedPath} code=${response.code}",
            )
            if (response.request.url.host != REPORTS_HOST) {
                throw KdpException.SessionExpired
            }
            if (response.code == 401) throw KdpException.SessionExpired
            if (response.code == 403) throw KdpException.NotAuthorized
            if (!response.isSuccessful) throw KdpException.Http(response.code)

            val html = response.body.string()
            if (extractCsrfToken(html) != null) return@use
            val signIn = isSignInOrChallenge(response.request.url) ||
                looksLikeSignInPage(html)
            throw if (signIn) KdpException.SessionExpired else KdpException.UnexpectedPage
        }
    }

    /**
     * One day's `marketplaceOverviewV2` response. The endpoint aggregates over
     * the requested range, so a one-day range is that day's total including
     * KENP. This is what fills `marketplace_estimate_day`.
     */
    suspend fun downloadDayMarketplaceEstimates(
        date: LocalDate,
        session: RoyaltySession,
    ): String = downloadRoyaltiesHistogram(
        endpoint = MARKETPLACE_ESTIMATES_ENDPOINT,
        start = date,
        end = date,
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
        start = month.atDay(1),
        end = month.atEndOfMonth(),
        session = session,
        includeCatalogSize = true,
        filterBy = JSONObject().put("MARKETPLACE", JSONArray().put(marketplace)),
    )

    /** The raw daily per-title histograms for one month (`chart/tooltip/titles`). */
    suspend fun downloadMonthTitleDailyEstimates(
        month: YearMonth,
        session: RoyaltySession,
    ): String = downloadRoyaltiesHistogram(
        endpoint = TITLE_HISTOGRAM_ENDPOINT,
        start = month.atDay(1),
        end = month.atEndOfMonth(),
        session = session,
        includeCatalogSize = true,
    )



    private suspend fun downloadRoyaltiesHistogram(
        endpoint: String,
        start: LocalDate,
        end: LocalDate,
        session: RoyaltySession,
        includeCatalogSize: Boolean,
        filterBy: JSONObject = JSONObject(),
    ): String = withContext(Dispatchers.IO) {
        if (!networkGate()) throw KdpException.NotUnmetered
        if (!cookieStore.hasSession()) throw KdpException.NotConnected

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
            if (!json.has("histogram") && !json.has("nestedHistogram")) {
                throw KdpException.ReportFailed
            }
            text
        }
    }

    private suspend fun download(
        start: LocalDate,
        end: LocalDate,
        grain: Grain,
    ): ByteArray = withContext(Dispatchers.IO) {
        if (!networkGate()) throw KdpException.NotUnmetered
        if (!cookieStore.hasSession()) throw KdpException.NotConnected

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
        SessionTrace.log(
            "report request grain=${grain.name} start=$start end=$end",
        )

        var status = ""
        var poll = 0
        var claimRetryUsed = false
        while (poll < MAX_POLLS) {
            // A "temporarily not metered" link can flip back mid-run.
            if (!networkGate()) throw KdpException.NotUnmetered
            // Rebuild the request each poll: a rotated session-token must be
            // the one sent, not the one captured before the first 202.
            val request = amazonRequest(ENDPOINT)
                .header("Content-Type", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", ROYALTIES_PAGE)
                .header("Origin", BASE_URL)
                .post(payload.toRequestBody(JSON))
                .build()
            val response = executeAmazon(request)

            // A claim bounce turns the POST into a GET on the claim page. Once
            // www.amazon.com receives its own stored header the claim may clear
            // server-side; retry the original POST once to find out. A second
            // claim bounce is a real failure and falls through as before.
            if (!claimRetryUsed && response.hasClaimHop()) {
                claimRetryUsed = true
                response.close()
                SessionTrace.log("claim hop detected grain=${grain.name} retrying report POST")
                continue
            }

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
                    val claimHop = it.hasClaimHop()
                    val signIn = isSignInOrChallenge(it.request.url) ||
                        looksLikeSignInPage(text)
                    SessionTrace.log(
                        "download html host=${it.request.url.host} " +
                            "path=${it.request.url.encodedPath} code=${it.code} " +
                            "type=${it.header("Content-Type")} signIn=$signIn " +
                            "claimHop=$claimHop " +
                            "prefix=${text.take(120).replace('\n', ' ')}",
                    )
                    throw if (signIn) {
                        traceClaimBounce(it.request.url)
                        if (claimHop) KdpException.ClaimRequired else KdpException.SessionExpired
                    } else {
                        KdpException.UnexpectedPage
                    }
                }

                val url = json.optString("url")
                    .takeIf { value -> value.isNotBlank() && value != "null" }
                if (url != null) return@withContext fetchWorkbook(url)

                status = json.optString("status")
                if (status == "ERROR") throw KdpException.ReportFailed
            }

            poll++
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
                ?: run {
                    val signIn = isSignInOrChallenge(response.request.url) ||
                        looksLikeSignInPage(text)
                    SessionTrace.log(
                        "json html host=${response.request.url.host} " +
                            "path=${response.request.url.encodedPath} code=${response.code} " +
                            "type=${response.header("Content-Type")} signIn=$signIn",
                    )
                    throw if (signIn) {
                        KdpException.SessionExpired
                    } else {
                        KdpException.UnexpectedPage
                    }
                }
        }
    }

    /**
     * Observation-only trace for a `/ax/claim` bounce that survived the
     * one-time report retry. Logs whether the stored KDP and exact
     * `www.amazon.com` headers are present (names only). It does not make any
     * extra request or change the sync outcome.
     */
    private fun traceClaimBounce(url: HttpUrl) {
        if (!BuildConfig.DEBUG) return
        if (!isClaimHopUrl(url)) return
        SessionTrace.log(
            "claim bounce host=${url.host} path=${url.encodedPath} " +
                "kdp=${SessionTrace.names(cookieStore.headerFor(CookieStore.KDP_HOST))} " +
                "www=${SessionTrace.names(cookieStore.exactHeaderFor(CookieStore.WWW_HOST))}",
        )
    }

    private fun amazonRequest(url: String): Request.Builder {
        val host = url.toHttpUrl().host
        return Request.Builder()
            .url(url)
            .header("Cookie", cookieStore.headerFor(host) ?: throw KdpException.NotConnected)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("User-Agent", USER_AGENT)
    }

    private fun executeAmazon(request: Request): Response {
        val response = try {
            client.newCall(request).execute()
        } catch (error: IOException) {
            SessionTrace.log(
                "request error host=${request.url.host} path=${request.url.encodedPath} " +
                    "type=${error.javaClass.simpleName} message=${error.message?.take(160)}",
            )
            throw KdpException.Http(0)
        }
        rememberCookies(response)
        return response
    }

    private fun rememberCookies(response: Response) {
        val setCookies = response.headers("Set-Cookie")
        if (setCookies.isEmpty()) return

        val url = response.request.url
        if (!isAmazonHost(url.host)) return
        if (isSignInOrChallenge(url)) {
            // Never merge a sign-in/challenge page's cookies into the
            // authenticated jar: it can reset session-id or expire at-main.
            SessionTrace.log("skip cookies from challenge host=${url.host} path=${url.encodedPath}")
            return
        }
        cookieStore.saveFromResponse(url, setCookies)
    }

    companion object {
        private const val BASE_URL = "https://kdpreports.amazon.com"
        private const val REPORTS_HOST = "kdpreports.amazon.com"
        private const val ROYALTIES_PAGE = "$BASE_URL/royalties"
        private const val ENDPOINT =
            "$BASE_URL/download/report/orders/en_US/ordersReport.xslx"
        private const val ESTIMATES_ENDPOINT =
            "$BASE_URL/reports/royalties/table/titles"
        private const val TITLE_HISTOGRAM_ENDPOINT =
            "$BASE_URL/reports/royalties/chart/tooltip/titles"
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

        fun defaultClient(cookieStore: CookieStore): OkHttpClient {
            val builder = OkHttpClient.Builder()
                // Replace the Cookie header on every redirect hop with the one for
                // the target host, and never send it to S3 or any other domain.
                .addNetworkInterceptor(AmazonCookieInterceptor(cookieStore::headerFor))
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
            if (BuildConfig.DEBUG) {
                builder.addNetworkInterceptor(ReportHopTraceInterceptor())
            }
            return builder.build()
        }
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

/** True when [url] is Amazon's `/ax/claim` hand-off page. */
internal fun isClaimHopUrl(url: HttpUrl): Boolean =
    url.encodedPath.lowercase().contains("/ax/claim")

/** True when this response or any followed redirect passed through `/ax/claim`. */
internal fun Response.hasClaimHop(): Boolean {
    var current: Response? = this
    while (current != null) {
        if (isClaimHopUrl(current.request.url)) return true
        current = current.priorResponse
    }
    return false
}

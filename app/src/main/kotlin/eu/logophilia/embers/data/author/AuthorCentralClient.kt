package eu.logophilia.embers.data.author

import eu.logophilia.embers.data.auth.AmazonCookieInterceptor
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.auth.SessionTrace
import eu.logophilia.embers.data.auth.isAmazonHost
import eu.logophilia.embers.data.auth.isSignInOrChallenge
import eu.logophilia.embers.data.auth.looksLikeSignInPage
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

sealed class AuthorCentralException(message: String) : Exception(message) {
    data object NotConnected : AuthorCentralException("Connect your Amazon account first")
    data object SessionExpired : AuthorCentralException("The Amazon session has expired")
    data object UnexpectedPage : AuthorCentralException("Author Central returned a page")
    data class Http(val code: Int) : AuthorCentralException("Author Central responded with HTTP $code")
}

/**
 * Reads the historical Sales Rank endpoint behind Author Central's own page.
 *
 * The KDP session cookie is enough for `author.amazon.com`; the Author Central
 * page only adds host-specific bookkeeping cookies, and the rank endpoint works
 * with the `.amazon.com` session alone. The author id is read from the page's
 * bootstrap so linked pseudonyms are never guessed or merged.
 */
class AuthorCentralClient(
    private val cookieStore: CookieStore,
    private val client: OkHttpClient = defaultClient(cookieStore),
) {

    fun hasSession(): Boolean = cookieStore.hasSession()

    /** The current Author Central identity, or null when the page is not signed in. */
    suspend fun authorId(): String? = withContext(Dispatchers.IO) {
        val request = amazonRequest(SALES_RANK_PAGE)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .get()
            .build()
        execute(request).use { response ->
            if (response.code == 401 || response.code == 403) {
                throw AuthorCentralException.SessionExpired
            }
            if (!response.isSuccessful) throw AuthorCentralException.Http(response.code)
            val body = response.body.string()
            if (isSignInOrChallenge(response.request.url) || looksLikeSignInPage(body)) {
                SessionTrace.log(
                    "author sign-in host=${response.request.url.host} " +
                        "path=${response.request.url.encodedPath} code=${response.code}",
                )
                throw AuthorCentralException.SessionExpired
            }
            extractAuthorId(body)
        }
    }

    /**
     * One batch request for [asins]. Author Central accepts the `bookAsins`
     * parameter repeated, which keeps a library of dozens of titles to a single
     * response. Dates are UTC calendar days, matching the page.
     */
    suspend fun fetchSalesRank(
        asins: List<String>,
        authorId: String,
        start: LocalDate,
        end: LocalDate,
    ): Map<String, SalesRankHistory> = withContext(Dispatchers.IO) {
        if (asins.isEmpty()) return@withContext emptyMap()

        val url = ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("amazonAuthorId", authorId)
            .addQueryParameter("marketplaceId", MARKETPLACE_ID)
            .addQueryParameter("startDate", "${start}T00:00:00Z")
            .addQueryParameter("endDate", "${end}T23:59:59Z")
            .apply { asins.forEach { addQueryParameter("bookAsins", it) } }
            .build()

        val request = amazonRequest(url.toString())
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Origin", BASE_URL)
            .get()
            .build()
        execute(request).use { response ->
            if (response.code == 401 || response.code == 403) {
                throw AuthorCentralException.SessionExpired
            }
            if (!response.isSuccessful) throw AuthorCentralException.Http(response.code)
            val body = response.body.string()
            // A redirect to Amazon sign-in follows to an HTML page with a 200.
            if (body.trimStart().startsWith("<")) {
                val signIn = isSignInOrChallenge(response.request.url) ||
                    looksLikeSignInPage(body)
                SessionTrace.log(
                    "author html host=${response.request.url.host} " +
                        "path=${response.request.url.encodedPath} code=${response.code} " +
                        "signIn=$signIn",
                )
                throw if (signIn) {
                    AuthorCentralException.SessionExpired
                } else {
                    AuthorCentralException.UnexpectedPage
                }
            }
            parseSalesRankHistory(body)
        }
    }

    private fun amazonRequest(url: String): Request.Builder {
        val host = url.toHttpUrl().host
        return Request.Builder()
            .url(url)
            .header("Cookie", cookieStore.headerFor(host) ?: throw AuthorCentralException.NotConnected)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Referer", SALES_RANK_PAGE)
            .header("User-Agent", USER_AGENT)
    }

    private fun execute(request: Request): Response {
        val response = try {
            client.newCall(request).execute()
        } catch (_: IOException) {
            throw AuthorCentralException.Http(0)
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
            SessionTrace.log("author skip cookies host=${url.host} path=${url.encodedPath}")
            return
        }
        cookieStore.saveFromResponse(url, setCookies)
    }

    companion object {
        /** Author Central's own floor for "All Available". */
        val FULL_HISTORY_START: LocalDate = LocalDate.of(2009, 10, 1)

        private const val BASE_URL = "https://author.amazon.com"
        private const val SALES_RANK_PAGE = "$BASE_URL/marketingAndReports/salesRank"
        private const val ENDPOINT = "$BASE_URL/api/v3/salesRank"
        private const val MARKETPLACE_ID = "ATVPDKIKX0DER"
        private const val USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36"

        fun defaultClient(cookieStore: CookieStore): OkHttpClient = OkHttpClient.Builder()
            // Same redirect rule as KDP: only the target host's own header, and
            // never a session header on a non-API host.
            .addNetworkInterceptor(
                AmazonCookieInterceptor(
                    headerFor = cookieStore::headerFor,
                    exactHeaderFor = cookieStore::exactHeaderFor,
                ),
            )
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

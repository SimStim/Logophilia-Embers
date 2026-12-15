package eu.logophilia.embers.data.kdp

import eu.logophilia.embers.data.auth.CookieStore
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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
 * Talks to the KDP Reports download endpoint directly, with no browser.
 *
 * The endpoint returns a JSON envelope. While Amazon builds the file it answers
 * `202 SCHEDULED`; once ready it carries a presigned S3 URL. That URL must be
 * fetched without any Amazon cookies: it is signed for the host only, and
 * sending the session would leak it to a third party.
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

    private suspend fun download(
        start: LocalDate,
        end: LocalDate,
        grain: Grain,
    ): ByteArray = withContext(Dispatchers.IO) {
        if (!networkGate()) throw KdpException.NotUnmetered
        val cookie = cookieStore.load() ?: throw KdpException.NotConnected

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

        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Cookie", cookie)
            .header("Accept", "application/json, text/plain, */*")
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON))
            .build()

        var status = ""
        repeat(MAX_POLLS) {
            // A "temporarily not metered" link can flip back mid-run.
            if (!networkGate()) throw KdpException.NotUnmetered
            val response = try {
                client.newCall(request).execute()
            } catch (io: IOException) {
                throw KdpException.Http(0)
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
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw KdpException.Http(response.code)
            val bytes = response.body.bytes()
            if (bytes.size < 4 || bytes[0] != 'P'.code.toByte() || bytes[1] != 'K'.code.toByte()) {
                throw KdpException.NotAWorkbook
            }
            return bytes
        }
    }

    companion object {
        private const val ENDPOINT =
            "https://kdpreports.amazon.com/download/report/orders/en_US/ordersReport.xslx"
        private const val MAX_POLLS = 72
        private const val POLL_INTERVAL_MS = 5_000L
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

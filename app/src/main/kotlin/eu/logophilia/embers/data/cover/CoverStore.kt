package eu.logophilia.embers.data.cover

import android.content.Context
import java.io.File
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Covers are deterministic by ASIN: Amazon's image CDN answers
 * `.../images/P/<asin>.01.LZZZZZZZ.jpg` without a session or a product-page
 * lookup.
 *
 * Publishers replace covers, so a cached file is not final. The CDN is checked
 * at most once every 24 hours (a missing local cover is still fetched right
 * away). When a check is due, the CDN is asked for each cover's `Last-Modified`
 * with a HEAD request and that is compared with the local file's timestamp:
 *
 * - no local file and the CDN has a usable JPEG → download it;
 * - CDN timestamp strictly newer than the local file → download it;
 * - anything else → leave the cached cover alone.
 *
 * A local file's timestamp is the moment it was written, which is later than
 * the `Last-Modified` of the version it holds, so an unchanged cover never
 * downloads twice. Because an unchanged check does not rewrite the local file,
 * the last check time is stored separately in `covers/.last-cover-check`; that
 * marker is what gates the once-daily HEAD pass. An ASIN with no cover answers
 * with a 43-byte GIF; that is recognised from the HEAD response and skipped
 * without a body download.
 *
 * Fetching only happens inside a sync, and a sync only runs on an unmetered
 * connection, so covers never spend mobile data. The UI never touches the
 * network: it reads the cached JPEG or draws a placeholder.
 */
class CoverStore(
    context: Context,
    private val client: OkHttpClient = defaultClient(),
    private val networkGate: () -> Boolean = { true },
    private val nowMs: () -> Long = System::currentTimeMillis,
) {

    private val dir = File(context.applicationContext.filesDir, COVER_DIR)
    private val lastCheckFile = File(dir, LAST_CHECK_FILE)

    /** The cached cover, or null when it has not been downloaded (yet). */
    fun coverFile(asin: String): File? {
        if (!ASIN.matches(asin)) return null
        return File(dir, "$asin.jpg").takeIf { it.isFile && it.length() > 0L }
    }

    /**
     * Checks existing covers at most once per 24 hours and always fetches a
     * missing cover, downloading only genuinely newer images. A metered link
     * stops the remainder silently because the report sync has already
     * succeeded and does not advance the daily check marker.
     */
    suspend fun syncCovers(
        asins: List<String>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Boolean = withContext(Dispatchers.IO) {
        if (!networkGate()) return@withContext false
        dir.mkdirs()

        val wanted = asins.asSequence()
            .filter { ASIN.matches(it) }
            .distinct()
            .toList()

        if (wanted.isEmpty()) return@withContext true

        val checkDue = isCoverCheckDue(readLastCheckAt(), nowMs())
        val targets = if (checkDue) {
            wanted
        } else {
            wanted.filter { asin ->
                val local = File(dir, "$asin.jpg")
                !local.isFile || local.length() <= 0L
            }
        }
        if (targets.isEmpty()) return@withContext true

        onProgress(0, targets.size)
        val done = AtomicInteger()
        val permits = Semaphore(PARALLEL)
        val stoppedForGate = AtomicBoolean(false)
        val hadFailure = AtomicBoolean(false)

        coroutineScope {
            targets.forEach { asin ->
                launch {
                    permits.withPermit {
                        currentCoroutineContext().ensureActive()
                        if (!networkGate()) {
                            stoppedForGate.set(true)
                            hadFailure.set(true)
                            return@launch
                        }
                        if (!syncOne(asin)) hadFailure.set(true)
                        onProgress(done.incrementAndGet(), targets.size)
                    }
                }
            }
        }
        if (checkDue && !stoppedForGate.get() && !hadFailure.get()) {
            writeLastCheckAt(nowMs())
        }
        !stoppedForGate.get() && !hadFailure.get()
    }

    private fun readLastCheckAt(): Long? =
        runCatching { lastCheckFile.readText().trim().toLong() }.getOrNull()

    private fun writeLastCheckAt(at: Long) {
        runCatching { lastCheckFile.writeText(at.toString()) }
    }

    private fun syncOne(asin: String): Boolean {
        val remote = try {
            head(asin)
        } catch (_: IOException) {
            return false
        }

        return remote.use { response ->
            if (!response.isSuccessful) {
                // A missing cover URL is a stable "no cover", not a transient
                // failure; server/rate errors are retried on the next sync.
                return@use response.code == 404
            }

            val type = response.header("Content-Type").orEmpty()
            if (type.startsWith("image/") && !type.startsWith("image/jpeg")) {
                return@use true
            }

            val length = response.header("Content-Length")?.toLongOrNull()
            if (length != null && length <= MIN_COVER_BYTES) return@use true

            val local = File(dir, "$asin.jpg")
            val localModified = local.takeIf { it.isFile }?.lastModified()
            val remoteModified = parseLastModified(response.header("Last-Modified"))

            if (!needsDownload(localModified, remoteModified)) return@use true
            download(asin)
        }
    }

    private fun head(asin: String): Response {
        val request = Request.Builder()
            .url(coverUrl(asin))
            .head()
            .header("User-Agent", USER_AGENT)
            .build()
        return client.newCall(request).execute()
    }

    private fun download(asin: String): Boolean {
        val request = Request.Builder()
            .url(coverUrl(asin))
            .header("User-Agent", USER_AGENT)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use response.code == 404

                val bytes = response.body.bytes()
                if (!isCoverJpeg(bytes)) return@use false

                val part = File(dir, "$asin.part")
                part.writeBytes(bytes)
                if (!part.renameTo(File(dir, "$asin.jpg"))) {
                    part.delete()
                    return@use false
                }
                true
            }
        } catch (_: IOException) {
            // Leave the cached file as it is; the next sync checks again.
            false
        }
    }

    companion object {
        internal const val COVER_DIR = "covers"
        internal const val LAST_CHECK_FILE = ".last-cover-check"
        internal const val COVER_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
        private const val COVER_HOST = "https://m.media-amazon.com/images/P"
        private const val PARALLEL = 4
        private const val MIN_COVER_BYTES = 1024
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android) LogophiliaEmbers/0.0.1"

        private val ASIN = Regex("^[A-Z0-9]{10}$")

        /** Amazon's canonical cover URL; no session or page lookup involved. */
        fun coverUrl(asin: String): String = "$COVER_HOST/$asin.01.LZZZZZZZ.jpg"

        /**
         * True when the existing covers should be checked against the CDN.
         * A missing marker means no check has happened yet; a clock that moved
         * backwards also triggers a check instead of waiting indefinitely.
         */
        fun isCoverCheckDue(lastCheckAt: Long?, now: Long): Boolean =
            lastCheckAt == null || now < lastCheckAt ||
                now - lastCheckAt >= COVER_CHECK_INTERVAL_MS

        /**
         * True when the CDN copy should replace what is on disk. A missing
         * local file is always wanted; an existing one only when the CDN
         * reports a strictly newer modification time. Without a CDN timestamp
         * there is nothing to justify a download.
         */
        fun needsDownload(localModified: Long?, remoteModified: Long?): Boolean =
            if (localModified == null) {
                true
            } else {
                remoteModified != null && remoteModified > localModified
            }

        /** Parses the RFC 1123 `Last-Modified` value the CDN sends. */
        fun parseLastModified(value: String?): Long? = value?.let {
            runCatching {
                ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
        }

        /** Rejects the 43-byte transparent GIF that means "no cover". */
        fun isCoverJpeg(bytes: ByteArray): Boolean =
            bytes.size > MIN_COVER_BYTES &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte()

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

package eu.logophilia.embers.data.cover

import android.content.Context
import java.io.File
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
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
 * Publishers replace covers, so a cached file is not final. Every sync asks the
 * CDN for the cover's `Last-Modified` with a HEAD request and compares it with
 * the local file's timestamp:
 *
 * - no local file and the CDN has a usable JPEG → download it;
 * - CDN timestamp strictly newer than the local file → download it;
 * - anything else → leave the cached cover alone.
 *
 * The local file's timestamp is the moment it was written, which is later than
 * the `Last-Modified` of the version it holds, so an unchanged cover never
 * downloads twice. An ASIN with no cover answers with a 43-byte GIF; that is
 * recognised from the HEAD response and skipped without a body download.
 *
 * Fetching only happens inside a sync, and a sync only runs on an unmetered
 * connection, so covers never spend mobile data. The UI never touches the
 * network: it reads the cached JPEG or draws a placeholder.
 */
class CoverStore(
    context: Context,
    private val client: OkHttpClient = defaultClient(),
    private val networkGate: () -> Boolean = { true },
) {

    private val dir = File(context.applicationContext.filesDir, COVER_DIR)

    /** The cached cover, or null when it has not been downloaded (yet). */
    fun coverFile(asin: String): File? {
        if (!ASIN.matches(asin)) return null
        return File(dir, "$asin.jpg").takeIf { it.isFile && it.length() > 0L }
    }

    /**
     * Checks every wanted cover and downloads only the missing or genuinely
     * newer ones. A network failure leaves the cache untouched, so the next
     * sync retries; a metered link stops the remainder silently because the
     * report sync has already succeeded.
     */
    suspend fun syncCovers(
        asins: List<String>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ) = withContext(Dispatchers.IO) {
        if (!networkGate()) return@withContext
        dir.mkdirs()

        val wanted = asins.asSequence()
            .filter { ASIN.matches(it) }
            .distinct()
            .toList()

        if (wanted.isEmpty()) return@withContext

        onProgress(0, wanted.size)
        val done = AtomicInteger()
        val permits = Semaphore(PARALLEL)

        coroutineScope {
            wanted.forEach { asin ->
                launch {
                    permits.withPermit {
                        currentCoroutineContext().ensureActive()
                        if (!networkGate()) return@launch
                        syncOne(asin)
                        onProgress(done.incrementAndGet(), wanted.size)
                    }
                }
            }
        }
    }

    private fun syncOne(asin: String) {
        val remote = try {
            head(asin)
        } catch (_: IOException) {
            return
        }

        remote.use { response ->
            if (!response.isSuccessful) return

            val type = response.header("Content-Type").orEmpty()
            if (type.startsWith("image/") && !type.startsWith("image/jpeg")) return

            val length = response.header("Content-Length")?.toLongOrNull()
            if (length != null && length <= MIN_COVER_BYTES) return

            val local = File(dir, "$asin.jpg")
            val localModified = local.takeIf { it.isFile }?.lastModified()
            val remoteModified = parseLastModified(response.header("Last-Modified"))

            if (!needsDownload(localModified, remoteModified)) return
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

    private fun download(asin: String) {
        val request = Request.Builder()
            .url(coverUrl(asin))
            .header("User-Agent", USER_AGENT)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return

                val bytes = response.body.bytes()
                if (!isCoverJpeg(bytes)) return

                val part = File(dir, "$asin.part")
                part.writeBytes(bytes)
                if (!part.renameTo(File(dir, "$asin.jpg"))) part.delete()
            }
        } catch (_: IOException) {
            // Leave the cached file as it is; the next sync checks again.
        }
    }

    companion object {
        internal const val COVER_DIR = "covers"
        private const val COVER_HOST = "https://m.media-amazon.com/images/P"
        private const val PARALLEL = 4
        private const val MIN_COVER_BYTES = 1024
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android) LogophiliaEmbers/0.0.1"

        private val ASIN = Regex("^[A-Z0-9]{10}$")

        /** Amazon's canonical cover URL; no session or page lookup involved. */
        fun coverUrl(asin: String): String = "$COVER_HOST/$asin.01.LZZZZZZZ.jpg"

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

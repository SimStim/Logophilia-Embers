package eu.logophilia.embers.data.cover

import android.content.Context
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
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
 * lookup. An ASIN with no cover still answers `200`, but with a 43-byte
 * transparent GIF, which is rejected here and remembered with a `.miss`
 * marker so it is asked once, not on every sync.
 *
 * The CDN sends `Last-Modified` (no `ETag`) and honours `If-Modified-Since`
 * with a bodyless `304`. A cached cover is therefore revalidated after
 * [RECHECK_DAYS] rather than re-downloaded: unchanged art costs one 304, and
 * changed art is replaced. The server's own timestamp is stored beside the
 * image so device clock skew never enters the comparison.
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
     * Best-effort download and revalidation of every wanted cover. A network
     * failure leaves the cache and its check time untouched, so the next sync
     * retries; a metered link stops the remainder silently because the report
     * sync has already succeeded.
     */
    suspend fun syncCovers(
        asins: List<String>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ) = withContext(Dispatchers.IO) {
        if (!networkGate()) return@withContext
        dir.mkdirs()

        val now = System.currentTimeMillis()
        val jobs = asins.asSequence()
            .filter { ASIN.matches(it) }
            .distinct()
            .mapNotNull { plan(it, now) }
            .toList()

        if (jobs.isEmpty()) return@withContext

        onProgress(0, jobs.size)
        val done = AtomicInteger()
        val permits = Semaphore(PARALLEL)

        coroutineScope {
            jobs.forEach { job ->
                launch {
                    permits.withPermit {
                        currentCoroutineContext().ensureActive()
                        if (!networkGate()) return@launch
                        if (run(job)) {
                            onProgress(done.incrementAndGet(), jobs.size)
                        }
                    }
                }
            }
        }
    }

    private sealed interface Job {
        val asin: String

        data class Fetch(override val asin: String) : Job

        data class Revalidate(
            override val asin: String,
            val ifModifiedSince: String?,
        ) : Job
    }

    private fun plan(asin: String, now: Long): Job? {
        val cover = File(dir, "$asin.jpg")
        val miss = File(dir, "$asin$MISS_SUFFIX")

        return when {
            cover.isFile -> {
                val checkedAt = metaFile(asin).takeIf { it.isFile }?.lastModified()
                    ?: cover.lastModified()
                if (recheckDue(checkedAt, now)) {
                    Job.Revalidate(asin, lastModified(asin, cover))
                } else {
                    null
                }
            }
            miss.isFile -> {
                // A cover can appear later; retry the marker occasionally.
                if (recheckDue(miss.lastModified(), now)) Job.Fetch(asin) else null
            }
            else -> Job.Fetch(asin)
        }
    }

    private fun run(job: Job): Boolean = when (job) {
        is Job.Fetch -> fetch(job.asin)
        is Job.Revalidate -> revalidate(job.asin, job.ifModifiedSince)
    }

    private fun fetch(asin: String): Boolean = try {
        call(asin, ifModifiedSince = null).use { response ->
            if (!response.isSuccessful) return false

            val bytes = response.body.bytes()
            if (!isCoverJpeg(bytes)) {
                missFile(asin).createNewFile()
                return false
            }

            writeCover(asin, bytes)
            rememberLastModified(asin, response.header("Last-Modified"))
            missFile(asin).delete()
            true
        }
    } catch (_: IOException) {
        false
    }

    private fun revalidate(asin: String, ifModifiedSince: String?): Boolean = try {
        call(asin, ifModifiedSince).use { response ->
            when {
                response.code == HTTP_NOT_MODIFIED -> {
                    rememberLastModified(
                        asin,
                        response.header("Last-Modified") ?: ifModifiedSince,
                    )
                    true
                }
                !response.isSuccessful -> false
                else -> {
                    val bytes = response.body.bytes()
                    if (!isCoverJpeg(bytes)) {
                        // The art was withdrawn; stop showing the old cover.
                        File(dir, "$asin.jpg").delete()
                        missFile(asin).createNewFile()
                        return true
                    }
                    writeCover(asin, bytes)
                    rememberLastModified(asin, response.header("Last-Modified"))
                    missFile(asin).delete()
                    true
                }
            }
        }
    } catch (_: IOException) {
        false
    }

    private fun call(asin: String, ifModifiedSince: String?): Response {
        val request = Request.Builder()
            .url(coverUrl(asin))
            .header("User-Agent", USER_AGENT)
            .apply {
                if (ifModifiedSince != null) header("If-Modified-Since", ifModifiedSince)
            }
            .build()
        return client.newCall(request).execute()
    }

    private fun writeCover(asin: String, bytes: ByteArray) {
        val part = File(dir, "$asin.part")
        part.writeBytes(bytes)
        if (!part.renameTo(File(dir, "$asin.jpg"))) part.delete()
    }

    /** Stores the server timestamp and marks the cover as checked now. */
    private fun rememberLastModified(asin: String, value: String?) {
        val meta = metaFile(asin)
        meta.writeText(value.orEmpty())
        meta.setLastModified(System.currentTimeMillis())
    }

    /**
     * The server's timestamp, or the local download time as a one-time
     * fallback for covers cached before revalidation existed.
     */
    private fun lastModified(asin: String, cover: File): String {
        val stored = metaFile(asin).takeIf { it.isFile }?.readText()?.trim()
        if (!stored.isNullOrEmpty()) return stored

        return HTTP_DATE.format(
            Instant.ofEpochMilli(cover.lastModified()).atZone(ZoneOffset.UTC),
        )
    }

    private fun metaFile(asin: String) = File(dir, "$asin$META_SUFFIX")

    private fun missFile(asin: String) = File(dir, "$asin$MISS_SUFFIX")

    companion object {
        internal const val COVER_DIR = "covers"
        private const val MISS_SUFFIX = ".miss"
        private const val META_SUFFIX = ".lastmod"
        private const val COVER_HOST = "https://m.media-amazon.com/images/P"
        private const val PARALLEL = 4
        private const val MIN_COVER_BYTES = 1024
        private const val HTTP_NOT_MODIFIED = 304
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android) LogophiliaEmbers/0.0.1"

        private const val RECHECK_DAYS = 30L
        internal const val RECHECK_MS = RECHECK_DAYS * 24L * 60L * 60L * 1000L

        private val ASIN = Regex("^[A-Z0-9]{10}$")

        private val HTTP_DATE: DateTimeFormatter =
            DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US)
                .withZone(ZoneOffset.UTC)

        /** Amazon's canonical cover URL; no session or page lookup involved. */
        fun coverUrl(asin: String): String = "$COVER_HOST/$asin.01.LZZZZZZZ.jpg"

        /** Rejects the 43-byte transparent GIF that means "no cover". */
        fun isCoverJpeg(bytes: ByteArray): Boolean =
            bytes.size > MIN_COVER_BYTES &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte()

        /** A cover is revalidated once it is [RECHECK_DAYS] old. */
        fun recheckDue(checkedAt: Long, now: Long): Boolean =
            now - checkedAt >= RECHECK_MS

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

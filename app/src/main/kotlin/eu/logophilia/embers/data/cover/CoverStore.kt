package eu.logophilia.embers.data.cover

import android.content.Context
import java.io.File
import java.io.IOException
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

/**
 * Covers are deterministic by ASIN: Amazon's image CDN answers
 * `.../images/P/<asin>.01.LZZZZZZZ.jpg` without a session or a product-page
 * lookup. An ASIN with no cover still answers `200`, but with a 43-byte
 * transparent GIF, which is rejected here and remembered with a `.miss`
 * marker so it is asked once, not on every sync.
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
     * Best-effort download of every wanted cover that is neither cached nor
     * marked missing. Network failures leave no marker, so the next sync
     * retries; an actual "no cover" answer creates one. A metered link stops
     * the remainder silently: the report sync has already succeeded.
     */
    suspend fun fetchMissing(
        asins: List<String>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ) = withContext(Dispatchers.IO) {
        if (!networkGate()) return@withContext
        dir.mkdirs()

        val wanted = asins.asSequence()
            .filter { ASIN.matches(it) }
            .distinct()
            .filter { asin ->
                !File(dir, "$asin.jpg").isFile &&
                    !File(dir, "$asin$MISS_SUFFIX").isFile
            }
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
                        if (download(asin)) {
                            onProgress(done.incrementAndGet(), wanted.size)
                        }
                    }
                }
            }
        }
    }

    private fun download(asin: String): Boolean {
        val request = Request.Builder()
            .url(coverUrl(asin))
            .header("User-Agent", USER_AGENT)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return false

                val bytes = response.body.bytes()
                if (!isCoverJpeg(bytes)) {
                    File(dir, "$asin$MISS_SUFFIX").createNewFile()
                    return false
                }

                val part = File(dir, "$asin.part")
                part.writeBytes(bytes)
                if (!part.renameTo(File(dir, "$asin.jpg"))) {
                    part.delete()
                    return false
                }
                true
            }
        } catch (_: IOException) {
            false
        }
    }

    companion object {
        internal const val COVER_DIR = "covers"
        private const val MISS_SUFFIX = ".miss"
        private const val COVER_HOST = "https://m.media-amazon.com/images/P"
        private const val PARALLEL = 4
        private const val MIN_COVER_BYTES = 1024
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android) LogophiliaEmbers/0.0.1"

        private val ASIN = Regex("^[A-Z0-9]{10}$")

        /** Amazon's canonical cover URL; no session or page lookup involved. */
        fun coverUrl(asin: String): String = "$COVER_HOST/$asin.01.LZZZZZZZ.jpg"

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

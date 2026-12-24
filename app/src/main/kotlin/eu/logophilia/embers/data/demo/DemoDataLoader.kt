package eu.logophilia.embers.data.demo

import android.content.Context
import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.cover.CoverStore
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.ui.components.clearCoverCache
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlin.math.round
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Hidden review/demo-data loader.
 *
 * Replaces all app-owned sales files and database rows with the bundled
 * demonstration snapshot, adds three synthetic activity days ending today for
 * dates that have no activity yet, rebuilds the precomputed Month/Ever
 * snapshots from the imported raw tables, and best-effort fetches covers from
 * Amazon's public image CDN when an unmetered connection is available.
 *
 * Intentionally does not touch settings or the Amazon session; the warning
 * dialog tells the user to fully reset before connecting a real KDP account.
 */
internal object DemoDataLoader {
    internal const val DEMO_DATA_URL = "https://logophilia.eu/files/embers-demo.bin"
    private const val COVER_FETCH_TIMEOUT_MS = 20_000L
    private const val DOWNLOAD_TIMEOUT_SECONDS = 30L
    private const val MAX_DOWNLOAD_BYTES = 16L * 1024L * 1024L
    private const val MAX_DATABASE_BYTES = 64L * 1024L * 1024L
    private const val SQLITE_HEADER = "SQLite format 3"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(DOWNLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    suspend fun load(
        context: Context,
        database: EmbersDatabase,
        repository: EmbersRepository,
        coverStore: CoverStore,
        networkGate: () -> Boolean,
        today: LocalDate = LocalDate.now(),
    ) = withContext(Dispatchers.IO) {
        if (!networkGate()) {
            throw IOException("Demo data requires an unmetered connection")
        }
        val cacheDir = context.cacheDir
        cacheDir.mkdirs()
        val downloadFile = File(cacheDir, "embers-demo-download.bin")
        val demoFile = File(cacheDir, "embers-demo-import.db")
        try {
            // Download and validate the database before touching local data;
            // a failed download must leave existing data intact.
            downloadDemoData(downloadFile)
            prepareDatabaseFile(downloadFile, demoFile)
            downloadFile.delete()

            context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
            cacheDir.listFiles()
                ?.filter { it != demoFile }
                ?.forEach { it.deleteRecursively() }
            clearCoverCache()

            database.clearAllTables()
            copyDemoTables(database, demoFile)
            val db = database.openHelper.writableDatabase
            // Loading rows directly bypasses the ingestor, so discard the old
            // summaries and sync state and let the app calculate fresh ones.
            db.execSQL("DELETE FROM summary_snapshot")
            db.execSQL("DELETE FROM sync_state")
            addSyntheticDays(db, today)
            db.execSQL("DELETE FROM summary_snapshot")
            db.execSQL("DELETE FROM sync_state")

            // The snapshot rows are empty, so this rebuilds Month and Ever from
            // the imported and synthetic raw tables.
            repository.rebuildSnapshotsIfNeeded()

            val asins = repository.trackedAsins()
            if (asins.isNotEmpty()) {
                try {
                    withTimeoutOrNull(COVER_FETCH_TIMEOUT_MS) {
                        coverStore.syncCovers(asins)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Covers are best-effort; the demo remains usable without them.
                }
            }
        } finally {
            downloadFile.delete()
            demoFile.delete()
        }
    }

    private fun downloadDemoData(destination: File) {
        val request = Request.Builder()
            .url(DEMO_DATA_URL)
            .header("User-Agent", "LogophiliaEmbers demo/0.1")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Demo data request failed: HTTP ${response.code}")
            }
            val body = response.body
            if (body.contentLength() > MAX_DOWNLOAD_BYTES) {
                throw IOException("Demo data response was too large")
            }
            body.byteStream().use { input ->
                destination.outputStream().use { output ->
                    copyLimited(input, output, MAX_DOWNLOAD_BYTES)
                }
            }
        }
    }

    private fun prepareDatabaseFile(download: File, destination: File) {
        val magic = ByteArray(2)
        FileInputStream(download).use { input ->
            if (input.read(magic) != magic.size) {
                throw IOException("Demo data response was empty")
            }
        }
        val source = if (magic[0] == 0x1f.toByte() && magic[1] == 0x8b.toByte()) {
            GZIPInputStream(download.inputStream())
        } else {
            // Some CDNs/HTTP clients transparently ungzip a Content-Encoding
            // response; accept a raw SQLite file as well.
            download.inputStream()
        }
        source.use { input ->
            destination.outputStream().use { output ->
                copyLimited(input, output, MAX_DATABASE_BYTES)
            }
        }
        val header = ByteArray(16)
        val read = FileInputStream(destination).use { it.read(header) }
        if (read < 16 || String(header, 0, 15, Charsets.US_ASCII) != SQLITE_HEADER) {
            throw IOException("Demo data was not a valid SQLite database")
        }
    }

    private fun copyLimited(input: InputStream, output: OutputStream, limit: Long) {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > limit) throw IOException("Demo data exceeded size limit")
            output.write(buffer, 0, count)
        }
    }

    private fun copyDemoTables(database: EmbersDatabase, source: File) {
        val db = database.openHelper.writableDatabase
        val path = source.absolutePath.replace("'", "''")
        db.execSQL("ATTACH DATABASE '$path' AS demo")
        try {
            val tables = mutableListOf<String>()
            db.query(
                """
                SELECT name FROM demo.sqlite_master
                WHERE type = 'table'
                  AND name NOT IN ('android_metadata', 'room_master_table')
                """.trimIndent(),
            ).use { cursor: Cursor ->
                while (cursor.moveToNext()) {
                    tables.add(cursor.getString(0))
                }
            }
            db.beginTransaction()
            try {
                for (table in tables) {
                    val quoted = "\"" + table.replace("\"", "\"\"") + "\""
                    val columns = mutableListOf<String>()
                    db.query("PRAGMA main.table_info($quoted)").use { cursor ->
                        while (cursor.moveToNext()) {
                            columns.add(cursor.getString(1))
                        }
                    }
                    val columnList = columns.joinToString(", ") {
                        "\"" + it.replace("\"", "\"\"") + "\""
                    }
                    db.execSQL(
                        "INSERT INTO main.$quoted ($columnList) " +
                            "SELECT $columnList FROM demo.$quoted",
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } finally {
            db.execSQL("DETACH DATABASE demo")
        }
    }

    private data class ActivityStat(
        val asin: String,
        val title: String,
        val avgPaid: Double,
        val avgFree: Double,
        val avgPages: Double,
    )

    private data class SyntheticActivity(
        val asin: String,
        val title: String,
        val marketplace: String,
        val paidUnits: Double,
        val freeUnits: Double,
        val pagesRead: Double,
    )

    private data class MarketplaceStat(
        val marketplace: String,
        val currency: String,
        val amount: Double,
        val orderAmount: Double,
        val pagesReadAmount: Double,
        val nativeAmount: Double?,
        val nativeOrderAmount: Double?,
        val nativePagesReadAmount: Double?,
    )

    private data class TitleEstimateStat(
        val asin: String,
        val format: String,
        val currency: String,
        val orderRoyalty: Double,
        val pagesReadRoyalty: Double,
        val totalRoyalty: Double,
    )

    private fun addSyntheticDays(db: SupportSQLiteDatabase, today: LocalDate) {
        val activityStats = loadActivityStats(db)
        if (activityStats.isEmpty()) return
        val marketplacesByAsin = loadPrimaryMarketplaces(db)
        val marketplaceStats = loadMarketplaceStats(db)
        val estimateStats = loadTitleEstimateStats(db)
        val now = System.currentTimeMillis()

        db.beginTransaction()
        try {
            for (offset in 2 downTo 0) {
                val date = today.minusDays(offset.toLong())
                val dateText = date.toString()
                val hasExisting = db.query(
                    "SELECT 1 FROM activity_day WHERE date = ? LIMIT 1",
                    arrayOf<Any?>(dateText),
                ).use { it.moveToFirst() }
                if (hasExisting) continue

                // Fill a clean synthetic day; clear any stale partial rows for
                // this date before inserting new ones.
                db.execSQL("DELETE FROM marketplace_estimate_day WHERE date = ?", arrayOf<Any?>(dateText))
                db.execSQL("DELETE FROM title_estimate_day WHERE date = ?", arrayOf<Any?>(dateText))
                db.execSQL("DELETE FROM royalty_day WHERE date = ?", arrayOf<Any?>(dateText))

                val rng = Random(date.toEpochDay() * 31L + 17L)
                val count = minOf(activityStats.size, 4 + rng.nextInt(4))
                val chosen = activityStats.shuffled(rng).take(count)
                val activities = chosen.map { stat ->
                    val factor = 0.65 + rng.nextDouble() * 0.7
                    SyntheticActivity(
                        asin = stat.asin,
                        title = stat.title,
                        marketplace = marketplacesByAsin[stat.asin] ?: "Amazon.com",
                        paidUnits = randomizedUnits(stat.avgPaid, factor),
                        freeUnits = randomizedUnits(stat.avgFree, factor),
                        pagesRead = randomizedPages(stat.avgPages, factor),
                    )
                }.toMutableList()
                if (activities.sumOf { it.paidUnits + it.freeUnits + it.pagesRead } <= 0.0) {
                    if (activities.isEmpty()) continue
                    activities[0] = activities[0].copy(pagesRead = 1.0)
                }

                for (activity in activities) {
                    db.execSQL(
                        """
                        INSERT OR REPLACE INTO activity_day
                        (date, asin, title, marketplace, paidUnits, freeUnits, pagesRead, pagesListened, updatedAt)
                        VALUES (?, ?, ?, ?, ?, ?, ?, 0.0, ?)
                        """.trimIndent(),
                        arrayOf<Any?>(
                            dateText,
                            activity.asin,
                            activity.title,
                            activity.marketplace,
                            activity.paidUnits,
                            activity.freeUnits,
                            activity.pagesRead,
                            now,
                        ),
                    )
                }

                for (stat in marketplaceStats) {
                    val factor = 0.7 + rng.nextDouble() * 0.6
                    val amount = round2(stat.amount * factor)
                    if (amount <= 0.0) continue
                    db.execSQL(
                        """
                        INSERT OR REPLACE INTO marketplace_estimate_day
                        (date, marketplace, currency, amount, orderAmount, pagesReadAmount,
                         nativeAmount, nativeOrderAmount, nativePagesReadAmount, updatedAt)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        arrayOf<Any?>(
                            dateText,
                            stat.marketplace,
                            stat.currency,
                            amount,
                            round2(stat.orderAmount * factor),
                            round2(stat.pagesReadAmount * factor),
                            stat.nativeAmount?.let { round2(it * factor) },
                            stat.nativeOrderAmount?.let { round2(it * factor) },
                            stat.nativePagesReadAmount?.let { round2(it * factor) },
                            now,
                        ),
                    )
                }

                for (activity in activities) {
                    val estimate = estimateStats[activity.asin] ?: continue
                    val factor = 0.65 + rng.nextDouble() * 0.7
                    val order = round2(estimate.orderRoyalty * factor)
                    val pages = round2(estimate.pagesReadRoyalty * factor)
                    val total = round2(order + pages).takeIf { it > 0.0 }
                        ?: round2(estimate.totalRoyalty * factor)
                    if (total <= 0.0) continue
                    db.execSQL(
                        """
                        INSERT OR REPLACE INTO title_estimate_day
                        (date, asin, format, currency, orderRoyalty, pagesReadRoyalty, totalRoyalty, updatedAt)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        arrayOf<Any?>(
                            dateText,
                            activity.asin,
                            estimate.format,
                            estimate.currency,
                            order,
                            pages,
                            total,
                            now,
                        ),
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun loadActivityStats(db: SupportSQLiteDatabase): List<ActivityStat> {
        val result = mutableListOf<ActivityStat>()
        db.query(
            """
            SELECT t.asin AS asin, t.title AS title,
                   AVG(d.paid) AS paid, AVG(d.free) AS free, AVG(d.pages) AS pages
            FROM (
                SELECT date, asin,
                       SUM(paidUnits) AS paid,
                       SUM(freeUnits) AS free,
                       SUM(pagesRead) AS pages
                FROM activity_day
                GROUP BY date, asin
                HAVING SUM(paidUnits + freeUnits) > 0 OR SUM(pagesRead) > 0
            ) d
            JOIN title t ON t.asin = d.asin
            GROUP BY t.asin, t.title
            """.trimIndent(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ActivityStat(
                        asin = cursor.getString(0),
                        title = cursor.getString(1),
                        avgPaid = cursor.getDouble(2),
                        avgFree = cursor.getDouble(3),
                        avgPages = cursor.getDouble(4),
                    ),
                )
            }
        }
        return result
    }

    private fun loadPrimaryMarketplaces(db: SupportSQLiteDatabase): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        db.query(
            """
            SELECT asin, marketplace
            FROM activity_day
            GROUP BY asin, marketplace
            ORDER BY asin, COUNT(*) DESC, marketplace
            """.trimIndent(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.putIfAbsent(cursor.getString(0), cursor.getString(1))
            }
        }
        return result
    }

    private fun loadMarketplaceStats(db: SupportSQLiteDatabase): List<MarketplaceStat> {
        val result = mutableListOf<MarketplaceStat>()
        db.query(
            """
            SELECT marketplace, currency,
                   AVG(amount), AVG(orderAmount), AVG(pagesReadAmount),
                   AVG(nativeAmount), AVG(nativeOrderAmount), AVG(nativePagesReadAmount)
            FROM marketplace_estimate_day
            WHERE nativeAmount IS NOT NULL
            GROUP BY marketplace, currency
            HAVING AVG(amount) > 0.001
            ORDER BY AVG(amount) DESC
            LIMIT 4
            """.trimIndent(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    MarketplaceStat(
                        marketplace = cursor.getString(0),
                        currency = cursor.getString(1),
                        amount = cursor.getDouble(2),
                        orderAmount = cursor.getDouble(3),
                        pagesReadAmount = cursor.getDouble(4),
                        nativeAmount = cursor.nullableDouble(5),
                        nativeOrderAmount = cursor.nullableDouble(6),
                        nativePagesReadAmount = cursor.nullableDouble(7),
                    ),
                )
            }
        }
        return result
    }

    private fun loadTitleEstimateStats(db: SupportSQLiteDatabase): Map<String, TitleEstimateStat> {
        val result = LinkedHashMap<String, TitleEstimateStat>()
        db.query(
            """
            SELECT asin, format, currency,
                   AVG(orderRoyalty), AVG(pagesReadRoyalty), AVG(totalRoyalty)
            FROM title_estimate_day
            GROUP BY asin, format, currency
            HAVING AVG(totalRoyalty) > 0
            """.trimIndent(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val stat = TitleEstimateStat(
                    asin = cursor.getString(0),
                    format = cursor.getString(1),
                    currency = cursor.getString(2),
                    orderRoyalty = cursor.getDouble(3),
                    pagesReadRoyalty = cursor.getDouble(4),
                    totalRoyalty = cursor.getDouble(5),
                )
                val existing = result[stat.asin]
                if (existing == null || stat.totalRoyalty > existing.totalRoyalty) {
                    result[stat.asin] = stat
                }
            }
        }
        return result
    }

    private fun Cursor.nullableDouble(column: Int): Double? =
        if (isNull(column)) null else getDouble(column)

    private fun randomizedUnits(avg: Double, factor: Double): Double {
        if (avg <= 0.0) return 0.0
        val value = round(avg * factor)
        return if (avg >= 0.5) maxOf(1.0, value) else value
    }

    private fun randomizedPages(avg: Double, factor: Double): Double {
        if (avg <= 0.0) return 0.0
        return maxOf(1.0, round(avg * factor))
    }

    private fun round2(value: Double): Double = round(value * 100.0) / 100.0
}

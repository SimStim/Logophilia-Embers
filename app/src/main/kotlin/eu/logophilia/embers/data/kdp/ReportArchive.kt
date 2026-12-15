package eu.logophilia.embers.data.kdp

import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Keeps the files Amazon returned, so a corrupted database can be rebuilt
 * without asking Amazon again. The layout is deliberately plain:
 *
 * ```
 * files/kdp/
 *   estimates/2026-12.json                  (royalties table/titles response)
 *   marketplace/2026-12.json                (marketplaceOverviewV2 response)
 *   orders/month-2026-11-01_2026-12-14.xlsx (monthly generic report)
 *   orders/day-2026-09-16_2026-12-14.xlsx   (90-day or incremental window)
 * ```
 *
 * Estimates are monthly and immutable once KDP finalises them, so the presence
 * of a month's JSON is also the "already downloaded" marker. Order workbooks
 * are kept per requested range and overwritten when the same range is fetched
 * again (the routine sync re-reads the current month).
 */
class ReportArchive(root: File) {

    private val estimatesDir = File(root, "estimates")
    private val marketplaceDir = File(root, "marketplace")
    private val ordersDir = File(root, "orders")

    suspend fun hasEstimate(month: String): Boolean = withContext(Dispatchers.IO) {
        estimateFile(month).isFile
    }

    suspend fun writeEstimate(month: String, body: String) = withContext(Dispatchers.IO) {
        writeAtomically(estimateFile(month), body.toByteArray(Charsets.UTF_8))
    }

    suspend fun readEstimate(month: String): String? = withContext(Dispatchers.IO) {
        estimateFile(month).takeIf { it.isFile }?.readText(Charsets.UTF_8)
    }

    /** Archived estimate months, newest first; used for the rebuild-on-open import. */
    suspend fun archivedEstimateMonths(): List<String> = withContext(Dispatchers.IO) {
        val files = estimatesDir.listFiles().orEmpty()
        files.asSequence()
            .mapNotNull { file -> ESTIMATE_FILE.matchEntire(file.name)?.groupValues?.get(1) }
            .sortedDescending()
            .toList()
    }

    suspend fun hasMarketplaceEstimate(month: String): Boolean = withContext(Dispatchers.IO) {
        marketplaceFile(month).isFile
    }

    suspend fun writeMarketplaceEstimate(month: String, body: String) = withContext(Dispatchers.IO) {
        writeAtomically(marketplaceFile(month), body.toByteArray(Charsets.UTF_8))
    }

    suspend fun readMarketplaceEstimate(month: String): String? = withContext(Dispatchers.IO) {
        marketplaceFile(month).takeIf { it.isFile }?.readText(Charsets.UTF_8)
    }

    /** Archived marketplace months, newest first; used for the rebuild-on-open import. */
    suspend fun archivedMarketplaceEstimateMonths(): List<String> = withContext(Dispatchers.IO) {
        val files = marketplaceDir.listFiles().orEmpty()
        files.asSequence()
            .mapNotNull { file -> ESTIMATE_FILE.matchEntire(file.name)?.groupValues?.get(1) }
            .sortedDescending()
            .toList()
    }

    suspend fun writeOrder(
        grain: Grain,
        start: LocalDate,
        end: LocalDate,
        bytes: ByteArray,
    ) = withContext(Dispatchers.IO) {
        writeAtomically(orderFile(grain, start, end), bytes)
    }

    suspend fun readOrder(
        grain: Grain,
        start: LocalDate,
        end: LocalDate,
    ): ByteArray? = withContext(Dispatchers.IO) {
        orderFile(grain, start, end).takeIf { it.isFile }?.readBytes()
    }

    private fun estimateFile(month: String): File {
        require(MONTH.matches(month)) { "Invalid estimate month: $month" }
        return File(estimatesDir, "$month.json")
    }

    private fun marketplaceFile(month: String): File {
        require(MONTH.matches(month)) { "Invalid estimate month: $month" }
        return File(marketplaceDir, "$month.json")
    }

    private fun orderFile(grain: Grain, start: LocalDate, end: LocalDate): File =
        File(ordersDir, "${grain.name.lowercase()}-$start-$end.xlsx")

    private fun writeAtomically(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val temporary = File(target.parentFile, "${target.name}.tmp")
        temporary.writeBytes(bytes)
        if (!temporary.renameTo(target)) {
            target.writeBytes(bytes)
            temporary.delete()
        }
    }

    private companion object {
        val MONTH = Regex("""\d{4}-\d{2}""")
        val ESTIMATE_FILE = Regex("""(\d{4}-\d{2})\.json""")
    }
}

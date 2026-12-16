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
 *   marketplace/2026-12.json                (monthly marketplaceOverviewV2)
 *   marketplace-days/2026-12-15.json        (one-day marketplaceOverviewV2)
 *   title-marketplaces/2026-12/Amazon.com.json (table/titles filtered by store)
 *   orders/month-2026-11-01_2026-12-14.xlsx (monthly generic report)
 *   orders/day-2026-09-16_2026-12-14.xlsx   (90-day or incremental window)
 * ```
 *
 * Estimates are monthly and immutable once KDP finalises them, so the presence
 * of a month's JSON is also the "already downloaded" marker. Order workbooks
 * are kept per requested range and overwritten when the same range is fetched
 * again (the routine sync re-reads today).
 */
class ReportArchive(root: File) {

    private val estimatesDir = File(root, "estimates")
    private val marketplaceDir = File(root, "marketplace")
    private val marketplaceDayDir = File(root, "marketplace-days")
    private val titleMarketplaceDir = File(root, "title-marketplaces")
    private val titleDayDir = File(root, "title-days")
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

    suspend fun hasMarketplaceDay(date: String): Boolean = withContext(Dispatchers.IO) {
        marketplaceDayFile(date).isFile
    }

    suspend fun writeMarketplaceDay(date: String, body: String) = withContext(Dispatchers.IO) {
        writeAtomically(marketplaceDayFile(date), body.toByteArray(Charsets.UTF_8))
    }

    suspend fun readMarketplaceDay(date: String): String? = withContext(Dispatchers.IO) {
        marketplaceDayFile(date).takeIf { it.isFile }?.readText(Charsets.UTF_8)
    }

    /** Archived daily snapshots, newest first; used for the rebuild-on-open import. */
    suspend fun archivedMarketplaceDays(): List<String> = withContext(Dispatchers.IO) {
        val files = marketplaceDayDir.listFiles().orEmpty()
        files.asSequence()
            .mapNotNull { file -> DAY_FILE.matchEntire(file.name)?.groupValues?.get(1) }
            .sortedDescending()
            .toList()
    }

    suspend fun hasTitleDayEstimate(month: String): Boolean = withContext(Dispatchers.IO) {
        titleDayFile(month).isFile
    }

    suspend fun writeTitleDayEstimate(month: String, body: String) = withContext(Dispatchers.IO) {
        writeAtomically(titleDayFile(month), body.toByteArray(Charsets.UTF_8))
    }

    suspend fun readTitleDayEstimate(month: String): String? = withContext(Dispatchers.IO) {
        titleDayFile(month).takeIf { it.isFile }?.readText(Charsets.UTF_8)
    }

    suspend fun archivedTitleDayMonths(): List<String> = withContext(Dispatchers.IO) {
        val files = titleDayDir.listFiles().orEmpty()
        files.asSequence()
            .mapNotNull { file -> ESTIMATE_FILE.matchEntire(file.name)?.groupValues?.get(1) }
            .sortedDescending()
            .toList()
    }

    suspend fun hasTitleMarketplaceEstimate(month: String, marketplace: String): Boolean =
        withContext(Dispatchers.IO) {
            titleMarketplaceFile(month, marketplace).isFile
        }

    suspend fun writeTitleMarketplaceEstimate(
        month: String,
        marketplace: String,
        body: String,
    ) = withContext(Dispatchers.IO) {
        writeAtomically(
            titleMarketplaceFile(month, marketplace),
            body.toByteArray(Charsets.UTF_8),
        )
    }

    suspend fun readTitleMarketplaceEstimate(month: String, marketplace: String): String? =
        withContext(Dispatchers.IO) {
            titleMarketplaceFile(month, marketplace)
                .takeIf { it.isFile }
                ?.readText(Charsets.UTF_8)
        }

    /** Storefronts archived for a month, used by the rebuild-on-open replay. */
    suspend fun archivedTitleMarketplaces(month: String): List<String> = withContext(Dispatchers.IO) {
        val files = File(titleMarketplaceDir, month).listFiles().orEmpty()
        files.asSequence()
            .mapNotNull { file -> TITLE_MARKETPLACE_FILE.matchEntire(file.name)?.groupValues?.get(1) }
            .sorted()
            .toList()
    }

    suspend fun hasAnyTitleMarketplaceEstimate(month: String): Boolean =
        archivedTitleMarketplaces(month).isNotEmpty()

    /** Months with at least one archived per-marketplace title file, newest first. */
    suspend fun archivedTitleMarketplaceMonths(): List<String> = withContext(Dispatchers.IO) {
        val directories = titleMarketplaceDir.listFiles().orEmpty()
        directories.asSequence()
            .filter { it.isDirectory && MONTH.matches(it.name) }
            .map { it.name }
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

    private fun marketplaceDayFile(date: String): File {
        require(DAY.matches(date)) { "Invalid estimate day: $date" }
        return File(marketplaceDayDir, "$date.json")
    }

    private fun titleDayFile(month: String): File {
        require(MONTH.matches(month)) { "Invalid estimate month: $month" }
        return File(titleDayDir, "$month.json")
    }

    private fun titleMarketplaceFile(month: String, marketplace: String): File {
        require(MONTH.matches(month)) { "Invalid estimate month: $month" }
        require(MARKETPLACE.matches(marketplace) && marketplace != "." && marketplace != "..") {
            "Invalid marketplace id: $marketplace"
        }
        return File(File(titleMarketplaceDir, month), "$marketplace.json")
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
        val DAY = Regex("""\d{4}-\d{2}-\d{2}""")
        val ESTIMATE_FILE = Regex("""(\d{4}-\d{2})\.json""")
        val DAY_FILE = Regex("""(\d{4}-\d{2}-\d{2})\.json""")
        val MARKETPLACE = Regex("""[A-Za-z0-9][A-Za-z0-9 ._-]*""")
        val TITLE_MARKETPLACE_FILE = Regex("""([A-Za-z0-9][A-Za-z0-9 ._-]*)\.json""")
    }
}

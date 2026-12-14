package eu.logophilia.embers.data.kdp

import eu.logophilia.embers.data.xlsx.SheetTable
import eu.logophilia.embers.data.xlsx.XlsxArchive
import java.io.File
import java.io.InputStream
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Parses a KDP "Orders" / "KENP Read" workbook. Both downloads are the same
 * 10-sheet file, so one parser covers everything.
 *
 * Important: grain follows the *request*, not the date string shape. In a
 * monthly workbook KENP dates are printed as `YYYY-MM-01` but mean the whole
 * month, so they are normalised to `YYYY-MM` and never enter the daily table.
 */
class KdpWorkbookParser {

    fun parse(input: InputStream, grainHint: Grain? = null): ParsedReport {
        val archive = XlsxArchive.open(input)
        val grain = detectGrain(archive, grainHint)
        val warnings = mutableListOf<String>()

        val summary = parseSummary(archive)
        val orders = parseOrders(archive, grain, warnings)
        val kenp = parseKenp(archive, grain, warnings)
        val royalties = parseRoyalties(archive, grain, warnings)

        return ParsedReport(
            grain = grain,
            orders = orders,
            kenp = kenp,
            royalties = royalties,
            summary = summary,
            warnings = warnings,
        )
    }

    fun parse(file: File, grainHint: Grain? = null): ParsedReport =
        file.inputStream().use { parse(it, grainHint) }

    private fun detectGrain(archive: XlsxArchive, hint: Grain?): Grain {
        if (hint != null) return hint

        val candidates = listOf(
            SHEET_ORDERS to "Date",
            SHEET_EBOOK_ROYALTY to "Royalty Date",
            SHEET_COMBINED_SALES to "Royalty Date",
        )
        for ((sheet, header) in candidates) {
            if (!archive.hasSheet(sheet)) continue
            val table = SheetTable.from(archive.rows(sheet))
            for (row in table.dataRows.take(25)) {
                val date = table.text(row, header) ?: continue
                if (MONTH_DATE.matches(date)) return Grain.MONTH
                if (DAY_DATE.matches(date)) return Grain.DAY
            }
        }

        // No orders or royalties at all. If KENP exists, its monthly form is
        // always the first of the month; that is indistinguishable from a
        // genuine day-1 daily report, so default to daily.
        return Grain.DAY
    }

    private fun parseSummary(archive: XlsxArchive): List<ParsedSummary> {
        val table = SheetTable.from(archive.rows(SHEET_SUMMARY))
        return table.dataRows.mapNotNull { row ->
            val month = parseMonth(table.text(row, "Date")) ?: return@mapNotNull null
            val royalties = table.headers.keys
                .filter { it.startsWith("Royalty (") && it.endsWith(")") }
                .associate { header ->
                    val currency = header.removePrefix("Royalty (").removeSuffix(")")
                    currency to (table.number(row, header) ?: 0.0)
                }
            ParsedSummary(
                month = month,
                paidUnitsEbook = table.number(row, "Paid Units Sold (eBook)") ?: 0.0,
                freeUnitsEbook = table.number(row, "Free Units Sold (eBook)") ?: 0.0,
                netUnitsPaperback = table.number(row, "Net Units Sold (Paperback)") ?: 0.0,
                netUnitsHardcover = table.number(row, "Net Units Sold (Hardcover)") ?: 0.0,
                netUnitsAudiobook = table.number(row, "Net Units Sold (Audiobook)") ?: 0.0,
                kollBorrows = table.number(row, "KOLL Borrows"),
                kenp = table.number(row, "KENP") ?: 0.0,
                royalties = royalties,
            )
        }
    }

    private fun parseOrders(
        archive: XlsxArchive,
        grain: Grain,
        warnings: MutableList<String>,
    ): List<ParsedOrder> {
        val table = SheetTable.from(archive.rows(SHEET_ORDERS))
        val result = ArrayList<ParsedOrder>(table.dataRows.size)
        var skipped = 0

        for (row in table.dataRows) {
            val rawDate = table.text(row, "Date")
            val date = normalizeDate(rawDate, grain)
            val asin = table.text(row, "ASIN")
            if (date == null || asin == null) {
                skipped++
                continue
            }
            result += ParsedOrder(
                date = date,
                title = table.text(row, "Title").orEmpty(),
                author = table.text(row, "Author Name").orEmpty(),
                asin = asin,
                marketplace = table.text(row, "Marketplace").orEmpty(),
                paidUnits = table.number(row, "Paid Units") ?: 0.0,
                freeUnits = table.number(row, "Free Units") ?: 0.0,
            )
        }
        if (skipped > 0) warnings += "Orders Processed: skipped $skipped row(s) without a usable date/ASIN"
        return result
    }

    private fun parseKenp(
        archive: XlsxArchive,
        grain: Grain,
        warnings: MutableList<String>,
    ): List<ParsedKenp> {
        val table = SheetTable.from(archive.rows(SHEET_KENP))
        val result = ArrayList<ParsedKenp>(table.dataRows.size)
        var skipped = 0

        for (row in table.dataRows) {
            val date = normalizeDate(table.text(row, "Date"), grain)
            val title = table.text(row, "Title").orEmpty()
            val asin = table.text(row, "eBook ASIN")
                ?: table.text(row, "Audiobook ASIN")
                ?: table.text(row, "Audible ASIN")
                ?: title.takeIf { it.isNotBlank() }?.let { "title:$it" }
            if (date == null || asin == null) {
                skipped++
                continue
            }
            result += ParsedKenp(
                date = date,
                title = title,
                author = table.text(row, "Author Name").orEmpty(),
                asin = asin,
                marketplace = table.text(row, "Marketplace").orEmpty(),
                pagesRead = table.number(row, "Kindle+ Pages Read") ?: 0.0,
                pagesListened = table.number(row, "Kindle+ Pages Listened") ?: 0.0,
            )
        }
        if (skipped > 0) warnings += "KENP: skipped $skipped row(s) without a usable date/ASIN"
        return result
    }

    private fun parseRoyalties(
        archive: XlsxArchive,
        grain: Grain,
        warnings: MutableList<String>,
    ): List<ParsedRoyalty> {
        val result = ArrayList<ParsedRoyalty>()
        for ((sheet, format) in ROYALTY_SHEETS) {
            if (!archive.hasSheet(sheet)) continue
            val table = SheetTable.from(archive.rows(sheet))
            var skipped = 0

            for (row in table.dataRows) {
                val date = normalizeDate(table.text(row, "Royalty Date"), grain)
                val asin = table.text(row, "ASIN") ?: table.text(row, "ISBN")
                val currency = table.text(row, "Currency")
                if (date == null || asin == null || currency == null) {
                    skipped++
                    continue
                }
                result += ParsedRoyalty(
                    date = date,
                    title = table.text(row, "Title").orEmpty(),
                    author = table.text(row, "Author Name").orEmpty(),
                    asin = asin,
                    marketplace = table.text(row, "Marketplace").orEmpty(),
                    format = format,
                    royaltyType = table.text(row, "Royalty Type") ?: "Unknown",
                    transactionType = table.text(row, "Transaction Type") ?: "Unknown",
                    unitsSold = table.number(row, "Units Sold") ?: 0.0,
                    unitsRefunded = table.number(row, "Units Refunded") ?: 0.0,
                    netUnits = table.number(row, "Net Units Sold") ?: 0.0,
                    royalty = table.number(row, "Royalty") ?: 0.0,
                    currency = currency,
                )
            }
            if (skipped > 0) warnings += "$sheet: skipped $skipped row(s) without a usable date/ASIN/currency"
        }
        return result
    }

    private fun normalizeDate(raw: String?, grain: Grain): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        return when (grain) {
            Grain.MONTH -> when {
                DAY_DATE.matches(value) -> value.substring(0, 7)
                MONTH_DATE.matches(value) -> value
                else -> null
            }
            Grain.DAY -> if (DAY_DATE.matches(value)) value else null
        }
    }

    private fun parseMonth(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        if (MONTH_DATE.matches(value)) return value
        return runCatching {
            YearMonth.parse(value, SUMMARY_MONTH_FORMAT).toString()
        }.getOrNull()
    }

    companion object {
        const val SHEET_SUMMARY = "Summary"
        const val SHEET_COMBINED_SALES = "Combined Sales"
        const val SHEET_EBOOK_ROYALTY = "eBook Royalty"
        const val SHEET_KENP = "KENP"
        const val SHEET_ORDERS = "Orders Processed"

        private val DAY_DATE = Regex("""\d{4}-\d{2}-\d{2}""")
        private val MONTH_DATE = Regex("""\d{4}-\d{2}""")
        private val SUMMARY_MONTH_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

        private val ROYALTY_SHEETS = listOf(
            "eBook Royalty" to "ebook",
            "Paperback Royalty" to "paperback",
            "Hardcover Royalty" to "hardcover",
            "Audiobook Retail Royalty" to "audiobook",
        )
    }
}

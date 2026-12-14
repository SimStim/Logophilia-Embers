package eu.logophilia.embers.data.kdp

import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Runs the parser over real KDP workbooks captured from the live report
 * endpoint. Totals here were cross-checked independently against the raw
 * spreadsheet XML, so they are a regression fence around the parser and the
 * grain detection.
 *
 * The workbooks are git-ignored sales data. When they are absent the tests are
 * skipped rather than failed, keeping the repository clean for other machines.
 */
class KdpWorkbookParserTest {

    private val parser = KdpWorkbookParser()

    private fun parse(name: String): ParsedReport {
        val stream: InputStream? = javaClass.getResourceAsStream("/seed/$name")
        assumeTrue("seed/$name is not present locally; skipping", stream != null)
        return stream!!.use { parser.parse(it) }
    }

    @Test
    fun `lifetime workbook is detected as monthly`() {
        val report = parse("lifetime.xlsx")

        assertEquals(Grain.MONTH, report.grain)
        assertEquals(399, report.orders.size)
        assertEquals(129.0, report.orders.sumOf { it.paidUnits }, 0.0)
        assertEquals(1258.0, report.orders.sumOf { it.freeUnits }, 0.0)

        assertEquals(255, report.kenp.size)
        assertEquals(147886.0, report.kenp.sumOf { it.pagesRead }, 0.0)

        assertTrue(report.orders.all { it.date.matches(MONTH) })
        assertTrue(report.kenp.all { it.date.matches(MONTH) })
        assertTrue(report.summary.isNotEmpty())
    }

    @Test
    fun `december 2026 daily workbook totals`() {
        val report = parse("month-2026-12.xlsx")

        assertEquals(Grain.DAY, report.grain)
        assertEquals(27, report.orders.size)
        assertEquals(10.0, report.orders.sumOf { it.paidUnits }, 0.0)
        assertEquals(38.0, report.orders.sumOf { it.freeUnits }, 0.0)

        assertEquals(19, report.kenp.size)
        assertEquals(1441.0, report.kenp.sumOf { it.pagesRead }, 0.0)

        assertTrue(report.orders.all { it.date.startsWith("2026-12-") })
        assertTrue(report.kenp.all { it.date.startsWith("2026-12-") })
    }

    @Test
    fun `december 2025 daily workbook totals`() {
        val report = parse("month-2025-12.xlsx")

        assertEquals(Grain.DAY, report.grain)
        assertEquals(19.0, report.orders.sumOf { it.paidUnits }, 0.0)
        assertEquals(80.0, report.orders.sumOf { it.freeUnits }, 0.0)
        assertEquals(6775.0, report.kenp.sumOf { it.pagesRead }, 0.0)
        assertTrue(report.warnings.isEmpty())
    }

    /**
     * A 90-day DAY request is the largest window the sync engine ever asks for,
     * and it is the shape every backfill step uses, so it gets its own fence.
     */
    @Test
    fun `ninety day daily workbook totals`() {
        val report = parse("window-90d.xlsx")

        assertEquals(Grain.DAY, report.grain)
        assertEquals(176, report.orders.size)
        assertEquals(40.0, report.orders.sumOf { it.paidUnits }, 0.0)
        assertEquals(277.0, report.orders.sumOf { it.freeUnits }, 0.0)

        assertEquals(161, report.kenp.size)
        assertEquals(20174.0, report.kenp.sumOf { it.pagesRead }, 0.0)

        assertTrue(report.orders.all { it.date in "2026-09-15".."2026-12-13" })
        assertTrue(report.kenp.all { it.date in "2026-09-15".."2026-12-13" })
        assertTrue(report.warnings.isEmpty())
    }

    @Test
    fun `parser never emits placeholder values`() {
        val report = parse("month-2026-12.xlsx")

        assertTrue(report.kenp.all { it.asin.isNotBlank() && it.asin != "N/A" })
        assertTrue(report.kenp.all { it.title.isNotBlank() })
        assertTrue(report.orders.all { it.asin.isNotBlank() && it.asin != "N/A" })
        assertTrue(report.orders.all { it.title.isNotBlank() })
    }

    private companion object {
        val MONTH = Regex("""\d{4}-\d{2}""")
    }
}

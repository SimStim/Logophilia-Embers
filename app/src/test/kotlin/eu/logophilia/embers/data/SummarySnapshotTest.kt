package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.DailyActivityRow
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SummarySnapshotTest {

    private val december = MonthSnapshot(
        totals = MonthlyTotals(
            paidEbooks = 10.0,
            freeEbooks = 38.0,
            kenp = 1570.0,
            royalties = mapOf("USD" to 14.05, "GBP" to 1.34, "EUR" to 0.07),
            royaltyTotal = 14.75,
        ),
        titleRoyalties = listOf(
            TitleRoyalty(
                asin = "B000000001",
                title = "A Title",
                amounts = listOf(CurrencyAmount("EUR", 2.5), CurrencyAmount("USD", 3.75)),
                rankAmount = 5.25,
            ),
        ),
        marketplaceRoyalties = listOf(
            MarketplaceRoyalty("Amazon.com", 12.56),
            MarketplaceRoyalty("Amazon.co.uk", 1.58),
        ),
        royaltySplit = RoyaltySplit(orders = 8.25, kindleUnlimited = 6.5),
    )

    private val november = MonthSnapshot(
        totals = MonthlyTotals(
            paidEbooks = 15.0,
            freeEbooks = 63.0,
            kenp = 8951.0,
            royalties = mapOf("USD" to 66.83, "GBP" to 1.20, "EUR" to 0.10),
            royaltyTotal = 62.65,
        ),
    )

    private val monthPayload = MonthSnapshotPayload(
        coverageEnd = "2026-12-17",
        baseCurrency = "EUR",
        months = mapOf("2026-12" to december, "2026-11" to november),
        dailyTotals = listOf(
            DailyActivityRow("2026-12-16", paidUnits = 0.0, freeUnits = 0.0, pagesRead = 47.0),
            DailyActivityRow("2026-12-17", paidUnits = 0.0, freeUnits = 0.0, pagesRead = 29.0),
        ),
    )

    @Test
    fun `month snapshot survives JSON round-trip`() {
        val encoded = SnapshotJson.encodeMonth(monthPayload)
        val decoded = SnapshotJson.decodeMonth(encoded)

        assertEquals(monthPayload, decoded)
    }

    @Test
    fun `ever snapshot survives JSON round-trip including dates and nulls`() {
        val payload = EverSnapshotPayload(
            totals = AllTimeTotals(
                paidEbooks = 129.0,
                freeEbooks = 1258.0,
                kenp = 148015.0,
                royalties = mapOf("USD" to 607.29, "GBP" to 87.82),
                royaltyTotal = 708.53,
                baseCurrency = "EUR",
            ),
            titles = listOf(
                EverTitle(
                    asin = "B000000001",
                    title = "Ranked",
                    bsr = 12345,
                    freeBsr = 99,
                    bsrDate = LocalDate.of(2026, 12, 1),
                    freeBsrDate = null,
                ),
                EverTitle(
                    asin = "B000000002",
                    title = "Unranked",
                    bsr = null,
                ),
            ),
            royaltyTitles = listOf(
                EverRoyaltyTitle("B000000001", "Ranked", 12.5, "EUR"),
            ),
            kenpTitles = listOf(
                EverKenpTitle("B000000001", "Ranked", 420.0),
            ),
            marketplaceRoyalties = listOf(MarketplaceRoyalty("Amazon.com", 600.0)),
            royaltySplit = RoyaltySplit(300.0, 408.53),
        )

        val decoded = SnapshotJson.decodeEver(SnapshotJson.encodeEver(payload))

        assertEquals(payload, decoded)
    }

    @Test
    fun `the current month comes from the system date, not from the snapshot`() {
        val overview = monthPayload.monthlyOverview(LocalDate.of(2026, 12, 17))

        assertEquals("2026-12", overview.currentMonth.toString())
        assertEquals("2026-11", overview.previousMonth.toString())
        assertEquals(1570.0, overview.current.kenp, 0.0)
        assertEquals(8951.0, overview.previous.kenp, 0.0)
        assertEquals(17, overview.currentDaysCovered)
        assertEquals(30, overview.previousDaysCovered)
        assertEquals("EUR", overview.baseCurrency)
        assertFalse(overview.isEmpty)
    }

    @Test
    fun `a new month before syncing shows an empty current month`() {
        val overview = monthPayload.monthlyOverview(LocalDate.of(2027, 1, 1))

        assertEquals("2027-01", overview.currentMonth.toString())
        assertEquals("2026-12", overview.previousMonth.toString())
        assertTrue(overview.current.isEmpty)
        assertEquals(1570.0, overview.previous.kenp, 0.0)
        assertEquals(0, overview.currentDaysCovered)
        assertNull(overview.currentEstimate)
        assertFalse(overview.isEmpty)
    }

    @Test
    fun `the trend window ends on the system's today and zero-fills missing days`() {
        val trend = monthPayload.bookTrend(LocalDate.of(2026, 12, 18))

        assertEquals(BOOK_TREND_POINTS, trend.days.size)
        assertEquals("2026-12-17", trend.days[BOOK_TREND_POINTS - 2].date.toString())
        assertEquals(29.0, trend.days[BOOK_TREND_POINTS - 2].kindlePages, 0.0)
        assertEquals("2026-12-18", trend.days.last().date.toString())
        assertEquals(0.0, trend.days.last().kindlePages, 0.0)
        assertEquals(0.0, trend.days.last().paidOrders, 0.0)
    }

}

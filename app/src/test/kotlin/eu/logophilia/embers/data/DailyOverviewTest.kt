package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.DailyActivityRow
import eu.logophilia.embers.data.db.DailyMarketplaceRoyaltyRow
import eu.logophilia.embers.data.db.DailyRoyaltyRow
import eu.logophilia.embers.data.db.DailyRoyaltyTotalRow
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyOverviewTest {

    private val today = LocalDate.of(2026, 12, 16)

    @Test
    fun `window is the three days ending today, oldest first`() {
        val overview = buildDailyOverview(today, emptyList(), emptyList())

        assertEquals(
            listOf(
                LocalDate.of(2026, 12, 14),
                LocalDate.of(2026, 12, 15),
                LocalDate.of(2026, 12, 16),
            ),
            overview.days.map { it.date },
        )
        assertTrue(overview.days.all { it.paidUnits == 0.0 && it.kenp == 0.0 })
    }

    @Test
    fun `activity fills the matching day and missing days stay zero`() {
        val overview = buildDailyOverview(
            currentDay = today,
            activity = listOf(
                DailyActivityRow("2026-12-15", paidUnits = 2.0, freeUnits = 1.0, pagesRead = 32.0),
            ),
            royalties = emptyList(),
        )

        val day = overview.days.single { it.date == LocalDate.of(2026, 12, 15) }
        assertEquals(2.0, day.paidUnits, 0.0)
        assertEquals(1.0, day.freeUnits, 0.0)
        assertEquals(32.0, day.kenp, 0.0)
        assertEquals(0.0, overview.days.first().paidUnits, 0.0)
    }

    @Test
    fun `royalties stay separate per currency and day`() {
        val overview = buildDailyOverview(
            currentDay = today,
            activity = emptyList(),
            royalties = listOf(
                DailyRoyaltyRow("2026-12-15", "USD", 1.05),
                DailyRoyaltyRow("2026-12-15", "GBP", 0.27),
                DailyRoyaltyRow("2026-12-16", "USD", 2.0),
            ),
        )

        val fifteenth = overview.days.single { it.date == LocalDate.of(2026, 12, 15) }
        assertEquals(mapOf("USD" to 1.05, "GBP" to 0.27), fifteenth.royalties)
        val sixteenth = overview.days.single { it.date == LocalDate.of(2026, 12, 16) }
        assertEquals(mapOf("USD" to 2.0), sixteenth.royalties)
    }

    @Test
    fun `rows outside the window are ignored`() {
        val overview = buildDailyOverview(
            currentDay = today,
            activity = listOf(
                DailyActivityRow("2026-12-13", paidUnits = 9.0, freeUnits = 0.0, pagesRead = 0.0),
            ),
            royalties = listOf(DailyRoyaltyRow("2026-12-13", "USD", 9.0)),
        )

        assertTrue(overview.days.all { it.paidUnits == 0.0 })
        assertTrue(overview.days.all { it.royalties.isEmpty() })
    }

    @Test
    fun `marketplace rows are grouped by the storefront currency`() {
        val rows = dailyRoyaltiesByCurrency(
            listOf(
                DailyMarketplaceRoyaltyRow("2026-12-15", "Amazon.com", 1.05),
                DailyMarketplaceRoyaltyRow("2026-12-15", "Amazon.co.uk", 0.27),
                DailyMarketplaceRoyaltyRow("2026-12-15", "Amazon.de", 0.07),
                DailyMarketplaceRoyaltyRow("2026-12-15", "Amazon.fr", 0.03),
            ),
        )

        val byCurrency = rows.associate { it.currency to it.amount }
        assertEquals(setOf("USD", "GBP", "EUR"), byCurrency.keys)
        assertEquals(1.05, byCurrency.getValue("USD"), 1e-9)
        assertEquals(0.27, byCurrency.getValue("GBP"), 1e-9)
        assertEquals(0.10, byCurrency.getValue("EUR"), 1e-9)
        assertTrue(rows.all { it.date == "2026-12-15" })
    }

    @Test
    fun `unknown marketplaces and zero totals are left out`() {
        val rows = dailyRoyaltiesByCurrency(
            listOf(
                DailyMarketplaceRoyaltyRow("2026-12-15", "Amazon.com", 0.0),
                DailyMarketplaceRoyaltyRow("2026-12-15", "Unknown", 1.0),
            ),
        )

        assertTrue(rows.isEmpty())
    }

    @Test
    fun `converted royalty totals fill matching days and stay null when absent`() {
        val overview = buildDailyOverview(
            currentDay = today,
            activity = emptyList(),
            royalties = emptyList(),
            convertedTotals = listOf(
                DailyRoyaltyTotalRow("2026-12-14", 0.17),
                DailyRoyaltyTotalRow("2026-12-15", 0.11),
            ),
            baseCurrency = "EUR",
        )

        assertEquals("EUR", overview.baseCurrency)
        assertEquals(0.17, overview.days[0].royaltyTotal!!, 0.0)
        assertEquals(0.11, overview.days[1].royaltyTotal!!, 0.0)
        assertNull(overview.days[2].royaltyTotal)
    }

    @Test
    fun `window crosses a month boundary`() {
        val overview = buildDailyOverview(
            currentDay = LocalDate.of(2027, 1, 1),
            activity = emptyList(),
            royalties = emptyList(),
        )

        assertEquals(
            listOf(
                LocalDate.of(2026, 12, 30),
                LocalDate.of(2026, 12, 31),
                LocalDate.of(2027, 1, 1),
            ),
            overview.days.map { it.date },
        )
    }
}

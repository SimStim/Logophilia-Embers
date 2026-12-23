package eu.logophilia.embers.ui.home

import eu.logophilia.embers.data.MonthlyTotals
import eu.logophilia.embers.data.coveredDays
import eu.logophilia.embers.data.projectedTo
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeMathTest {

    @Test
    fun `ratio is current as a percentage of previous`() {
        assertEquals(66.666, monthRatio(current = 10.0, previous = 15.0)!!, 0.001)
        assertEquals(150.0, monthRatio(current = 15.0, previous = 10.0)!!, 0.001)
    }

    @Test
    fun `ratio is undefined when the previous month is zero`() {
        assertNull(monthRatio(current = 0.0, previous = 0.0))
        assertNull(monthRatio(current = 5.0, previous = 0.0))
    }

    @Test
    fun `ratio needs both months to have data`() {
        assertNull(ratioOf(previous = null, current = 5.0))
        assertNull(ratioOf(previous = 5.0, current = null))
        assertEquals(150.0, ratioOf(previous = 10.0, current = 15.0)!!, 0.001)
    }

    @Test
    fun `a first month with an empty previous month has no ratio`() {
        val empty = MonthlyTotals()

        assertNull(ratioOf(previous = empty.paidEbooks, current = 24.0))
        assertNull(ratioOf(previous = 0.0, current = 16.41))
        assertNull(monthRatio(current = 24.0, previous = empty.kenp))
    }

    @Test
    fun `100 percent is the growth boundary`() {
        assertTrue(isGrowth(100.0))
        assertTrue(isGrowth(150.0))
        assertFalse(isGrowth(99.99))
        assertFalse(isGrowth(null))
    }

    @Test
    fun `each trend series is normalised to its own peak`() {
        assertEquals(
            listOf(0f, 0.25f, 0.5f, 1f),
            normaliseToPeak(listOf(0.0, 50.0, 100.0, 200.0)),
        )
        assertEquals(
            listOf(1f, 0.5f, 0f),
            normaliseToPeak(listOf(8.0, 4.0, 0.0)),
        )
    }

    @Test
    fun `an all-zero or empty trend stays on the baseline`() {
        assertEquals(listOf(0f, 0f, 0f), normaliseToPeak(listOf(0.0, 0.0, 0.0)))
        assertTrue(normaliseToPeak(emptyList()).isEmpty())
    }

    @Test
    fun `royalty currencies are unioned, non-zero, alphabetical by code`() {
        val previous = MonthlyTotals(royalties = mapOf("USD" to 18.63, "JPY" to 0.0))
        val current = MonthlyTotals(royalties = mapOf("GBP" to 0.27, "USD" to 6.88))

        assertEquals(listOf("GBP", "USD"), royaltyCurrencies(previous, current))
    }

    @Test
    fun `currencies with zero in both months are left out`() {
        assertTrue(royaltyCurrencies(MonthlyTotals(), MonthlyTotals()).isEmpty())
        assertTrue(royaltyCurrencies(null, null).isEmpty())
    }

    @Test
    fun `covered days count from the first through the newest imported day`() {
        val december = YearMonth.of(2026, 12)

        assertEquals(13, coveredDays(december, LocalDate.of(2026, 12, 13)))
        assertEquals(31, coveredDays(december, LocalDate.of(2026, 12, 31)))
        assertEquals(31, coveredDays(december, LocalDate.of(2027, 1, 5)))
        assertEquals(0, coveredDays(december, LocalDate.of(2026, 11, 30)))
        assertEquals(0, coveredDays(december, null))
    }

    @Test
    fun `a partial month projects to the whole month`() {
        val december = YearMonth.of(2026, 12)
        val partial = MonthlyTotals(
            paidEbooks = 10.0,
            freeEbooks = 38.0,
            kenp = 1441.0,
            royalties = mapOf("USD" to 6.88, "GBP" to 0.27),
            royaltyTotal = 14.34,
        )

        val estimate = partial.projectedTo(december, daysCovered = 13)!!

        assertEquals(23.846, estimate.paidEbooks, 0.001)
        assertEquals(90.615, estimate.freeEbooks, 0.001)
        assertEquals(3436.231, estimate.kenp, 0.001)
        assertEquals(16.406, estimate.royalties.getValue("USD"), 0.001)
        assertEquals(0.644, estimate.royalties.getValue("GBP"), 0.001)
        assertEquals(34.196, estimate.royaltyTotal!!, 0.001)
    }

    @Test
    fun `a fully covered month is its own estimate`() {
        val november = YearMonth.of(2026, 11)
        val complete = MonthlyTotals(paidEbooks = 15.0, kenp = 8951.0)

        assertEquals(complete, complete.projectedTo(november, daysCovered = 30))
    }

    @Test
    fun `a month with no covered days has no estimate`() {
        assertNull(MonthlyTotals().projectedTo(YearMonth.of(2026, 12), daysCovered = 0))
    }

    @Test
    fun `an empty month projects to zero, never NaN`() {
        val estimate = MonthlyTotals().projectedTo(YearMonth.of(2026, 11), daysCovered = 30)!!

        assertEquals(0.0, estimate.paidEbooks, 0.0)
        assertEquals(0.0, estimate.kenp, 0.0)
        assertTrue(estimate.royalties.isEmpty())
        assertFalse(estimate.paidEbooks.isNaN())
    }

    @Test
    fun `february projects by its own length`() {
        val february = YearMonth.of(2028, 2)
        val partial = MonthlyTotals(paidEbooks = 10.0)

        assertEquals(29.0, partial.projectedTo(february, daysCovered = 10)!!.paidEbooks, 0.001)
    }

    @Test
    fun `overview numbers combine orders and format the current month values`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            val numbers = overviewNumbers(
                MonthlyTotals(
                    paidEbooks = 6.0,
                    freeEbooks = 4.0,
                    kenp = 1570.0,
                    royaltyTotal = 62.65,
                ),
            )
            assertEquals("62.65", numbers.royalties)
            assertEquals("10", numbers.orders)
            assertEquals("1,570", numbers.kenp)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `overview royalties stay a dash until the monthly estimate arrives`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            val numbers = overviewNumbers(MonthlyTotals(paidEbooks = 2.0, freeEbooks = 1.0))
            assertEquals("—", numbers.royalties)
            assertEquals("3", numbers.orders)
            assertEquals("0", numbers.kenp)
        } finally {
            Locale.setDefault(previous)
        }
    }
}

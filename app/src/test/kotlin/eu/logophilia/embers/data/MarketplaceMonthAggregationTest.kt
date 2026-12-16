package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.MarketplaceEstimateDayEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarketplaceMonthAggregationTest {

    @Test
    fun `sums daily rows per marketplace into the month snapshot`() {
        val month = aggregateMarketplaceMonth(
            month = "2026-12",
            days = listOf(
                day("2026-12-14", "Amazon.com", 0.18),
                day("2026-12-15", "Amazon.com", 0.12),
                day("2026-12-15", "Amazon.co.uk", 0.10, native = 0.08),
            ),
        )

        val us = month.single { it.marketplace == "Amazon.com" }
        assertEquals("2026-12", us.month)
        assertEquals("EUR", us.currency)
        assertEquals(0.30, us.amount, 1e-9)
        assertEquals(0.30, us.nativeAmount!!, 1e-9)

        val uk = month.single { it.marketplace == "Amazon.co.uk" }
        assertEquals(0.10, uk.amount, 1e-9)
        assertEquals(0.08, uk.nativeAmount!!, 1e-9)
    }

    @Test
    fun `native columns stay null when no day supplied them`() {
        val day = day("2026-12-15", "Amazon.com", 0.10, native = null)
        val month = aggregateMarketplaceMonth("2026-12", listOf(day))

        assertNull(month.single().nativeAmount)
        assertNull(month.single().nativeOrderAmount)
        assertNull(month.single().nativePagesReadAmount)
    }

    @Test
    fun `no days produce no monthly rows`() {
        assertEquals(emptyList<Any>(), aggregateMarketplaceMonth("2026-12", emptyList()))
    }

    private fun day(
        date: String,
        marketplace: String,
        amount: Double,
        native: Double? = amount,
    ) = MarketplaceEstimateDayEntity(
        date = date,
        marketplace = marketplace,
        currency = "EUR",
        amount = amount,
        orderAmount = 0.0,
        pagesReadAmount = amount,
        nativeAmount = native,
        nativeOrderAmount = native?.let { 0.0 },
        nativePagesReadAmount = native,
        updatedAt = 10L,
    )
}

package eu.logophilia.embers.ui.ever

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EverMathTest {

    @Test
    fun `native currencies are ordered alphabetically by code`() {
        val currencies = allTimeRoyaltyCurrencies(
            mapOf(
                "USD" to 1205.40,
                "INR" to 637.07,
                "GBP" to 210.25,
                "EUR" to 45.10,
            ),
        )

        assertEquals(listOf("EUR", "GBP", "INR", "USD"), currencies)
    }

    @Test
    fun `zero-only currencies are left out`() {
        val currencies = allTimeRoyaltyCurrencies(
            mapOf(
                "JPY" to 0.0,
                "GBP" to 10.0,
                "USD" to 10.0,
            ),
        )

        assertEquals(listOf("GBP", "USD"), currencies)
        assertTrue(allTimeRoyaltyCurrencies(emptyMap()).isEmpty())
    }
}

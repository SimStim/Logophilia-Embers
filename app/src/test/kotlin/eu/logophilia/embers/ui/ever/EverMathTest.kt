package eu.logophilia.embers.ui.ever

import eu.logophilia.embers.data.EverKenpTitle
import eu.logophilia.embers.data.EverRoyaltyTitle
import eu.logophilia.embers.data.EverTitle
import eu.logophilia.embers.data.sortEverKenpTitles
import eu.logophilia.embers.data.sortEverRoyaltyTitles
import eu.logophilia.embers.data.sortEverTitlesByBsr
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

    @Test
    fun `titles sort by paid BSR ascending and free does not affect paid order`() {
        val sorted = sortEverTitlesByBsr(
            listOf(
                EverTitle("B0C", "No rank", null, freeBsr = 1),
                EverTitle("B0A", "Good rank", 135824, freeBsr = 900000),
                EverTitle("B0B", "Middle rank", 270170, freeBsr = 2),
            ),
        )

        assertEquals(listOf("B0A", "B0B", "B0C"), sorted.map { it.asin })
    }

    @Test
    fun `titles without paid BSR sort by free BSR before unranked titles`() {
        val sorted = sortEverTitlesByBsr(
            listOf(
                EverTitle("B0D", "No paid, no free", null, freeBsr = null),
                EverTitle("B0B", "Free 500", null, freeBsr = 500),
                EverTitle("B0A", "Paid 900", 900, freeBsr = 9999),
                EverTitle("B0C", "Free 100", null, freeBsr = 100),
            ),
        )

        assertEquals(listOf("B0A", "B0C", "B0B", "B0D"), sorted.map { it.asin })
    }

    @Test
    fun `equal paid ranks fall back to title then ASIN`() {
        val sorted = sortEverTitlesByBsr(
            listOf(
                EverTitle("B02", "Beta", 100),
                EverTitle("B01", "Alpha", 100),
            ),
        )

        assertEquals(listOf("B01", "B02"), sorted.map { it.asin })
    }

    @Test
    fun `all-time royalty titles sort by base total descending then title`() {
        val sorted = sortEverRoyaltyTitles(
            listOf(
                EverRoyaltyTitle("B03", "Gamma", 5.0, "EUR"),
                EverRoyaltyTitle("B02", "Beta", 20.0, "EUR"),
                EverRoyaltyTitle("B01", "Alpha", 20.0, "EUR"),
            ),
        )

        assertEquals(listOf("B01", "B02", "B03"), sorted.map { it.asin })
    }

    @Test
    fun `all-time KENP titles sort by pages descending including zero reads`() {
        val sorted = sortEverKenpTitles(
            listOf(
                EverKenpTitle("B04", "Unread", 0.0),
                EverKenpTitle("B02", "Beta", 20.0),
                EverKenpTitle("B01", "Alpha", 20.0),
                EverKenpTitle("B03", "Gamma", 500.0),
                EverKenpTitle("B05", "Also unread", 0.0),
            ),
        )

        assertEquals(listOf("B03", "B01", "B02", "B05", "B04"), sorted.map { it.asin })
    }
}

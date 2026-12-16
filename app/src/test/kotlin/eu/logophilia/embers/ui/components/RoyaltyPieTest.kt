package eu.logophilia.embers.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class RoyaltyPieTest {

    @Test
    fun `slices below one percent are bundled in percentage order and always last`() {
        val bundled = bundleMarketplacePieEntries(
            listOf(
                MarketplacePieEntry("United States", 94.7),
                MarketplacePieEntry("United Kingdom", 2.0),
                MarketplacePieEntry("Germany", 0.8),
                MarketplacePieEntry("India", 0.7),
                MarketplacePieEntry("France", 0.6),
                MarketplacePieEntry("Spain", 0.5),
                MarketplacePieEntry("Italy", 0.4),
                MarketplacePieEntry("Japan", 0.3),
            ),
        )

        assertEquals(
            listOf("United States", "United Kingdom", "Germany, India, France, Spain, Italy, Japan"),
            bundled.map { it.label },
        )
        assertEquals(listOf(94.7, 2.0), bundled.take(2).map { it.amount })
        assertEquals(3.3, bundled[2].amount, 1e-9)
    }

    @Test
    fun `a slice exactly at one percent stays separate`() {
        val bundled = bundleMarketplacePieEntries(
            listOf(
                MarketplacePieEntry("United States", 99.0),
                MarketplacePieEntry("Germany", 1.0),
            ),
        )

        assertEquals(listOf("United States", "Germany"), bundled.map { it.label })
    }

    @Test
    fun `a single small slice is left unchanged`() {
        val bundled = bundleMarketplacePieEntries(
            listOf(
                MarketplacePieEntry("United States", 99.5),
                MarketplacePieEntry("Germany", 0.5),
            ),
        )

        assertEquals(listOf("United States", "Germany"), bundled.map { it.label })
    }

    @Test
    fun `zero slices are ignored and empty input stays empty`() {
        val bundled = bundleMarketplacePieEntries(
            listOf(
                MarketplacePieEntry("United States", 100.0),
                MarketplacePieEntry("India", 0.0),
            ),
        )

        assertEquals(listOf("United States"), bundled.map { it.label })
        assertEquals(emptyList<MarketplacePieEntry>(), bundleMarketplacePieEntries(emptyList()))
    }
}

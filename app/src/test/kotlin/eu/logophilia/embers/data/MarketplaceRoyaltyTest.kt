package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.MarketplaceNativeRow
import eu.logophilia.embers.data.db.MarketplaceRoyaltyRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketplaceRoyaltyTest {

    @Test
    fun `merges duplicate rows and ranks by amount`() {
        val rows = listOf(
            MarketplaceRoyaltyRow("Amazon.com", 10.0),
            MarketplaceRoyaltyRow("Amazon.co.uk", 4.0),
            MarketplaceRoyaltyRow("Amazon.co.uk", 1.0),
            MarketplaceRoyaltyRow("Amazon.de", 3.0),
        )

        val marketplaces = groupMarketplaceRoyalties(rows)

        assertEquals(
            listOf("Amazon.com", "Amazon.co.uk", "Amazon.de"),
            marketplaces.map { it.marketplace },
        )
        assertEquals(10.0, marketplaces[0].amount, 0.0001)
        assertEquals(5.0, marketplaces[1].amount, 0.0001)
    }

    @Test
    fun `equal totals fall back to marketplace name`() {
        val rows = listOf(
            MarketplaceRoyaltyRow("Amazon.co.uk", 2.0),
            MarketplaceRoyaltyRow("Amazon.com", 2.0),
        )

        assertEquals(
            listOf("Amazon.co.uk", "Amazon.com"),
            groupMarketplaceRoyalties(rows).map { it.marketplace },
        )
    }

    @Test
    fun `storefront ids become dashboard country names`() {
        assertEquals("United States", marketplaceCountryName("Amazon.com"))
        assertEquals("United Kingdom", marketplaceCountryName("Amazon.co.uk"))
        assertEquals("Germany", marketplaceCountryName("Amazon.de"))
        assertEquals("Australia", marketplaceCountryName("Amazon.com.au"))
        assertEquals("Unknown.example", marketplaceCountryName("Unknown.example"))
    }

    @Test
    fun `native storefront totals group by currency and skip unknown or zero rows`() {
        val grouped = groupNativeRoyalties(
            listOf(
                MarketplaceNativeRow("Amazon.com", 10.0),
                MarketplaceNativeRow("Amazon.co.uk", 2.0),
                MarketplaceNativeRow("Amazon.de", 0.5),
                MarketplaceNativeRow("Amazon.fr", 0.25),
                MarketplaceNativeRow("Unknown", 1.0),
                MarketplaceNativeRow("Amazon.es", 0.0),
                MarketplaceNativeRow("Amazon.it", null),
            ),
        )

        assertEquals(setOf("USD", "GBP", "EUR"), grouped.keys)
        assertEquals(10.0, grouped.getValue("USD"), 1e-9)
        assertEquals(2.0, grouped.getValue("GBP"), 1e-9)
        assertEquals(0.75, grouped.getValue("EUR"), 1e-9)
    }

    @Test
    fun `zero income stays for a page-read-only marketplace but negatives are dropped`() {
        val rows = listOf(
            MarketplaceRoyaltyRow("Amazon.com", 1.0),
            MarketplaceRoyaltyRow("Amazon.de", 0.0),
            MarketplaceRoyaltyRow("Amazon.fr", -2.0),
        )

        val marketplaces = groupMarketplaceRoyalties(rows)

        assertEquals(
            listOf("Amazon.com", "Amazon.de"),
            marketplaces.map { it.marketplace },
        )
        assertEquals(0.0, marketplaces[1].amount, 0.0001)
        assertTrue(groupMarketplaceRoyalties(emptyList()).isEmpty())
    }
}

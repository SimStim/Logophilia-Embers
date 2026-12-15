package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.TitleRoyaltyRow
import org.junit.Assert.assertEquals
import org.junit.Test

class TitleRoyaltyTest {

    @Test
    fun `groups currencies per title and ranks by absolute sum`() {
        val rows = listOf(
            TitleRoyaltyRow("A", "Alpha", "USD", 1.0),
            TitleRoyaltyRow("A", "Alpha", "GBP", 0.5),
            TitleRoyaltyRow("B", "Beta", "USD", 1.4),
            TitleRoyaltyRow("C", "Gamma", "USD", 0.2),
        )

        val titles = groupTitleRoyalties(rows)

        assertEquals(listOf("Alpha", "Beta", "Gamma"), titles.map { it.title })
        assertEquals(1.5, titles.first().total, 0.0001)
        assertEquals(
            listOf(CurrencyAmount("USD", 1.0), CurrencyAmount("GBP", 0.5)),
            titles.first().amounts,
        )
    }

    @Test
    fun `equal totals fall back to title order`() {
        val rows = listOf(
            TitleRoyaltyRow("B", "Beta", "USD", 1.5),
            TitleRoyaltyRow("A", "Alpha", "USD", 1.5),
        )

        assertEquals(listOf("Alpha", "Beta"), groupTitleRoyalties(rows).map { it.title })
    }
}

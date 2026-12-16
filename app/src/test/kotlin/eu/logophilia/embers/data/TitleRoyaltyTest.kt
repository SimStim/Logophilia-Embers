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
        assertEquals(1.5, titles.first().rankAmount, 0.0001)
        assertEquals(
            listOf(CurrencyAmount("GBP", 0.5), CurrencyAmount("USD", 1.0)),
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

    @Test
    fun `converted estimate ranks a title while native currencies stay on display`() {
        val native = listOf(
            TitleRoyaltyRow("A", "Alpha", "USD", 1.0),
            TitleRoyaltyRow("A", "Alpha", "GBP", 0.5),
        )
        val estimates = listOf(
            TitleRoyaltyRow("A", "Alpha", "EUR", 12.0),
            TitleRoyaltyRow("B", "Beta", "EUR", 5.0),
        )

        val titles = groupTitleRoyalties(native, estimates)

        assertEquals(listOf("Alpha", "Beta"), titles.map { it.title })
        assertEquals(12.0, titles[0].rankAmount, 0.0001)
        assertEquals(
            listOf(CurrencyAmount("GBP", 0.5), CurrencyAmount("USD", 1.0)),
            titles[0].amounts,
        )
    }

    @Test
    fun `kenp only title appears with its base currency estimate`() {
        val estimates = listOf(TitleRoyaltyRow("B", "Beta", "EUR", 5.77))

        val titles = groupTitleRoyalties(emptyList(), estimates)

        assertEquals(1, titles.size)
        assertEquals("Beta", titles[0].title)
        assertEquals(listOf(CurrencyAmount("EUR", 5.77)), titles[0].amounts)
        assertEquals(5.77, titles[0].rankAmount, 0.0001)
    }

    @Test
    fun `a title missing from the estimate ranks below estimated titles`() {
        val native = listOf(
            TitleRoyaltyRow("A", "Alpha", "USD", 1.0),
            TitleRoyaltyRow("C", "Gamma", "CAD", 50.0),
        )
        val estimates = listOf(TitleRoyaltyRow("A", "Alpha", "EUR", 2.0))

        val titles = groupTitleRoyalties(native, estimates)

        assertEquals(listOf("Alpha", "Gamma"), titles.map { it.title })
        assertEquals(2.0, titles[0].rankAmount, 0.0001)
        assertEquals(0.0, titles[1].rankAmount, 0.0001)
        assertEquals(listOf(CurrencyAmount("CAD", 50.0)), titles[1].amounts)
    }

    @Test
    fun `native marketplace totals including KENP take precedence over order rows`() {
        val orders = listOf(TitleRoyaltyRow("A", "Alpha", "USD", 1.97))
        val native = listOf(
            TitleRoyaltyRow("A", "Alpha", "USD", 3.37),
            TitleRoyaltyRow("A", "Alpha", "GBP", 0.42),
        )
        val estimates = listOf(TitleRoyaltyRow("A", "Alpha", "EUR", 3.13))

        val titles = groupTitleRoyalties(orders, estimates, native)

        assertEquals(
            listOf(CurrencyAmount("GBP", 0.42), CurrencyAmount("USD", 3.37)),
            titles[0].amounts,
        )
        assertEquals(3.13, titles[0].rankAmount, 0.0001)
    }

    @Test
    fun `titles without an estimate keep the native fallback rank`() {
        val native = listOf(TitleRoyaltyRow("C", "Gamma", "CAD", 2.0))

        val titles = groupTitleRoyalties(native, emptyList())

        assertEquals(2.0, titles[0].rankAmount, 0.0001)
        assertEquals(listOf(CurrencyAmount("CAD", 2.0)), titles[0].amounts)
    }
}

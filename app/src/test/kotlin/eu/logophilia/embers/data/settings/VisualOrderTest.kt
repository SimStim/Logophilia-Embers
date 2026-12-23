package eu.logophilia.embers.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class VisualOrderTest {

    @Test
    fun `a stored order keeps its sequence`() {
        val stored = listOf(
            VisualCard.SOURCE,
            VisualCard.CAROUSEL,
            VisualCard.MARKETPLACE,
            VisualCard.TRENDS,
            VisualCard.ROYALTIES,
            VisualCard.OVERVIEW,
        )

        assertEquals(stored, normaliseVisualOrder(stored))
    }

    @Test
    fun `new cards are appended and duplicates collapse`() {
        val stored = listOf(VisualCard.SOURCE, VisualCard.SOURCE)

        assertEquals(
            listOf(
                VisualCard.SOURCE,
                VisualCard.OVERVIEW,
                VisualCard.ROYALTIES,
                VisualCard.CAROUSEL,
                VisualCard.TRENDS,
                VisualCard.MARKETPLACE,
            ),
            normaliseVisualOrder(stored),
        )
    }

    @Test
    fun `an empty order puts Overview first on a fresh install`() {
        assertEquals(
            listOf(
                VisualCard.OVERVIEW,
                VisualCard.ROYALTIES,
                VisualCard.CAROUSEL,
                VisualCard.TRENDS,
                VisualCard.MARKETPLACE,
                VisualCard.SOURCE,
            ),
            normaliseVisualOrder(emptyList()),
        )
        assertEquals(VisualCard.entries.toList(), normaliseVisualOrder(emptyList()))
    }

    @Test
    fun `first-install Ever order puts KENP third`() {
        assertEquals(
            listOf(
                EverCard.BSR,
                EverCard.ROYALTIES,
                EverCard.KENP,
                EverCard.MARKETPLACE,
                EverCard.SOURCE,
            ),
            normaliseEverOrder(emptyList()),
        )
    }

    @Test
    fun `ever cards keep their stored order and append missing ones`() {
        assertEquals(
            listOf(
                EverCard.ROYALTIES,
                EverCard.BSR,
                EverCard.KENP,
                EverCard.MARKETPLACE,
                EverCard.SOURCE,
            ),
            normaliseEverOrder(listOf(EverCard.ROYALTIES)),
        )
        assertEquals(EverCard.entries.toList(), normaliseEverOrder(emptyList()))
    }
}

package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.DailyActivityRow
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookTrendTest {

    @Test
    fun `sparse rows expand to one point per day with real zeros`() {
        val start = LocalDate.of(2026, 12, 1)
        val rows = listOf(
            DailyActivityRow("2026-12-01", paidUnits = 2.0, freeUnits = 1.0, pagesRead = 100.0),
            DailyActivityRow("2026-12-03", paidUnits = 0.0, freeUnits = 4.0, pagesRead = 0.0),
        )

        val days = trendDays(rows, start, count = 3)

        assertEquals(listOf("2026-12-01", "2026-12-02", "2026-12-03"), days.map { it.date.toString() })
        assertEquals(2.0, days[0].paidOrders, 0.0)
        assertEquals(1.0, days[0].freeOrders, 0.0)
        assertEquals(100.0, days[0].kindlePages, 0.0)
        assertEquals(0.0, days[1].paidOrders, 0.0)
        assertEquals(0.0, days[1].freeOrders, 0.0)
        assertEquals(0.0, days[1].kindlePages, 0.0)
        assertEquals(4.0, days[2].freeOrders, 0.0)
    }

    @Test
    fun `an empty history still expands to a full zero window`() {
        val start = LocalDate.of(2026, 11, 15)

        val days = trendDays(emptyList(), start)

        assertEquals(BOOK_TREND_POINTS, days.size)
        assertTrue(
            days.all { it.kindlePages == 0.0 && it.paidOrders == 0.0 && it.freeOrders == 0.0 },
        )
        assertEquals(start, days.first().date)
        assertEquals(start.plusDays(BOOK_TREND_DAYS.toLong()), days.last().date)
    }
}

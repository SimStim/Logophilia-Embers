package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.DailyRoyaltyRow
import eu.logophilia.embers.data.db.DailyRoyaltyTotalRow
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoyaltyTrendTest {

    @Test
    fun `rolling trend combines converted totals and native currencies per day`() {
        val start = LocalDate.of(2026, 12, 1)
        val trend = buildRoyaltyTrend(
            start = start,
            totals = listOf(
                DailyRoyaltyTotalRow("2026-12-02", 1.23),
                DailyRoyaltyTotalRow("2026-12-03", 0.17),
            ),
            native = listOf(
                DailyRoyaltyRow("2026-12-02", "USD", 1.05),
                DailyRoyaltyRow("2026-12-02", "GBP", 0.27),
                DailyRoyaltyRow("2026-12-02", "EUR", 0.0),
                DailyRoyaltyRow("2026-12-03", "USD", 0.17),
            ),
            count = 4,
        )

        assertEquals(
            listOf(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 2),
                LocalDate.of(2026, 12, 3),
                LocalDate.of(2026, 12, 4),
            ),
            trend.days.map { it.date },
        )
        assertEquals(0.0, trend.days[0].total, 0.0)
        assertEquals(1.23, trend.days[1].total, 0.0)
        assertEquals(mapOf("USD" to 1.05, "GBP" to 0.27), trend.days[1].native)
        assertEquals(0.17, trend.days[2].total, 0.0)
        assertEquals(mapOf("USD" to 0.17), trend.days[2].native)
        assertEquals(0.0, trend.days[3].total, 0.0)
        assertTrue(trend.days[3].native.isEmpty())
    }

    @Test
    fun `an empty royalty history still produces a full baseline window`() {
        val start = LocalDate.of(2026, 11, 15)

        val trend = buildRoyaltyTrend(
            start = start,
            totals = emptyList(),
            native = emptyList(),
        )

        assertEquals(BOOK_TREND_POINTS, trend.days.size)
        assertTrue(trend.days.all { it.total == 0.0 && it.native.isEmpty() })
        assertEquals(start, trend.days.first().date)
        assertEquals(start.plusDays(BOOK_TREND_DAYS.toLong()), trend.days.last().date)
    }
}

package eu.logophilia.embers.ui.day

import eu.logophilia.embers.data.DailyTotals
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayMathTest {

    @Test
    fun `currencies are unioned across days, non-zero, alphabetical by code`() {
        val days = listOf(
            DailyTotals(
                LocalDate.of(2026, 12, 14),
                royalties = mapOf("USD" to 3.0, "JPY" to 0.0),
            ),
            DailyTotals(
                LocalDate.of(2026, 12, 15),
                royalties = mapOf("GBP" to 2.0, "USD" to 0.5),
            ),
            DailyTotals(LocalDate.of(2026, 12, 16)),
        )

        assertEquals(listOf("GBP", "USD"), dailyRoyaltyCurrencies(days))
    }

    @Test
    fun `currencies with zero on every day are left out`() {
        val days = listOf(
            DailyTotals(
                LocalDate.of(2026, 12, 14),
                royalties = mapOf("INR" to 0.0),
            ),
            DailyTotals(LocalDate.of(2026, 12, 15)),
        )

        assertTrue(dailyRoyaltyCurrencies(days).isEmpty())
    }
}

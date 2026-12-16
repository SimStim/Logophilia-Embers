package eu.logophilia.embers.ui.day

import eu.logophilia.embers.data.DailyTotals
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayMathTest {

    @Test
    fun `column hit testing maps values and gaps to the right day`() {
        val width = 1000f
        val totalWeight = DAY_TABLE_LABEL_WEIGHT + DAY_TABLE_DAY_WEIGHT * 3
        val labelWidth = width * (DAY_TABLE_LABEL_WEIGHT / totalWeight)
        val dayWidth = width * (DAY_TABLE_DAY_WEIGHT / totalWeight)

        assertNull(dayColumnIndex(labelWidth - 1f, width))
        assertNull(dayColumnIndex(-1f, width))
        assertEquals(0, dayColumnIndex(labelWidth, width))
        assertEquals(0, dayColumnIndex(labelWidth + dayWidth * 0.9f, width))
        assertEquals(1, dayColumnIndex(labelWidth + dayWidth * 1.1f, width))
        assertEquals(2, dayColumnIndex(labelWidth + dayWidth * 2.5f, width))
        assertEquals(2, dayColumnIndex(width, width))
    }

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

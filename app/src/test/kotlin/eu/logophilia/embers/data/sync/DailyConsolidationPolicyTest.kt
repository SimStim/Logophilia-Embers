package eu.logophilia.embers.data.sync

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyConsolidationPolicyTest {

    private val today = LocalDate.of(2026, 12, 17)

    @Test
    fun `consolidation waits eight days`() {
        assertEquals(8L, DailyConsolidationPolicy.CONSOLIDATE_AFTER_DAYS)
        assertEquals(LocalDate.of(2026, 12, 9), DailyConsolidationPolicy.consolidatedThrough(today))
    }

    @Test
    fun `a fetch on the seventeenth consolidates the ninth but not the tenth`() {
        assertTrue(
            DailyConsolidationPolicy.canConsolidate(LocalDate.of(2026, 12, 9), today),
        )
        assertFalse(
            DailyConsolidationPolicy.canConsolidate(LocalDate.of(2026, 12, 10), today),
        )
        assertFalse(
            DailyConsolidationPolicy.canConsolidate(LocalDate.of(2026, 12, 17), today),
        )
    }

    @Test
    fun `a day becomes eligible on its eighth day after`() {
        val day = LocalDate.of(2026, 12, 15)
        assertFalse(DailyConsolidationPolicy.canConsolidate(day, day.plusDays(7)))
        assertTrue(DailyConsolidationPolicy.canConsolidate(day, day.plusDays(8)))
        assertTrue(DailyConsolidationPolicy.canConsolidate(day, day.plusDays(9)))
    }
}

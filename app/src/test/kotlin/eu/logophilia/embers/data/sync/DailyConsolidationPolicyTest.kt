package eu.logophilia.embers.data.sync

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyConsolidationPolicyTest {

    private val today = LocalDate.of(2026, 12, 17)

    @Test
    fun `consolidation waits three days`() {
        assertEquals(3L, DailyConsolidationPolicy.CONSOLIDATE_AFTER_DAYS)
        assertEquals(LocalDate.of(2026, 12, 14), DailyConsolidationPolicy.consolidatedThrough(today))
    }

    @Test
    fun `a fetch on the seventeenth consolidates the fourteenth but not the fifteenth`() {
        assertTrue(
            DailyConsolidationPolicy.canConsolidate(LocalDate.of(2026, 12, 14), today),
        )
        assertFalse(
            DailyConsolidationPolicy.canConsolidate(LocalDate.of(2026, 12, 15), today),
        )
        assertFalse(
            DailyConsolidationPolicy.canConsolidate(LocalDate.of(2026, 12, 17), today),
        )
    }

    @Test
    fun `a day becomes eligible on its third day after`() {
        val day = LocalDate.of(2026, 12, 15)
        assertFalse(DailyConsolidationPolicy.canConsolidate(day, day.plusDays(2)))
        assertTrue(DailyConsolidationPolicy.canConsolidate(day, day.plusDays(3)))
        assertTrue(DailyConsolidationPolicy.canConsolidate(day, day.plusDays(4)))
    }
}

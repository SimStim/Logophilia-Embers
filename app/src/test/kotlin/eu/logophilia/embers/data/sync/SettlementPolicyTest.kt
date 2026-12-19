package eu.logophilia.embers.data.sync

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettlementPolicyTest {

    @Test
    fun `a day is final at sixty five days`() {
        val today = LocalDate.of(2026, 12, 15)
        assertEquals(LocalDate.of(2026, 10, 11), SettlementPolicy.settledThrough(today))
    }

    @Test
    fun `invalidation starts at the settlement cutoff for one overlap day`() {
        val today = LocalDate.of(2026, 12, 15)
        assertEquals(LocalDate.of(2026, 10, 11), SettlementPolicy.invalidationStart(today))
    }

    @Test
    fun `a month is settleable at its end plus sixty five days`() {
        // 30 September + 65 days = 4 December.
        assertTrue(
            SettlementPolicy.settleable(YearMonth.of(2026, 9), LocalDate.of(2026, 12, 4)),
        )
    }

    @Test
    fun `a month one day short is not settleable`() {
        assertFalse(
            SettlementPolicy.settleable(YearMonth.of(2026, 9), LocalDate.of(2026, 12, 3)),
        )
    }

    @Test
    fun `the current month is never settleable`() {
        assertFalse(
            SettlementPolicy.settleable(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 31)),
        )
    }
}

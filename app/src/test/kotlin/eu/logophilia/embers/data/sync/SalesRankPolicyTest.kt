package eu.logophilia.embers.data.sync

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SalesRankPolicyTest {

    private val today = LocalDate.of(2026, 12, 17)

    @Test
    fun `the refresh window covers sixty five days`() {
        assertEquals(65L, SalesRankPolicy.REFRESH_WINDOW_DAYS)
        assertEquals(LocalDate.of(2026, 10, 13), SalesRankPolicy.windowStart(today))
    }

    @Test
    fun `a rank check is due when no check timestamp exists`() {
        assertTrue(SalesRankPolicy.isCheckDue(lastCheckAt = null, now = 1_000L))
    }

    @Test
    fun `ranks are fetched at most once per twenty four hours`() {
        val last = 1_000_000L
        val interval = SalesRankPolicy.CHECK_INTERVAL_MS

        assertFalse(SalesRankPolicy.isCheckDue(last, last + interval - 1))
        assertTrue(SalesRankPolicy.isCheckDue(last, last + interval))
        assertTrue(SalesRankPolicy.isCheckDue(last, last + 2 * interval))
    }

    @Test
    fun `a clock moved backwards triggers a fresh rank check`() {
        assertTrue(SalesRankPolicy.isCheckDue(lastCheckAt = 2_000L, now = 1_000L))
    }
}

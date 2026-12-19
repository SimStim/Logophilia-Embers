package eu.logophilia.embers.data.settings

import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {

    @Test
    fun `automatic sync on start is off by default`() {
        assertFalse(AppSettings().autoSyncOnStart)
    }

    @Test
    fun `month invalidation is first available with no recorded date`() {
        assertTrue(canInvalidateMonth(null, LocalDate.of(2026, 12, 19)))
    }

    @Test
    fun `month invalidation can only be used once a day`() {
        val today = LocalDate.of(2026, 12, 19)
        assertFalse(canInvalidateMonth(today, today))
        assertTrue(canInvalidateMonth(today.minusDays(1), today))
    }
}

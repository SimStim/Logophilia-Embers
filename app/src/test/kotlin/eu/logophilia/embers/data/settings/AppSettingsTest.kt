package eu.logophilia.embers.data.settings

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {

    @Test
    fun `theme choices start with System then the explicit themes`() {
        assertEquals(
            listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK),
            ThemeMode.entries,
        )
    }

    @Test
    fun `automatic sync on start is off by default`() {
        assertFalse(AppSettings().autoSyncOnStart)
    }

    @Test
    fun `data invalidation is first available with no recorded date`() {
        assertTrue(canInvalidateData(null, LocalDate.of(2026, 12, 19)))
    }

    @Test
    fun `data invalidation can only be used once a day`() {
        val today = LocalDate.of(2026, 12, 19)
        assertFalse(canInvalidateData(today, today))
        assertTrue(canInvalidateData(today.minusDays(1), today))
    }
}

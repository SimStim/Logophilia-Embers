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
            listOf(
                ThemeMode.SYSTEM,
                ThemeMode.LIGHT,
                ThemeMode.DARK,
                ThemeMode.PHOSPHOR_P3,
                ThemeMode.PHOSPHOR_P31,
                ThemeMode.COMMODORE_64,
                ThemeMode.ZX_SPECTRUM,
            ),
            ThemeMode.entries,
        )
    }

    @Test
    fun `stored theme names migrate the pre-release CRT names`() {
        assertEquals(ThemeMode.PHOSPHOR_P3, parseThemeMode("AMBER"))
        assertEquals(ThemeMode.PHOSPHOR_P31, parseThemeMode("GREEN"))
        assertEquals(ThemeMode.COMMODORE_64, parseThemeMode("COMMODORE_64"))
        assertEquals(ThemeMode.ZX_SPECTRUM, parseThemeMode("ZX_SPECTRUM"))
        assertEquals(ThemeMode.SYSTEM, parseThemeMode(null))
        assertEquals(ThemeMode.SYSTEM, parseThemeMode("UNKNOWN"))
    }

    @Test
    fun `automatic sync on start is off by default`() {
        assertFalse(AppSettings().autoSyncOnStart)
    }

    @Test
    fun `month and ever sub-view flags follow their default views`() {
        val monthVisual = AppSettings(defaultView = DefaultView.MONTH_VISUAL)
        assertTrue(monthVisual.monthVisual)
        assertFalse(monthVisual.everVisual)

        val everVisual = AppSettings(defaultView = DefaultView.EVER_VISUAL)
        assertFalse(everVisual.monthVisual)
        assertTrue(everVisual.everVisual)
    }

    @Test
    fun `switching default view keeps the last month and ever sub-view`() {
        var settings = AppSettings()
            .withDefaultView(DefaultView.MONTH_VISUAL)
            .withDefaultView(DefaultView.EVER_DETAIL)
        assertTrue(settings.monthVisual)
        assertFalse(settings.everVisual)

        settings = settings.withDefaultView(DefaultView.DAY)
        assertEquals(DefaultView.DAY, settings.defaultView)
        assertTrue(settings.monthVisual)
        assertFalse(settings.everVisual)

        settings = settings.withDefaultView(DefaultView.EVER_VISUAL)
        assertTrue(settings.monthVisual)
        assertTrue(settings.everVisual)

        settings = settings.withDefaultView(DefaultView.LOGS)
        assertTrue(settings.monthVisual)
        assertTrue(settings.everVisual)

        settings = settings.withDefaultView(DefaultView.MONTH_DETAIL)
        assertFalse(settings.monthVisual)
        assertTrue(settings.everVisual)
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

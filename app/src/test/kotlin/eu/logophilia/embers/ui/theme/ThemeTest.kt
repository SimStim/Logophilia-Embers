package eu.logophilia.embers.ui.theme

import eu.logophilia.embers.data.settings.ThemeMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {

    @Test
    fun `system resolves to the device light or dark palette`() {
        assertSame(EmbersThemes.Light, EmbersThemes.resolve(ThemeMode.SYSTEM, systemDark = false))
        assertSame(EmbersThemes.Dark, EmbersThemes.resolve(ThemeMode.SYSTEM, systemDark = true))
    }

    @Test
    fun `explicit themes ignore the device setting`() {
        assertSame(EmbersThemes.Light, EmbersThemes.resolve(ThemeMode.LIGHT, systemDark = true))
        assertSame(EmbersThemes.Dark, EmbersThemes.resolve(ThemeMode.DARK, systemDark = false))
    }

    @Test
    fun `background luminance derives the system bar and toggle state`() {
        assertFalse(EmbersThemes.Light.isDarkBackground)
        assertTrue(EmbersThemes.Dark.isDarkBackground)
    }
}

package eu.logophilia.embers.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import eu.logophilia.embers.data.settings.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        assertSame(
            EmbersThemes.PhosphorP3,
            EmbersThemes.resolve(ThemeMode.PHOSPHOR_P3, systemDark = false),
        )
        assertSame(
            EmbersThemes.PhosphorP31,
            EmbersThemes.resolve(ThemeMode.PHOSPHOR_P31, systemDark = false),
        )
        assertSame(
            EmbersThemes.Commodore64,
            EmbersThemes.resolve(ThemeMode.COMMODORE_64, systemDark = false),
        )
        assertSame(
            EmbersThemes.ZxSpectrum,
            EmbersThemes.resolve(ThemeMode.ZX_SPECTRUM, systemDark = false),
        )
    }

    @Test
    fun `C64 and ZX Spectrum trend charts use exact opaque palette colours`() {
        val cases = listOf(
            EmbersThemes.Commodore64 to C64Palette,
            EmbersThemes.ZxSpectrum to ZxSpectrumPalette,
        )
        for ((theme, palette) in cases) {
            assertEquals(0f, theme.trendFillAlpha)
            val allowed = palette.map { it.toArgb() }.toSet()
            val chartColours = buildList {
                addAll(theme.trendChart.map { it.toArgb() })
                add(theme.trendGrid!!.toArgb())
                add(theme.trendBaseline!!.toArgb())
            }
            for (argb in chartColours) {
                assertEquals(0xFF, argb ushr 24)
                assertTrue(argb in allowed)
            }
        }
    }

    @Test
    fun `every theme separates selected and muted option ink`() {
        val themes = listOf(
            EmbersThemes.Light,
            EmbersThemes.Dark,
            EmbersThemes.PhosphorP3,
            EmbersThemes.PhosphorP31,
            EmbersThemes.Commodore64,
            EmbersThemes.ZxSpectrum,
        )
        for (theme in themes) {
            assertNotEquals(
                theme.colorScheme.primary.toArgb(),
                theme.colorScheme.onSurfaceVariant.toArgb(),
            )
        }
    }

    @Test
    fun `background luminance derives the system bar and toggle state`() {
        assertFalse(EmbersThemes.Light.isDarkBackground)
        assertTrue(EmbersThemes.Dark.isDarkBackground)
        assertTrue(EmbersThemes.PhosphorP3.isDarkBackground)
        assertTrue(EmbersThemes.PhosphorP31.isDarkBackground)
        assertTrue(EmbersThemes.Commodore64.isDarkBackground)
        assertFalse(EmbersThemes.ZxSpectrum.isDarkBackground)
    }

    @Test
    fun `phosphor themes use the measured base phosphor colours`() {
        assertEquals(0xFFFFB000.toInt(), EmbersThemes.PhosphorP3.colorScheme.primary.toArgb())
        assertEquals(0xFF33FF33.toInt(), EmbersThemes.PhosphorP31.colorScheme.primary.toArgb())
        assertEquals(0xFFFFB000.toInt(), EmbersThemes.PhosphorP3.coverPhosphor!!.toArgb())
        assertEquals(0xFF33FF33.toInt(), EmbersThemes.PhosphorP31.coverPhosphor!!.toArgb())
        assertNull(EmbersThemes.PhosphorP3.coverPalette)
        assertNull(EmbersThemes.PhosphorP31.coverPalette)
        assertTrue(EmbersThemes.PhosphorP3.usesCrtScanlines)
        assertTrue(EmbersThemes.PhosphorP31.usesCrtScanlines)
    }

    @Test
    fun `Light and Dark themes keep full-colour covers`() {
        assertNull(EmbersThemes.Light.coverPhosphor)
        assertNull(EmbersThemes.Light.coverPalette)
        assertNull(EmbersThemes.Dark.coverPhosphor)
        assertNull(EmbersThemes.Dark.coverPalette)
        assertFalse(EmbersThemes.Light.usesCrtScanlines)
        assertFalse(EmbersThemes.Dark.usesCrtScanlines)
    }

    @Test
    fun `Commodore 64 uses the exact 16-colour Pepto palette`() {
        assertEquals(
            listOf(
                0xFF000000, 0xFFFFFFFF, 0xFF68372B, 0xFF70A4B2,
                0xFF6F3D86, 0xFF588D43, 0xFF352879, 0xFFB8C76F,
                0xFF6F4F25, 0xFF433900, 0xFF9A6759, 0xFF444444,
                0xFF6C6C6C, 0xFF9AD284, 0xFF6C5EB5, 0xFF959595,
            ).map { it.toInt() },
            C64Palette.map { it.toArgb() },
        )
        assertSame(C64Palette, EmbersThemes.Commodore64.coverPalette)
        assertNull(EmbersThemes.Commodore64.coverPhosphor)
        assertFalse(EmbersThemes.Commodore64.usesCrtScanlines)
        assertEquals(0xFF6C5EB5.toInt(), EmbersThemes.Commodore64.colorScheme.background.toArgb())
        assertEquals(0xFF352879.toInt(), EmbersThemes.Commodore64.colorScheme.surface.toArgb())
        assertThemeUsesOnlyPalette(EmbersThemes.Commodore64, C64Palette)
    }

    @Test
    fun `ZX Spectrum uses the exact 15 distinct PixelSynth colours`() {
        assertEquals(
            listOf(
                0xFF000000, 0xFF0000D7, 0xFFD70000, 0xFFD700D7,
                0xFF00D700, 0xFF00D7D7, 0xFFD7D700, 0xFFD7D7D7,
                0xFF0000FF, 0xFFFF0000, 0xFFFF00FF, 0xFF00FF00,
                0xFF00FFFF, 0xFFFFFF00, 0xFFFFFFFF,
            ).map { it.toInt() },
            ZxSpectrumPalette.map { it.toArgb() },
        )
        assertSame(ZxSpectrumPalette, EmbersThemes.ZxSpectrum.coverPalette)
        assertNull(EmbersThemes.ZxSpectrum.coverPhosphor)
        assertFalse(EmbersThemes.ZxSpectrum.usesCrtScanlines)
        assertEquals(0xFFFFFFFF.toInt(), EmbersThemes.ZxSpectrum.colorScheme.background.toArgb())
        assertEquals(0xFF000000.toInt(), EmbersThemes.ZxSpectrum.colorScheme.onBackground.toArgb())
        assertEquals(0xFFD7D7D7.toInt(), EmbersThemes.ZxSpectrum.colorScheme.surface.toArgb())
        assertEquals(0xFF000000.toInt(), EmbersThemes.ZxSpectrum.colorScheme.onSurface.toArgb())
        assertThemeUsesOnlyPalette(EmbersThemes.ZxSpectrum, ZxSpectrumPalette)
        val switchOff = EmbersThemes.ZxSpectrum.switchOff
        assertNotNull(switchOff)
        assertEquals(0xFF0000D7.toInt(), switchOff!!.thumb.toArgb())
        assertEquals(0xFFD7D7D7.toInt(), switchOff.track.toArgb())
        assertEquals(0xFF0000D7.toInt(), switchOff.border.toArgb())
        assertEquals(1f, switchOff.thumb.alpha)
        assertEquals(1f, switchOff.track.alpha)
        assertEquals(1f, switchOff.border.alpha)
        assertNull(EmbersThemes.Light.switchOff)
        assertNull(EmbersThemes.Commodore64.switchOff)
    }

    private fun assertThemeUsesOnlyPalette(theme: EmbersThemeSpec, palette: List<Color>) {
        val allowed = palette.map { it.toArgb() }.toSet()
        val scheme = theme.colorScheme
        val roles = listOf(
            scheme.primary, scheme.onPrimary,
            scheme.primaryContainer, scheme.onPrimaryContainer,
            scheme.secondary, scheme.onSecondary,
            scheme.secondaryContainer, scheme.onSecondaryContainer,
            scheme.tertiary, scheme.onTertiary,
            scheme.tertiaryContainer, scheme.onTertiaryContainer,
            scheme.error, scheme.onError,
            scheme.errorContainer, scheme.onErrorContainer,
            scheme.background, scheme.onBackground,
            scheme.surface, scheme.onSurface,
            scheme.surfaceVariant, scheme.onSurfaceVariant,
            scheme.surfaceTint, scheme.surfaceBright, scheme.surfaceDim,
            scheme.surfaceContainerLowest, scheme.surfaceContainerLow,
            scheme.surfaceContainer, scheme.surfaceContainerHigh,
            scheme.surfaceContainerHighest,
            scheme.inverseSurface, scheme.inverseOnSurface, scheme.inversePrimary,
            scheme.outline, scheme.outlineVariant, scheme.scrim,
            scheme.primaryFixed, scheme.primaryFixedDim,
            scheme.onPrimaryFixed, scheme.onPrimaryFixedVariant,
            scheme.secondaryFixed, scheme.secondaryFixedDim,
            scheme.onSecondaryFixed, scheme.onSecondaryFixedVariant,
            scheme.tertiaryFixed, scheme.tertiaryFixedDim,
            scheme.onTertiaryFixed, scheme.onTertiaryFixedVariant,
        ).map { it.toArgb() }
        val extra = buildList {
            add(theme.positive.toArgb())
            add(theme.ordersChip.background.toArgb())
            add(theme.ordersChip.content.toArgb())
            add(theme.kenpChip.background.toArgb())
            add(theme.kenpChip.content.toArgb())
            addAll(theme.marketplaceChart.map { it.toArgb() })
            addAll(theme.trendChart.map { it.toArgb() })
        }
        assertTrue((roles + extra).all { it in allowed })
    }
}

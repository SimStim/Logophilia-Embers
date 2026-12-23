package eu.logophilia.embers.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import eu.logophilia.embers.data.settings.ThemeMode

private val LightColors = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = Color.White,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = Color.White,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    error = LightError,
    onError = Color.White,
    background = PearledIvory,
    onBackground = Ink,
    surface = LightSurface,
    onSurface = Ink,
    surfaceVariant = LightSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
)

private val DarkColors = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    inverseSurface = DarkOnBackground,
    inverseOnSurface = DarkBackground,
    inversePrimary = LightPrimary,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
)

internal data class EmbersChipColors(
    val background: Color,
    val content: Color,
)

internal data class EmbersSwitchColors(
    val thumb: Color,
    val track: Color,
    val border: Color,
)

private fun phosphorColors(hue: Float, base: Color): ColorScheme = darkColorScheme(
    primary = base,
    onPrimary = phosphorShade(hue, 4f),
    primaryContainer = phosphorShade(hue, 18f),
    onPrimaryContainer = phosphorShade(hue, 85f),
    secondary = phosphorShade(hue, 70f),
    onSecondary = phosphorShade(hue, 4f),
    secondaryContainer = phosphorShade(hue, 12f),
    onSecondaryContainer = phosphorShade(hue, 85f),
    tertiary = phosphorShade(hue, 40f),
    onTertiary = phosphorShade(hue, 4f),
    tertiaryContainer = phosphorShade(hue, 14f),
    onTertiaryContainer = phosphorShade(hue, 90f),
    error = phosphorShade(hue, 75f),
    onError = phosphorShade(hue, 4f),
    errorContainer = phosphorShade(hue, 16f),
    onErrorContainer = phosphorShade(hue, 90f),
    background = phosphorShade(hue, 4f),
    onBackground = phosphorShade(hue, 80f),
    surface = phosphorShade(hue, 8f),
    onSurface = phosphorShade(hue, 80f),
    surfaceVariant = phosphorShade(hue, 10f),
    onSurfaceVariant = phosphorShade(hue, 45f),
    surfaceTint = base,
    surfaceBright = phosphorShade(hue, 14f),
    surfaceDim = phosphorShade(hue, 4f),
    surfaceContainerLowest = phosphorShade(hue, 3f),
    surfaceContainerLow = phosphorShade(hue, 5f),
    surfaceContainer = phosphorShade(hue, 7f),
    surfaceContainerHigh = phosphorShade(hue, 9f),
    surfaceContainerHighest = phosphorShade(hue, 12f),
    inverseSurface = phosphorShade(hue, 80f),
    inverseOnSurface = phosphorShade(hue, 4f),
    inversePrimary = phosphorShade(hue, 30f),
    outline = phosphorShade(hue, 35f),
    outlineVariant = phosphorShade(hue, 20f),
    scrim = Color.Black,
    primaryFixed = phosphorShade(hue, 80f),
    primaryFixedDim = base,
    onPrimaryFixed = phosphorShade(hue, 4f),
    onPrimaryFixedVariant = phosphorShade(hue, 25f),
    secondaryFixed = phosphorShade(hue, 85f),
    secondaryFixedDim = phosphorShade(hue, 70f),
    onSecondaryFixed = phosphorShade(hue, 4f),
    onSecondaryFixedVariant = phosphorShade(hue, 25f),
    tertiaryFixed = phosphorShade(hue, 85f),
    tertiaryFixedDim = phosphorShade(hue, 40f),
    onTertiaryFixed = phosphorShade(hue, 4f),
    onTertiaryFixedVariant = phosphorShade(hue, 25f),
)

private fun phosphorMarketplacePalette(hue: Float): List<Color> =
    listOf(35f, 45f, 55f, 65f, 75f, 85f, 95f, 40f, 50f, 60f, 70f, 80f)
        .map { phosphorShade(hue, it) }

private fun phosphorTrendPalette(hue: Float, base: Color): List<Color> = listOf(
    base,
    phosphorShade(hue, 75f),
    phosphorShade(hue, 40f),
)

private fun phosphorTheme(hue: Float, base: Color): EmbersThemeSpec = EmbersThemeSpec(
    colorScheme = phosphorColors(hue, base),
    marketplaceChart = phosphorMarketplacePalette(hue),
    trendChart = phosphorTrendPalette(hue, base),
    ordersChip = EmbersChipColors(base, phosphorShade(hue, 4f)),
    kenpChip = EmbersChipColors(phosphorShade(hue, 70f), phosphorShade(hue, 4f)),
    positive = base,
    coverPhosphor = base,
)

/*
 * Commodore 64 follows the BASIC 2.0 start screen: the light-blue border
 * becomes the app background, the blue screen becomes the card surface, and
 * light ink/green/yellow carry readable text. Light blue on blue is only
 * 2.26:1, so it is kept for the frame, dividers and containers while body text
 * uses C64 White (12.13:1 on blue).
 */
private val C64Colors = darkColorScheme(
    primary = C64White,
    onPrimary = C64Black,
    primaryContainer = C64LightBlue,
    onPrimaryContainer = C64White,
    secondary = C64LightGreen,
    onSecondary = C64Black,
    secondaryContainer = C64LightBlue,
    onSecondaryContainer = C64White,
    tertiary = C64Cyan,
    onTertiary = C64Black,
    tertiaryContainer = C64Black,
    onTertiaryContainer = C64Cyan,
    error = C64Yellow,
    onError = C64Black,
    errorContainer = C64Red,
    onErrorContainer = C64White,
    background = C64LightBlue,
    onBackground = C64White,
    surface = C64Blue,
    onSurface = C64White,
    surfaceVariant = C64DarkGray,
    onSurfaceVariant = C64Yellow,
    surfaceTint = C64LightBlue,
    surfaceBright = C64LightBlue,
    surfaceDim = C64Blue,
    surfaceContainerLowest = C64Blue,
    surfaceContainerLow = C64Blue,
    surfaceContainer = C64Blue,
    surfaceContainerHigh = C64Blue,
    surfaceContainerHighest = C64DarkGray,
    inverseSurface = C64White,
    inverseOnSurface = C64Black,
    inversePrimary = C64Blue,
    outline = C64LightGray,
    outlineVariant = C64LightBlue,
    scrim = C64Black,
    primaryFixed = C64White,
    primaryFixedDim = C64LightGray,
    onPrimaryFixed = C64Black,
    onPrimaryFixedVariant = C64Black,
    secondaryFixed = C64LightGreen,
    secondaryFixedDim = C64Green,
    onSecondaryFixed = C64Black,
    onSecondaryFixedVariant = C64Black,
    tertiaryFixed = C64Cyan,
    tertiaryFixedDim = C64Cyan,
    onTertiaryFixed = C64Black,
    onTertiaryFixedVariant = C64Black,
)

private val C64Theme = EmbersThemeSpec(
    colorScheme = C64Colors,
    marketplaceChart = listOf(
        C64LightGreen, C64Yellow, C64White, C64Cyan, C64LightGray, C64Green,
        C64LightRed, C64LightBlue, C64Purple, C64Red, C64Orange, C64Gray,
    ),
    trendChart = listOf(C64LightGreen, C64Yellow, C64White),
    trendGrid = C64Purple,
    trendBaseline = C64LightBlue,
    trendFillAlpha = 0f,
    ordersChip = EmbersChipColors(C64Cyan, C64Black),
    kenpChip = EmbersChipColors(C64LightGreen, C64Black),
    positive = C64LightGreen,
    coverPalette = C64Palette,
)

/*
 * ZX Spectrum follows the 48K start screen: pure black ink on pure white
 * background, with cards on the palette's normal white (#D7D7D7). Spectrum
 * blue is the muted/secondary ink on the light surfaces (7.36:1 on cards,
 * 10.60:1 on white), while black carries the primary/active ink so two-state
 * controls (which use primary vs onSurfaceVariant) stay visibly different.
 * Bright Spectrum colours carry selections/containers/charts. Red is the
 * darkest red in the palette (ZxRed); bright red is only 2.78:1 on the card
 * surface.
 */
private val ZxSpectrumColors = lightColorScheme(
    primary = ZxBlack,
    onPrimary = ZxBrightWhite,
    primaryContainer = ZxYellow,
    onPrimaryContainer = ZxBlack,
    secondary = ZxBrightBlue,
    onSecondary = ZxBrightWhite,
    secondaryContainer = ZxBrightCyan,
    onSecondaryContainer = ZxBlack,
    tertiary = ZxBlack,
    onTertiary = ZxBrightWhite,
    tertiaryContainer = ZxCyan,
    onTertiaryContainer = ZxBlack,
    error = ZxRed,
    onError = ZxBrightWhite,
    errorContainer = ZxRed,
    onErrorContainer = ZxBrightWhite,
    background = ZxBrightWhite,
    onBackground = ZxBlack,
    surface = ZxWhite,
    onSurface = ZxBlack,
    surfaceVariant = ZxCyan,
    onSurfaceVariant = ZxBlue,
    surfaceTint = ZxBrightCyan,
    surfaceBright = ZxBrightWhite,
    surfaceDim = ZxWhite,
    surfaceContainerLowest = ZxBrightWhite,
    surfaceContainerLow = ZxWhite,
    surfaceContainer = ZxWhite,
    surfaceContainerHigh = ZxBrightWhite,
    surfaceContainerHighest = ZxBrightWhite,
    inverseSurface = ZxBlack,
    inverseOnSurface = ZxBrightWhite,
    inversePrimary = ZxBrightCyan,
    outline = ZxBlack,
    outlineVariant = ZxBlue,
    scrim = ZxBlack,
    primaryFixed = ZxYellow,
    primaryFixedDim = ZxCyan,
    onPrimaryFixed = ZxBlack,
    onPrimaryFixedVariant = ZxBlack,
    secondaryFixed = ZxBrightCyan,
    secondaryFixedDim = ZxCyan,
    onSecondaryFixed = ZxBlack,
    onSecondaryFixedVariant = ZxBlack,
    tertiaryFixed = ZxBrightYellow,
    tertiaryFixedDim = ZxYellow,
    onTertiaryFixed = ZxBlack,
    onTertiaryFixedVariant = ZxBlack,
)

private val ZxSpectrumTheme = EmbersThemeSpec(
    colorScheme = ZxSpectrumColors,
    marketplaceChart = listOf(
        ZxBlue, ZxRed, ZxMagenta, ZxBlack, ZxBrightBlue, ZxGreen,
        ZxCyan, ZxYellow, ZxBrightRed, ZxBrightMagenta, ZxBrightGreen,
        ZxBrightCyan,
    ),
    trendChart = listOf(ZxBlue, ZxRed, ZxBlack),
    trendGrid = ZxCyan,
    trendBaseline = ZxBlue,
    trendFillAlpha = 0f,
    ordersChip = EmbersChipColors(ZxBlue, ZxBrightWhite),
    kenpChip = EmbersChipColors(ZxYellow, ZxBlack),
    positive = ZxBlue,
    coverPalette = ZxSpectrumPalette,
    // Material's default unchecked Switch uses outline (Black) and
    // surfaceContainerHighest (Bright White) in this palette, which looks as
    // strong as the checked state. Use the exact palette's muted blue ink and
    // normal white instead, with no alpha shading.
    switchOff = EmbersSwitchColors(
        thumb = ZxBlue,
        track = ZxWhite,
        border = ZxBlue,
    ),
)

/**
 * The complete in-app palette for one selectable theme. Future themes add a
 * [ThemeMode] entry plus one of these specs with a Material [ColorScheme] and
 * the app's custom chart/data tokens. There is no light/dark "polarity" field:
 * the user's choice selects this exact palette, and only [ThemeMode.SYSTEM]
 * resolves against the Android system setting.
 */
internal data class EmbersThemeSpec(
    val colorScheme: ColorScheme,
    val marketplaceChart: List<Color>,
    val trendChart: List<Color>,
    /** Optional opaque grid colour; null uses the theme outline with alpha. */
    val trendGrid: Color? = null,
    /** Optional opaque baseline colour; null uses the theme outline with alpha. */
    val trendBaseline: Color? = null,
    /** Area fill opacity; 0 skips the fill entirely so palette themes stay exact. */
    val trendFillAlpha: Float = 0.20f,
    val ordersChip: EmbersChipColors,
    val kenpChip: EmbersChipColors,
    val positive: Color,
    /** Non-null enables the monochrome phosphor cover filter and scanlines. */
    val coverPhosphor: Color? = null,
    /** Non-null enables exact nearest-palette cover quantization. */
    val coverPalette: List<Color>? = null,
    /** Optional muted colours for a Material Switch in its off state. */
    val switchOff: EmbersSwitchColors? = null,
) {
    /**
     * Scanlines belong to the phosphor monitor themes only. The C64/Spectrum
     * palette themes deliberately draw crisp emulator-style covers.
     */
    val usesCrtScanlines: Boolean
        get() = coverPhosphor != null

    /**
     * Derived from the background luminance for system-bar icon contrast and
     * the top-bar quick toggle. It is not a theme mode and does not make the
     * theme follow the system setting.
     */
    val isDarkBackground: Boolean
        get() = colorScheme.background.luminance() < 0.5f
}

internal object EmbersThemes {
    val Light = EmbersThemeSpec(
        colorScheme = LightColors,
        marketplaceChart = MarketplaceChartLight,
        trendChart = TrendChartLight,
        ordersChip = EmbersChipColors(OrdersCopper, OnOrdersCopper),
        kenpChip = EmbersChipColors(KenpCobalt, OnKenpCobalt),
        positive = LightPositive,
    ) // No CRT cover treatment: normal full-colour covers.

    val Dark = EmbersThemeSpec(
        colorScheme = DarkColors,
        marketplaceChart = MarketplaceChartDark,
        trendChart = TrendChartDark,
        ordersChip = EmbersChipColors(OrdersCopper, OnOrdersCopper),
        kenpChip = EmbersChipColors(DarkKenpChip, OnDarkKenpChip),
        positive = DarkPositive,
    ) // No CRT cover treatment: normal full-colour covers.

    val PhosphorP3: EmbersThemeSpec = phosphorTheme(PhosphorP3Hue, PhosphorP3Base)

    val PhosphorP31: EmbersThemeSpec = phosphorTheme(PhosphorP31Hue, PhosphorP31Base)

    val Commodore64 = C64Theme

    val ZxSpectrum = ZxSpectrumTheme

    fun resolve(mode: ThemeMode, systemDark: Boolean): EmbersThemeSpec = when (mode) {
        ThemeMode.SYSTEM -> if (systemDark) Dark else Light
        ThemeMode.LIGHT -> Light
        ThemeMode.DARK -> Dark
        ThemeMode.PHOSPHOR_P3 -> PhosphorP3
        ThemeMode.PHOSPHOR_P31 -> PhosphorP31
        ThemeMode.COMMODORE_64 -> Commodore64
        ThemeMode.ZX_SPECTRUM -> ZxSpectrum
    }
}

/** The resolved theme, including the app's custom data/chart token sets. */
internal val LocalEmbersTheme = staticCompositionLocalOf { EmbersThemes.Light }

@Composable
internal fun EmbersTheme(
    theme: EmbersThemeSpec = EmbersThemes.resolve(ThemeMode.SYSTEM, isSystemInDarkTheme()),
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val lightSystemBars = !theme.isDarkBackground
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = lightSystemBars
                isAppearanceLightNavigationBars = lightSystemBars
            }
        }
    }

    CompositionLocalProvider(LocalEmbersTheme provides theme) {
        MaterialTheme(
            colorScheme = theme.colorScheme,
            typography = EmbersTypography,
            content = content,
        )
    }
}

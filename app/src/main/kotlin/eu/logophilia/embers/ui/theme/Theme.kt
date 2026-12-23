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
    val kenpChip: EmbersChipColors,
    val positive: Color,
) {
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
        kenpChip = EmbersChipColors(KenpCobalt, OnKenpCobalt),
        positive = LightPositive,
    )

    val Dark = EmbersThemeSpec(
        colorScheme = DarkColors,
        marketplaceChart = MarketplaceChartDark,
        trendChart = TrendChartDark,
        kenpChip = EmbersChipColors(DarkKenpChip, OnDarkKenpChip),
        positive = DarkPositive,
    )

    fun resolve(mode: ThemeMode, systemDark: Boolean): EmbersThemeSpec = when (mode) {
        ThemeMode.SYSTEM -> if (systemDark) Dark else Light
        ThemeMode.LIGHT -> Light
        ThemeMode.DARK -> Dark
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

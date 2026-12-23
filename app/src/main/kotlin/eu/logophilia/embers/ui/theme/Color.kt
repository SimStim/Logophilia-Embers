package eu.logophilia.embers.ui.theme

import androidx.compose.ui.graphics.Color

/*
 * Brand source palette. These are the real company colours; the Material 3
 * roles below are derived from them and adjusted where needed for contrast.
 */
val Pms265 = Color(0xFF9063CD)
val PearledIvory = Color(0xFFF0E4D2)
val DouglasFir = Color(0xFF36482E)
val BrightCobalt = Color(0xFF416392)
val Copper = Color(0xFFC47E5A)
val RhodamineRed = Color(0xFFE44C9A)
val UltimateGray = Color(0xFF939597)
val RichGold = Color(0xFFC8B273)
val Ink = Color(0xFF1C1B1F)
val DeepInk = Color(0xFF24211C)

// Light scheme roles (verified contrast in ARCHITECTURE.md §8.1).
val LightPrimary = Color(0xFF6F43A8)
val LightPrimaryContainer = Color(0xFFE9DDFF)
val LightOnPrimaryContainer = Color(0xFF2A0A4A)
val LightSecondary = BrightCobalt
val LightSecondaryContainer = Color(0xFFD7E3F7)
val LightOnSecondaryContainer = Color(0xFF0B2440)
val LightTertiary = Color(0xFF7A4A2E)
val LightTertiaryContainer = Color(0xFFF6D9C8)
val LightOnTertiaryContainer = Color(0xFF2E1406)
val LightError = Color(0xFFA81F5E)
val LightSurface = Color(0xFFFAF4EA)
val LightSurfaceVariant = Color(0xFFE7DCCB)
// Warm surface-container ladder, slightly stronger than Hermes' dynamic Vault
// alternation so the Day totals row reads on physical screens without shouting.
val LightSurfaceContainerLowest = Color(0xFFFFFDF8)
val LightSurfaceContainerLow = Color(0xFFF6EFE4)
val LightSurfaceContainer = Color(0xFFF3EBDE)
val LightSurfaceContainerHigh = Color(0xFFEFE6D7)
val LightSurfaceContainerHighest = Color(0xFFECE2D1)
val LightOnSurfaceVariant = Color(0xFF5F5A53)
val LightOutline = Color(0xFF8A8075)
val LightOutlineVariant = Color(0xFFD6C8B4)

// Dark scheme roles. Dark mode follows the website's cobalt ladder rather than
// Douglas Fir: deep cobalt surfaces, Rich Gold for active/selected ink, and
// Ultimate Gray for muted text. Ratios in ARCHITECTURE.md §8.1.
val DarkBackground = Color(0xFF20324E) // cobalt-neutral-700
val DarkSurface = Color(0xFF2A4061) // cobalt-800
val DarkSurfaceVariant = Color(0xFF2A4061) // cobalt-800
val DarkOnBackground = Color(0xFFFAF6EE) // website dark body text
val DarkOnSurface = DarkOnBackground
val DarkPrimary = RichGold
val DarkOnPrimary = DarkBackground
val DarkPrimaryContainer = Color(0xFF60522E) // site secondary-800
val DarkOnPrimaryContainer = Color(0xFFF4E4B8)
val DarkSecondary = Color(0xFFC8DEF8) // site dark primary-400
val DarkOnSecondary = DarkBackground
val DarkSecondaryContainer = Color(0xFF355179) // cobalt-700
val DarkOnSecondaryContainer = RichGold
val DarkTertiary = Color(0xFFE0B49B)
val DarkOnTertiary = Color(0xFF3A1B0C)
val DarkTertiaryContainer = Color(0xFF4A2A1A)
val DarkOnTertiaryContainer = Color(0xFFF6D9C8)
val DarkError = Color(0xFFFFB1CE)
val DarkOnError = Color(0xFF4A0025)
val DarkErrorContainer = Color(0xFF5A0F2C)
val DarkOnErrorContainer = Color(0xFFFFD9E3)
// Ultimate Gray, lifted just enough for AA on the cobalt surfaces.
val DarkOnSurfaceVariant = Color(0xFFA9ABAD)
val DarkOutline = UltimateGray
val DarkOutlineVariant = Color(0xFF4C6E9E) // cobalt-500
val DarkSurfaceContainerLowest = Color(0xFF1E2E46)
val DarkSurfaceContainerLow = DarkBackground
val DarkSurfaceContainer = DarkSurface
val DarkSurfaceContainerHigh = Color(0xFF2F4869)
val DarkSurfaceContainerHighest = Color(0xFF304A70)

/*
 * Data tokens. A chip's colour encodes the metric, so these deliberately do
 * not swap with the theme. Text colours are chosen for contrast:
 *   ink on copper  = 4.95, white on cobalt = 6.13, ink on gold = 7.69.
 */
val OrdersCopper = Color(0xFFC47E5A)
val OnOrdersCopper = DeepInk
val KenpCobalt = Color(0xFF416392)
val OnKenpCobalt = Color(0xFFFFFFFF)
// Cobalt-on-cobalt would disappear in the new dark theme, so the KENP chip
// inverts to the website's light cobalt with deep-cobalt text (9.94:1).
val DarkKenpChip = Color(0xFFC8DEF8)
val OnDarkKenpChip = Color(0xFF1E2E46)
val FreeGold = Color(0xFFC8B273)
val OnFreeGold = DeepInk

/*
 * Directional change. Douglas Fir is the palette's green and stays the light
 * theme's growth accent. Dark mode uses a lifted tint so it reads on cobalt
 * (7.96:1 on DarkSurface).
 */
val LightPositive = DouglasFir
val DarkPositive = Color(0xFFB9D3A9)

/*
 * Marketplace pie slices. A region keeps the same palette slot in both themes;
 * the dark list is lifted so each slice stays distinct on the cobalt surface.
 * The order is fixed, so the largest region always takes the first colour and
 * the legend can be matched by index.
 */
val MarketplaceChartLight = listOf(
    Color(0xFF416392), // cobalt
    Color(0xFFC47E5A), // copper
    Color(0xFFC8B273), // gold
    Color(0xFFE44C9A), // rhodamine
    Color(0xFF9063CD), // purple
    Color(0xFF4E8C6A), // green
    Color(0xFF3F7C7A), // teal
    Color(0xFFB5542E), // rust
    Color(0xFF8C8C4A), // olive
    Color(0xFF5B6FA8), // slate blue
    Color(0xFFA65A6A), // rose
    Color(0xFF2F6F8F), // deep cyan
)

val MarketplaceChartDark = listOf(
    Color(0xFF8FB4E0),
    Color(0xFFE0A07E),
    Color(0xFFE6D08F),
    Color(0xFFF07FB4),
    Color(0xFFB99AE0),
    Color(0xFF9CC49A),
    Color(0xFF7FB8B5),
    Color(0xFFE08A5E),
    Color(0xFFC4C47A),
    Color(0xFFA3B4E0),
    Color(0xFFD99AA8),
    Color(0xFF7FB0CC),
)

/*
 * Book trends draws three overlaid series. Cobalt and copper keep the metrics'
 * existing meaning (reads and paid orders); the palette's green carries free
 * orders. The light theme shades copper and green darker than the pie tokens so
 * the 11 sp peak labels clear 4.5:1 on the card surface. The dark list lifts
 * every line so all three stay distinct on cobalt, and the fills are
 * translucent in the UI so overlaps remain legible.
 */
val TrendChartLight = listOf(
    Color(0xFF416392), // cobalt
    Color(0xFFA85A36), // deep copper
    Color(0xFF3F6F52), // deep green
)

val TrendChartDark = listOf(
    Color(0xFF8FB4E0),
    Color(0xFFE0A07E),
    Color(0xFF9CC49A),
)

/*
 * Phosphor CRT themes. The measured base phosphors are P3 amber (#FFB000) and
 * P31 green (#33FF33). Every role, chart slice and chip in each CRT theme is a
 * shade of that one hue (saturation kept at 1.0; darkness only for the CRT
 * black/surface ladder, lightened shades for foregrounds and containers), so
 * no foreign hue enters either set.
 */
internal val PhosphorP3Base = Color(0xFFFFB000)
internal val PhosphorP31Base = Color(0xFF33FF33)
internal const val PhosphorP3Hue = 41.4117647f
internal const val PhosphorP31Hue = 120f

internal fun phosphorShade(hue: Float, lightnessPercent: Float): Color =
    Color.hsl(
        hue = hue,
        saturation = 1f,
        lightness = (lightnessPercent / 100f).coerceIn(0f, 1f),
    )

/*
 * Commodore 64: Pepto palette (16 exact VIC-II colours), used without any
 * shading or lightening.
 */
internal val C64Black = Color(0xFF000000)
internal val C64White = Color(0xFFFFFFFF)
internal val C64Red = Color(0xFF68372B)
internal val C64Cyan = Color(0xFF70A4B2)
internal val C64Purple = Color(0xFF6F3D86)
internal val C64Green = Color(0xFF588D43)
internal val C64Blue = Color(0xFF352879)
internal val C64Yellow = Color(0xFFB8C76F)
internal val C64Orange = Color(0xFF6F4F25)
internal val C64Brown = Color(0xFF433900)
internal val C64LightRed = Color(0xFF9A6759)
internal val C64DarkGray = Color(0xFF444444)
internal val C64Gray = Color(0xFF6C6C6C)
internal val C64LightGreen = Color(0xFF9AD284)
internal val C64LightBlue = Color(0xFF6C5EB5)
internal val C64LightGray = Color(0xFF959595)

internal val C64Palette = listOf(
    C64Black, C64White, C64Red, C64Cyan, C64Purple, C64Green, C64Blue, C64Yellow,
    C64Orange, C64Brown, C64LightRed, C64DarkGray, C64Gray, C64LightGreen,
    C64LightBlue, C64LightGray,
)

/*
 * ZX Spectrum: the 15 distinct colours from the PixelSynth palette (eight
 * normal + eight bright, with bright black identical to black). Exact values;
 * no shading or lightening.
 */
internal val ZxBlack = Color(0xFF000000)
internal val ZxBlue = Color(0xFF0000D7)
internal val ZxRed = Color(0xFFD70000)
internal val ZxMagenta = Color(0xFFD700D7)
internal val ZxGreen = Color(0xFF00D700)
internal val ZxCyan = Color(0xFF00D7D7)
internal val ZxYellow = Color(0xFFD7D700)
internal val ZxWhite = Color(0xFFD7D7D7)
internal val ZxBrightBlue = Color(0xFF0000FF)
internal val ZxBrightRed = Color(0xFFFF0000)
internal val ZxBrightMagenta = Color(0xFFFF00FF)
internal val ZxBrightGreen = Color(0xFF00FF00)
internal val ZxBrightCyan = Color(0xFF00FFFF)
internal val ZxBrightYellow = Color(0xFFFFFF00)
internal val ZxBrightWhite = Color(0xFFFFFFFF)

internal val ZxSpectrumPalette = listOf(
    ZxBlack, ZxBlue, ZxRed, ZxMagenta, ZxGreen, ZxCyan, ZxYellow, ZxWhite,
    ZxBrightBlue, ZxBrightRed, ZxBrightMagenta, ZxBrightGreen, ZxBrightCyan,
    ZxBrightYellow, ZxBrightWhite,
)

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

// Light scheme roles (verified contrast in PLAN.md §8.1).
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
val LightOnSurfaceVariant = Color(0xFF5F5A53)
val LightOutline = Color(0xFF8A8075)
val LightOutlineVariant = Color(0xFFD6C8B4)

// Dark scheme roles. Dark mode follows the website's cobalt ladder rather than
// Douglas Fir: deep cobalt surfaces, Rich Gold for active/selected ink, and
// Ultimate Gray for muted text. Ratios in PLAN.md §8.1.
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

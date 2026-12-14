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

// Dark scheme roles.
val DarkPrimary = Color(0xFFC3ABE6)
val DarkOnPrimary = Color(0xFF2A0A4A)
val DarkPrimaryContainer = Color(0xFF4B2A73)
val DarkOnPrimaryContainer = Color(0xFFE9DDFF)
val DarkSecondary = Color(0xFF9DBBE4)
val DarkOnSecondary = Color(0xFF0B2440)
val DarkSecondaryContainer = Color(0xFF1F3C5C)
val DarkOnSecondaryContainer = Color(0xFFD7E3F7)
val DarkTertiary = Color(0xFFE0B49B)
val DarkOnTertiary = Color(0xFF3A1B0C)
val DarkTertiaryContainer = Color(0xFF4A2A1A)
val DarkOnTertiaryContainer = Color(0xFFF6D9C8)
val DarkError = Color(0xFFFFB1CE)
val DarkOnError = Color(0xFF4A0025)
val DarkSurface = Color(0xFF2C3B26)
val DarkSurfaceVariant = Color(0xFF465841)
val DarkOnSurfaceVariant = Color(0xFFC9C5BD)
val DarkOutline = Color(0xFF9A948A)
val DarkOutlineVariant = Color(0xFF5A6B54)

/*
 * Data tokens. A chip's colour encodes the metric, so these deliberately do
 * not swap with the theme. Text colours are chosen for contrast:
 *   ink on copper  = 4.95, white on cobalt = 6.13, ink on gold = 7.69.
 */
val OrdersCopper = Color(0xFFC47E5A)
val OnOrdersCopper = DeepInk
val KenpCobalt = Color(0xFF416392)
val OnKenpCobalt = Color(0xFFFFFFFF)
val FreeGold = Color(0xFFC8B273)
val OnFreeGold = DeepInk

/*
 * Directional change. Douglas Fir is the palette's green; on the dark surface
 * it would vanish, so dark mode gets a lightened tint of the same hue
 * (contrast 7.2:1 on DarkSurface). Light mode uses Douglas Fir directly
 * (9.1:1 on LightSurface).
 */
val LightPositive = DouglasFir
val DarkPositive = Color(0xFFB9D3A9)

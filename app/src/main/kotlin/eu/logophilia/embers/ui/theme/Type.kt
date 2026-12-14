package eu.logophilia.embers.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import eu.logophilia.embers.R

/*
 * Brand type, shared with Hermes: Comfortaa for headings and navigational
 * labels, EB Garamond for body copy. Both are bundled as variable fonts, so
 * each weight below is a real instance of the same file. The OFL licences
 * ship in the APK at assets/licenses/.
 *
 * Main body copy has exactly one size (18 sp, see BODY_SIZE). Navigation and
 * decoration — month jumps, weekday labels, chips, the privacy footnote — use
 * the smaller label tier on purpose.
 */
private fun variableFont(
    resId: Int,
    weight: FontWeight,
    style: FontStyle = FontStyle.Normal,
) = Font(
    resId = resId,
    weight = weight,
    style = style,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

private val EBGaramond = FontFamily(
    variableFont(R.font.ebgaramond, FontWeight.Normal),
    variableFont(R.font.ebgaramond, FontWeight.Medium),
    variableFont(R.font.ebgaramond, FontWeight.SemiBold),
    variableFont(R.font.ebgaramond, FontWeight.Bold),
    variableFont(R.font.ebgaramond_italic, FontWeight.Normal, FontStyle.Italic),
    variableFont(R.font.ebgaramond_italic, FontWeight.Bold, FontStyle.Italic),
)

private val Comfortaa = FontFamily(
    variableFont(R.font.comfortaa, FontWeight.Normal),
    variableFont(R.font.comfortaa, FontWeight.Medium),
    variableFont(R.font.comfortaa, FontWeight.SemiBold),
    variableFont(R.font.comfortaa, FontWeight.Bold),
)

/**
 * The single size for body copy. Garamond has a small x-height, so 18 sp reads
 * like the 16 sp sans it replaces. Everything that is running text — book
 * titles, status lines, paragraphs, notes — uses this one size.
 */
private val BODY_SIZE = 18.sp
private val BODY_LINE = 26.sp

private fun body(weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = EBGaramond,
    fontWeight = weight,
    fontSize = BODY_SIZE,
    lineHeight = BODY_LINE,
)

private fun heading(size: Int, line: Int, weight: FontWeight = FontWeight.SemiBold) = TextStyle(
    fontFamily = Comfortaa,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

private fun label(size: Int, line: Int) = TextStyle(
    fontFamily = Comfortaa,
    fontWeight = FontWeight.Medium,
    fontSize = size.sp,
    lineHeight = line.sp,
)

val EmbersTypography = Typography(
    displaySmall = heading(32, 38),
    headlineMedium = heading(26, 32),
    headlineSmall = heading(24, 30),
    titleLarge = heading(22, 28),
    titleMedium = heading(18, 24, FontWeight.Medium),
    titleSmall = heading(16, 22, FontWeight.Medium),
    bodyLarge = body(),
    bodyMedium = body(),
    bodySmall = body(),
    labelLarge = label(14, 20),
    labelMedium = label(12, 16),
    labelSmall = label(11, 16),
)

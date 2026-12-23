package eu.logophilia.embers.ui.home

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import eu.logophilia.embers.R
import eu.logophilia.embers.data.MonthlyTotals
import eu.logophilia.embers.ui.components.formatCount
import eu.logophilia.embers.ui.components.formatMoney
import kotlin.math.round

private const val REFERENCE_NUMBER_SP = 64f
private const val OVERVIEW_WIDTH_FRACTION = 0.75f
private const val DIGIT_REFERENCE = "0123456789.,—"

internal data class OverviewNumbers(
    val royalties: String,
    val orders: String,
    val kenp: String,
) {
    val labels: List<String> get() = listOf(royalties, orders, kenp)
}

/** Formats the current month's three headline figures for the Overview card. */
internal fun overviewNumbers(totals: MonthlyTotals): OverviewNumbers = OverviewNumbers(
    royalties = totals.royaltyTotal?.let(::formatMoney) ?: "—",
    orders = formatCount(round(totals.paidEbooks + totals.freeEbooks)),
    kenp = formatCount(round(totals.kenp)),
)

private data class OverviewTextMetrics(
    val fontSizePx: Float,
    val heightPx: Float,
    val baselinePx: Float,
)

/**
 * The Month/Visual headline card. The widest of the three numbers is measured
 * and sized to 75% of the card's content width; that same size is shared by
 * all three right-aligned numbers. Text is drawn against the tight digit
 * bounding box rather than the font's full ascent/descent line box, so the
 * heading-to-number spacing stays compact.
 */
@Composable
internal fun OverviewCard(
    totals: MonthlyTotals,
    baseCurrency: String?,
    modifier: Modifier = Modifier,
) {
    val numbers = overviewNumbers(totals)
    val context = LocalContext.current
    val density = LocalDensity.current
    val typeface = remember(context) {
        ResourcesCompat.getFont(context, R.font.ebgaramond) ?: Typeface.DEFAULT
    }
    val royaltiesLabel = baseCurrency?.let {
        stringResource(R.string.home_overview_royalties_currency, it)
    } ?: stringResource(R.string.home_row_royalties)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.home_overview_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val labels = numbers.labels
                val metrics = remember(
                    labels,
                    constraints.maxWidth,
                    density,
                    typeface,
                ) {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.typeface = typeface
                    }
                    val referencePx = with(density) { REFERENCE_NUMBER_SP.sp.toPx() }
                    paint.textSize = referencePx
                    val widestPx = labels.maxOf { paint.measureText(it) }
                    val targetWidthPx =
                        constraints.maxWidth.toFloat() * OVERVIEW_WIDTH_FRACTION
                    val fittedPx = if (widestPx > 0f) {
                        referencePx * targetWidthPx / widestPx
                    } else {
                        referencePx
                    }
                    paint.textSize = fittedPx
                    val bounds = Rect()
                    paint.getTextBounds(
                        DIGIT_REFERENCE,
                        0,
                        DIGIT_REFERENCE.length,
                        bounds,
                    )
                    OverviewTextMetrics(
                        fontSizePx = fittedPx,
                        heightPx = bounds.height().toFloat(),
                        baselinePx = -bounds.top.toFloat(),
                    )
                }
                val numberHeight = with(density) { metrics.heightPx.toDp() }
                val numberColor = MaterialTheme.colorScheme.onSurface
                val numberPaint = remember(
                    typeface,
                    metrics.fontSizePx,
                    numberColor,
                ) {
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.typeface = typeface
                        textSize = metrics.fontSizePx
                        textAlign = Paint.Align.RIGHT
                        color = numberColor.toArgb()
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    OverviewSection(
                        label = royaltiesLabel,
                        value = numbers.royalties,
                        height = numberHeight,
                        baselinePx = metrics.baselinePx,
                        paint = numberPaint,
                    )
                    OverviewSection(
                        label = stringResource(R.string.home_overview_orders),
                        value = numbers.orders,
                        height = numberHeight,
                        baselinePx = metrics.baselinePx,
                        paint = numberPaint,
                    )
                    OverviewSection(
                        label = stringResource(R.string.home_overview_kenp),
                        value = numbers.kenp,
                        height = numberHeight,
                        baselinePx = metrics.baselinePx,
                        paint = numberPaint,
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewSection(
    label: String,
    value: String,
    height: Dp,
    baselinePx: Float,
    paint: Paint,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = "$label $value" },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            drawContext.canvas.nativeCanvas.drawText(
                value,
                size.width,
                baselinePx,
                paint,
            )
        }
    }
}

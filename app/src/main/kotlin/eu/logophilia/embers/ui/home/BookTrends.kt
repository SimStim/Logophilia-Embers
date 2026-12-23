package eu.logophilia.embers.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import eu.logophilia.embers.R
import eu.logophilia.embers.data.BOOK_TREND_DAYS
import eu.logophilia.embers.data.BookTrend
import eu.logophilia.embers.data.TrendDay
import eu.logophilia.embers.ui.components.formatCount
import eu.logophilia.embers.ui.theme.LocalEmbersTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

private val CHART_HEIGHT = 180.dp

/** Which rolling chart owns the open day popover. */
internal enum class TrendCard {
    ROYALTIES,
    BOOK,
}

/** The selected day on one of the Visual trend cards. */
internal data class TrendSelection(
    val card: TrendCard,
    val index: Int,
)

/** One line on the chart. [values] are chronological, one per day. */
internal data class TrendSeries(
    val label: String,
    val values: List<Double>,
    val color: Color,
)

/**
 * The Visual view's overlaid 30-day workbook trend. Each series is normalised
 * to its own peak so Kindle+ pages and order counts can be compared by shape;
 * the actual peaks stay in the TalkBack summary.
 *
 * [selected] is the day under the user's finger, or null when no popover is
 * open. Tapping or swiping inside the plot selects a day; [onSelect] updates
 * the parent so the popover can follow the finger. [onPlotBounds] reports the
 * plot's window bounds so the parent can dismiss a press outside it.
 */
@Composable
internal fun BookTrendsCard(
    trend: BookTrend,
    selected: Int?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    onPlotBounds: (IntRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalEmbersTheme.current.trendChart
    val series = listOf(
        TrendSeries(
            label = stringResource(R.string.home_royalty_kindle),
            values = trend.days.map { it.kindlePages },
            color = palette[0],
        ),
        TrendSeries(
            label = stringResource(R.string.home_row_ebooks_paid),
            values = trend.days.map { it.paidOrders },
            color = palette[1],
        ),
        TrendSeries(
            label = stringResource(R.string.home_row_ebooks_free),
            values = trend.days.map { it.freeOrders },
            color = palette[2],
        ),
    )
    val peaks = series.map { it.values.maxOrNull() ?: 0.0 }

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
                text = stringResource(R.string.home_trends_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            TrendChart(
                series = series,
                dates = trend.days.map { it.date },
                selected = selected,
                onSelect = onSelect,
                onDismiss = onDismiss,
                onPlotBounds = onPlotBounds,
                yAxisLabel = stringResource(R.string.home_trends_units),
                description = stringResource(
                    R.string.home_trends_description,
                    BOOK_TREND_DAYS,
                    formatCount(peaks[0]),
                    formatCount(peaks[1]),
                    formatCount(peaks[2]),
                ),
            ) { fraction ->
                selected?.let(trend.days::getOrNull)?.let { day ->
                    TrendDayPopup(day, fraction, onDismiss)
                }
            }
            BookTrendLegend(series)
        }
    }
}

@Composable
internal fun TrendChart(
    series: List<TrendSeries>,
    dates: List<LocalDate>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    onPlotBounds: (IntRect) -> Unit,
    yAxisLabel: String,
    description: String,
    popupContent: @Composable (fraction: Float) -> Unit,
) {
    val normalised = series.map { normaliseToPeak(it.values) }
    val theme = LocalEmbersTheme.current
    val grid = theme.trendGrid ?: MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val baseline = theme.trendBaseline ?: MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val fillAlpha = theme.trendFillAlpha
    val pointCount = dates.size
    val selectedDay = selected?.let(dates::getOrNull)
    val selectedFraction = if (selectedDay != null && pointCount > 1) {
        selected.toFloat() / (pointCount - 1)
    } else {
        0f
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CHART_HEIGHT)
                .onGloballyPositioned { coordinates ->
                    val rect = coordinates.boundsInWindow()
                    onPlotBounds(
                        IntRect(
                            left = rect.left.roundToInt(),
                            top = rect.top.roundToInt(),
                            right = rect.right.roundToInt(),
                            bottom = rect.bottom.roundToInt(),
                        ),
                    )
                }
                .pointerInput(pointCount) {
                    detectTapGestures { offset ->
                        indexAt(offset.x, size.width.toFloat(), pointCount)?.let(onSelect)
                    }
                }
                // A horizontal drag updates the date under the finger. Vertical
                // drags are left to the surrounding scroll container.
                .pointerInput(pointCount) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            indexAt(offset.x, size.width.toFloat(), pointCount)?.let(onSelect)
                        },
                        onHorizontalDrag = { change, _ ->
                            indexAt(change.position.x, size.width.toFloat(), pointCount)
                                ?.let(onSelect)
                        },
                    )
                },
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clearAndSetSemantics { contentDescription = description },
            ) {
                val width = size.width
                val height = size.height
                if (width <= 0f || height <= 0f) return@Canvas

                // Keep the top and bottom strokes inside the canvas instead of
                // letting the clip shave half their width off.
                val plotTop = 2.dp.toPx()
                val plotBottom = height - 2.dp.toPx()
                val plotHeight = plotBottom - plotTop
                if (plotHeight <= 0f) return@Canvas

                // Quarter lines are enough to read a shape; the three series are
                // normalised separately, so there is no shared numeric scale.
                for (step in 1..3) {
                    val y = plotTop + plotHeight * step / 4f
                    drawLine(
                        color = grid,
                        start = Offset(0f, y),
                        end = Offset(width, y),
                        strokeWidth = Stroke.HairlineWidth,
                    )
                }
                drawLine(
                    color = baseline,
                    start = Offset(0f, plotBottom),
                    end = Offset(width, plotBottom),
                    strokeWidth = Stroke.HairlineWidth,
                )

                val xStep = if (pointCount > 1) width / (pointCount - 1) else 0f

                // Fills first, then every stroke, so a later translucent fill
                // cannot wash out an earlier line. Palette themes set the
                // fill alpha to 0 so no blended off-palette shades appear.
                if (fillAlpha > 0f) {
                    normalised.forEachIndexed { index, values ->
                        if (values.size < 2) return@forEachIndexed
                        val fill = Path().apply {
                            moveTo(0f, plotBottom)
                            values.forEachIndexed { pointIndex, value ->
                                lineTo(
                                    x = pointIndex * xStep,
                                    y = plotBottom - value.coerceIn(0f, 1f) * plotHeight,
                                )
                            }
                            lineTo((values.size - 1) * xStep, plotBottom)
                            close()
                        }
                        drawPath(
                            path = fill,
                            color = series[index].color.copy(alpha = fillAlpha),
                        )
                    }
                }

                normalised.forEachIndexed { index, values ->
                    if (values.size < 2) return@forEachIndexed
                    val line = Path().apply {
                        values.forEachIndexed { pointIndex, value ->
                            val point = Offset(
                                x = pointIndex * xStep,
                                y = plotBottom - value.coerceIn(0f, 1f) * plotHeight,
                            )
                            if (pointIndex == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
                        }
                    }
                    drawPath(
                        path = line,
                        color = series[index].color,
                        style = Stroke(
                            width = Stroke.HairlineWidth,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }
            // The y-axis caption sits inside the plot, above the shapes.
            Text(
                text = yAxisLabel,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 2.dp, top = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (selectedDay != null) {
                popupContent(selectedFraction)
            }
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // Labels are left-aligned on the point they name: the window runs
            // from -30 days to today, so the midpoint is exactly -15 days.
            Text(
                text = stringResource(R.string.home_trends_day_offset, BOOK_TREND_DAYS),
                modifier = Modifier.align(Alignment.BottomStart),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.home_trends_day_offset, BOOK_TREND_DAYS / 2),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = maxWidth / 2),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.home_trends_days),
                modifier = Modifier.align(Alignment.BottomEnd),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** The day index under [x], or null when there is nothing to select. */
private fun indexAt(x: Float, width: Float, count: Int): Int? {
    if (count <= 1 || width <= 0f) return null
    val fraction = (x / width).coerceIn(0f, 1f)
    return (fraction * (count - 1)).roundToInt().coerceIn(0, count - 1)
}

/**
 * The Log-style card for one day: the date, then Kindle+, paid and free values.
 * Unlike the Log bubbles, every line is always present, so a zero is shown as
 * zero rather than hidden.
 */
@Composable
private fun TrendDayPopup(day: TrendDay, fraction: Float, onDismiss: () -> Unit) {
    TrendPopup(
        date = day.date,
        fraction = fraction,
        onDismiss = onDismiss,
    ) {
        TrendPopupLine(
            pluralStringResource(
                R.plurals.log_kenp_reads,
                day.kindlePages.toInt(),
                formatCount(day.kindlePages),
            ),
        )
        TrendPopupLine(
            pluralStringResource(
                R.plurals.log_paid_orders,
                day.paidOrders.toInt(),
                formatCount(day.paidOrders),
            ),
        )
        TrendPopupLine(
            pluralStringResource(
                R.plurals.log_free_orders,
                day.freeOrders.toInt(),
                formatCount(day.freeOrders),
            ),
        )
    }
}

/** Shared non-focusable day popover with a long-form date and caller lines. */
@Composable
internal fun TrendPopup(
    date: LocalDate,
    fraction: Float,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val positionProvider = remember(fraction, density) {
        TrendPopupPositionProvider(
            fraction = fraction,
            gap = with(density) { 8.dp.roundToPx() },
            margin = with(density) { 8.dp.roundToPx() },
        )
    }
    val formattedDate = remember(date) {
        date.format(
            DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
                .withLocale(Locale.getDefault()),
        )
    }

    Popup(
        popupPositionProvider = positionProvider,
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
            // The popup is deliberately non-focusable so a fresh swipe on the
            // plot is not swallowed by an outside-tap dismissal. A tap on the
            // card itself closes it instead.
            modifier = Modifier.pointerInput(Unit) {
                detectTapGestures { onDismiss() }
            },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 6.dp,
            border = BorderStroke(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            ),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                TrendPopupLine(formattedDate)
                content()
            }
        }
    }
}

@Composable
internal fun TrendPopupLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/**
 * Centers the card on the selected point and prefers the space above the plot.
 * If that would leave the window, it falls back below and finally clamps to the
 * nearest edge, so the card is never clipped.
 */
private class TrendPopupPositionProvider(
    private val fraction: Float,
    private val gap: Int,
    private val margin: Int,
) : PopupPositionProvider {

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
        val pointX = anchorBounds.left + (anchorBounds.width * fraction).roundToInt()
        val x = (pointX - popupContentSize.width / 2).coerceIn(margin, maxX)

        val maxY = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)
        val above = anchorBounds.top - gap - popupContentSize.height
        val below = anchorBounds.bottom + gap
        val y = when {
            above >= margin -> above
            below <= maxY -> below
            else -> maxY
        }
        return IntOffset(x, y)
    }
}

@Composable
private fun BookTrendLegend(series: List<TrendSeries>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        series.forEach { item ->
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .height(3.dp)
                        .background(item.color, RoundedCornerShape(2.dp)),
                )
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

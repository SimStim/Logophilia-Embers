package eu.logophilia.embers.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import eu.logophilia.embers.R
import eu.logophilia.embers.data.TitleBsr
import eu.logophilia.embers.data.db.DayTitleRow
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** One title's activity on one day, shared by the Log and Day screens. */
data class TitleActivity(
    val asin: String,
    val title: String,
    val paidUnits: Double,
    val freeUnits: Double,
    val pages: Double,
    val bsr: Int? = null,
    val bsrDate: LocalDate? = null,
) {
    val units: Double get() = paidUnits + freeUnits
}

/**
 * Maps daily grouped rows to the shared title-row model and applies the Log
 * view's ordering: combined activity descending, then title. Both screens use
 * this so the same day's titles appear in the same order.
 */
internal fun List<DayTitleRow>.toTitleActivities(
    bsrByAsin: Map<String, TitleBsr>,
): List<TitleActivity> =
    map { row ->
        val bsr = bsrByAsin[row.asin]
        TitleActivity(
            asin = row.asin,
            title = row.title,
            paidUnits = row.paidUnits,
            freeUnits = row.freeUnits,
            pages = row.pages,
            bsr = bsr?.bestPaidRank,
            bsrDate = bsr?.bestPaidDate
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        )
    }.sortedWith(
        compareByDescending<TitleActivity> { it.units + it.pages }
            .thenBy { it.title.lowercase(Locale.getDefault()) },
    )

@Composable
internal fun TitleActivityRow(
    row: TitleActivity,
    detailsOpen: Boolean,
    bsrOpen: Boolean,
    onChipClick: () -> Unit,
    onAnchorBounds: (IntRect) -> Unit,
    onBsrClick: (IntRect) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        BookCover(asin = row.asin, title = row.title)
        Spacer(Modifier.width(14.dp))

        // The rank is a link inside the title paragraph so it wraps with the
        // title. The popup is anchored to the paragraph, but only the link's own
        // bounds count as inside: a tap on the rest of the title dismisses it.
        val titleCoordinates = remember { RowCoordinates() }
        val titleLayout = remember { TextLayoutHolder() }
        val linkColor = MaterialTheme.colorScheme.primary
        val bsr = row.bsr
        val bsrLabel = bsr?.let { "#$it" }
        val titleText = buildAnnotatedString {
            append(row.title)
            if (bsrLabel != null) {
                append(" ")
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "bsr",
                        styles = TextLinkStyles(style = SpanStyle(color = linkColor)),
                    ) { _ ->
                        val layout = titleLayout.value
                        val coordinates = titleCoordinates.value
                        if (layout != null && coordinates != null) {
                            val start = row.title.length + 1
                            val linkRect = layout
                                .getPathForRange(start, start + bsrLabel.length)
                                .getBounds()
                            val topLeft = coordinates.localToWindow(
                                Offset(linkRect.left, linkRect.top),
                            )
                            val bottomRight = coordinates.localToWindow(
                                Offset(linkRect.right, linkRect.bottom),
                            )
                            onBsrClick(
                                IntRect(
                                    left = topLeft.x.toInt(),
                                    top = topLeft.y.toInt(),
                                    right = bottomRight.x.toInt(),
                                    bottom = bottomRight.y.toInt(),
                                ),
                            )
                        }
                    },
                ) {
                    append(bsrLabel)
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
                .onGloballyPositioned { titleCoordinates.value = it },
        ) {
            Text(
                text = titleText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                onTextLayout = { titleLayout.value = it },
            )
            if (bsrOpen) BsrDatePopup(row)
        }

        // Both chips are one target: either opens the same details card, and
        // the popup is standing on their shared column.
        Box(
            modifier = Modifier.onGloballyPositioned {
                if (!detailsOpen) return@onGloballyPositioned
                val bounds = it.boundsInWindow()
                onAnchorBounds(
                    IntRect(
                        left = bounds.left.toInt(),
                        top = bounds.top.toInt(),
                        right = bounds.right.toInt(),
                        bottom = bounds.bottom.toInt(),
                    ),
                )
            },
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (row.units > 0.0) {
                    OrdersChip(
                        text = orderLabel(row.paidUnits, row.freeUnits),
                        onClick = onChipClick,
                    )
                }
                if (row.pages > 0.0) {
                    KenpChip(
                        text = formatCount(row.pages),
                        onClick = onChipClick,
                    )
                }
            }
            if (detailsOpen) {
                MetricDetailsPopup(row)
            }
        }
    }
}

private fun orderLabel(paid: Double, free: Double): String =
    "${formatCount(paid)}+${formatCount(free)}"

/** Plain holder for the row's layout coordinates, read only during popup placement. */
private class RowCoordinates {
    var value: LayoutCoordinates? = null
}

/** Plain holder for the title's text layout, read only when the link is tapped. */
private class TextLayoutHolder {
    var value: TextLayoutResult? = null
}

/**
 * The compact card next to a title's chips. It is a non-focusable popup, not a
 * dialog: it has no scrim and does not consume taps meant for the rest of the
 * screen, so navigation stays available while it is open.
 */
@Composable
private fun MetricDetailsPopup(row: TitleActivity) {
    val density = LocalDensity.current
    val positionProvider = remember(density) {
        DetailsPositionProvider(
            gap = with(density) { 8.dp.roundToPx() },
            margin = with(density) { 8.dp.roundToPx() },
        )
    }

    Popup(
        popupPositionProvider = positionProvider,
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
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
                if (row.units > 0.0) {
                    MetricDetailLine(
                        text = pluralStringResource(
                            R.plurals.log_paid_orders,
                            row.paidUnits.toInt(),
                            formatCount(row.paidUnits),
                        ),
                    )
                    MetricDetailLine(
                        text = pluralStringResource(
                            R.plurals.log_free_orders,
                            row.freeUnits.toInt(),
                            formatCount(row.freeUnits),
                        ),
                    )
                }
                if (row.pages > 0.0) {
                    MetricDetailLine(
                        text = pluralStringResource(
                            R.plurals.log_kenp_reads,
                            row.pages.toInt(),
                            formatCount(row.pages),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricDetailLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/** The small card that says when the best paid Sales Rank was reached. */
@Composable
private fun BsrDatePopup(row: TitleActivity) {
    val date = row.bsrDate ?: return
    val formatted = remember(date) {
        date.format(
            DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
                .withLocale(Locale.getDefault()),
        )
    }
    val density = LocalDensity.current
    val positionProvider = remember(density) {
        DetailsPositionProvider(
            gap = with(density) { 8.dp.roundToPx() },
            margin = with(density) { 8.dp.roundToPx() },
        )
    }

    Popup(
        popupPositionProvider = positionProvider,
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 6.dp,
            border = BorderStroke(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            ),
        ) {
            Text(
                text = stringResource(R.string.log_bsr_highest_on, formatted),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

/**
 * Prefer the space just above the anchor, right-aligned to it; fall back below
 * or to the nearest edge so the card is never clipped by the window.
 */
internal class DetailsPositionProvider(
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
        val aligned = when (layoutDirection) {
            LayoutDirection.Ltr -> anchorBounds.right - popupContentSize.width
            LayoutDirection.Rtl -> anchorBounds.left
        }
        val x = aligned.coerceIn(margin, maxX)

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

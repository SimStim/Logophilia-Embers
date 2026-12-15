package eu.logophilia.embers.ui.log

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import eu.logophilia.embers.R
import eu.logophilia.embers.ui.components.BookCover
import eu.logophilia.embers.ui.components.KenpChip
import eu.logophilia.embers.ui.components.OrdersChip
import eu.logophilia.embers.ui.components.RowDivider
import eu.logophilia.embers.ui.components.formatCount
import eu.logophilia.embers.ui.theme.EmbersTheme
import eu.logophilia.embers.ui.theme.LocalEmbersDarkTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun LogScreen(
    state: LogUiState,
    connected: Boolean,
    onConnect: () -> Unit,
    onOpenSync: () -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
    onLoadOlder: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val monthFormatter = remember(locale) {
        DateTimeFormatter.ofPattern(
            DateFormat.getBestDateTimePattern(locale, "yMMM"),
            locale,
        )
    }
    val listState = rememberLazyListState()

    // The month bar follows the list: once a day from an older month reaches the
    // top of the viewport, that month becomes the one shown. The data window is
    // still anchored to the selected month, so scrolling never reloads the list.
    val visibleMonth by remember(state.days) {
        derivedStateOf {
            val days = state.days
            // Past the last day (loading footer, privacy note) keep the month of
            // the oldest visible content rather than snapping back to the anchor.
            val date = (days.getOrNull(listState.firstVisibleItemIndex) ?: days.lastOrNull())?.date
            date?.let(YearMonth::from)
        }
    }
    val shownMonth = visibleMonth ?: state.selectedMonth

    // A pager jump should start at the newest day of that month, not keep the
    // scroll offset from the month the user was reading. Appending older months
    // leaves the count above one, so only a reset scrolls.
    LaunchedEffect(state.selectedMonth, state.loadedMonthCount) {
        if (state.loadedMonthCount <= 1) listState.scrollToItem(0)
    }

    // Only auto-append after the user has actually moved the list: the first
    // layout briefly reports a short list, which would otherwise preload months
    // before anyone scrolled.
    var userScrolled by remember { mutableStateOf(false) }
    // One metric popover at a time. The row key identifies which title owns it;
    // the badge group's window bounds tell an outside tap from a tap on the
    // badges themselves.
    var openDetailsKey by remember { mutableStateOf<String?>(null) }
    var openAnchorBounds by remember { mutableStateOf<IntRect?>(null) }
    // The BSR suffix has its own small popover. Only one popover is open at a
    // time; the anchor bounds tell an outside tap from a tap on the suffix.
    var openBsrKey by remember { mutableStateOf<String?>(null) }
    var openBsrAnchorBounds by remember { mutableStateOf<IntRect?>(null) }
    val windowCoordinates = remember { WindowCoordinates() }

    fun closeDetails() {
        openDetailsKey = null
        openAnchorBounds = null
    }

    fun closeBsr() {
        openBsrKey = null
        openBsrAnchorBounds = null
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { scrolling ->
                if (scrolling) {
                    userScrolled = true
                    closeDetails()
                    closeBsr()
                }
            }
    }
    LaunchedEffect(state.selectedMonth) {
        closeDetails()
        closeBsr()
    }

    // The "older month" footer sits just above the privacy note; when it comes
    // into view, pull in the next older month. Appending moves the footer down,
    // so this settles after one month unless the list is still too short to
    // scroll.
    val reachedEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            last >= info.totalItemsCount - 2
        }
    }
    LaunchedEffect(reachedEnd, state.hasMoreOlder, state.days.size, userScrolled) {
        if (reachedEnd && state.hasMoreOlder && userScrolled) onLoadOlder()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { windowCoordinates.value = it }
            // Observe taps before the children handle them, but never consume:
            // an outside tap closes the popover and still performs its own
            // action, so navigation is never blocked. The loop stays installed
            // for the screen's lifetime, because restarting a pointer input in
            // the middle of a gesture would drop that gesture's tap.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type != PointerEventType.Press) continue
                        if (openDetailsKey == null && openBsrKey == null) continue
                        val position = event.changes.firstOrNull()?.position ?: continue
                        val windowPosition =
                            windowCoordinates.value?.localToWindow(position) ?: continue
                        val bounds =
                            if (openDetailsKey != null) openAnchorBounds else openBsrAnchorBounds
                        val onAnchor = bounds != null &&
                            windowPosition.x >= bounds.left &&
                            windowPosition.x <= bounds.right &&
                            windowPosition.y >= bounds.top &&
                            windowPosition.y <= bounds.bottom
                        if (!onAnchor) {
                            closeDetails()
                            closeBsr()
                        }
                    }
                }
            },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (state.months.isNotEmpty()) {
                MonthNavigator(
                    months = state.months,
                    selected = shownMonth,
                    monthFormatter = monthFormatter,
                    onSelectMonth = onSelectMonth,
                )
                Spacer(Modifier.height(4.dp))
            }

            when {
                state.loading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }

                state.isEmpty -> EmptyLog(
                    modifier = Modifier.fillMaxSize(),
                    connected = connected,
                    onConnect = onConnect,
                    onOpenSync = onOpenSync,
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 8.dp,
                        bottom = 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(state.days) { day ->
                        DayCard(
                            day = day,
                            openDetailsKey = openDetailsKey,
                            openBsrKey = openBsrKey,
                            onChipClick = { key ->
                                closeBsr()
                                if (openDetailsKey != key) openAnchorBounds = null
                                openDetailsKey = key
                            },
                            onAnchorBounds = { key, bounds ->
                                if (openDetailsKey == key) openAnchorBounds = bounds
                            },
                            onBsrClick = { key, bounds ->
                                closeDetails()
                                openBsrKey = key
                                openBsrAnchorBounds = bounds
                            },
                        )
                    }
                    if (state.hasMoreOlder) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    item {
                        Text(
                            text = stringResource(R.string.privacy_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCard(
    day: LogDaySection,
    openDetailsKey: String?,
    openBsrKey: String?,
    onChipClick: (String) -> Unit,
    onAnchorBounds: (String, IntRect) -> Unit,
    onBsrClick: (String, IntRect) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = day.weekday.uppercase(LocalConfiguration.current.locales[0]),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = day.label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(14.dp))
            RowDivider()
            Spacer(Modifier.height(14.dp))

            Column {
                day.rows.forEachIndexed { index, row ->
                    if (index > 0) {
                        Spacer(Modifier.height(12.dp))
                        RowDivider()
                        Spacer(Modifier.height(12.dp))
                    }
                    val key = "${day.date}|${row.asin}"
                    TitleRow(
                        row = row,
                        detailsOpen = openDetailsKey == key,
                        bsrOpen = openBsrKey == key,
                        onChipClick = { onChipClick(key) },
                        onAnchorBounds = { bounds -> onAnchorBounds(key, bounds) },
                        onBsrClick = { bounds -> onBsrClick(key, bounds) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TitleRow(
    row: LogTitleRow,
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
        val titleCoordinates = remember { WindowCoordinates() }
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

/** Plain holder so the root's layout coordinates never trigger recomposition. */
private class WindowCoordinates {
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
private fun MetricDetailsPopup(row: LogTitleRow) {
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
private fun BsrDatePopup(row: LogTitleRow) {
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
private class DetailsPositionProvider(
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

@Composable
private fun EmptyLog(
    connected: Boolean,
    modifier: Modifier = Modifier,
    onConnect: () -> Unit,
    onOpenSync: () -> Unit,
) {
    Column(
        modifier = modifier
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        EmptyStateCard(
            connected = connected,
            onConnect = onConnect,
            onOpenSync = onOpenSync,
        )
        LegendCard()
        Text(
            text = stringResource(R.string.privacy_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun EmptyStateCard(
    connected: Boolean,
    onConnect: () -> Unit,
    onOpenSync: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(
                    if (LocalEmbersDarkTheme.current) R.drawable.app_logo_dark else R.drawable.app_logo_light,
                ),
                contentDescription = stringResource(R.string.app_name_short),
                modifier = Modifier.size(112.dp),
            )

            Text(
                text = stringResource(
                    if (connected) R.string.empty_title_connected else R.string.empty_title,
                ),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(
                    if (connected) R.string.empty_body_connected else R.string.empty_body,
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(4.dp))

            Button(onClick = if (connected) onOpenSync else onConnect) {
                Text(
                    stringResource(
                        if (connected) R.string.empty_action_sync else R.string.empty_action,
                    ),
                )
            }

            Text(
                text = stringResource(
                    if (connected) R.string.empty_note_connected else R.string.empty_note,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LegendCard() {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.legend_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Text(
                text = stringResource(R.string.legend_sample_title),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OrdersChip(stringResource(R.string.legend_orders))
                KenpChip(stringResource(R.string.legend_kenp))
            }

            Text(
                text = stringResource(R.string.legend_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun previewState(): LogUiState = LogUiState(
    loading = false,
    months = listOf(YearMonth.of(2026, 12), YearMonth.of(2025, 12)),
    selectedMonth = YearMonth.of(2026, 12),
    days = listOf(
        LogDaySection(
            date = LocalDate.of(2026, 12, 13),
            weekday = "Sunday",
            label = "13 December 2026",
            rows = listOf(
                LogTitleRow("B0DCDL7173", "Federation: The Complete Cycle", 4.0, 0.0, 327.0, bsr = 334396, bsrDate = LocalDate.of(2026, 11, 26)),
                LogTitleRow("B0DK26Z5B2", "The Long Quiet", 0.0, 5.0, 0.0),
            ),
        ),
        LogDaySection(
            date = LocalDate.of(2026, 12, 12),
            weekday = "Saturday",
            label = "12 December 2026",
            rows = listOf(
                LogTitleRow("B0DCDL7173", "Federation: The Complete Cycle", 0.0, 0.0, 1441.0),
            ),
        ),
    ),
)

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LogScreenLightPreview() {
    EmbersTheme(darkTheme = false) {
        LogScreen(
            state = previewState(),
            connected = true,
            onConnect = {},
            onOpenSync = {},
            onSelectMonth = {},
            onLoadOlder = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LogScreenDarkPreview() {
    EmbersTheme(darkTheme = true) {
        LogScreen(
            state = previewState(),
            connected = true,
            onConnect = {},
            onOpenSync = {},
            onSelectMonth = {},
            onLoadOlder = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LogScreenEmptyPreview() {
    EmbersTheme(darkTheme = false) {
        LogScreen(
            state = LogUiState(loading = false),
            connected = false,
            onConnect = {},
            onOpenSync = {},
            onSelectMonth = {},
            onLoadOlder = {},
        )
    }
}

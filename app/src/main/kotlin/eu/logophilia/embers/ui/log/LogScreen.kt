package eu.logophilia.embers.ui.log

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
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
import eu.logophilia.embers.ui.components.KenpChip
import eu.logophilia.embers.ui.components.OrdersChip
import eu.logophilia.embers.ui.components.RowDivider
import eu.logophilia.embers.ui.components.TitleActivity
import eu.logophilia.embers.ui.components.TitleActivityRow
import eu.logophilia.embers.ui.theme.EmbersTheme
import eu.logophilia.embers.ui.theme.EmbersThemes
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
fun LogScreen(
    state: LogUiState,
    connected: Boolean,
    onOpenSync: () -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
    onLoadOlder: () -> Unit,
    legendOpen: Boolean = false,
    onLegendOpenChange: (Boolean) -> Unit = {},
    onLegendBounds: (IntRect) -> Unit = {},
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

    fun closeLegend() {
        onLegendOpenChange(false)
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { scrolling ->
                if (scrolling) {
                    userScrolled = true
                    closeDetails()
                    closeBsr()
                    closeLegend()
                }
            }
    }
    LaunchedEffect(state.selectedMonth) {
        closeDetails()
        closeBsr()
        closeLegend()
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
                    item {
                        LegendLine(
                            open = legendOpen,
                            onToggle = {
                                closeDetails()
                                closeBsr()
                                onLegendOpenChange(!legendOpen)
                            },
                            onDismiss = { closeLegend() },
                            onBounds = onLegendBounds,
                        )
                    }
                    items(state.days) { day ->
                        DayCard(
                            day = day,
                            openDetailsKey = openDetailsKey,
                            openBsrKey = openBsrKey,
                            onChipClick = { key ->
                                closeBsr()
                                closeLegend()
                                if (openDetailsKey != key) openAnchorBounds = null
                                openDetailsKey = key
                            },
                            onAnchorBounds = { key, bounds ->
                                if (openDetailsKey == key) openAnchorBounds = bounds
                            },
                            onBsrClick = { key, bounds ->
                                closeDetails()
                                closeLegend()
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
                    TitleActivityRow(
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

/** Plain holder so the root's layout coordinates never trigger recomposition. */
private class WindowCoordinates {
    var value: LayoutCoordinates? = null
}

@Composable
private fun EmptyLog(
    connected: Boolean,
    modifier: Modifier = Modifier,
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
            onOpenSync = onOpenSync,
        )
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
            Text(
                text = stringResource(
                    if (connected) R.string.empty_title_connected else R.string.empty_title,
                ),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(
                    if (connected) R.string.empty_body_connected else R.string.empty_body,
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            TextButton(onClick = onOpenSync) {
                Text(stringResource(R.string.empty_action_sync))
            }
        }
    }
}

@Composable
private fun LegendLine(
    open: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    onBounds: (IntRect) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned {
                val bounds = it.boundsInWindow()
                onBounds(
                    IntRect(
                        left = bounds.left.toInt(),
                        top = bounds.top.toInt(),
                        right = bounds.right.toInt(),
                        bottom = bounds.bottom.toInt(),
                    ),
                )
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_info),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.legend_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
        if (open) LegendPopup(onDismiss = onDismiss)
    }
}

/**
 * The old legend card's contents, shown on demand from the compact line so it
 * no longer occupies a full card above every filled Log. It stays
 * non-focusable so an outside tap also reaches the control underneath while the
 * app-root observer closes this popover; tapping the popup itself closes it.
 */
@Composable
private fun LegendPopup(onDismiss: () -> Unit) {
    val density = LocalDensity.current
    val positionProvider = remember(density) {
        LegendPositionProvider(
            gap = with(density) { 8.dp.roundToPx() },
            margin = with(density) { 8.dp.roundToPx() },
        )
    }
    val maxWidth = (LocalConfiguration.current.screenWidthDp.dp - 32.dp)
        .coerceAtMost(360.dp)

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .pointerInput(Unit) {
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
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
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
}

/** Opens just below the legend line, falling back above when space is tight. */
private class LegendPositionProvider(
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
            LayoutDirection.Ltr -> anchorBounds.left
            LayoutDirection.Rtl -> anchorBounds.right - popupContentSize.width
        }
        val x = aligned.coerceIn(margin, maxX)

        val maxY = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - popupContentSize.height
        val y = when {
            below <= maxY -> below
            above >= margin -> above
            else -> maxY
        }
        return IntOffset(x, y)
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
                TitleActivity("B0DCDL7173", "Federation: The Complete Cycle", 4.0, 0.0, 327.0, bsr = 334396, bsrDate = LocalDate.of(2026, 11, 26)),
                TitleActivity("B0DK26Z5B2", "The Long Quiet", 0.0, 5.0, 0.0),
            ),
        ),
        LogDaySection(
            date = LocalDate.of(2026, 12, 12),
            weekday = "Saturday",
            label = "12 December 2026",
            rows = listOf(
                TitleActivity("B0DCDL7173", "Federation: The Complete Cycle", 0.0, 0.0, 1441.0),
            ),
        ),
    ),
)

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LogScreenLightPreview() {
    EmbersTheme(theme = EmbersThemes.Light) {
        LogScreen(
            state = previewState(),
            connected = true,
            onOpenSync = {},
            onSelectMonth = {},
            onLoadOlder = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LogScreenDarkPreview() {
    EmbersTheme(theme = EmbersThemes.Dark) {
        LogScreen(
            state = previewState(),
            connected = true,
            onOpenSync = {},
            onSelectMonth = {},
            onLoadOlder = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LogScreenEmptyPreview() {
    EmbersTheme(theme = EmbersThemes.Light) {
        LogScreen(
            state = LogUiState(loading = false),
            connected = false,
            onOpenSync = {},
            onSelectMonth = {},
            onLoadOlder = {},
        )
    }
}

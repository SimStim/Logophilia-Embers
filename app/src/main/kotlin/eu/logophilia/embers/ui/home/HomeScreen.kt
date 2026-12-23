package eu.logophilia.embers.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
import eu.logophilia.embers.data.MonthlyOverview
import eu.logophilia.embers.data.MonthlyTotals
import eu.logophilia.embers.data.projectedTo
import eu.logophilia.embers.data.settings.VisualCard
import eu.logophilia.embers.ui.components.BinarySwitch
import eu.logophilia.embers.ui.components.RowDivider
import eu.logophilia.embers.ui.components.formatCount
import eu.logophilia.embers.ui.components.formatMoney
import eu.logophilia.embers.ui.components.formatPercent
import eu.logophilia.embers.ui.theme.DarkPositive
import eu.logophilia.embers.ui.theme.EmbersTheme
import eu.logophilia.embers.ui.theme.LightPositive
import eu.logophilia.embers.ui.theme.LocalEmbersDarkTheme
import java.time.YearMonth
import java.time.format.TextStyle
import kotlin.math.round

/*
 * Column weights shared by every table row. The label column takes the most
 * room; the three numeric columns line up across header and data rows.
 */
private const val LABEL_WEIGHT = 1.05f
private const val MONTH_WEIGHT = 0.72f
private const val CHANGE_WEIGHT = 0.75f

/** Plain holder for each plot's window bounds, refreshed on every layout pass. */
private class PlotWindowBounds {
    var royalties: IntRect? = null
    var book: IntRect? = null
}

/*
 * Table rows are body copy: labels and figures share the one body size and
 * family, so no row mixes the heading face with the reading face.
 */
@Composable
private fun tableRowText() = MaterialTheme.typography.bodyLarge

@Composable
fun HomeScreen(
    state: HomeUiState,
    connected: Boolean,
    visualSelected: Boolean,
    onVisualSelectedChange: (Boolean) -> Unit,
    projectedSelected: Boolean,
    onProjectedSelectedChange: (Boolean) -> Unit,
    visualOrder: List<VisualCard>,
    onVisualOrderChange: (List<VisualCard>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var trendSelection by remember { mutableStateOf<TrendSelection?>(null) }
    val rootCoordinates = remember { WindowCoordinates() }
    val plotBounds = remember { PlotWindowBounds() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { rootCoordinates.value = it }
            // Observe presses before the children handle them, but never
            // consume: a tap outside the plot closes the popover and still
            // performs its own action. This covers the whole Home screen,
            // including the Detail/Visual switch above the cards, whose gaps
            // and padding would otherwise swallow the dismissal. The plot
            // itself is exempt so a fresh swipe there keeps updating the date.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type != PointerEventType.Press) continue
                        val selection = trendSelection ?: continue
                        val position = event.changes.firstOrNull()?.position ?: continue
                        val windowPosition =
                            rootCoordinates.value?.localToWindow(position) ?: continue
                        val bounds = when (selection.card) {
                            TrendCard.ROYALTIES -> plotBounds.royalties
                            TrendCard.BOOK -> plotBounds.book
                        } ?: continue
                        val onPlot = windowPosition.x >= bounds.left &&
                            windowPosition.x <= bounds.right &&
                            windowPosition.y >= bounds.top &&
                            windowPosition.y <= bounds.bottom
                        if (!onPlot) trendSelection = null
                    }
                }
            },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            BinarySwitch(
                leftLabel = stringResource(R.string.home_view_detail),
                rightLabel = stringResource(R.string.home_view_visual),
                rightSelected = visualSelected,
                onSelect = { visual ->
                    // A switch away from Visual unmounts the chart; do not
                    // bring the old popover back when the user returns.
                    if (!visual) trendSelection = null
                    onVisualSelectedChange(visual)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            )
            if (visualSelected) {
                if (state.estimatesMissing) {
                    Text(
                        text = stringResource(R.string.home_estimates_missing),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                VisualOverview(
                    currentTotals = state.overview?.current ?: MonthlyTotals(),
                    titleRoyalties = state.titleRoyalties,
                    marketplaceRoyalties = state.marketplaceRoyalties,
                    royaltySplit = state.royaltySplit,
                    bookTrend = state.bookTrend,
                    royaltyTrend = state.royaltyTrend,
                    baseCurrency = state.overview?.baseCurrency,
                    visualOrder = visualOrder,
                    onVisualOrderChange = onVisualOrderChange,
                    trendSelection = trendSelection,
                    onTrendSelect = { trendSelection = it },
                    onTrendDismiss = { trendSelection = null },
                    onRoyaltyPlotBounds = { plotBounds.royalties = it },
                    onBookPlotBounds = { plotBounds.book = it },
                    loading = state.loading,
                    modifier = Modifier.weight(1f),
                )
            } else {
                DetailOverview(
                    state = state,
                    connected = connected,
                    projectedSelected = projectedSelected,
                    onProjectedSelectedChange = onProjectedSelectedChange,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DetailOverview(
    state: HomeUiState,
    connected: Boolean,
    projectedSelected: Boolean,
    onProjectedSelectedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val overview = state.overview
    Box(modifier = modifier.fillMaxSize()) {
        when {
            state.loading -> CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary,
            )

            overview == null || overview.isEmpty -> EmptyOverview(
                month = overview?.currentMonth ?: YearMonth.now(),
                connected = connected,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            )

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OverviewCard(
                    previousMonth = overview.previousMonth,
                    currentMonth = overview.currentMonth,
                    previous = if (projectedSelected) {
                        overview.previousEstimate
                    } else {
                        overview.previous
                    },
                    current = if (projectedSelected) {
                        overview.currentEstimate
                    } else {
                        overview.current
                    },
                    notes = listOfNotNull(
                        royaltyNote(overview.baseCurrency),
                        if (projectedSelected) projectionNote(overview) else null,
                    ),
                    projectedSelected = projectedSelected,
                    onProjectedSelectedChange = onProjectedSelectedChange,
                )
            }
        }
    }
}

@Composable
private fun OverviewCard(
    previousMonth: YearMonth,
    currentMonth: YearMonth,
    previous: MonthlyTotals?,
    current: MonthlyTotals?,
    notes: List<String>,
    projectedSelected: Boolean,
    onProjectedSelectedChange: (Boolean) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val monthName = currentMonth.month.getDisplayName(TextStyle.FULL, locale)

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = monthName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                HeaderRow(
                    previous = previousMonth.month
                        .getDisplayName(TextStyle.SHORT, locale)
                        .uppercase(locale),
                    current = currentMonth.month
                        .getDisplayName(TextStyle.SHORT, locale)
                        .uppercase(locale),
                )
                RowDivider()

                StatRow(
                    label = stringResource(R.string.home_row_kenp),
                    previous = previous?.kenp,
                    current = current?.kenp,
                )
                RowDivider()

                StatRow(
                    label = stringResource(R.string.home_row_ebooks_paid),
                    previous = previous?.paidEbooks,
                    current = current?.paidEbooks,
                )
                RowDivider()

                StatRow(
                    label = stringResource(R.string.home_row_ebooks_free),
                    previous = previous?.freeEbooks,
                    current = current?.freeEbooks,
                )
                RowDivider()
            }

            RoyaltySection(previous = previous, current = current)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BinarySwitch(
                    leftLabel = stringResource(R.string.home_view_current),
                    rightLabel = stringResource(R.string.home_view_projected),
                    rightSelected = projectedSelected,
                    onSelect = onProjectedSelectedChange,
                    compact = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (notes.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        notes.forEach { note ->
                            Text(
                                text = note,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderRow(previous: String, current: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(LABEL_WEIGHT))
        HeaderCell(previous, Modifier.weight(MONTH_WEIGHT))
        HeaderCell(current, Modifier.weight(MONTH_WEIGHT))
        HeaderCell(
            text = stringResource(R.string.home_change),
            modifier = Modifier.weight(CHANGE_WEIGHT),
        )
    }
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun StatRow(label: String, previous: Double?, current: Double?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(LABEL_WEIGHT),
            style = tableRowText(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        StatValue(previous, Modifier.weight(MONTH_WEIGHT))
        StatValue(current, Modifier.weight(MONTH_WEIGHT))
        ChangeValue(
            ratio = ratioOf(previous, current),
            modifier = Modifier.weight(CHANGE_WEIGHT),
        )
    }
}

@Composable
private fun StatValue(value: Double?, modifier: Modifier) {
    Text(
        text = value?.let { formatCount(round(it)) } ?: "—",
        modifier = modifier,
        style = tableRowText(),
        color = if (value == null) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        textAlign = TextAlign.End,
        maxLines = 1,
    )
}

@Composable
private fun ChangeValue(ratio: Double?, modifier: Modifier = Modifier, strong: Boolean = false) {
    Text(
        text = ratio?.let { formatPercent(it) } ?: "—",
        modifier = modifier,
        style = if (strong) {
            tableRowText().copy(fontWeight = FontWeight.SemiBold)
        } else {
            tableRowText()
        },
        color = changeColor(ratio),
        textAlign = TextAlign.End,
        maxLines = 1,
    )
}

/**
 * KDP reports royalties in each marketplace's currency, so Royalties expands
 * to one indented line per currency. Amounts are never summed or converted;
 * each line carries its own month-on-month percentage. The first line is the
 * dashboard's own Total column, already converted to the account's base
 * currency, so the two months can be compared as a single figure.
 */
@Composable
private fun RoyaltySection(previous: MonthlyTotals?, current: MonthlyTotals?) {
    TotalRoyaltyRow(
        previous = previous?.royaltyTotal,
        current = current?.royaltyTotal,
    )
    val currencies = royaltyCurrencies(previous, current)
    if (currencies.isEmpty()) {
        CurrencyRow(code = null, previous = null, current = null)
    } else {
        currencies.forEach { code ->
            CurrencyRow(
                code = code,
                previous = previous?.let { it.royalties[code] ?: 0.0 },
                current = current?.let { it.royalties[code] ?: 0.0 },
            )
        }
    }
}

/** The Royalties heading row: the base-currency total, set in a heavier face. */
@Composable
private fun TotalRoyaltyRow(previous: Double?, current: Double?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.home_row_royalties),
            modifier = Modifier.weight(LABEL_WEIGHT),
            style = tableRowText().copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        TotalValue(previous, Modifier.weight(MONTH_WEIGHT))
        TotalValue(current, Modifier.weight(MONTH_WEIGHT))
        ChangeValue(
            ratio = ratioOf(previous, current),
            modifier = Modifier.weight(CHANGE_WEIGHT),
            strong = true,
        )
    }
}

@Composable
private fun TotalValue(value: Double?, modifier: Modifier) {
    Text(
        text = value?.let(::formatMoney) ?: "—",
        modifier = modifier,
        style = tableRowText().copy(fontWeight = FontWeight.SemiBold),
        color = if (value == null) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        textAlign = TextAlign.End,
        maxLines = 1,
    )
}

@Composable
private fun CurrencyRow(code: String?, previous: Double?, current: Double?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = code.orEmpty(),
            modifier = Modifier
                .weight(LABEL_WEIGHT)
                .padding(start = 16.dp),
            style = tableRowText(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        AmountValue(previous, Modifier.weight(MONTH_WEIGHT))
        AmountValue(current, Modifier.weight(MONTH_WEIGHT))
        ChangeValue(
            ratio = ratioOf(previous, current),
            modifier = Modifier.weight(CHANGE_WEIGHT),
        )
    }
}

@Composable
private fun AmountValue(value: Double?, modifier: Modifier) {
    Text(
        text = if (value == null || value == 0.0) "—" else formatMoney(value),
        modifier = modifier,
        style = tableRowText(),
        color = if (value == null || value == 0.0) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        textAlign = TextAlign.End,
        maxLines = 1,
    )
}

@Composable
private fun changeColor(ratio: Double?): Color {
    val positive = if (LocalEmbersDarkTheme.current) DarkPositive else LightPositive
    return when {
        ratio == null -> MaterialTheme.colorScheme.onSurfaceVariant
        isGrowth(ratio) -> positive
        else -> MaterialTheme.colorScheme.error
    }
}

@Composable
private fun royaltyNote(baseCurrency: String?): String? =
    baseCurrency?.let { stringResource(R.string.home_royalty_total_note, it) }

@Composable
private fun projectionNote(overview: MonthlyOverview): String? {
    val covered = overview.currentDaysCovered
    val days = overview.currentMonth.lengthOfMonth()
    return if (covered in 1 until days) {
        stringResource(R.string.home_estimate_note, covered, days)
    } else {
        null
    }
}

@Composable
private fun EmptyOverview(
    month: YearMonth,
    connected: Boolean,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = month.month.getDisplayName(TextStyle.FULL, locale),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(
                    if (connected) R.string.home_empty_connected else R.string.home_empty,
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun previewOverview(
    currentMonth: YearMonth = YearMonth.of(2026, 12),
    paid: Pair<Double, Double> = 10.0 to 15.0,
    free: Pair<Double, Double> = 38.0 to 63.0,
    kenp: Pair<Double, Double> = 1441.0 to 8951.0,
    royalties: Pair<Map<String, Double>, Map<String, Double>> =
        mapOf("USD" to 6.88, "GBP" to 0.27) to mapOf("USD" to 18.63),
    daysCovered: Int = 13,
): MonthlyOverview {
    val previousMonth = currentMonth.minusMonths(1)
    val currentTotals = MonthlyTotals(
        paidEbooks = paid.first,
        freeEbooks = free.first,
        kenp = kenp.first,
        royalties = royalties.first,
        royaltyTotal = 71.25,
    )
    val previousTotals = MonthlyTotals(
        paidEbooks = paid.second,
        freeEbooks = free.second,
        kenp = kenp.second,
        royalties = royalties.second,
        royaltyTotal = 118.40,
    )
    return MonthlyOverview(
        currentMonth = currentMonth,
        previousMonth = previousMonth,
        current = currentTotals,
        previous = previousTotals,
        currentEstimate = currentTotals.projectedTo(currentMonth, daysCovered),
        previousEstimate = previousTotals.projectedTo(previousMonth, previousMonth.lengthOfMonth()),
        currentDaysCovered = daysCovered,
        previousDaysCovered = previousMonth.lengthOfMonth(),
        baseCurrency = "USD",
    )
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun HomeLightPreview() {
    EmbersTheme(darkTheme = false) {
        HomeScreen(
            state = HomeUiState(loading = false, overview = previewOverview()),
            connected = true,
            visualSelected = false,
            onVisualSelectedChange = {},
            projectedSelected = false,
            onProjectedSelectedChange = {},
            visualOrder = VisualCard.entries.toList(),
            onVisualOrderChange = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun HomeDarkPreview() {
    EmbersTheme(darkTheme = true) {
        HomeScreen(
            state = HomeUiState(loading = false, overview = previewOverview()),
            connected = true,
            visualSelected = false,
            onVisualSelectedChange = {},
            projectedSelected = false,
            onProjectedSelectedChange = {},
            visualOrder = VisualCard.entries.toList(),
            onVisualOrderChange = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun HomeGrowthPreview() {
    EmbersTheme(darkTheme = false) {
        HomeScreen(
            state = HomeUiState(
                loading = false,
                overview = previewOverview(
                    paid = 15.0 to 10.0,
                    free = 63.0 to 38.0,
                    kenp = 8951.0 to 1441.0,
                ),
            ),
            connected = true,
            visualSelected = false,
            onVisualSelectedChange = {},
            projectedSelected = false,
            onProjectedSelectedChange = {},
            visualOrder = VisualCard.entries.toList(),
            onVisualOrderChange = {},
        )
    }
}

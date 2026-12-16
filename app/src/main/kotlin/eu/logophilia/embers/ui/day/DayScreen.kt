package eu.logophilia.embers.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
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
import eu.logophilia.embers.data.DailyOverview
import eu.logophilia.embers.data.DailyTotals
import eu.logophilia.embers.ui.components.RowDivider
import eu.logophilia.embers.ui.components.TitleActivity
import eu.logophilia.embers.ui.components.TitleActivityRow
import eu.logophilia.embers.ui.components.formatCount
import eu.logophilia.embers.ui.components.formatMoney
import eu.logophilia.embers.ui.theme.EmbersTheme
import java.time.LocalDate
import java.time.format.TextStyle
import kotlin.math.round

/*
 * The Day card keeps the Month table's label column and uses the three numeric
 * columns for the three days. The Month card's Change column has no meaning
 * here: the third column is today, not a ratio.
 */
private const val LABEL_WEIGHT = 1.05f
private const val DAY_WEIGHT = 0.72f

@Composable
private fun tableRowText() = MaterialTheme.typography.bodyLarge

@Composable
fun DayScreen(
    state: DayUiState,
    modifier: Modifier = Modifier,
) {
    var openDetailsKey by remember { mutableStateOf<String?>(null) }
    var openAnchorBounds by remember { mutableStateOf<IntRect?>(null) }
    var openBsrKey by remember { mutableStateOf<String?>(null) }
    var openBsrAnchorBounds by remember { mutableStateOf<IntRect?>(null) }
    val windowCoordinates = remember { DayWindowCoordinates() }

    fun closeDetails() {
        openDetailsKey = null
        openAnchorBounds = null
    }

    fun closeBsr() {
        openBsrKey = null
        openBsrAnchorBounds = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { windowCoordinates.value = it }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type != PointerEventType.Press) continue
                        if (openDetailsKey == null && openBsrKey == null) continue
                        val position = event.changes.firstOrNull()?.position ?: continue
                        val windowPosition =
                            windowCoordinates.value?.localToWindow(position) ?: continue
                        val bounds = if (openDetailsKey != null) {
                            openAnchorBounds
                        } else {
                            openBsrAnchorBounds
                        }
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
        when {
            state.loading -> CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary,
            )

            state.overview != null -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DayOverviewCard(overview = state.overview)
                TodayActivityCard(
                    rows = state.todayTitles,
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
        }
    }
}

/** Plain holder so the root's layout coordinates never trigger recomposition. */
private class DayWindowCoordinates {
    var value: LayoutCoordinates? = null
}

@Composable
private fun TodayActivityCard(
    rows: List<TitleActivity>,
    openDetailsKey: String?,
    openBsrKey: String?,
    onChipClick: (String) -> Unit,
    onAnchorBounds: (String, IntRect) -> Unit,
    onBsrClick: (String, IntRect) -> Unit,
    modifier: Modifier = Modifier,
) {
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
        ) {
            if (rows.isEmpty()) {
                Text(
                    text = stringResource(R.string.day_activity_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                rows.forEachIndexed { index, row ->
                    if (index > 0) {
                        Spacer(Modifier.height(12.dp))
                        RowDivider()
                        Spacer(Modifier.height(12.dp))
                    }
                    TitleActivityRow(
                        row = row,
                        detailsOpen = openDetailsKey == row.asin,
                        bsrOpen = openBsrKey == row.asin,
                        onChipClick = { onChipClick(row.asin) },
                        onAnchorBounds = { bounds -> onAnchorBounds(row.asin, bounds) },
                        onBsrClick = { bounds -> onBsrClick(row.asin, bounds) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DayOverviewCard(
    overview: DailyOverview,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val days = overview.days
    val title = overview.currentDay.dayOfWeek.getDisplayName(TextStyle.FULL, locale)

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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            HeaderRow(dates = days.map { it.date })
            RowDivider()

            StatRow(
                label = stringResource(R.string.home_row_kenp),
                values = days.map { it.kenp },
            )
            RowDivider()

            StatRow(
                label = stringResource(R.string.home_row_ebooks_paid),
                values = days.map { it.paidUnits },
            )
            RowDivider()

            StatRow(
                label = stringResource(R.string.home_row_ebooks_free),
                values = days.map { it.freeUnits },
            )
            RowDivider()

            RoyaltyRows(days = days)
        }
    }
}

@Composable
private fun HeaderRow(dates: List<LocalDate>) {
    val locale = LocalConfiguration.current.locales[0]
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(LABEL_WEIGHT))
        dates.forEach { date ->
            HeaderCell(
                text = date.dayOfWeek
                    .getDisplayName(TextStyle.SHORT, locale)
                    .uppercase(locale),
                modifier = Modifier.weight(DAY_WEIGHT),
            )
        }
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
private fun StatRow(label: String, values: List<Double>) {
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
        values.forEach { value ->
            StatValue(value, Modifier.weight(DAY_WEIGHT))
        }
    }
}

@Composable
private fun StatValue(value: Double, modifier: Modifier) {
    Text(
        text = formatCount(round(value)),
        modifier = modifier,
        style = tableRowText(),
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.End,
        maxLines = 1,
    )
}

/**
 * The Month card's bold Royalties row is a converted base-currency total. Day
 * deliberately shows native currencies only, so it uses a plain section heading
 * and lists each currency separately. The currencies are never added up.
 */
@Composable
private fun RoyaltyRows(days: List<DailyTotals>) {
    Text(
        text = stringResource(R.string.home_row_royalties),
        modifier = Modifier.fillMaxWidth(),
        style = tableRowText().copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
    )

    val currencies = dailyRoyaltyCurrencies(days)
    if (currencies.isEmpty()) {
        CurrencyRow(code = null, values = List(days.size) { null })
    } else {
        currencies.forEach { code ->
            CurrencyRow(
                code = code,
                values = days.map { it.royalties[code] ?: 0.0 },
            )
        }
    }
}

@Composable
private fun CurrencyRow(code: String?, values: List<Double?>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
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
        values.forEach { value ->
            AmountValue(value, Modifier.weight(DAY_WEIGHT))
        }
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

private fun previewOverview(): DailyOverview {
    val today = LocalDate.of(2026, 12, 16)
    return DailyOverview(
        currentDay = today,
        days = listOf(
            DailyTotals(
                date = today.minusDays(2),
                paidUnits = 1.0,
                freeUnits = 2.0,
                kenp = 32.0,
                royalties = mapOf("USD" to 1.05, "GBP" to 0.27),
            ),
            DailyTotals(
                date = today.minusDays(1),
                paidUnits = 0.0,
                freeUnits = 3.0,
                kenp = 21.0,
                royalties = mapOf("USD" to 0.35),
            ),
            DailyTotals(date = today),
        ),
    )
}

private fun previewTitles(): List<TitleActivity> = listOf(
    TitleActivity(
        asin = "B0DCDL7173",
        title = "Federation: The Complete Cycle",
        paidUnits = 1.0,
        freeUnits = 0.0,
        pages = 32.0,
        bsr = 334396,
        bsrDate = LocalDate.of(2026, 11, 26),
    ),
    TitleActivity(
        asin = "B0DK26Z5B2",
        title = "The Long Quiet",
        paidUnits = 0.0,
        freeUnits = 2.0,
        pages = 0.0,
    ),
)

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun DayLightPreview() {
    EmbersTheme(darkTheme = false) {
        DayScreen(
            state = DayUiState(
                loading = false,
                overview = previewOverview(),
                todayTitles = previewTitles(),
            ),
        )
    }
}

package eu.logophilia.embers.ui.log

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
import eu.logophilia.embers.ui.components.KenpChip
import eu.logophilia.embers.ui.components.OrdersChip
import eu.logophilia.embers.ui.theme.EmbersTheme
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogScreen(
    state: LogUiState,
    syncing: Boolean,
    connected: Boolean,
    onOpenSettings: () -> Unit,
    onConnect: () -> Unit,
    onSync: () -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
) {
    val monthPattern = stringResource(R.string.format_month)
    val monthFormatter = remember(monthPattern) {
        DateTimeFormatter.ofPattern(monthPattern, Locale.getDefault())
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onSync, enabled = connected && !syncing) {
                        if (syncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_sync),
                                contentDescription = stringResource(R.string.sync_icon),
                                tint = if (connected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = stringResource(R.string.settings_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (syncing) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (state.months.isNotEmpty()) {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.months) { month ->
                        FilterChip(
                            selected = month == state.selectedMonth,
                            onClick = { onSelectMonth(month) },
                            label = { Text(month.format(monthFormatter)) },
                        )
                    }
                }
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
                    onConnect = onConnect,
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 8.dp,
                        bottom = 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(state.days) { day ->
                        DayCard(day)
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
private fun DayCard(day: LogDaySection) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = day.weekday.uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = day.label,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(14.dp))

            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                for (row in day.rows) {
                    TitleRow(row)
                }
            }
        }
    }
}

@Composable
private fun TitleRow(row: LogTitleRow) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = row.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (row.units > 0.0) {
                OrdersChip(ordersLabel(row.units))
            }
            if (row.pages > 0.0) {
                KenpChip(pagesLabel(row.pages))
            }
        }
    }
}

@Composable
private fun ordersLabel(value: Double): String =
    pluralStringResource(
        id = R.plurals.orders_count,
        count = value.toInt(),
        formatCount(value),
    )

@Composable
private fun pagesLabel(value: Double): String =
    pluralStringResource(
        id = R.plurals.pages_count,
        count = value.toInt(),
        formatCount(value),
    )

private fun formatCount(value: Double): String {
    val locale = Locale.getDefault()
    return if (value % 1.0 == 0.0) {
        NumberFormat.getIntegerInstance(locale).format(value.toLong())
    } else {
        NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }.format(value)
    }
}

@Composable
private fun EmptyLog(modifier: Modifier = Modifier, onConnect: () -> Unit) {
    Column(
        modifier = modifier
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        EmptyStateCard(onConnect = onConnect)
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
private fun EmptyStateCard(onConnect: () -> Unit) {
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
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_ember_flame),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp),
                )
            }

            Text(
                text = stringResource(R.string.empty_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.empty_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(4.dp))

            Button(onClick = onConnect) {
                Text(stringResource(R.string.empty_action))
            }

            Text(
                text = stringResource(R.string.empty_note),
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
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OrdersChip(stringResource(R.string.legend_orders))
                KenpChip(stringResource(R.string.legend_kenp))
            }

            Text(
                text = stringResource(R.string.legend_body),
                style = MaterialTheme.typography.bodyMedium,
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
                LogTitleRow("B0DCDL7173", "Federation: The Complete Cycle", 4.0, 327.0),
                LogTitleRow("B0DK26Z5B2", "The Long Quiet", 1.0, 0.0),
            ),
        ),
        LogDaySection(
            date = LocalDate.of(2026, 12, 12),
            weekday = "Saturday",
            label = "12 December 2026",
            rows = listOf(
                LogTitleRow("B0DCDL7173", "Federation: The Complete Cycle", 0.0, 1441.0),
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
            syncing = false,
            connected = true,
            onOpenSettings = {},
            onConnect = {},
            onSync = {},
            onSelectMonth = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LogScreenDarkPreview() {
    EmbersTheme(darkTheme = true) {
        LogScreen(
            state = previewState(),
            syncing = false,
            connected = true,
            onOpenSettings = {},
            onConnect = {},
            onSync = {},
            onSelectMonth = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LogScreenEmptyPreview() {
    EmbersTheme(darkTheme = false) {
        LogScreen(
            state = LogUiState(loading = false),
            syncing = false,
            connected = false,
            onOpenSettings = {},
            onConnect = {},
            onSync = {},
            onSelectMonth = {},
        )
    }
}

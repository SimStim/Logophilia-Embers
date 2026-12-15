package eu.logophilia.embers.ui.log

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/**
 * A compact month pager: one month label, two arrows and a jump-to-month grid.
 * The old horizontal chip row needed a lot of swiping once history grew; a
 * year/month grid also scales to accounts with decades of data.
 */
@Composable
fun MonthNavigator(
    months: List<YearMonth>,
    selected: YearMonth?,
    monthFormatter: DateTimeFormatter,
    onSelectMonth: (YearMonth) -> Unit,
) {
    if (months.isEmpty() || selected == null) return
    val index = months.indexOf(selected)
    if (index < 0) return

    val older = months.getOrNull(index + 1)
    val newer = months.getOrNull(index - 1)
    val oldest = months.lastOrNull()
    val newest = months.firstOrNull()
    var pickerOpen by rememberSaveable { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 20 dp matches the day cards' horizontal inset, so the edge jumps
            // sit on the card borders rather than the screen edge.
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = { oldest?.let(onSelectMonth) },
            enabled = index < months.lastIndex,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_first_page),
                contentDescription = stringResource(R.string.log_month_oldest),
            )
        }
        // Both are 48 dp targets; the gap keeps an edge jump from being hit
        // when the user meant the adjacent month step.
        Spacer(Modifier.width(20.dp))
        IconButton(
            onClick = { older?.let(onSelectMonth) },
            enabled = older != null,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_left),
                contentDescription = stringResource(R.string.log_month_previous),
            )
        }

        Spacer(Modifier.weight(1f))

        TextButton(onClick = { pickerOpen = true }) {
            Text(
                text = selected.format(monthFormatter),
                style = MaterialTheme.typography.titleMedium,
            )
            Icon(
                painter = painterResource(R.drawable.ic_arrow_drop_down),
                contentDescription = stringResource(R.string.log_month_pick),
            )
        }

        Spacer(Modifier.weight(1f))

        IconButton(
            onClick = { newer?.let(onSelectMonth) },
            enabled = newer != null,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = stringResource(R.string.log_month_next),
            )
        }
        Spacer(Modifier.width(20.dp))
        IconButton(
            onClick = { newest?.let(onSelectMonth) },
            enabled = index > 0,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_last_page),
                contentDescription = stringResource(R.string.log_month_newest),
            )
        }
    }

    if (pickerOpen) {
        MonthPickerDialog(
            months = months,
            selected = selected,
            onDismiss = { pickerOpen = false },
            onSelect = {
                pickerOpen = false
                onSelectMonth(it)
            },
        )
    }
}

@Composable
private fun MonthPickerDialog(
    months: List<YearMonth>,
    selected: YearMonth?,
    onDismiss: () -> Unit,
    onSelect: (YearMonth) -> Unit,
) {
    val available = months.toSet()
    val minYear = months.minOf { it.year }
    val maxYear = months.maxOf { it.year }
    var year by rememberSaveable {
        mutableStateOf((selected?.year ?: maxYear).coerceIn(minYear, maxYear))
    }
    val locale = LocalConfiguration.current.locales[0]

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.log_month_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = { year -= 1 },
                        enabled = year > minYear,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_left),
                            contentDescription = stringResource(R.string.log_month_year_previous),
                        )
                    }
                    Text(
                        text = year.toString(),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    IconButton(
                        onClick = { year += 1 },
                        enabled = year < maxYear,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = stringResource(R.string.log_month_year_next),
                        )
                    }
                }

                for (row in 0 until 4) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (column in 0 until 3) {
                            val month = Month.of(row * 3 + column + 1)
                            val value = YearMonth.of(year, month)
                            FilterChip(
                                selected = value == selected,
                                onClick = { onSelect(value) },
                                enabled = value in available,
                                label = {
                                    Text(
                                        text = month.getDisplayName(TextStyle.SHORT, locale),
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center,
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

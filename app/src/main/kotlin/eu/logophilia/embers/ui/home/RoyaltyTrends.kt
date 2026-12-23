package eu.logophilia.embers.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
import eu.logophilia.embers.data.BOOK_TREND_DAYS
import eu.logophilia.embers.data.RoyaltyTrend
import eu.logophilia.embers.data.RoyaltyTrendDay
import eu.logophilia.embers.ui.components.formatMoney
import eu.logophilia.embers.ui.theme.LocalEmbersDarkTheme
import eu.logophilia.embers.ui.theme.TrendChartDark
import eu.logophilia.embers.ui.theme.TrendChartLight
import java.util.Locale

/**
 * The Month/Visual rolling 30-day royalty chart. It uses the same chart and
 * day-popover interaction as Book trends, but plots the daily converted total
 * and lists the selected day's native local-currency amounts in the popover.
 */
@Composable
internal fun RoyaltyTrendsCard(
    trend: RoyaltyTrend,
    baseCurrency: String?,
    selected: Int?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    onPlotBounds: (IntRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = if (LocalEmbersDarkTheme.current) TrendChartDark else TrendChartLight
    val series = listOf(
        TrendSeries(
            label = stringResource(R.string.home_row_royalties),
            values = trend.days.map { it.total },
            color = palette[0],
        ),
    )
    val peak = trend.days.maxOfOrNull { it.total } ?: 0.0
    val description = if (baseCurrency != null) {
        stringResource(
            R.string.home_royalty_trends_description,
            BOOK_TREND_DAYS,
            baseCurrency,
            formatMoney(peak),
        )
    } else {
        stringResource(
            R.string.home_royalty_trends_description_no_currency,
            BOOK_TREND_DAYS,
            formatMoney(peak),
        )
    }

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
                text = stringResource(R.string.home_royalty_trends_title),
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
                yAxisLabel = baseCurrency?.lowercase(Locale.ROOT).orEmpty(),
                description = description,
            ) { fraction ->
                selected?.let(trend.days::getOrNull)?.let { day ->
                    RoyaltyDayPopup(day, fraction, onDismiss)
                }
            }
        }
    }
}

@Composable
private fun RoyaltyDayPopup(day: RoyaltyTrendDay, fraction: Float, onDismiss: () -> Unit) {
    TrendPopup(
        date = day.date,
        fraction = fraction,
        onDismiss = onDismiss,
    ) {
        if (day.native.isEmpty()) {
            TrendPopupLine("—")
        } else {
            day.native.toSortedMap().forEach { (currency, amount) ->
                TrendPopupLine("$currency ${formatMoney(amount)}")
            }
        }
    }
}

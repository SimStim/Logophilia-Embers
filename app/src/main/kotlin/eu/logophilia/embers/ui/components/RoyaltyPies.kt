package eu.logophilia.embers.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
import eu.logophilia.embers.data.MarketplaceRoyalty
import eu.logophilia.embers.data.RoyaltySplit
import eu.logophilia.embers.data.marketplaceCountryName
import eu.logophilia.embers.ui.theme.LocalEmbersDarkTheme
import eu.logophilia.embers.ui.theme.MarketplaceChartDark
import eu.logophilia.embers.ui.theme.MarketplaceChartLight

private data class PieSlice(
    val label: String,
    val amount: Double,
    val color: Color,
)

internal data class MarketplacePieEntry(
    val label: String,
    val amount: Double,
)

/**
 * Bundles every marketplace below 1% of the total into one slice whose label
 * lists the included countries in percentage order. The regular slices stay
 * sorted by percentage, largest first; the bundled slice is always last.
 */
internal fun bundleMarketplacePieEntries(
    entries: List<MarketplacePieEntry>,
    thresholdPercent: Double = 1.0,
): List<MarketplacePieEntry> {
    val positive = entries
        .filter { it.amount > 0.0 }
        .sortedByDescending { it.amount }
    val total = positive.sumOf { it.amount }
    if (total <= 0.0) return emptyList()

    val large = mutableListOf<MarketplacePieEntry>()
    val small = mutableListOf<MarketplacePieEntry>()
    for (entry in positive) {
        val percent = entry.amount * 100.0 / total
        if (percent < thresholdPercent) {
            small += entry
        } else {
            large += entry
        }
    }
    if (small.size < 2) return positive

    val other = MarketplacePieEntry(
        label = small.joinToString(", ") { it.label },
        amount = small.sumOf { it.amount },
    )
    return large + other
}

/**
 * Royalty share by marketplace as a pie chart, largest region first. Slices
 * below 1% are bundled into one slice labelled with the included country names.
 * The pie takes the remaining width and the legend sits to its right, sized to
 * its widest row. The percentage is the headline number in body type; the
 * country name sits underneath it in smaller print.
 */
@Composable
internal fun MarketplacePie(
    royalties: List<MarketplaceRoyalty>,
    modifier: Modifier = Modifier,
) {
    val palette = if (LocalEmbersDarkTheme.current) {
        MarketplaceChartDark
    } else {
        MarketplaceChartLight
    }
    val fallbackName = stringResource(R.string.home_marketplace_unknown)
    val entries = bundleMarketplacePieEntries(
        royalties.map { royalty ->
            val name = royalty.marketplace
                .takeIf { it.isNotBlank() }
                ?.let(::marketplaceCountryName)
                ?: fallbackName
            MarketplacePieEntry(name, royalty.amount)
        },
    )
    val slices = entries.mapIndexed { index, entry ->
        PieSlice(entry.label, entry.amount, palette[index % palette.size])
    }
    RoyaltyPieCard(
        title = stringResource(R.string.home_marketplaces_title),
        slices = slices,
        modifier = modifier,
    )
}

/**
 * Royalties split into KENP (Kindle+) reads and order sales. Both shares come
 * from the same converted marketplace rows, so this pie's total matches the
 * marketplace pie exactly.
 */
@Composable
internal fun RoyaltySourcePie(
    split: RoyaltySplit,
    modifier: Modifier = Modifier,
) {
    val palette = if (LocalEmbersDarkTheme.current) {
        MarketplaceChartDark
    } else {
        MarketplaceChartLight
    }
    val slices = listOf(
        PieSlice(
            label = stringResource(R.string.home_royalty_kindle),
            amount = split.kindleUnlimited,
            color = palette[0],
        ),
        PieSlice(
            label = stringResource(R.string.home_royalty_orders),
            amount = split.orders,
            color = palette[1],
        ),
    )
    RoyaltyPieCard(
        title = stringResource(R.string.home_royalty_sources_title),
        slices = slices,
        modifier = modifier,
    )
}

/**
 * One pie card: a title, then a fixed 50/50 split between the pie and a
 * left-aligned legend. Both cards use the same weights, so every pie renders at
 * the same size regardless of how wide its labels are. Legend rows are
 * separated by the same rule the Detail tables use.
 */
@Composable
private fun RoyaltyPieCard(
    title: String,
    slices: List<PieSlice>,
    modifier: Modifier = Modifier,
) {
    val visible = slices.filter { it.amount > 0.0 }
    if (visible.isEmpty()) return
    val total = visible.sumOf { it.amount }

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
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoyaltyPie(
                    slices = visible,
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(1f),
                )
                Column(modifier = Modifier.weight(1f)) {
                    visible.forEachIndexed { index, slice ->
                        if (index > 0) RowDivider()
                        val percent = if (total > 0.0) {
                            slice.amount * 100.0 / total
                        } else {
                            0.0
                        }
                        PieLegendItem(
                            slice = slice,
                            percent = percent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoyaltyPie(
    slices: List<PieSlice>,
    modifier: Modifier = Modifier,
) {
    val total = slices.sumOf { it.amount }.toFloat()
    val outline = MaterialTheme.colorScheme.outlineVariant
    val empty = MaterialTheme.colorScheme.surfaceVariant

    Canvas(modifier = modifier) {
        if (total <= 0f) {
            drawCircle(color = empty)
        } else {
            var startAngle = -90f
            slices.forEach { slice ->
                val sweep = slice.amount.toFloat() / total * 360f
                drawArc(
                    color = slice.color,
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = true,
                )
                startAngle += sweep
            }
        }

        drawCircle(
            color = outline,
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}

@Composable
private fun PieLegendItem(
    slice: PieSlice,
    percent: Double,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(slice.color, CircleShape),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = formatPercent(percent),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = slice.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

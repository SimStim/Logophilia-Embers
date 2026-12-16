package eu.logophilia.embers.ui.ever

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
import eu.logophilia.embers.data.AllTimeTotals
import eu.logophilia.embers.ui.components.BinarySwitch
import eu.logophilia.embers.ui.components.RowDivider
import eu.logophilia.embers.ui.components.formatCount
import eu.logophilia.embers.ui.components.formatMoney
import eu.logophilia.embers.ui.theme.EmbersTheme
import kotlin.math.round

private const val LABEL_WEIGHT = 1.05f
private const val VALUE_WEIGHT = 0.72f

@Composable
private fun tableRowText() = MaterialTheme.typography.bodyLarge

@Composable
fun EverScreen(
    state: EverUiState,
    visualSelected: Boolean,
    onVisualSelectedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        BinarySwitch(
            leftLabel = stringResource(R.string.home_view_detail),
            rightLabel = stringResource(R.string.home_view_visual),
            rightSelected = visualSelected,
            onSelect = onVisualSelectedChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
        )
        when {
            visualSelected -> Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.section_placeholder),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            state.loading -> Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }

            state.totals != null -> Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                AllTimeCard(totals = state.totals)
            }
        }
    }
}

@Composable
private fun AllTimeCard(
    totals: AllTimeTotals,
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.ever_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            RowDivider()

            StatRow(
                label = stringResource(R.string.home_row_kenp),
                value = totals.kenp,
            )
            RowDivider()

            StatRow(
                label = stringResource(R.string.home_row_ebooks_paid),
                value = totals.paidEbooks,
            )
            RowDivider()

            StatRow(
                label = stringResource(R.string.home_row_ebooks_free),
                value = totals.freeEbooks,
            )
            RowDivider()

            RoyaltySection(totals)

            totals.baseCurrency?.let { currency ->
                Text(
                    text = stringResource(R.string.home_royalty_total_note, currency),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: Double) {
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
        StatValue(value, Modifier.weight(VALUE_WEIGHT))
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

@Composable
private fun RoyaltySection(totals: AllTimeTotals) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.home_row_royalties),
            modifier = Modifier.weight(LABEL_WEIGHT),
            style = tableRowText().copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        TotalValue(totals.royaltyTotal, Modifier.weight(VALUE_WEIGHT))
    }

    val currencies = allTimeRoyaltyCurrencies(totals.royalties)
    if (currencies.isEmpty()) {
        CurrencyRow(code = null, value = null)
    } else {
        currencies.forEach { code ->
            CurrencyRow(
                code = code,
                value = totals.royalties[code],
            )
        }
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
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun CurrencyRow(code: String?, value: Double?) {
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
        AmountValue(value, Modifier.weight(VALUE_WEIGHT))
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

private fun previewTotals(): AllTimeTotals = AllTimeTotals(
    paidEbooks = 125.0,
    freeEbooks = 540.0,
    kenp = 82345.0,
    royalties = mapOf("USD" to 1205.40, "GBP" to 210.25, "EUR" to 45.10),
    royaltyTotal = 1820.75,
    baseCurrency = "EUR",
)

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun EverLightPreview() {
    EmbersTheme(darkTheme = false) {
        EverScreen(
            state = EverUiState(loading = false, totals = previewTotals()),
            visualSelected = false,
            onVisualSelectedChange = {},
        )
    }
}

package eu.logophilia.embers.ui.ever

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
import eu.logophilia.embers.data.AllTimeTotals
import eu.logophilia.embers.data.EverRoyaltyTitle
import eu.logophilia.embers.data.EverTitle
import eu.logophilia.embers.data.MarketplaceRoyalty
import eu.logophilia.embers.data.RoyaltySplit
import eu.logophilia.embers.data.settings.EverCard
import eu.logophilia.embers.data.settings.normaliseEverOrder
import eu.logophilia.embers.ui.components.BinarySwitch
import eu.logophilia.embers.ui.components.BookCover
import eu.logophilia.embers.ui.components.CarouselArrow
import eu.logophilia.embers.ui.components.MarketplacePie
import eu.logophilia.embers.ui.components.ReorderableColumn
import eu.logophilia.embers.ui.components.RowDivider
import eu.logophilia.embers.ui.components.RoyaltySourcePie
import eu.logophilia.embers.ui.components.formatCount
import eu.logophilia.embers.ui.components.formatMoney
import eu.logophilia.embers.ui.theme.EmbersTheme
import kotlin.math.round
import kotlinx.coroutines.launch

private const val LABEL_WEIGHT = 1.05f
private const val VALUE_WEIGHT = 0.72f

private val CARD_WIDTH = 120.dp
private val COVER_HEIGHT = CARD_WIDTH * 1.6f
private val CARD_SPACING = 16.dp
private val CONTENT_PADDING = 8.dp
private val CARD_TEXT_SPACING = 8.dp
private val BSR_LINE_SPACING = 2.dp
private val ARROW_GUTTER = 48.dp
private val ARROW_INSET = 20.dp
private val ARROW_TOP = CONTENT_PADDING + (COVER_HEIGHT - 40.dp) / 2
private val EVER_CARD_INSET = 20.dp

@Composable
private fun tableRowText() = MaterialTheme.typography.bodyLarge

@Composable
fun EverScreen(
    state: EverUiState,
    visualSelected: Boolean,
    onVisualSelectedChange: (Boolean) -> Unit,
    order: List<EverCard>,
    onOrderChange: (List<EverCard>) -> Unit,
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
            visualSelected -> EverVisualOverview(
                titles = state.titles,
                royaltyTitles = state.royaltyTitles,
                marketplaceRoyalties = state.marketplaceRoyalties,
                royaltySplit = state.royaltySplit,
                order = order,
                onOrderChange = onOrderChange,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )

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
private fun EverVisualOverview(
    titles: List<EverTitle>,
    royaltyTitles: List<EverRoyaltyTitle>,
    marketplaceRoyalties: List<MarketplaceRoyalty>,
    royaltySplit: RoyaltySplit,
    order: List<EverCard>,
    onOrderChange: (List<EverCard>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val positiveMarketplaceRoyalties = marketplaceRoyalties.filter { it.amount > 0.0 }
    val fullOrder = normaliseEverOrder(order)
    val visible = buildList {
        if (titles.isNotEmpty()) add(EverCard.BSR)
        if (royaltyTitles.isNotEmpty()) add(EverCard.ROYALTIES)
        if (positiveMarketplaceRoyalties.isNotEmpty()) add(EverCard.MARKETPLACE)
        if (royaltySplit.total > 0.0) add(EverCard.SOURCE)
    }
    if (visible.isEmpty()) {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.ever_no_titles),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val orderedCards = fullOrder.filter { it in visible }
    val scrollState = rememberScrollState()
    var rootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    ReorderableColumn(
        order = orderedCards,
        onOrderChange = { newOrder ->
            onOrderChange(mergeEverOrder(fullOrder, orderedCards, newOrder))
        },
        scrollState = scrollState,
        viewport = { rootCoordinates },
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { rootCoordinates = it }
            .verticalScroll(scrollState)
            .padding(bottom = 16.dp),
        cardInset = { card ->
            if (card == EverCard.BSR || card == EverCard.ROYALTIES) 0.dp else EVER_CARD_INSET
        },
        label = { card -> everCardLabel(card) },
    ) { card ->
        when (card) {
            EverCard.BSR -> EverBsrCarousel(titles = titles)
            EverCard.ROYALTIES -> EverRoyaltyCarousel(titles = royaltyTitles)
            EverCard.MARKETPLACE -> MarketplacePie(royalties = positiveMarketplaceRoyalties)
            EverCard.SOURCE -> RoyaltySourcePie(split = royaltySplit)
        }
    }
}

private fun mergeEverOrder(
    fullOrder: List<EverCard>,
    visible: List<EverCard>,
    newVisible: List<EverCard>,
): List<EverCard> {
    if (newVisible == visible) return fullOrder
    val replacements = newVisible.iterator()
    val visibleSet = visible.toSet()
    return fullOrder.map { card ->
        if (card in visibleSet) replacements.next() else card
    }
}

@Composable
private fun everCardLabel(card: EverCard): String = stringResource(
    when (card) {
        EverCard.BSR -> R.string.ever_bsr_carousel
        EverCard.ROYALTIES -> R.string.ever_royalty_carousel
        EverCard.MARKETPLACE -> R.string.home_marketplaces_title
        EverCard.SOURCE -> R.string.home_royalty_sources_title
    },
)

@Composable
private fun EverBsrCarousel(
    titles: List<EverTitle>,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val stepPx = with(LocalDensity.current) { (CARD_WIDTH + CARD_SPACING).toPx() }
    val flingBehavior = rememberSnapFlingBehavior(
        lazyListState = listState,
        snapPosition = SnapPosition.Start,
    )
    val lineHeight = with(LocalDensity.current) {
        MaterialTheme.typography.bodyLarge.lineHeight.toDp()
    }
    val bsrBlockHeight = lineHeight * 2 + BSR_LINE_SPACING
    val carouselHeight = CONTENT_PADDING * 2 + COVER_HEIGHT +
        CARD_TEXT_SPACING + bsrBlockHeight

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(carouselHeight),
    ) {
        LazyRow(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(
                start = ARROW_GUTTER,
                end = ARROW_GUTTER,
                top = CONTENT_PADDING,
                bottom = CONTENT_PADDING,
            ),
            horizontalArrangement = Arrangement.spacedBy(CARD_SPACING),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(titles, key = { it.asin }) { title ->
                EverBsrCard(title)
            }
        }

        if (listState.canScrollBackward) {
            CarouselArrow(
                forward = false,
                onClick = {
                    scope.launch { listState.animateScrollBy(-stepPx) }
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = ARROW_TOP, start = ARROW_INSET),
            )
        }
        if (listState.canScrollForward) {
            CarouselArrow(
                forward = true,
                onClick = {
                    scope.launch { listState.animateScrollBy(stepPx) }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = ARROW_TOP, end = ARROW_INSET),
            )
        }
    }
}

@Composable
private fun EverRoyaltyCarousel(
    titles: List<EverRoyaltyTitle>,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val stepPx = with(LocalDensity.current) { (CARD_WIDTH + CARD_SPACING).toPx() }
    val flingBehavior = rememberSnapFlingBehavior(
        lazyListState = listState,
        snapPosition = SnapPosition.Start,
    )
    val lineHeight = with(LocalDensity.current) {
        MaterialTheme.typography.bodyLarge.lineHeight.toDp()
    }
    val carouselHeight = CONTENT_PADDING * 2 + COVER_HEIGHT +
        CARD_TEXT_SPACING + lineHeight

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(carouselHeight),
    ) {
        LazyRow(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(
                start = ARROW_GUTTER,
                end = ARROW_GUTTER,
                top = CONTENT_PADDING,
                bottom = CONTENT_PADDING,
            ),
            horizontalArrangement = Arrangement.spacedBy(CARD_SPACING),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(titles, key = { it.asin }) { title ->
                EverRoyaltyCard(title)
            }
        }

        if (listState.canScrollBackward) {
            CarouselArrow(
                forward = false,
                onClick = {
                    scope.launch { listState.animateScrollBy(-stepPx) }
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = ARROW_TOP, start = ARROW_INSET),
            )
        }
        if (listState.canScrollForward) {
            CarouselArrow(
                forward = true,
                onClick = {
                    scope.launch { listState.animateScrollBy(stepPx) }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = ARROW_TOP, end = ARROW_INSET),
            )
        }
    }
}

@Composable
private fun EverRoyaltyCard(title: EverRoyaltyTitle) {
    Column(
        modifier = Modifier.width(CARD_WIDTH),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CARD_TEXT_SPACING),
    ) {
        BookCover(
            asin = title.asin,
            title = title.title,
            width = CARD_WIDTH,
            contentDescription = title.title,
        )
        Text(
            text = "${title.currency} ${formatMoney(title.amount)}",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun EverBsrCard(title: EverTitle) {
    Column(
        modifier = Modifier.width(CARD_WIDTH),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CARD_TEXT_SPACING),
    ) {
        BookCover(
            asin = title.asin,
            title = title.title,
            width = CARD_WIDTH,
            contentDescription = title.title,
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(BSR_LINE_SPACING),
        ) {
            BsrLine(title.bsr)
            BsrLine(title.freeBsr)
        }
    }
}

@Composable
private fun BsrLine(value: Int?) {
    Text(
        text = value?.let { "#$it" } ?: "-",
        style = MaterialTheme.typography.bodyLarge,
        color = if (value == null) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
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
            order = EverCard.entries,
            onOrderChange = {},
        )
    }
}

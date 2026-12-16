package eu.logophilia.embers.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import eu.logophilia.embers.R
import eu.logophilia.embers.data.BookTrend
import eu.logophilia.embers.data.MarketplaceRoyalty
import eu.logophilia.embers.data.RoyaltySplit
import eu.logophilia.embers.data.TitleRoyalty
import eu.logophilia.embers.data.marketplaceCountryName
import eu.logophilia.embers.data.settings.VisualCard
import eu.logophilia.embers.data.settings.normaliseVisualOrder
import eu.logophilia.embers.ui.components.BookCover
import eu.logophilia.embers.ui.components.CarouselArrow
import eu.logophilia.embers.ui.components.ReorderableColumn
import eu.logophilia.embers.ui.components.RowDivider
import eu.logophilia.embers.ui.components.formatMoney
import eu.logophilia.embers.ui.components.formatPercent
import eu.logophilia.embers.ui.theme.LocalEmbersDarkTheme
import eu.logophilia.embers.ui.theme.MarketplaceChartDark
import eu.logophilia.embers.ui.theme.MarketplaceChartLight
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

private val CARD_WIDTH = 120.dp

/** 1:1.6, the ratio Amazon asks for and the CDN serves (313x500). */
private val COVER_HEIGHT = CARD_WIDTH * 1.6f
private val CARD_SPACING = 16.dp
private val CONTENT_PADDING = 8.dp
private val CARD_TEXT_SPACING = 8.dp
private val AMOUNT_LINE_SPACING = 2.dp

/** The gutter keeps the first and last card clear of the arrows at rest. */
private val ARROW_GUTTER = 48.dp

private val ARROW_SIZE = 40.dp

/** Plain holder so the root's layout coordinates never trigger recomposition. */
internal class WindowCoordinates {
    var value: LayoutCoordinates? = null
}

/*
 * The grabber is a small 2×3 dot grid at each card's top-right, aligned with
 * the card's 20 dp content padding. Its touch target is inflated so it is easy
 * to grab without covering the card's title.
 */
private val DOT_SIZE = 2.5.dp
private val DOT_SPACING = 3.dp
private const val DOT_COLUMNS = 2
private const val DOT_ROWS = 3

private val HANDLE_WIDTH = DOT_SIZE * DOT_COLUMNS + DOT_SPACING * (DOT_COLUMNS - 1)
private val HANDLE_HEIGHT = DOT_SIZE * DOT_ROWS + DOT_SPACING * (DOT_ROWS - 1)
private val HANDLE_INSET = 20.dp
private val HANDLE_TOUCH_PADDING = 20.dp

/** The gap between the cards in the Visual column. */
private val CARD_VERTICAL_SPACING = 16.dp

/** The side margin of the cards that have their own surface; the carousel is full width. */
private val VISUAL_CARD_INSET = 20.dp

/** How close to the viewport edge a dragged card starts scrolling the page. */
private val REORDER_SCROLL_EDGE = 72.dp
private val REORDER_SCROLL_STEP = 12.dp

/**
 * Held off the screen edge so a curved display does not clip the arrow. Matches
 * the 20 dp content margin used by the rest of the app.
 */
private val ARROW_INSET = 20.dp

/**
 * Pinned to the cover's centre, so the arrow lines up with the art regardless
 * of how many currency lines the tallest card has.
 */
private val ARROW_TOP = CONTENT_PADDING + (COVER_HEIGHT - ARROW_SIZE) / 2

/**
 * The Visual Home view: one horizontally scrolling card per title, ranked by
 * this month's absolute royalty sum, followed by the 30-day Book trends chart
 * and then a pie of the month's royalties by marketplace and a second pie
 * splitting them into order sales and KENP reads. Each card shows only the
 * cached cover and the per-currency amounts; there is no exchange-rate
 * conversion. The cards can be reordered with their top-right grabbers, and the
 * chosen order is stored with the app's settings.
 */
@Composable
internal fun VisualOverview(
    titleRoyalties: List<TitleRoyalty>,
    marketplaceRoyalties: List<MarketplaceRoyalty>,
    royaltySplit: RoyaltySplit,
    bookTrend: BookTrend,
    visualOrder: List<VisualCard>,
    onVisualOrderChange: (List<VisualCard>) -> Unit,
    trendSelection: Int?,
    onTrendSelect: (Int) -> Unit,
    onTrendDismiss: () -> Unit,
    onPlotBounds: (IntRect) -> Unit,
    loading: Boolean,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val rootCoordinates = remember { WindowCoordinates() }

    // The popover is anchored to the plot, so a page scroll would leave it
    // stranded. Close it as soon as the user starts moving the page.
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) onTrendDismiss()
        }
    }

    // A marketplace that KDP reports at exactly zero had no activity at all.
    // A tiny nonzero amount (e.g. Germany's EUR 0.07) is real and stays.
    val positiveMarketplaceRoyalties = marketplaceRoyalties.filter { it.amount > 0.0 }
    val availableCards = buildList {
        if (titleRoyalties.isNotEmpty()) add(VisualCard.CAROUSEL)
        add(VisualCard.TRENDS)
        if (positiveMarketplaceRoyalties.isNotEmpty()) add(VisualCard.MARKETPLACE)
        if (royaltySplit.total > 0.0) add(VisualCard.SOURCE)
    }
    val fullOrder = normaliseVisualOrder(visualOrder)
    val orderedCards = fullOrder.filter { it in availableCards }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { rootCoordinates.value = it },
    ) {
        when {
            loading -> CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary,
            )

            else -> ReorderableColumn(
                order = orderedCards,
                onOrderChange = { newOrder ->
                    onVisualOrderChange(
                        mergeVisibleOrder(fullOrder, orderedCards, newOrder),
                    )
                },
                scrollState = scrollState,
                viewport = { rootCoordinates.value },
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(bottom = 16.dp),
                cardInset = { card ->
                    if (card == VisualCard.CAROUSEL) 0.dp else VISUAL_CARD_INSET
                },
                label = { card -> visualCardLabel(card) },
            ) { card ->
                when (card) {
                    VisualCard.CAROUSEL -> RoyaltyCarousel(
                        titleRoyalties = titleRoyalties,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    VisualCard.TRENDS -> BookTrendsCard(
                        trend = bookTrend,
                        selected = trendSelection,
                        onSelect = onTrendSelect,
                        onDismiss = onTrendDismiss,
                        onPlotBounds = onPlotBounds,
                    )

                    VisualCard.MARKETPLACE -> MarketplacePie(
                        royalties = positiveMarketplaceRoyalties,
                    )

                    VisualCard.SOURCE -> RoyaltySourcePie(
                        split = royaltySplit,
                    )
                }
            }
        }
    }
}

/**
 * Put the visible cards back into the full stored order, leaving hidden cards
 * where they were. The carousel, for example, disappears in a month with no
 * royalties; its slot should still be waiting when it returns.
 */
private fun mergeVisibleOrder(
    fullOrder: List<VisualCard>,
    visible: List<VisualCard>,
    newVisible: List<VisualCard>,
): List<VisualCard> {
    if (newVisible == visible) return fullOrder
    val replacements = newVisible.iterator()
    val visibleSet = visible.toSet()
    return fullOrder.map { card ->
        if (card in visibleSet) replacements.next() else card
    }
}

@Composable
private fun visualCardLabel(card: VisualCard): String = stringResource(
    when (card) {
        VisualCard.CAROUSEL -> R.string.home_carousel_title
        VisualCard.TRENDS -> R.string.home_trends_title
        VisualCard.MARKETPLACE -> R.string.home_marketplaces_title
        VisualCard.SOURCE -> R.string.home_royalty_sources_title
    },
)

@Composable
private fun RoyaltyCarousel(
    titleRoyalties: List<TitleRoyalty>,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val stepPx = with(LocalDensity.current) { (CARD_WIDTH + CARD_SPACING).toPx() }
    val flingBehavior = rememberSnapFlingBehavior(
        lazyListState = listState,
        snapPosition = SnapPosition.Start,
    )

    /*
     * Reserve the tallest card's worth of space up front. Without this the row
     * grows and shrinks as a two-currency card enters or leaves the viewport,
     * pushing the pie up and down.
     */
    val maxAmountLines = titleRoyalties.maxOfOrNull { it.amounts.size }
        ?.coerceAtLeast(1)
        ?: 1
    val amountLineHeight = with(LocalDensity.current) {
        MaterialTheme.typography.bodyLarge.lineHeight.toDp()
    }
    val amountBlockHeight = amountLineHeight * maxAmountLines.toFloat() +
        AMOUNT_LINE_SPACING * (maxAmountLines - 1).toFloat()
    val carouselHeight = CONTENT_PADDING * 2 + COVER_HEIGHT +
        CARD_TEXT_SPACING + amountBlockHeight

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
            items(titleRoyalties, key = { it.asin }) { title ->
                TitleRoyaltyCard(title)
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

private data class PieSlice(
    val label: String,
    val amount: Double,
    val color: Color,
)

/**
 * The current month's royalty share by marketplace, using KDP's converted
 * estimate (orders plus KENP). The pie takes the remaining width and the legend
 * sits to its right, sized to its widest row. The percentage is the headline
 * number in body type; the country name sits underneath it in smaller print.
 */
@Composable
private fun MarketplacePie(
    royalties: List<MarketplaceRoyalty>,
    modifier: Modifier = Modifier,
) {
    val palette = if (LocalEmbersDarkTheme.current) {
        MarketplaceChartDark
    } else {
        MarketplaceChartLight
    }
    val fallbackName = stringResource(R.string.home_marketplace_unknown)
    val slices = royalties.mapIndexed { index, royalty ->
        val name = royalty.marketplace
            .takeIf { it.isNotBlank() }
            ?.let(::marketplaceCountryName)
            ?: fallbackName
        PieSlice(name, royalty.amount, palette[index % palette.size])
    }
    RoyaltyPieCard(
        title = stringResource(R.string.home_marketplaces_title),
        slices = slices,
        modifier = modifier,
    )
}

/**
 * The same month's royalties split into KENP (Kindle+) reads and order sales.
 * Both shares come from the marketplace estimate, so this pie's total matches
 * the marketplace pie exactly.
 */
@Composable
private fun RoyaltySourcePie(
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TitleRoyaltyCard(title: TitleRoyalty) {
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
            verticalArrangement = Arrangement.spacedBy(AMOUNT_LINE_SPACING),
        ) {
            title.amounts.forEach { amount ->
                Text(
                    text = "${amount.currency} ${formatMoney(amount.amount)}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}



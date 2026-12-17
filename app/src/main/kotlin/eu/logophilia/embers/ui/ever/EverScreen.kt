package eu.logophilia.embers.ui.ever

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import eu.logophilia.embers.R
import eu.logophilia.embers.data.AllTimeTotals
import eu.logophilia.embers.data.EverKenpTitle
import eu.logophilia.embers.data.EverRoyaltyTitle
import eu.logophilia.embers.data.EverTitle
import eu.logophilia.embers.data.MarketplaceRoyalty
import eu.logophilia.embers.data.RoyaltySplit
import eu.logophilia.embers.data.settings.EverCard
import eu.logophilia.embers.data.settings.normaliseEverOrder
import eu.logophilia.embers.ui.components.BinarySwitch
import eu.logophilia.embers.ui.components.BookCover
import eu.logophilia.embers.ui.components.CarouselArrow
import eu.logophilia.embers.ui.components.CarouselCaption
import eu.logophilia.embers.ui.components.DetailsPositionProvider
import eu.logophilia.embers.ui.components.MarketplacePie
import eu.logophilia.embers.ui.components.REORDER_HANDLE_INSET
import eu.logophilia.embers.ui.components.ReorderableColumn
import eu.logophilia.embers.ui.components.RowDivider
import eu.logophilia.embers.ui.components.RoyaltySourcePie
import eu.logophilia.embers.ui.components.carouselCaptionBlockHeight
import eu.logophilia.embers.ui.components.carouselCaptionHandleTop
import eu.logophilia.embers.ui.components.formatCount
import eu.logophilia.embers.ui.components.formatMoney
import eu.logophilia.embers.ui.theme.EmbersTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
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
private val ARROW_SIZE = 40.dp
private val EVER_CARD_INSET = 20.dp

private fun arrowTop(captionHeight: Dp): Dp =
    captionHeight + (COVER_HEIGHT - ARROW_SIZE) / 2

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
    var openBsrAsin by remember { mutableStateOf<String?>(null) }
    var openBsrAnchorBounds by remember { mutableStateOf<IntRect?>(null) }
    var rootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    fun closeBsr() {
        openBsrAsin = null
        openBsrAnchorBounds = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { rootCoordinates = it }
            // Observe presses before the children handle them, but never
            // consume: a tap outside the BSR text closes the popover and still
            // performs its own action. This sits above the View switch, whose
            // padding would otherwise swallow the dismissal.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type != PointerEventType.Press) continue
                        if (openBsrAsin == null) continue
                        val position = event.changes.firstOrNull()?.position ?: continue
                        val windowPosition =
                            rootCoordinates?.localToWindow(position) ?: continue
                        val bounds = openBsrAnchorBounds
                        val onAnchor = bounds != null &&
                            windowPosition.x >= bounds.left &&
                            windowPosition.x <= bounds.right &&
                            windowPosition.y >= bounds.top &&
                            windowPosition.y <= bounds.bottom
                        if (!onAnchor) closeBsr()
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
                    if (!visual) closeBsr()
                    onVisualSelectedChange(visual)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            )
            when {
                visualSelected -> EverVisualOverview(
                    titles = state.titles,
                    royaltyTitles = state.royaltyTitles,
                    kenpTitles = state.kenpTitles,
                    marketplaceRoyalties = state.marketplaceRoyalties,
                    royaltySplit = state.royaltySplit,
                    baseCurrency = state.totals?.baseCurrency
                        ?: state.royaltyTitles.firstOrNull()?.currency,
                    openBsrAsin = openBsrAsin,
                    onBsrClick = { asin, bounds ->
                        openBsrAsin = asin
                        openBsrAnchorBounds = bounds
                    },
                    onBsrDismiss = ::closeBsr,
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
}

@Composable
private fun EverVisualOverview(
    titles: List<EverTitle>,
    royaltyTitles: List<EverRoyaltyTitle>,
    kenpTitles: List<EverKenpTitle>,
    marketplaceRoyalties: List<MarketplaceRoyalty>,
    royaltySplit: RoyaltySplit,
    baseCurrency: String?,
    openBsrAsin: String?,
    onBsrClick: (String, IntRect) -> Unit,
    onBsrDismiss: () -> Unit,
    order: List<EverCard>,
    onOrderChange: (List<EverCard>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val positiveMarketplaceRoyalties = marketplaceRoyalties.filter { it.amount > 0.0 }
    val royaltyCaption = royaltyCarouselLabel(baseCurrency)
    val carouselHandleTop = carouselCaptionHandleTop()
    val fullOrder = normaliseEverOrder(order)
    val visible = buildList {
        if (titles.isNotEmpty()) add(EverCard.BSR)
        if (royaltyTitles.isNotEmpty()) add(EverCard.ROYALTIES)
        if (kenpTitles.isNotEmpty()) add(EverCard.KENP)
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

    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) onBsrDismiss()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { rootCoordinates = it },
    ) {
        ReorderableColumn(
            order = orderedCards,
            onOrderChange = { newOrder ->
                onOrderChange(mergeEverOrder(fullOrder, orderedCards, newOrder))
            },
            scrollState = scrollState,
            viewport = { rootCoordinates },
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(bottom = 16.dp),
            cardInset = { card ->
                if (card == EverCard.BSR ||
                    card == EverCard.ROYALTIES ||
                    card == EverCard.KENP
                ) {
                    0.dp
                } else {
                    EVER_CARD_INSET
                }
            },
            handleTopInset = { card ->
                when (card) {
                    EverCard.BSR, EverCard.ROYALTIES, EverCard.KENP -> carouselHandleTop
                    EverCard.MARKETPLACE, EverCard.SOURCE -> REORDER_HANDLE_INSET
                }
            },
            label = { card -> everCardLabel(card, baseCurrency) },
        ) { card ->
            when (card) {
                EverCard.BSR -> EverBsrCarousel(
                    titles = titles,
                    caption = stringResource(R.string.ever_bsr_carousel),
                    openBsrAsin = openBsrAsin,
                    onBsrClick = onBsrClick,
                    onScroll = onBsrDismiss,
                )

                EverCard.ROYALTIES -> EverRoyaltyCarousel(
                    titles = royaltyTitles,
                    caption = royaltyCaption,
                )

                EverCard.KENP -> EverKenpCarousel(
                    titles = kenpTitles,
                    caption = stringResource(R.string.ever_kenp_carousel),
                )

                EverCard.MARKETPLACE -> MarketplacePie(royalties = positiveMarketplaceRoyalties)
                EverCard.SOURCE -> RoyaltySourcePie(split = royaltySplit)
            }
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
private fun royaltyCarouselLabel(baseCurrency: String?): String =
    baseCurrency?.let {
        stringResource(R.string.ever_royalty_carousel_currency, it)
    } ?: stringResource(R.string.ever_royalty_carousel)

@Composable
private fun everCardLabel(card: EverCard, baseCurrency: String?): String = when (card) {
    EverCard.BSR -> stringResource(R.string.ever_bsr_carousel)
    EverCard.ROYALTIES -> royaltyCarouselLabel(baseCurrency)
    EverCard.KENP -> stringResource(R.string.ever_kenp_carousel)
    EverCard.MARKETPLACE -> stringResource(R.string.home_marketplaces_title)
    EverCard.SOURCE -> stringResource(R.string.home_royalty_sources_title)
}

@Composable
private fun EverBsrCarousel(
    titles: List<EverTitle>,
    caption: String,
    openBsrAsin: String?,
    onBsrClick: (String, IntRect) -> Unit,
    onScroll: () -> Unit,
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
    val captionHeight = carouselCaptionBlockHeight()
    val arrowTop = arrowTop(captionHeight)
    val carouselHeight = captionHeight + CONTENT_PADDING + COVER_HEIGHT +
        CARD_TEXT_SPACING + bsrBlockHeight

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) onScroll()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(carouselHeight),
    ) {
        CarouselCaption(
            text = caption,
            modifier = Modifier.align(Alignment.TopStart),
        )
        LazyRow(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(
                start = ARROW_GUTTER,
                end = ARROW_GUTTER,
                top = captionHeight,
                bottom = CONTENT_PADDING,
            ),
            horizontalArrangement = Arrangement.spacedBy(CARD_SPACING),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(titles, key = { it.asin }) { title ->
                EverBsrCard(
                    title = title,
                    bsrOpen = openBsrAsin == title.asin,
                    onBsrClick = { bounds -> onBsrClick(title.asin, bounds) },
                )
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
                    .padding(top = arrowTop, start = ARROW_INSET),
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
                    .padding(top = arrowTop, end = ARROW_INSET),
            )
        }
    }
}

@Composable
private fun EverRoyaltyCarousel(
    titles: List<EverRoyaltyTitle>,
    caption: String,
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
    val captionHeight = carouselCaptionBlockHeight()
    val arrowTop = arrowTop(captionHeight)
    val carouselHeight = captionHeight + CONTENT_PADDING + COVER_HEIGHT +
        CARD_TEXT_SPACING + lineHeight

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(carouselHeight),
    ) {
        CarouselCaption(
            text = caption,
            modifier = Modifier.align(Alignment.TopStart),
        )
        LazyRow(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(
                start = ARROW_GUTTER,
                end = ARROW_GUTTER,
                top = captionHeight,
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
                    .padding(top = arrowTop, start = ARROW_INSET),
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
                    .padding(top = arrowTop, end = ARROW_INSET),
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
            text = formatMoney(title.amount),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun EverKenpCarousel(
    titles: List<EverKenpTitle>,
    caption: String,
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
    val captionHeight = carouselCaptionBlockHeight()
    val arrowTop = arrowTop(captionHeight)
    val carouselHeight = captionHeight + CONTENT_PADDING + COVER_HEIGHT +
        CARD_TEXT_SPACING + lineHeight

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(carouselHeight),
    ) {
        CarouselCaption(
            text = caption,
            modifier = Modifier.align(Alignment.TopStart),
        )
        LazyRow(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(
                start = ARROW_GUTTER,
                end = ARROW_GUTTER,
                top = captionHeight,
                bottom = CONTENT_PADDING,
            ),
            horizontalArrangement = Arrangement.spacedBy(CARD_SPACING),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(titles, key = { it.asin }) { title ->
                EverKenpCard(title)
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
                    .padding(top = arrowTop, start = ARROW_INSET),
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
                    .padding(top = arrowTop, end = ARROW_INSET),
            )
        }
    }
}

@Composable
private fun EverKenpCard(title: EverKenpTitle) {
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
            text = formatCount(round(title.pages)),
            style = MaterialTheme.typography.bodyLarge,
            color = if (title.pages == 0.0) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun EverBsrCard(
    title: EverTitle,
    bsrOpen: Boolean,
    onBsrClick: (IntRect) -> Unit,
) {
    val coordinates = remember { EverBsrCoordinates() }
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
        Box(
            modifier = Modifier.onGloballyPositioned { coordinates.value = it },
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(BSR_LINE_SPACING),
            ) {
                val clickLine: () -> Unit = {
                    coordinates.value
                        ?.boundsInWindow()
                        ?.let { bounds ->
                            onBsrClick(
                                IntRect(
                                    left = bounds.left.toInt(),
                                    top = bounds.top.toInt(),
                                    right = bounds.right.toInt(),
                                    bottom = bounds.bottom.toInt(),
                                ),
                            )
                        }
                }
                BsrLine(title.bsr, onClick = if (title.bsr != null) clickLine else null)
                BsrLine(title.freeBsr, onClick = if (title.freeBsr != null) clickLine else null)
            }
            if (bsrOpen && (title.bsrDate != null || title.freeBsrDate != null)) {
                EverBsrDatePopup(title)
            }
        }
    }
}

/** Plain holder for the two-line BSR block's layout coordinates. */
private class EverBsrCoordinates {
    var value: LayoutCoordinates? = null
}

@Composable
private fun BsrLine(
    value: Int?,
    onClick: (() -> Unit)?,
) {
    if (value == null) {
        Text(
            text = "-",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    } else {
        val linkColor = MaterialTheme.colorScheme.primary
        Text(
            text = buildAnnotatedString {
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "bsr",
                        styles = TextLinkStyles(style = SpanStyle(color = linkColor)),
                    ) { _ -> onClick?.invoke() },
                ) {
                    append("#$value")
                }
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun EverBsrDatePopup(title: EverTitle) {
    val paidDate = title.bsrDate
    val freeDate = title.freeBsrDate
    if (paidDate == null && freeDate == null) return
    val density = LocalDensity.current
    val positionProvider = remember(density) {
        DetailsPositionProvider(
            gap = with(density) { 8.dp.roundToPx() },
            margin = with(density) { 8.dp.roundToPx() },
        )
    }
    val paidText = paidDate?.let { formattedBsrDate(it) }
    val freeText = freeDate?.let { formattedBsrDate(it) }

    Popup(
        popupPositionProvider = positionProvider,
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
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
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (paidText != null) {
                    Text(
                        text = stringResource(R.string.ever_bsr_highest_paid_on, paidText),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (freeText != null) {
                    Text(
                        text = stringResource(R.string.ever_bsr_highest_free_on, freeText),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

private fun formattedBsrDate(date: LocalDate): String =
    date.format(
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
            .withLocale(Locale.getDefault()),
    )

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
            }

            RoyaltySection(totals)

            totals.baseCurrency?.let { currency ->
                Text(
                    text = stringResource(R.string.home_royalty_total_note, currency),
                    modifier = Modifier.padding(horizontal = 20.dp),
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

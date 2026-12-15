package eu.logophilia.embers.ui.home

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
import eu.logophilia.embers.data.TitleBsr
import eu.logophilia.embers.data.TitleRoyalty
import eu.logophilia.embers.ui.components.BookCover
import eu.logophilia.embers.ui.components.formatCount
import eu.logophilia.embers.ui.components.formatMoney
import kotlinx.coroutines.launch

private val CARD_WIDTH = 120.dp

/** 1:1.6, the ratio Amazon asks for and the CDN serves (313x500). */
private val COVER_HEIGHT = CARD_WIDTH * 1.6f
private val CARD_SPACING = 16.dp
private val CONTENT_PADDING = 8.dp

/** The gutter keeps the first and last card clear of the arrows at rest. */
private val ARROW_GUTTER = 48.dp

private val ARROW_SIZE = 40.dp

/**
 * Held off the screen edge so a curved display does not clip the arrow. Matches
 * the 20 dp content margin used by the rest of the app.
 */
private val ARROW_INSET = 20.dp

/**
 * Pinned to the cover's centre. Anchoring from the top, rather than centring on
 * the row, keeps the arrow still when a card with two currency lines joins the
 * viewport and the row grows taller.
 */
private val ARROW_TOP = CONTENT_PADDING + (COVER_HEIGHT - ARROW_SIZE) / 2

/**
 * The Visual Home view: one horizontally scrolling card per title, ranked by
 * this month's absolute royalty sum. Each card shows only the cached cover and
 * the per-currency amounts; there is no exchange-rate conversion.
 */
@Composable
internal fun VisualOverview(
    titleRoyalties: List<TitleRoyalty>,
    bsr: Map<String, TitleBsr>,
    loading: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        when {
            loading -> CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary,
            )

            titleRoyalties.isEmpty() -> Text(
                text = stringResource(R.string.home_visual_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp),
            )

            else -> RoyaltyCarousel(
                titleRoyalties = titleRoyalties,
                bsr = bsr,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun RoyaltyCarousel(
    titleRoyalties: List<TitleRoyalty>,
    bsr: Map<String, TitleBsr>,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val stepPx = with(LocalDensity.current) { (CARD_WIDTH + CARD_SPACING).toPx() }
    val flingBehavior = rememberSnapFlingBehavior(
        lazyListState = listState,
        snapPosition = SnapPosition.Start,
    )

    Box(modifier = modifier.fillMaxWidth()) {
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
                TitleRoyaltyCard(title, bsr[title.asin])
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
private fun TitleRoyaltyCard(title: TitleRoyalty, bsr: TitleBsr?) {
    Column(
        modifier = Modifier.width(CARD_WIDTH),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BookCover(
            asin = title.asin,
            title = title.title,
            width = CARD_WIDTH,
            contentDescription = title.title,
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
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
            val bestRank = bsr?.bestPaidRank
            Text(
                text = if (bestRank != null) {
                    stringResource(R.string.home_bsr_best, formatCount(bestRank.toDouble()))
                } else {
                    stringResource(R.string.home_bsr_unavailable)
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun CarouselArrow(
    forward: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledIconButton(
        onClick = onClick,
        modifier = modifier
            .size(ARROW_SIZE)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                shape = CircleShape,
            ),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Icon(
            painter = painterResource(
                if (forward) R.drawable.ic_chevron_right else R.drawable.ic_chevron_left,
            ),
            contentDescription = stringResource(
                if (forward) R.string.home_carousel_next else R.string.home_carousel_previous,
            ),
        )
    }
}

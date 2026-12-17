package eu.logophilia.embers.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Top padding and gap around the compact caption row above a book carousel. */
private val CAPTION_TOP = 2.dp
private val CAPTION_GAP = 2.dp

/** Keeps the caption clear of the top-right grabber. */
private val CAPTION_END = 64.dp

/**
 * Height reserved above a carousel's covers for [CarouselCaption], including
 * the small gap before the LazyRow content starts.
 */
@Composable
internal fun carouselCaptionBlockHeight(): Dp {
    val lineHeight = with(LocalDensity.current) {
        MaterialTheme.typography.titleSmall.lineHeight.toDp()
    }
    return CAPTION_TOP + lineHeight + CAPTION_GAP
}

/**
 * Top inset for a carousel grabber that puts the handle's lowest dot on the
 * caption's text baseline, not on the line-box centre (which let punctuation
 * such as parentheses hang below the handle and capitals rise above it).
 */
@Composable
internal fun carouselCaptionHandleTop(): Dp {
    val style = MaterialTheme.typography.titleSmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val baseline = remember(style, measurer, density) {
        val layout = measurer.measure(
            text = AnnotatedString("Ag"),
            style = style,
            maxLines = 1,
            softWrap = false,
        )
        with(density) { layout.getLineBaseline(0).toDp() }
    }
    return (CAPTION_TOP + baseline - REORDER_HANDLE_HEIGHT).coerceAtLeast(0.dp)
}

/** Compact section caption shared by the Month and Ever book carousels. */
@Composable
internal fun CarouselCaption(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier.padding(
            start = 20.dp,
            top = CAPTION_TOP,
            end = CAPTION_END,
        ),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

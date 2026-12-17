package eu.logophilia.embers.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import eu.logophilia.embers.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

private val CARD_VERTICAL_SPACING = 16.dp
private val REORDER_SCROLL_EDGE = 72.dp
private val REORDER_SCROLL_STEP = 12.dp

private val DOT_SIZE = 2.5.dp
private val DOT_SPACING = 3.dp
private const val DOT_COLUMNS = 2
private const val DOT_ROWS = 3

private val HANDLE_WIDTH = DOT_SIZE * DOT_COLUMNS + DOT_SPACING * (DOT_COLUMNS - 1)
internal val REORDER_HANDLE_HEIGHT = DOT_SIZE * DOT_ROWS + DOT_SPACING * (DOT_ROWS - 1)
internal val REORDER_HANDLE_INSET = 20.dp
private val HANDLE_TOUCH_PADDING = 20.dp

/**
 * A vertical column of cards in their stored order, each with a grabber at its
 * top-right. Dragging the grabber lifts the card and moves it through the column
 * while the other cards slide aside to show where it will land; the page scrolls
 * when the finger nears either edge. Dropping commits the new order.
 */
@Composable
internal fun <T> ReorderableColumn(
    order: List<T>,
    onOrderChange: (List<T>) -> Unit,
    scrollState: ScrollState,
    viewport: () -> LayoutCoordinates?,
    modifier: Modifier = Modifier,
    cardInset: (T) -> Dp = { 0.dp },
    handleTopInset: (T) -> Dp = { REORDER_HANDLE_INSET },
    label: @Composable (T) -> String,
    content: @Composable (T) -> Unit,
) {
    var dragging by remember { mutableStateOf<T?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var draggedHeight by remember { mutableStateOf(0f) }
    var pointerWindowY by remember { mutableStateOf(0f) }
    val coordinates = remember { mutableMapOf<T, LayoutCoordinates>() }
    val scrollJob = remember { arrayOfNulls<Job>(1) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val spacingPx = with(density) { CARD_VERTICAL_SPACING.toPx() }

    fun moveTo(card: T, target: Int) {
        val from = order.indexOf(card)
        if (from < 0 || target !in order.indices || target == from) return
        val next = order.toMutableList()
        next.add(target, next.removeAt(from))
        onOrderChange(next)
    }

    fun targetIndexFor(card: T, pointerY: Float): Int =
        order.count { other ->
            other != card &&
                (coordinates[other]?.centerYInWindow() ?: Float.MAX_VALUE) < pointerY
        }

    fun stopAutoScroll() {
        scrollJob[0]?.cancel()
        scrollJob[0] = null
    }

    fun finishDrag(card: T) {
        val from = order.indexOf(card)
        val target = targetIndexFor(card, pointerWindowY)
        if (from >= 0 && target != from) {
            val next = order.toMutableList()
            next.add(target, next.removeAt(from))
            onOrderChange(next)
        }
        dragging = null
        dragOffset = Offset.Zero
        draggedHeight = 0f
        stopAutoScroll()
    }

    fun startAutoScroll() {
        stopAutoScroll()
        val edgePx = with(density) { REORDER_SCROLL_EDGE.toPx() }
        val stepPx = with(density) { REORDER_SCROLL_STEP.toPx() }
        scrollJob[0] = scope.launch {
            while (isActive && dragging != null) {
                val window = viewport()?.boundsInWindow()
                if (window != null) {
                    val y = pointerWindowY
                    val speed = when {
                        y < window.top + edgePx ->
                            -stepPx * ((window.top + edgePx - y) / edgePx).coerceIn(0f, 1f)

                        y > window.bottom - edgePx ->
                            stepPx * ((y - (window.bottom - edgePx)) / edgePx).coerceIn(0f, 1f)

                        else -> 0f
                    }
                    if (speed != 0f) {
                        val consumed = scrollState.scrollBy(speed)
                        if (consumed != 0f) {
                            dragOffset = dragOffset.copy(y = dragOffset.y + consumed)
                        }
                    }
                }
                delay(16)
            }
        }
    }

    val activeCard = dragging
    val fromIndex = if (activeCard != null) order.indexOf(activeCard) else -1
    val targetIndex = if (activeCard != null) {
        targetIndexFor(activeCard, pointerWindowY)
    } else {
        fromIndex
    }
    val gapPx = draggedHeight + spacingPx

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(CARD_VERTICAL_SPACING),
    ) {
        order.forEach { card ->
            key(card) {
                val index = order.indexOf(card)
                val moveUp: (() -> Unit)? = if (index > 0) {
                    { moveTo(card, index - 1) }
                } else {
                    null
                }
                val moveDown: (() -> Unit)? = if (index < order.lastIndex) {
                    { moveTo(card, index + 1) }
                } else {
                    null
                }
                val shift = when {
                    activeCard == null || activeCard == card -> 0f
                    fromIndex < targetIndex && index in (fromIndex + 1)..targetIndex ->
                        -gapPx

                    targetIndex < fromIndex && index in targetIndex until fromIndex ->
                        gapPx

                    else -> 0f
                }
                val animatedShift by animateFloatAsState(
                    targetValue = shift,
                    animationSpec = tween(durationMillis = 180),
                    label = "visualCardShift",
                )
                val inset = cardInset(card)
                val topInset = handleTopInset(card)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = inset)
                        .zIndex(if (dragging == card) 1f else 0f)
                        .onGloballyPositioned { coordinates[card] = it }
                        .pointerInput(card, order, topInset) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (!handleTouchBounds(topInset).contains(down.position)) {
                                    return@awaitEachGesture
                                }
                                down.consume()
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                dragging = card
                                dragOffset = Offset.Zero
                                draggedHeight =
                                    coordinates[card]?.size?.height?.toFloat() ?: 0f
                                pointerWindowY =
                                    coordinates[card]?.localToWindow(down.position)?.y ?: 0f
                                startAutoScroll()
                                var last = down.position
                                var cancelled = false
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes
                                            .firstOrNull { it.id == down.id } ?: break
                                        val delta = change.position - last
                                        last = change.position
                                        pointerWindowY = coordinates[card]
                                            ?.localToWindow(change.position)
                                            ?.y ?: pointerWindowY
                                        if (delta != Offset.Zero) {
                                            change.consume()
                                            dragOffset += delta
                                        }
                                        if (change.changedToUpIgnoreConsumed()) break
                                    }
                                } catch (_: CancellationException) {
                                    cancelled = true
                                } finally {
                                    if (dragging == card) {
                                        if (cancelled) {
                                            dragging = null
                                            dragOffset = Offset.Zero
                                            draggedHeight = 0f
                                            stopAutoScroll()
                                        } else {
                                            finishDrag(card)
                                        }
                                    }
                                }
                            }
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val active = dragging == card
                                translationX = if (active) dragOffset.x else 0f
                                translationY = if (active) dragOffset.y else animatedShift
                                scaleX = if (active) 1.02f else 1f
                                scaleY = if (active) 1.02f else 1f
                            },
                    ) {
                        content(card)
                        DragHandle(
                            label = label(card),
                            onMoveUp = moveUp,
                            onMoveDown = moveDown,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = topInset, end = REORDER_HANDLE_INSET),
                        )
                    }
                }
            }
        }
    }
}

private fun LayoutCoordinates.centerYInWindow(): Float =
    positionInWindow().y + size.height / 2f

private fun PointerInputScope.handleTouchBounds(topInset: Dp): Rect {
    val width = HANDLE_WIDTH.toPx()
    val height = REORDER_HANDLE_HEIGHT.toPx()
    val endInset = REORDER_HANDLE_INSET.toPx()
    val top = topInset.toPx()
    val pad = HANDLE_TOUCH_PADDING.toPx()
    return Rect(
        left = (size.width - endInset - width - pad).coerceAtLeast(0f),
        top = (top - pad).coerceAtLeast(0f),
        right = (size.width - endInset + pad).coerceAtMost(size.width.toFloat()),
        bottom = (top + height + pad).coerceAtMost(size.height.toFloat()),
    )
}

@Composable
private fun DragHandle(
    label: String,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.home_visual_reorder_handle, label)
    val moveUp = stringResource(R.string.home_visual_move_up)
    val moveDown = stringResource(R.string.home_visual_move_down)
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)

    Box(
        modifier = modifier
            .size(HANDLE_WIDTH, REORDER_HANDLE_HEIGHT)
            .semantics {
                contentDescription = description
                customActions = buildList {
                    if (onMoveUp != null) {
                        add(CustomAccessibilityAction(moveUp) { onMoveUp(); true })
                    }
                    if (onMoveDown != null) {
                        add(CustomAccessibilityAction(moveDown) { onMoveDown(); true })
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(DOT_SPACING)) {
            repeat(DOT_ROWS) {
                Row(horizontalArrangement = Arrangement.spacedBy(DOT_SPACING)) {
                    repeat(DOT_COLUMNS) {
                        Box(
                            modifier = Modifier
                                .size(DOT_SIZE)
                                .background(dotColor, CircleShape),
                        )
                    }
                }
            }
        }
    }
}

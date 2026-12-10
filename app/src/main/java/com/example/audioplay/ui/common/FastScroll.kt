package com.example.audioplay.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.audioplay.data.SortField
import com.example.audioplay.data.SortKeys
import com.example.audioplay.data.SortOrder
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What the fast scroller needs from a lazy list or grid. */
@Stable
interface FastScrollTarget {
    val itemCount: Int
    val firstVisibleIndex: Int
    val visibleCount: Int
    val isScrolling: Boolean
    suspend fun scrollTo(index: Int)
}

@Composable
fun rememberFastScrollTarget(state: LazyListState): FastScrollTarget = remember(state) {
    object : FastScrollTarget {
        override val itemCount get() = state.layoutInfo.totalItemsCount
        override val firstVisibleIndex get() = state.firstVisibleItemIndex
        override val visibleCount get() = state.layoutInfo.visibleItemsInfo.size
        override val isScrolling get() = state.isScrollInProgress
        override suspend fun scrollTo(index: Int) = state.scrollToItem(index)
    }
}

@Composable
fun rememberFastScrollTarget(state: LazyGridState): FastScrollTarget = remember(state) {
    object : FastScrollTarget {
        override val itemCount get() = state.layoutInfo.totalItemsCount
        override val firstVisibleIndex get() = state.firstVisibleItemIndex
        override val visibleCount get() = state.layoutInfo.visibleItemsInfo.size
        override val isScrolling get() = state.isScrollInProgress
        override suspend fun scrollTo(index: Int) = state.scrollToItem(index)
    }
}

/**
 * The letter bubble's text for a list sorted by [order]: the first letter of
 * the name it's sorted by ("#" for digits and symbols). Null (no bubble) for
 * other sorts, where a letter says nothing about where you are.
 */
fun <T> SortOrder.sectionLabel(keys: SortKeys<T>): ((T) -> String)? =
    if (field != SortField.ALPHABETICAL) null
    else { item ->
        val first = keys.title(item).trim().firstOrNull()
        if (first != null && first.isLetter()) first.uppercase() else "#"
    }

/**
 * A handle on the right edge of a long list: shown while it scrolls (gone a
 * moment after), dragged to jump through it. While dragging, [label] of the
 * item at the top (by its index in the list) shows in a bubble beside it,
 * e.g. the letter of an A–Z list; null shows none.
 *
 * Lay it over the list (same size). Only the handle takes touches, and only
 * while it shows. Only for lists over [MIN_SCREENS] screens long.
 * TalkBack users scroll the list itself, so the handle isn't announced.
 */
@Composable
fun FastScroller(target: FastScrollTarget, modifier: Modifier = Modifier, label: (index: Int) -> String? = { null }) {
    val long by remember(target) {
        derivedStateOf { target.visibleCount > 0 && target.itemCount > target.visibleCount * MIN_SCREENS }
    }
    if (!long) return

    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    // How far down the list is, 0..1: the handle's place.
    val scrolled by remember(target) {
        derivedStateOf {
            val last = (target.itemCount - target.visibleCount).coerceAtLeast(1)
            (target.firstVisibleIndex.toFloat() / last).coerceIn(0f, 1f)
        }
    }
    val scrolling by remember(target) { derivedStateOf { target.isScrolling } }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) shown = true
        else {
            delay(HIDE_AFTER_MS)
            shown = false
        }
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, label = "fastScrollAlpha")

    fun indexAt(fraction: Float) =
        (fraction * (target.itemCount - target.visibleCount).coerceAtLeast(0)).roundToInt()

    // Between whatever floats over the page's top and bottom (see PageCover),
    // as the list's first and last rows rest.
    val cover = LocalPageCover.current
    BoxWithConstraints(modifier.fillMaxSize().padding(top = cover.top, bottom = cover.bottom)) {
        val density = LocalDensity.current
        val thumbPx = with(density) { THUMB_HEIGHT.toPx() }
        val travel = (constraints.maxHeight - thumbPx).coerceAtLeast(1f)
        val fraction = if (dragging) dragFraction else scrolled
        val top = { (travel * fraction).roundToInt() }

        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, top()) }
                .size(TOUCH_WIDTH, THUMB_HEIGHT)
                .graphicsLayer { this.alpha = alpha }
                .then(
                    if (!shown) Modifier
                    else Modifier.pointerInput(target, travel) {
                        var job: Job? = null
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragFraction = scrolled
                                dragging = true
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                        ) { change, dy ->
                            change.consume()
                            dragFraction = (dragFraction + dy / travel).coerceIn(0f, 1f)
                            val index = indexAt(dragFraction)
                            // Only the latest position matters.
                            job?.cancel()
                            job = scope.launch { target.scrollTo(index) }
                        }
                    },
                ),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp)
                    .size(if (dragging) 8.dp else 6.dp, THUMB_HEIGHT)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)),
            )
        }

        val text = if (dragging) label(indexAt(dragFraction)) else null
        if (text != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(-TOUCH_WIDTH.roundToPx(), top() + ((thumbPx - BUBBLE_SIZE.toPx()) / 2).roundToInt()) }
                    .size(BUBBLE_SIZE)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            ) {
                Text(text, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

private val THUMB_HEIGHT = 48.dp
private val TOUCH_WIDTH = 32.dp
private val BUBBLE_SIZE = 64.dp
private const val HIDE_AFTER_MS = 1500L
private const val MIN_SCREENS = 3

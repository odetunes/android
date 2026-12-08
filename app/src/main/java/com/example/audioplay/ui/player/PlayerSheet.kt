package com.example.audioplay.ui.player

import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** The space the collapsed player takes above the tabs: the island and the gap around it. */
val MINI_PLAYER_HEIGHT = 72.dp

/** The mini player island: a rounded rectangle floating above the tabs. */
internal val ISLAND_HEIGHT = 64.dp
internal val ISLAND_CORNER = 8.dp
private val ISLAND_SIDE_MARGIN = 8.dp
private val ISLAND_GAP = (MINI_PLAYER_HEIGHT - ISLAND_HEIGHT) / 2

/** Where the sheet rests: the mini player, the full player, or slid away below the mini player's spot. */
enum class PlayerSheetValue { Collapsed, Expanded, Closed }

/**
 * Where the player sheet is: collapsed to the mini player above the tabs,
 * expanded to the full player, or anywhere between while dragged.
 */
@Stable
class PlayerSheetState(internal val drag: AnchoredDraggableState<PlayerSheetValue>) {

    /** Expanded, or heading there (counts as expanded as soon as it's let go towards it). */
    val isExpanded: Boolean get() = drag.targetValue == PlayerSheetValue.Expanded

    /**
     * 0 = collapsed (mini player), 1 = expanded (full player). Before the
     * first layout there are no anchors yet; it reads as where it will open.
     */
    val fraction: Float
        get() = drag.progress(PlayerSheetValue.Collapsed, PlayerSheetValue.Expanded)
            .takeUnless { it.isNaN() || drag.offset.isNaN() }
            ?.coerceIn(0f, 1f) // below the mini player's spot (closing) counts as collapsed
            ?: if (drag.currentValue == PlayerSheetValue.Expanded) 1f else 0f

    suspend fun expand() = drag.animateTo(PlayerSheetValue.Expanded)

    suspend fun collapse() = drag.animateTo(PlayerSheetValue.Collapsed)

    /** Back to the mini player's spot without animating (e.g. once closed and gone). */
    suspend fun reset() = drag.snapTo(PlayerSheetValue.Collapsed)
}

/** Remembered across rotation and the app being killed in the background. */
@Composable
fun rememberPlayerSheetState(): PlayerSheetState {
    val drag = rememberSaveable(saver = AnchoredDraggableState.Saver()) {
        AnchoredDraggableState(PlayerSheetValue.Collapsed)
    }
    return remember(drag) { PlayerSheetState(drag) }
}

/**
 * The player as one sheet over the app: collapsed it is the mini player, an
 * island (rounded rectangle) floating just above the bottom bar; drag it up
 * (or tap it) and it grows into the full player over everything; drag it
 * down to shrink it back. On the way the island's margins and corners shrink
 * to nothing and its colour turns into the page's; the mini player fades out
 * and the full player fades in. Dragged further down, the mini player slides
 * away behind the bottom bar: that asks to close the player ([onClose]).
 *
 * Laid out at full screen size always, so the full player is never
 * re-measured while dragging; only the visible part (from the sheet's top to
 * the bottom bar, or the screen's bottom once expanded) is drawn and takes
 * touches, so the bottom bar under it still works while collapsed.
 *
 * @param bottomBarHeight the bottom bar's height in px: the collapsed sheet
 *   stops above it.
 * @param onClose called when the sheet is swiped away (it then rests at
 *   [PlayerSheetValue.Closed]), or when accessibility services ask to close.
 *   The caller closes the player, or calls [PlayerSheetState.collapse] to
 *   bring the mini player back.
 */
@Composable
fun PlayerSheet(
    state: PlayerSheetState,
    screenHeight: Int,
    bottomBarHeight: Int,
    onClose: () -> Unit,
    mini: @Composable () -> Unit,
    full: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val drag = state.drag
    val currentOnClose by rememberUpdatedState(onClose)
    val miniHeight = with(LocalDensity.current) { MINI_PLAYER_HEIGHT.roundToPx() }
    val collapsedTop = (screenHeight - bottomBarHeight - miniHeight).toFloat()

    // The places the sheet rests. Recomputed when the screen or the bottom
    // bar changes size (rotation); the sheet stays where it was.
    LaunchedEffect(collapsedTop, miniHeight) {
        drag.updateAnchors(
            DraggableAnchors {
                PlayerSheetValue.Expanded at 0f
                PlayerSheetValue.Collapsed at collapsedTop
                // Fully behind the bottom bar: nothing of it shows.
                PlayerSheetValue.Closed at collapsedTop + miniHeight
            },
            drag.targetValue,
        )
    }
    // Swiped away: ask to close.
    LaunchedEffect(drag) {
        snapshotFlow { drag.settledValue }.collect { if (it == PlayerSheetValue.Closed) currentOnClose() }
    }

    // Only compose what can be seen: the full player only once the sheet has
    // left the collapsed spot, the mini player only until it's fully open.
    val islandColor = MaterialTheme.colorScheme.secondaryContainer
    val pageColor = MaterialTheme.colorScheme.surface
    val islandEdge = MaterialTheme.colorScheme.outlineVariant

    // How much of the sheet shows, from its top: down to the bottom bar while
    // collapsed, the whole screen once expanded.
    fun visibleHeight(): Float {
        val top = if (drag.offset.isNaN()) collapsedTop else drag.offset
        return screenHeight - top - bottomBarHeight * (1f - state.fraction)
    }

    // One fling for both ways in: a drag on the sheet itself, and a fling the
    // full player's scrolling hands over (see sheetNestedScroll).
    val fling = AnchoredDraggableDefaults.flingBehavior(drag)

    val showFull by remember { derivedStateOf { state.fraction > 0f } }
    val showMini by remember { derivedStateOf { state.fraction < 1f } }

    Box(
        modifier
            .fillMaxWidth()
            .offset { IntOffset(0, (if (drag.offset.isNaN()) collapsedTop else drag.offset).roundToInt()) }
            // Drawn and touchable only down to the visible bottom (see above).
            .clipToBounds()
            .layout { measurable, constraints ->
                val visible = visibleHeight().roundToInt().coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, screenHeight))
                layout(constraints.maxWidth, visible) { placeable.place(0, 0) }
            }
            // A drag that the full player's own scrolling leaves over (pulling
            // down at its top) moves the sheet, as in Material's bottom sheets.
            .nestedScroll(remember(drag, fling) { sheetNestedScroll(drag, fling) })
            .anchoredDraggable(drag, Orientation.Vertical, flingBehavior = fling)
            // The background: the island, growing into the full screen.
            .drawBehind {
                val f = state.fraction
                val side = ISLAND_SIDE_MARGIN.toPx() * (1f - f)
                val gap = ISLAND_GAP.toPx() * (1f - f)
                val corner = CornerRadius(ISLAND_CORNER.toPx() * (1f - f))
                val topLeft = Offset(side, gap)
                val islandSize = Size(size.width - 2 * side, (visibleHeight() - 2 * gap).coerceAtLeast(0f))
                drawRoundRect(lerp(islandColor, pageColor, f), topLeft, islandSize, corner)
                if (f < 1f) {
                    drawRoundRect(
                        islandEdge.copy(alpha = islandEdge.alpha * (1f - f)),
                        topLeft,
                        islandSize,
                        corner,
                        style = Stroke(1.dp.toPx()),
                    )
                }
            },
    ) {
        if (showFull) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = state.fraction },
            ) { full() }
        }
        if (showMini) {
            // Gone by a third of the way up, so the two never muddle together.
            Box(
                Modifier
                    .padding(horizontal = ISLAND_SIDE_MARGIN, vertical = ISLAND_GAP)
                    .graphicsLayer { alpha = (1f - state.fraction * 3f).coerceIn(0f, 1f) }
                    // Swiping isn't available to everyone (e.g. TalkBack): the
                    // same close, as an action on the mini player.
                    .semantics {
                        customActions = listOf(CustomAccessibilityAction("Close player") { currentOnClose(); true })
                    },
            ) { mini() }
        }
    }
}

/**
 * Hands the sheet the drag the content doesn't use: pulling down once the
 * content is at its top closes the sheet; pulling up while the sheet is part
 * open opens it before the content scrolls.
 */
private fun sheetNestedScroll(
    drag: AnchoredDraggableState<PlayerSheetValue>,
    fling: FlingBehavior,
) = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (available.y < 0 && source == NestedScrollSource.UserInput) Offset(0f, drag.dispatchRawDelta(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput) Offset(0f, drag.dispatchRawDelta(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        val expandedTop = drag.anchors.positionOf(PlayerSheetValue.Expanded)
        return if (available.y < 0 && drag.offset > expandedTop) {
            drag.fling(fling, available.y)
            available
        } else {
            Velocity.Zero
        }
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        drag.fling(fling, available.y)
        return available
    }
}

/**
 * Settles the sheet at the anchor a fling of [velocity] picks (the next one
 * that way if fast enough, else the nearest), as Modifier.anchoredDraggable
 * does with its own flings.
 */
private suspend fun <T> AnchoredDraggableState<T>.fling(fling: FlingBehavior, velocity: Float) {
    anchoredDrag {
        val scroll = object : ScrollScope {
            override fun scrollBy(pixels: Float): Float {
                val target = (offset + pixels).coerceIn(anchors.minPosition(), anchors.maxPosition())
                val moved = target - offset
                dragTo(target)
                return moved
            }
        }
        with(fling) { scroll.performFling(velocity) }
    }
}

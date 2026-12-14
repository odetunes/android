package com.example.audioplay.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.audioplay.R
import com.example.audioplay.data.CardCorner
import com.example.audioplay.data.MiniPlayerStyle
import com.example.audioplay.ui.common.rememberBarBlurStyle
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The mini player bar: a pill floating above the tabs, full width, [ISLAND_MARGIN]
 * in from the screen's sides; this tall in one row (taller with large text,
 * or in two rows: see MiniPlayer), with fully round ends.
 */
internal val ISLAND_HEIGHT = 64.dp
internal val ISLAND_CORNER = ISLAND_HEIGHT / 2
internal val ISLAND_MARGIN = 8.dp

/** The space above and below the mini player bar's island. */
internal val ISLAND_GAP = 4.dp

/** The mini player card: artwork over the controls, in a corner; this wide. */
internal val CARD_WIDTH = 152.dp
internal val CARD_CORNER = 16.dp

/**
 * The collapsed player's island for a [MiniPlayerStyle]: its corners, and
 * the space around it ([margin] at the sides, [gap] above and below). Its
 * size is the mini player's own, as measured.
 */
private class Island(val corner: Dp, val margin: Dp, val gap: Dp)

private val MiniPlayerStyle.island
    get() = when (this) {
        MiniPlayerStyle.BAR -> Island(corner = ISLAND_CORNER, margin = ISLAND_MARGIN, gap = ISLAND_GAP)
        MiniPlayerStyle.CARD -> Island(corner = CARD_CORNER, margin = 8.dp, gap = 8.dp)
    }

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
     * Fully open: the full player hides everything under it (the page and
     * the mini player), so nothing there needs to move or redraw meanwhile.
     */
    val isCovering by derivedStateOf { fraction >= 1f }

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

    /** Slides the mini player away behind the bottom bar; the next one shown slides up from there. */
    suspend fun dismiss() = drag.animateTo(PlayerSheetValue.Closed)

    /**
     * The collapsed mini player with the space around it, as measured
     * (0 before it's first measured, and while there's no song): how much of
     * the page's bottom it covers when there.
     */
    var collapsedSize by mutableStateOf(IntSize.Zero)
        internal set
}

/** Remembered across rotation and the app being killed in the background. */
@Composable
fun rememberPlayerSheetState(): PlayerSheetState {
    val drag = rememberSaveable(saver = AnchoredDraggableState.Saver()) {
        // Starts hidden: the mini player slides up when there's a song.
        AnchoredDraggableState(PlayerSheetValue.Closed)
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
 * As a [MiniPlayerStyle.CARD] the island is a card in a corner of the page,
 * and only it (not the width beside it) is drawn and takes touches, so the
 * page beside it still works. It's opened by a tap and closed by its ✕;
 * dragged, it moves, and glides on to the nearest corner when let go (the
 * one it's flung towards, if flung): [corner], changed through [onCorner].
 * Top corners are just below the top bar, over the page; there a close
 * fades the card out rather than sliding it down across the screen. Once
 * open, the full player drags down as with the bar.
 *
 * Laid out at full screen size always, so the full player is never
 * re-measured while dragging; only the visible part (the island, growing
 * into the whole screen) is drawn and takes touches, so the page and the
 * bottom bar around it still work while collapsed.
 *
 * Collapsed, the island is see-through over a blur of the page behind it
 * ([haze]: the page is its source) when [blur] (the setting, where Android
 * allows blurs); otherwise solid. It turns solid as it opens.
 *
 * @param topBarBottom where the top bar ends, in px from the screen's top:
 *   the card's top corners are just below it.
 * @param startInset, endInset, bottomInset what's at the page's start, end
 *   and bottom edges, in px: the navigation rail, the system bars, the
 *   bottom bar. The collapsed mini player stays within them; the full
 *   player covers them.
 * The sheet's resting places come from the mini player's measured size
 * ([PlayerSheetState.collapsedSize]), as Material's bottom sheets take theirs
 * from their content's: it's always laid out (under the full player while
 * that shows), so the size is known wherever the sheet rests.
 * @param shown whether the mini player should be in view: a song is in the
 *   player, and it isn't being closed. Whenever it turns true with the sheet
 *   slid away (or sliding away), the mini player slides up. While false the
 *   sheet stays where it is; the caller slides it away ([PlayerSheetState.dismiss]).
 * @param onClose called when the sheet is let go slid away (swiped down), or
 *   when accessibility services ask to close. The caller closes the player,
 *   or asks first; [shown] says what happens meanwhile.
 */
@Composable
fun PlayerSheet(
    state: PlayerSheetState,
    style: MiniPlayerStyle,
    haze: HazeState,
    blur: Boolean,
    corner: CardCorner,
    onCorner: (CardCorner) -> Unit,
    screenWidth: Int,
    screenHeight: Int,
    startInset: Int,
    endInset: Int,
    bottomInset: Int,
    topBarBottom: Int,
    shown: Boolean,
    onClose: () -> Unit,
    mini: @Composable () -> Unit,
    full: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val drag = state.drag
    val currentOnClose by rememberUpdatedState(onClose)
    val currentOnCorner by rememberUpdatedState(onCorner)
    val island = style.island
    val isCard = style == MiniPlayerStyle.CARD
    val density = LocalDensity.current
    val miniHeight = state.collapsedSize.height
    // The collapsed sheet's width: the page's (the screen's, within its
    // start and end edges) for the bar, the card and its margins for the card.
    val pageWidth = screenWidth - startInset - endInset
    val collapsedWidth = if (isCard) state.collapsedSize.width else pageWidth
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val collapsedTop = (screenHeight - bottomInset - miniHeight).toFloat()
    // The card's top corners: just below the top bar, but never below the
    // bottom corners (a screen too short for both, such as landscape with
    // large text, puts them level).
    val cardTop = topBarBottom.toFloat().coerceAtMost(collapsedTop)
    // Where the collapsed island can be across, from the start edge: from
    // the page's start edge ([pageStart]) to the card's end corners ([cardEnd]),
    // which are level with the start ones on a page narrower than the card.
    val pageStart = startInset.toFloat()
    val cardEnd = pageStart + (pageWidth - collapsedWidth).coerceAtLeast(0)

    // The places the sheet rests. Recomputed when the screen or the bottom
    // bar changes size (rotation); the sheet stays where it was. In every
    // corner the card opens and closes over this same distance: the full
    // player drags down the same way wherever the card is.
    // Not before the mini player is measured (and not while there's no song
    // to measure): the anchors stay where they were. Set as the composition
    // is applied (an unchanged set is ignored), so they're in place before
    // this frame is drawn and before any effect below moves the sheet.
    val measured = miniHeight > 0
    SideEffect {
        if (!measured) return@SideEffect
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
    // To be shown: slide up, from slid away (at launch, a song after closing,
    // kept after asking to close) or from on the way there (a song back while
    // the last one slides away). Already in view (collapsed, expanded, or on
    // the way to either) it stays.
    LaunchedEffect(drag, shown, measured) {
        if (shown && measured && drag.targetValue == PlayerSheetValue.Closed) drag.animateTo(PlayerSheetValue.Collapsed)
    }

    // The card's corner as shown: set at once when it's let go, ahead of the
    // saved one coming back through [corner].
    var placed by remember { mutableStateOf(corner) }
    LaunchedEffect(corner) { placed = corner }
    // How far the card is from its corner's spot: while dragged, and while
    // it glides into a corner.
    val moving = remember { Animatable(Offset.Zero, Offset.VectorConverter) }

    // Where the collapsed island is (the card with its margins): x from the
    // start edge (the left in left-to-right languages), y from the top.
    fun spot(c: CardCorner) = Offset(
        if (isCard && c.end) cardEnd else pageStart,
        if (isCard && c.top) cardTop else collapsedTop,
    )
    fun collapsed() = spot(placed) + moving.value

    // Past the collapsed spot, on the way to closed (0 when collapsed or above).
    // Before there are anchors (no offset yet), where it rests.
    fun closing() = when {
        !drag.offset.isNaN() -> (drag.offset - collapsedTop).coerceAtLeast(0f)
        drag.currentValue == PlayerSheetValue.Closed -> miniHeight.toFloat()
        else -> 0f
    }
    // Closing slides the island down behind the bottom bar; from a top
    // corner, so far from it, the card fades out where it is instead.
    val slidesAway = !(isCard && placed.top)

    // The visible part, from the collapsed island to the whole screen.
    fun top() = lerp(collapsed().y, 0f, state.fraction) + if (slidesAway) closing() else 0f
    // How tall the island is: closing slides it down behind the bottom bar
    // whole, which hides its lower part (the visible part ends at the bar);
    // it doesn't squash it.
    fun islandHeight() = lerp(miniHeight.toFloat(), screenHeight.toFloat(), state.fraction)
    fun visibleHeight() = islandHeight() - if (slidesAway) closing() else 0f
    fun visibleWidth(): Int = lerp(collapsedWidth, screenWidth, state.fraction)
    fun start(): Int = lerp(collapsed().x, 0f, state.fraction).roundToInt()
    // The same left edge on screen, for drawing (which isn't mirrored).
    fun left(): Int = if (ltr) start() else screenWidth - start() - visibleWidth()

    // One fling for both ways in: a drag on the sheet itself, and a fling the
    // full player's scrolling hands over (see sheetNestedScroll). Let go to
    // rest slid away asks to close, as Material's sheets ask to dismiss when
    // let go hidden: on the gesture, not on the state, which the app's own
    // moves change too.
    val settle = AnchoredDraggableDefaults.flingBehavior(drag)
    val fling = remember(drag, settle) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                val left = with(settle) { performFling(initialVelocity) }
                if (drag.anchors.closestAnchor(drag.offset) == PlayerSheetValue.Closed) currentOnClose()
                return left
            }
        }
    }

    val showFull by remember { derivedStateOf { state.fraction > 0f } }
    val showMini by remember { derivedStateOf { state.fraction < 1f } }
    val islandColor = MaterialTheme.colorScheme.secondaryContainer
    val pageColor = MaterialTheme.colorScheme.surface
    val blurs = blur
    val blurStyle = rememberBarBlurStyle(islandColor)

    // The island on screen (left and top in the full-screen content's
    // coordinates, as drawn): inside its margins and gaps, which shrink to
    // nothing as it opens, like its corners.
    fun islandRect(): Rect {
        val f = state.fraction
        val side = with(density) { island.margin.toPx() } * (1f - f)
        val gap = with(density) { island.gap.toPx() } * (1f - f)
        return Rect(
            Offset(left() + side, gap),
            Size(visibleWidth() - 2 * side, (islandHeight() - 2 * gap).coerceAtLeast(0f)),
        )
    }
    fun islandCorner() = with(density) { island.corner.toPx() } * (1f - state.fraction)

    // Moving the card: it follows the finger (between the bars; sideways off
    // the screen too, fading), and when let go glides to the corner of the
    // half it's in, or would be in shortly at the speed it was flung. Over
    // half off a side by then, it slides off that side and asks to close
    // (as ✕ does); kept, it comes back in its corner (see [shown]).
    val scope = rememberCoroutineScope()
    val cardWidth = collapsedWidth.toFloat()
    // How far the card at [x] is off the screen's side, as a share of its width.
    fun offSide(x: Float) = if (cardWidth <= 0f) 0f else (maxOf(pageStart - x, x - cardEnd) / cardWidth).coerceIn(0f, 1f)
    fun settle(at: Offset, velocity: Velocity) {
        val ahead = at + Offset(velocity.x, velocity.y) * FLING_LOOKAHEAD_S
        if (offSide(ahead.x) > 0.5f) {
            val gone = if (ahead.x < pageStart) pageStart - cardWidth else cardEnd + cardWidth
            scope.launch {
                moving.animateTo(
                    Offset(gone - spot(placed).x, moving.value.y),
                    spring(stiffness = Spring.StiffnessMediumLow),
                    Offset(velocity.x, velocity.y),
                )
                // Closed where it rests, out of sight, so it can come back there.
                drag.snapTo(PlayerSheetValue.Closed)
                moving.snapTo(Offset.Zero)
                currentOnClose()
            }
            return
        }
        val target = CardCorner.of(
            top = ahead.y < (cardTop + collapsedTop) / 2f,
            end = ahead.x > (pageStart + cardEnd) / 2f,
        )
        scope.launch {
            // Same frame: the new corner, and still where it was let go.
            placed = target
            moving.snapTo(at - spot(target))
            currentOnCorner(target)
            moving.animateTo(Offset.Zero, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), Offset(velocity.x, velocity.y))
        }
    }
    val moveCard = if (!isCard) Modifier else Modifier.pointerInput(pageStart, cardEnd, cardTop, collapsedTop) {
        val tracker = VelocityTracker()
        var at = Offset.Zero
        // Pointer x runs left to right; ours from the start edge.
        val toStart = if (ltr) 1f else -1f
        detectDragGestures(
            onDragStart = {
                tracker.resetTracking()
                at = collapsed()
            },
            onDrag = { change, amount ->
                change.consume()
                at = Offset(
                    (at.x + amount.x * toStart).coerceIn(pageStart - cardWidth, cardEnd + cardWidth),
                    (at.y + amount.y).coerceIn(cardTop, collapsedTop),
                )
                tracker.addPosition(change.uptimeMillis, at)
                val offset = at - spot(placed)
                scope.launch { moving.snapTo(offset) }
            },
            onDragEnd = { settle(at, tracker.calculateVelocity()) },
            onDragCancel = { settle(at, Velocity.Zero) },
        )
    }

    // The accessibility actions' names (see the mini player's semantics below).
    val closeLabel = stringResource(R.string.player_close)
    val moveTopLeft = stringResource(R.string.mini_player_move_top_left)
    val moveTopRight = stringResource(R.string.mini_player_move_top_right)
    val moveBottomLeft = stringResource(R.string.mini_player_move_bottom_left)
    val moveBottomRight = stringResource(R.string.mini_player_move_bottom_right)

    Box(
        // No fillMaxWidth: the layout below picks the width (the card's, or the screen's).
        modifier
            .offset { IntOffset(start(), top().roundToInt()) }
            .graphicsLayer {
                val closingAlpha = if (slidesAway) 1f else 1f - closing() / miniHeight
                alpha = closingAlpha * (1f - offSide(collapsed().x))
            }
            // Drawn and touchable only within the visible part (see above).
            .clipToBounds()
            .layout { measurable, _ ->
                val visible = visibleHeight().roundToInt().coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(screenWidth, screenHeight))
                // Content stays where it is on screen while the sheet narrows to the card.
                layout(visibleWidth(), visible) { placeable.placeRelative(-start(), 0) }
            }
            // A drag that the full player's own scrolling leaves over (pulling
            // down at its top) moves the sheet, as in Material's bottom sheets.
            .nestedScroll(remember(drag, fling) { sheetNestedScroll(drag, fling) })
            .anchoredDraggable(
                drag,
                Orientation.Vertical,
                // The card isn't swiped; the full player is, in either style.
                enabled = !isCard || drag.settledValue == PlayerSheetValue.Expanded,
                flingBehavior = fling,
            )
            // The background: the island, growing into the full screen.
            .drawBehind {
                val f = state.fraction
                // Drawn on the full-screen content (placed at -left), so in screen
                // coordinates. Where it blurs, the blur (below) is the island's
                // colour; this is only the page's colour coming in as it opens.
                val rect = islandRect()
                val color = if (blurs) pageColor.copy(alpha = f) else lerp(islandColor, pageColor, f)
                drawRoundRect(color, rect.topLeft, rect.size, CornerRadius(islandCorner()))
            },
    ) {
        if (blurs && showMini) {
            // The page behind the island, blurred and tinted; fades out as it opens.
            Box(
                Modifier
                    .layout { measurable, constraints ->
                        val rect = islandRect()
                        val placeable = measurable.measure(
                            Constraints.fixed(rect.width.roundToInt().coerceAtLeast(0), rect.height.roundToInt().coerceAtLeast(0)),
                        )
                        // place, not placeRelative: the rect is in screen coordinates.
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place(rect.left.roundToInt(), rect.top.roundToInt())
                        }
                    }
                    .graphicsLayer {
                        shape = RoundedCornerShape(islandCorner())
                        clip = true
                        alpha = 1f - state.fraction
                    }
                    .hazeBlur(HazeInput.Sources(haze), blurStyle),
            )
        }
        // Always laid out, so its size is known wherever the sheet rests;
        // under the full player, which covers it as it opens. Gone by a third
        // of the way up, so the two never muddle together.
        Box(
            Modifier
                .offset { IntOffset(collapsed().x.roundToInt(), 0) }
                // The bar spans the page; the card is its own width.
                .then(if (isCard) Modifier else Modifier.width(with(density) { pageWidth.toDp() }))
                .padding(horizontal = island.margin, vertical = island.gap)
                .then(moveCard)
                .graphicsLayer { alpha = (1f - state.fraction * 3f).coerceIn(0f, 1f) }
                // Swiping and dragging aren't available to everyone (e.g.
                // TalkBack): the same close and moves, as actions.
                .semantics {
                    customActions = listOf(CustomAccessibilityAction(closeLabel) { currentOnClose(); true }) +
                        if (!isCard) emptyList() else CardCorner.entries.filter { it != placed }.map { c ->
                            val right = c.end == ltr
                            val label = when {
                                c.top -> if (right) moveTopRight else moveTopLeft
                                else -> if (right) moveBottomRight else moveBottomLeft
                            }
                            CustomAccessibilityAction(label) {
                                placed = c
                                currentOnCorner(c)
                                true
                            }
                        }
                },
        ) {
            Box(
                Modifier.onSizeChanged { size ->
                    // With its margins and gaps; nothing (no song) measures as nothing.
                    state.collapsedSize = if (size.height == 0) IntSize.Zero else with(density) {
                        IntSize(size.width + island.margin.roundToPx() * 2, size.height + island.gap.roundToPx() * 2)
                    }
                },
            ) { mini() }
        }
        if (showFull) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = state.fraction }
                    // A sheet over the page: every touch in it is the full
                    // player's, none reaches the mini player laid out under it.
                    .pointerInput(Unit) {},
            ) { full() }
        }
    }
}

/** How far ahead a let-go card's speed is followed, to pick its corner. */
private const val FLING_LOOKAHEAD_S = 0.15f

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

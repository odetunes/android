package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import sh.calvin.reorderable.ReorderableCollectionItemScope

/*
 * Reordering a list's rows: dragged by a handle ([ReorderHandle]), or, for
 * those who can't drag (TalkBack, switch access), moved by actions on the
 * row itself ([reorderActions]). Both make the same moves.
 */

/**
 * The handle a reorderable row is dragged by: full height, but narrower than
 * a button's touch target, so it sits close to the row's ⋯ (it's pressed
 * and dragged, never tapped). Only for dragging: hidden from TalkBack, which
 * would read it as a button that does nothing; the row offers the moves as
 * actions instead.
 */
@Composable
fun ReorderableCollectionItemScope.ReorderHandle(
    modifier: Modifier = Modifier,
    onDragStarted: () -> Unit = {},
    onDragStopped: () -> Unit = {},
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(HANDLE_WIDTH)
            .heightIn(min = HANDLE_MIN_HEIGHT)
            .draggableHandle(onDragStarted = { onDragStarted() }, onDragStopped = onDragStopped)
            .clearAndSetSemantics {},
    ) {
        Icon(painterResource(R.drawable.ic_drag_handle), contentDescription = null)
    }
}

/** The icon (24dp) and 4dp either side. */
private val HANDLE_WIDTH = 32.dp

/** Material's minimum touch target height. */
private val HANDLE_MIN_HEIGHT = 48.dp

/**
 * The moves a drag makes, as actions on the row at [index] of [count] (in
 * TalkBack's actions menu): up and down by one, and to the top and the
 * bottom; each only where it moves the row. [onMove] gets the positions
 * from and to.
 */
@Composable
fun Modifier.reorderActions(index: Int, count: Int, onMove: (from: Int, to: Int) -> Unit): Modifier {
    val actions = reorderActionList(index, count, onMove)
    return semantics { customActions = actions }
}

/**
 * [reorderActions] as a list, for a row with actions of its own besides
 * (a row has one list of actions: set them together).
 */
@Composable
fun reorderActionList(index: Int, count: Int, onMove: (from: Int, to: Int) -> Unit): List<CustomAccessibilityAction> {
    val moveUp = stringResource(R.string.reorder_move_up)
    val moveDown = stringResource(R.string.reorder_move_down)
    val moveToTop = stringResource(R.string.reorder_move_to_top)
    val moveToBottom = stringResource(R.string.reorder_move_to_bottom)
    fun move(label: String, to: Int) = CustomAccessibilityAction(label) { onMove(index, to); true }
    val last = count - 1
    return listOfNotNull(
        move(moveUp, index - 1).takeIf { index > 0 },
        move(moveDown, index + 1).takeIf { index < last },
        move(moveToTop, 0).takeIf { index > 1 },
        move(moveToBottom, last).takeIf { index < last - 1 },
    )
}

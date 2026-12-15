package com.example.audioplay.ui.queue

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.example.audioplay.R
import com.example.audioplay.playback.PlaybackConnection
import com.example.audioplay.playback.QueueItem
import com.example.audioplay.playback.QueueSnapshot
import com.example.audioplay.playback.rememberQueue
import com.example.audioplay.ui.common.Artwork
import com.example.audioplay.ui.common.BarScaffold
import com.example.audioplay.ui.common.BelowTopCover
import com.example.audioplay.ui.common.CenteredListItem
import com.example.audioplay.ui.common.CenteredMessage
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.ReorderHandle
import com.example.audioplay.ui.common.SectionHeading
import com.example.audioplay.ui.common.pageCoverPadding
import com.example.audioplay.ui.common.reorderActionList
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.selection.Pick
import com.example.audioplay.ui.selection.RowSelect
import com.example.audioplay.ui.selection.SelectionTick
import com.example.audioplay.ui.selection.rememberSelectable
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * The queue (see QueueScope): tap to jump, swipe to remove, drag the handle
 * to reorder, Clear to end it. Only the queue: while a list plays without
 * one, it says how to start one.
 *
 * With shuffle on, the list shows the shuffled play order and reordering is
 * off: a drag there would move the song in the original order, not where the
 * user dropped it.
 */
@Composable
fun QueueScreen(connection: PlaybackConnection?, onBack: () -> Unit, onRemoved: (undo: suspend () -> Unit) -> Unit) {
    val queue = activeQueue(connection)
    BarScaffold(
        topBar = { look ->
            DetailTopBar(stringResource(R.string.tab_queue), queue?.let { queueSummary(it) }, onBack, look = look) {
                // The song playing plays on; the list continues after it.
                if (queue != null && connection != null) TextButton(onClick = connection::clearQueue) { Text(stringResource(R.string.action_clear)) }
            }
        },
    ) {
        // Fixed at the top (the shuffle note), so below a see-through bar, as on the Queue page.
        BelowTopCover { QueueList(connection, queue, onRemoved, owner = "queue") }
    }
}

/**
 * The queue as a page in the bottom bar: under the shared top bar, so its
 * count and Clear head the list. They stay put, so they sit below a
 * see-through bar, not under it.
 */
@Composable
fun QueuePage(connection: PlaybackConnection?, onRemoved: (undo: suspend () -> Unit) -> Unit) {
    val queue = activeQueue(connection)
    BelowTopCover {
        Column(Modifier.fillMaxSize()) {
            if (queue != null && connection != null && queue.items.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 16.dp, end = 8.dp),
                ) {
                    SectionHeading(queueSummary(queue), Modifier.weight(1f))
                    TextButton(onClick = connection::clearQueue) { Text(stringResource(R.string.action_clear)) }
                }
            }
            QueueList(connection, queue, onRemoved, owner = "tab:QUEUE")
        }
    }
}

/** The queue while there is one; null without a connection or a queue. */
@Composable
private fun activeQueue(connection: PlaybackConnection?): QueueSnapshot? =
    connection?.takeIf { it.queueActive }?.let { rememberQueue(it.controller) }

@Composable
private fun queueSummary(queue: QueueSnapshot): String {
    val count = LocalResources.current.songCount(queue.items.size)
    return if (queue.shuffled) stringResource(R.string.queue_summary_shuffled, count) else count
}

/**
 * [onRemoved]: a song was removed (swiped away, or TalkBack's Remove);
 * shows it, with Undo putting it back where it was.
 */
@OptIn(UnstableApi::class) // Util.handlePlayButtonAction
@Composable
private fun QueueList(
    connection: PlaybackConnection?,
    queue: QueueSnapshot?,
    onRemoved: (undo: suspend () -> Unit) -> Unit,
    /** Names the list in a selection (see rememberSelectable). */
    owner: String,
    modifier: Modifier = Modifier,
) {
    val picks = remember(queue) { queue?.items?.map { Pick.Queued(it) } }
    val selectable = rememberSelectable(owner, picks)
    if (connection == null) {
        CenteredMessage(stringResource(R.string.queue_connecting), modifier)
        return
    }
    if (queue == null || queue.items.isEmpty()) {
        CenteredMessage(stringResource(R.string.queue_empty), modifier)
        return
    }
    val player = connection.controller

    // A local copy that follows the finger during a drag; the player is told
    // once, when the drag ends. Any change from the player replaces it.
    var items by remember(queue) { mutableStateOf(queue.items) }
    var dragFrom by remember { mutableStateOf<Int?>(null) }
    // The drop handler reads the list as it is at the drop, not as it was
    // when this row was last drawn.
    val latestItems by rememberUpdatedState(items)

    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        items = items.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }
    // Start with the current song in view.
    LaunchedEffect(Unit) {
        val at = queue.items.indexOfFirst { it.index == queue.currentIndex }
        if (at > 0) listState.scrollToItem(at)
    }

    Column(modifier) {
        if (queue.shuffled) {
            Text(
                stringResource(R.string.queue_shuffled_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = pageCoverPadding()) {
            itemsIndexed(items, key = { _, item -> item.key }) { position, item ->
                ReorderableItem(reorderState, key = item.key) {
                    val select = selectable.row(Pick.Queued(item))
                    // While selecting, no dragging (nor swiping, see QueueRow).
                    val reorderable = !queue.shuffled && select.ticked == null
                    // Unshuffled, list position == queue position.
                    val moves = if (reorderable) {
                        reorderActionList(position, items.size) { from, to -> player.moveMediaItem(from, to) }
                    } else {
                        emptyList()
                    }
                    QueueRow(
                        item = item,
                        isCurrent = item.index == queue.currentIndex,
                        onClick = {
                            player.seekToDefaultPosition(item.index)
                            // Also prepares a stopped player (e.g. after ✕ in
                            // the system's media controls); play() alone wouldn't.
                            Util.handlePlayButtonAction(player)
                        },
                        onRemove = {
                            val index = item.index
                            val removed = player.getMediaItemAt(index)
                            // The song playing, removed, gives way to the next;
                            // Undo makes it the one playing again, where it was.
                            val playingFrom = player.currentPosition.takeIf { index == player.currentMediaItemIndex }
                            player.removeMediaItem(index)
                            onRemoved {
                                val at = index.coerceAtMost(player.mediaItemCount)
                                player.addMediaItem(at, removed)
                                if (playingFrom != null) player.seekTo(at, playingFrom)
                            }
                        },
                        moves = moves,
                        select = select,
                        handle = if (reorderable) {
                            {
                                ReorderHandle(
                                    onDragStarted = { dragFrom = item.index },
                                    onDragStopped = {
                                        val from = dragFrom
                                        val to = latestItems.indexOfFirst { it.key == item.key }
                                        dragFrom = null
                                        if (from != null && to >= 0 && from != to) player.moveMediaItem(from, to)
                                    },
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    item: QueueItem,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    moves: List<CustomAccessibilityAction>,
    select: RowSelect,
    handle: (@Composable () -> Unit)? = null,
) {
    // The latest callback, not the one from when this row first appeared:
    // the item's queue position changes as others are moved or removed.
    val remove by rememberUpdatedState(onRemove)
    // Removed by sliding it at least halfway, toward the start only (where
    // Remove shows): a short or sideways brush doesn't take a song away.
    // Not saved (rememberSwipeToDismissBoxState's is): the list keeps saved
    // state by key, and a song put back (Undo) has the key it had, so it would
    // come back slid away, and be removed again.
    val swipe = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold = { distance -> distance / 2 }) }
    // TalkBack (and switch access) can't swipe: Remove is one of the row's actions, with its moves.
    val removeLabel = stringResource(R.string.action_remove)
    val ticked = select.ticked
    val actions = if (ticked != null) emptyList() else moves + CustomAccessibilityAction(removeLabel) { remove(); true }
    SwipeToDismissBox(
        state = swipe,
        enableDismissFromStartToEnd = false,
        // While selecting, a sideways swipe removes nothing.
        enableDismissFromEndToStart = ticked == null,
        // Runs once the row has slid fully off; the player then drops the
        // item and this row leaves the list.
        onDismiss = { remove() },
        backgroundContent = {
            // Only while being slid: at rest the row's rounded edges would let it show through.
            if (swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) { Text(stringResource(R.string.action_remove), color = MaterialTheme.colorScheme.onErrorContainer) }
            }
        },
    ) {
        CenteredListItem(
            modifier = Modifier
                .combinedClickable(
                    onClick = if (ticked != null) select.toggle else onClick,
                    onLongClick = if (ticked != null) select.toggle else select.start,
                    onLongClickLabel = if (ticked != null) null else stringResource(R.string.action_select),
                )
                .semantics {
                    customActions = actions
                    if (ticked != null) selected = ticked
                },
            colors = when {
                ticked == true || (ticked == null && isCurrent) ->
                    ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                else -> ListItemDefaults.colors()
            },
            supportingContent = { OneLine(item.artist ?: stringResource(R.string.unknown_artist)) },
            leadingContent = { Artwork(item.art) },
            // While selecting, the row's tick in place of the drag handle.
            trailingContent = if (ticked != null) { { SelectionTick(ticked) } } else handle,
        ) { OneLine(item.title) }
    }
}

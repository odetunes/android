package com.example.audioplay.ui.queue

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.example.audioplay.R
import com.example.audioplay.playback.PlaybackConnection
import com.example.audioplay.playback.QueueItem
import com.example.audioplay.playback.QueueSnapshot
import com.example.audioplay.playback.rememberQueue
import com.example.audioplay.ui.common.Artwork
import com.example.audioplay.ui.common.BelowTopCover
import com.example.audioplay.ui.common.CenteredMessage
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.ReorderHandle
import com.example.audioplay.ui.common.SectionHeading
import com.example.audioplay.ui.common.pageCoverPadding
import com.example.audioplay.ui.common.reorderActions
import com.example.audioplay.ui.common.songCount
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
fun QueueScreen(connection: PlaybackConnection?, onBack: () -> Unit) {
    val queue = activeQueue(connection)
    Scaffold(
        topBar = {
            DetailTopBar(stringResource(R.string.tab_queue), queue?.let { queueSummary(it) }, onBack) {
                // The song playing plays on; the list continues after it.
                if (queue != null && connection != null) TextButton(onClick = connection::clearQueue) { Text(stringResource(R.string.action_clear)) }
            }
        },
    ) { padding -> QueueList(connection, queue, Modifier.padding(padding)) }
}

/**
 * The queue as a page in the bottom bar: under the shared top bar, so its
 * count and Clear head the list. They stay put, so they sit below a
 * see-through bar, not under it.
 */
@Composable
fun QueuePage(connection: PlaybackConnection?) {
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
            QueueList(connection, queue)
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

@OptIn(UnstableApi::class) // Util.handlePlayButtonAction
@Composable
private fun QueueList(connection: PlaybackConnection?, queue: QueueSnapshot?, modifier: Modifier = Modifier) {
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
                    val reorderable = !queue.shuffled
                    QueueRow(
                        item = item,
                        isCurrent = item.index == queue.currentIndex,
                        onClick = {
                            player.seekToDefaultPosition(item.index)
                            // Also prepares a stopped player (e.g. after ✕ in
                            // the system's media controls); play() alone wouldn't.
                            Util.handlePlayButtonAction(player)
                        },
                        onRemove = { player.removeMediaItem(item.index) },
                        // Unshuffled, list position == queue position.
                        modifier = if (reorderable) {
                            Modifier.reorderActions(position, items.size) { from, to -> player.moveMediaItem(from, to) }
                        } else {
                            Modifier
                        },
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
    modifier: Modifier = Modifier,
    handle: (@Composable () -> Unit)? = null,
) {
    // The latest callback, not the one from when this row first appeared:
    // the item's queue position changes as others are moved or removed.
    val remove by rememberUpdatedState(onRemove)
    val swipe = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = swipe,
        // Runs once the row has slid fully off; the player then drops the
        // item and this row leaves the list.
        onDismiss = { remove() },
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) { Text(stringResource(R.string.action_remove), color = MaterialTheme.colorScheme.onErrorContainer) }
        },
    ) {
        ListItem(
            onClick = onClick,
            modifier = modifier,
            colors = if (isCurrent) {
                ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            } else {
                ListItemDefaults.colors()
            },
            supportingContent = { OneLine(item.artist ?: stringResource(R.string.unknown_artist)) },
            leadingContent = { Artwork(item.art) },
            trailingContent = handle,
        ) { OneLine(item.title) }
    }
}

package com.example.audioplay.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Player
import com.example.audioplay.data.SongArt

data class QueueItem(
    /** Stable across moves, for list keys: the song key plus which copy of it this is. */
    val key: String,
    /** The song's own key (see Song.key). */
    val songKey: String,
    /** Position in the player's queue (what move/remove/seek take). */
    val index: Int,
    val title: String,
    val artist: String?,
    val art: SongArt?,
)

data class QueueSnapshot(
    /** In the order they will play: the shuffled order when shuffle is on. */
    val items: List<QueueItem>,
    val currentIndex: Int,
    val shuffled: Boolean,
)

/** The player's queue as Compose state, updated when it changes. */
@Composable
fun rememberQueue(player: Player): QueueSnapshot {
    var snapshot by remember(player) { mutableStateOf(player.queueSnapshot()) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    )
                ) {
                    snapshot = player.queueSnapshot()
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return snapshot
}

private fun Player.queueSnapshot(): QueueSnapshot {
    val timeline = currentTimeline
    val count = timeline.windowCount
    val shuffled = shuffleModeEnabled

    // Keys in queue order, so a song queued twice gets "#1" and "#2".
    val seen = HashMap<String, Int>()
    val keys = Array(count) { i ->
        val id = getMediaItemAt(i).mediaId
        val n = (seen[id] ?: 0) + 1
        seen[id] = n
        "$id#$n"
    }

    // Walk the timeline in play order (it knows the shuffle order).
    val order = ArrayList<Int>(count)
    if (count > 0) {
        var i = timeline.getFirstWindowIndex(shuffled)
        while (i != C.INDEX_UNSET) {
            order += i
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, shuffled)
        }
    }

    return QueueSnapshot(
        items = order.map { i ->
            val item = getMediaItemAt(i)
            val uri = item.requestMetadata.mediaUri
            QueueItem(
                key = keys[i],
                songKey = item.mediaId,
                index = i,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString(),
                art = if (item.mediaId.isNotEmpty() && uri != null) SongArt(item.mediaId, uri) else null,
            )
        },
        currentIndex = currentMediaItemIndex,
        shuffled = shuffled,
    )
}

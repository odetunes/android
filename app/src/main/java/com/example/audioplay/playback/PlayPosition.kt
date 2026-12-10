package com.example.audioplay.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Player

/**
 * Where the song playing is in the player's playlist (the list it's played
 * from, or the queue: see QueueScope): song [number] of [count], counted in
 * play order, so with shuffle on it's the order the songs come in.
 */
data class PlayPosition(val number: Int, val count: Int)

/** The player's [PlayPosition] as Compose state; null with no player, or nothing loaded. */
@Composable
fun rememberPlayPosition(player: Player?): PlayPosition? {
    var position by remember(player) { mutableStateOf(player?.playPosition()) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_TIMELINE_CHANGED, // songs added, removed, moved; the queue started or ended
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    )
                ) {
                    position = player.playPosition()
                }
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    return position
}

private fun Player.playPosition(): PlayPosition? {
    val timeline = currentTimeline
    if (timeline.isEmpty) return null
    val shuffle = shuffleModeEnabled
    val number = playOrderNumber(
        first = timeline.getFirstWindowIndex(shuffle),
        next = { timeline.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, shuffle) },
        current = currentMediaItemIndex,
    ) ?: return null
    return PlayPosition(number, timeline.windowCount)
}

/**
 * The place (from 1) of [current] in a play order that starts at [first] and
 * goes on by [next] until [C.INDEX_UNSET]; null if it isn't in it.
 */
internal fun playOrderNumber(first: Int, next: (Int) -> Int, current: Int): Int? {
    var index = first
    var number = 1
    while (index != C.INDEX_UNSET) {
        if (index == current) return number
        index = next(index)
        number++
    }
    return null
}

package com.example.audioplay.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.example.audioplay.data.SongArt

/** What is loaded in the player right now, in the shape the UI needs. */
data class NowPlaying(
    /** The song's key (our stable id), e.g. to mark it a favourite. */
    val key: String,
    val title: String,
    val artist: String?,
    /** Null when the item didn't come from MediaStore (no artwork to load). */
    val art: SongArt?,
)

/**
 * The player's current item as Compose state. Updates when the track changes
 * or its metadata arrives (ExoPlayer fills in tags once the file is read).
 */
@Composable
fun rememberNowPlaying(player: Player): NowPlaying? {
    var nowPlaying by remember(player) { mutableStateOf(player.currentMediaItem?.toNowPlaying()) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_MEDIA_METADATA_CHANGED,
                        Player.EVENT_TIMELINE_CHANGED, // queue cleared or replaced
                    )
                ) {
                    nowPlaying = player.currentMediaItem?.toNowPlaying()
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return nowPlaying
}

/** Whether the player is sounding now (playing, not paused, buffering or interrupted), as Compose state. */
@Composable
fun rememberIsPlaying(player: Player): Boolean {
    var playing by remember(player) { mutableStateOf(player.isPlaying) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return playing
}

internal fun MediaItem.toNowPlaying(): NowPlaying {
    val uri = requestMetadata.mediaUri
    return NowPlaying(
        key = mediaId,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString(),
        art = if (mediaId.isNotEmpty() && uri != null) SongArt(mediaId, uri) else null,
    )
}

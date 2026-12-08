package com.example.audioplay.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import com.example.audioplay.data.Song
import kotlin.random.Random

/*
 * What the song options do to the queue. Plain functions on Player, so the
 * same rules apply wherever they're called from (our controller here; the
 * service's own player would work the same way).
 *
 * With shuffle on, QueueShuffleOrder keeps these meaning what they say.
 */

/** Replaces the queue with [songs] and plays from [index]. */
fun Player.playNow(songs: List<Song>, index: Int = 0) {
    setMediaItems(songs.map { it.toMediaItem() }, index, C.TIME_UNSET)
    prepare()
    play()
}

/**
 * A list's Play all / Shuffle: replaces the queue with all of [songs].
 * Play all plays them in order from the first (shuffle off); Shuffle turns
 * shuffle on and starts from a random one (QueueShuffleOrder plays the start
 * song first, then the rest in shuffled order).
 */
fun Player.playAll(songs: List<Song>, shuffle: Boolean) {
    if (songs.isEmpty()) return
    shuffleModeEnabled = shuffle
    playNow(songs, if (shuffle) Random.nextInt(songs.size) else 0)
}

/** Inserts [songs] right after the current song. An empty queue just starts playing them. */
fun Player.playNext(songs: List<Song>) {
    if (mediaItemCount == 0) return playNow(songs)
    addMediaItems(currentMediaItemIndex + 1, songs.map { it.toMediaItem() })
}

/** Adds [songs] at the end of the queue. An empty queue just starts playing them. */
fun Player.addToQueue(songs: List<Song>) {
    if (mediaItemCount == 0) return playNow(songs)
    addMediaItems(songs.map { it.toMediaItem() })
}

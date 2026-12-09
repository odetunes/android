package com.example.audioplay.playback

import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.session.MediaController
import com.example.audioplay.data.Song
import kotlin.random.Random

/*
 * Starting a list: plain functions on our controller. Loading a list
 * throws away any queue (the service sees it in onSetMediaItems). The queue's
 * own actions (Play next, Add to queue, Clear) are commands to the service,
 * which owns the queue: see PlaybackConnection.
 */

/**
 * Plays the list [songs] from [index] (a new scope: any queue is thrown away).
 * [source]: where the list is in the app (see PlaySource), null if nowhere;
 * sent first, so the service has it when the list arrives (a controller's
 * commands reach the session in order).
 */
fun MediaController.playNow(songs: List<Song>, index: Int = 0, source: String? = null) {
    sendCustomCommand(SourceProtocol.SET, Bundle().apply { putString(SourceProtocol.ARG_SOURCE, source) })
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
fun MediaController.playAll(songs: List<Song>, shuffle: Boolean, source: String? = null) {
    if (songs.isEmpty()) return
    shuffleModeEnabled = shuffle
    playNow(songs, if (shuffle) Random.nextInt(songs.size) else 0, source)
}

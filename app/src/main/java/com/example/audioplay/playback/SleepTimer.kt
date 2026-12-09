package com.example.audioplay.playback

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The sleep timer, running inside the playback service.
 *
 * - After N minutes: fades the volume out over a few seconds, then pauses
 *   (an abrupt stop can wake someone who just fell asleep).
 * - End of song: uses ExoPlayer's pause-at-end-of-item, which stops exactly at
 *   the end without the next song starting for a moment.
 *
 * pauseAtEndOfMediaItems is marked @UnstableApi (its shape may change in a
 * later Media3 release), so this class opts in to it.
 */
@OptIn(UnstableApi::class)
class SleepTimer(
    private val scope: CoroutineScope,
    /** The active player (it changes with each crossfade). */
    private val activePlayer: () -> ExoPlayer,
    /**
     * Sets the volume of every player, not only the active one: a crossfade
     * during the fade out must start the next song as quiet, and none may be
     * left quiet after it.
     */
    private val setVolume: (Float) -> Unit,
    private val onStateChanged: (SleepState) -> Unit,
) {
    var state: SleepState = SleepState.Off
        private set

    private var job: Job? = null
    private val player: ExoPlayer get() = activePlayer()

    fun startMinutes(minutes: Int) {
        cancel()
        val ms = minutes * 60_000L
        set(SleepState.At(System.currentTimeMillis() + ms))
        job = scope.launch {
            delay(ms)
            fadeOutAndPause()
            set(SleepState.Off)
        }
    }

    fun startEndOfSong() {
        cancel()
        player.pauseAtEndOfMediaItems = true
        set(SleepState.EndOfSong)
    }

    fun cancel() {
        job?.cancel()
        job = null
        player.pauseAtEndOfMediaItems = false
        setVolume(1f) // in case it was cancelled mid-fade
        set(SleepState.Off)
    }

    /** From the player listener: the end-of-song pause happened. */
    fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (state == SleepState.EndOfSong && !playWhenReady &&
            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
        ) {
            player.pauseAtEndOfMediaItems = false
            set(SleepState.Off)
        }
    }

    private suspend fun fadeOutAndPause() {
        for (step in FADE_STEPS downTo 1) {
            setVolume(step.toFloat() / FADE_STEPS)
            delay(FADE_MS / FADE_STEPS)
        }
        player.pause()
        setVolume(1f) // ready for the next time the user presses play
    }

    private fun set(newState: SleepState) {
        if (newState == state) return
        state = newState
        onStateChanged(newState)
    }

    private companion object {
        const val FADE_MS = 5_000L
        const val FADE_STEPS = 25
    }
}

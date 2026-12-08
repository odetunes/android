package com.example.audioplay.playback

/**
 * Decides when a song counts as "played" for Recent and Top N.
 *
 * Rule (the one scrobbling services use): a play counts once the song has
 * actually been heard for half its length or 4 minutes, whichever is first.
 * Skipping through a song doesn't count; seeking doesn't add listening time;
 * repeating a song counts again.
 *
 * Pure: the caller feeds it events and a clock, so it is unit-tested directly.
 */
class PlayCounter(
    private val now: () -> Long,
    private val onCounted: (songKey: String) -> Unit,
) {
    private var songKey: String? = null
    private var durationMs = 0L
    private var heardMs = 0L
    private var playingSince: Long? = null
    private var counted = false

    /** A new song started, or the same one restarted (repeat). */
    fun onItemStarted(songKey: String?, durationMs: Long, isPlaying: Boolean) {
        check() // the previous item may have crossed the threshold just now
        this.songKey = songKey
        this.durationMs = durationMs
        heardMs = 0
        counted = false
        playingSince = if (isPlaying) now() else null
    }

    /** The duration is often unknown when an item starts and arrives later. */
    fun onDurationKnown(durationMs: Long) {
        this.durationMs = durationMs
        check()
    }

    fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            if (playingSince == null) playingSince = now()
        } else {
            check()
            playingSince = null
        }
    }

    /** Called periodically while playing, and when the service stops. */
    fun check() {
        // Always bank the time heard, even before the duration is known, so a
        // pause in that window doesn't lose it.
        playingSince?.let { since ->
            val t = now()
            heardMs += t - since
            playingSince = t
        }
        val key = songKey ?: return
        if (counted || durationMs <= 0) return
        if (heardMs >= minOf(durationMs / 2, FOUR_MINUTES_MS)) {
            counted = true
            onCounted(key)
        }
    }

    private companion object {
        const val FOUR_MINUTES_MS = 4 * 60 * 1000L
    }
}

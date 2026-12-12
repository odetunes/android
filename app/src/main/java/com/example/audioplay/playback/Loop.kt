package com.example.audioplay.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand

/**
 * A-B repeat: the part of the song [songKey] from [startMs] (A) to [endMs]
 * (B) plays over and over. [endMs] null: only A is set so far (the player's
 * A-B button was pressed once), and the song plays on as usual.
 *
 * The service owns it (it keeps looping with the app closed and the screen
 * off): the UI sends it with [LoopProtocol] and reads it back from the
 * session's extras. It belongs to one song: playing another ends it.
 */
data class Loop(val songKey: String, val startMs: Long, val endMs: Long?) {

    /** Both ends set: the part repeats. */
    val isOn: Boolean get() = endMs != null

    /**
     * This loop as the player can play it: A before B (whichever order they
     * were marked in), within the song ([durationMs], null if not yet known),
     * and B ending a moment before the song does, so the song never ends
     * (which would move on to the next one) before B is reached. Null if
     * the part is shorter than [MIN_LENGTH_MS]: marked by accident.
     */
    fun normalized(durationMs: Long?): Loop? {
        val end = endMs ?: return copy(startMs = startMs.coerceAtLeast(0))
        var a = minOf(startMs, end).coerceAtLeast(0)
        var b = maxOf(startMs, end)
        if (durationMs != null && durationMs > 0) {
            b = b.coerceAtMost(durationMs - END_MARGIN_MS)
            a = a.coerceAtMost(b)
        }
        return if (b - a < MIN_LENGTH_MS) null else Loop(songKey, a, b)
    }

    /** Whether playback at [positionMs] is inside the part (a little before A counts: seeks land near, not on, it). */
    fun contains(positionMs: Long): Boolean {
        val end = endMs ?: return true
        return positionMs >= startMs - SLACK_MS && positionMs < end
    }

    companion object {
        /** The shortest part that can repeat; anything shorter was marked by accident. */
        const val MIN_LENGTH_MS = 500L

        /** How long before the song's end B is at the latest (see [normalized]). */
        const val END_MARGIN_MS = 200L

        /** How far before A a position still counts as in the part (see [contains]). */
        const val SLACK_MS = 250L
    }
}

/** The A-B repeat's commands (see [Loop]), and its state in the session's extras. */
internal object LoopProtocol {
    /** Sets the loop (or only its A); for a song not playing yet, it waits for that song to start. */
    val SET = SessionCommand("com.example.audioplay.LOOP_SET", Bundle.EMPTY)
    val CLEAR = SessionCommand("com.example.audioplay.LOOP_CLEAR", Bundle.EMPTY)
    val commands = listOf(SET, CLEAR)

    private const val SONG = "loop.song"
    private const val START = "loop.startMs"
    private const val END = "loop.endMs"

    fun args(loop: Loop): Bundle = Bundle().also { put(it, loop) }

    fun fromArgs(args: Bundle): Loop? = from(args)

    /** Puts [loop] into [extras]; nothing when null (no loop). */
    fun put(extras: Bundle, loop: Loop?) {
        loop ?: return
        extras.putString(SONG, loop.songKey)
        extras.putLong(START, loop.startMs)
        loop.endMs?.let { extras.putLong(END, it) }
    }

    fun from(extras: Bundle): Loop? {
        val song = extras.getString(SONG) ?: return null
        return Loop(song, extras.getLong(START), if (extras.containsKey(END)) extras.getLong(END) else null)
    }
}

package com.example.audioplay.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand

/**
 * The sleep timer as the UI sees it. The timer itself runs in the playback
 * service (it must keep counting with the app closed); the UI sends commands
 * and reads this state from the session's extras.
 */
sealed interface SleepState {
    data object Off : SleepState
    /** Fades out and pauses at [endsAtMs] (wall-clock time). */
    data class At(val endsAtMs: Long) : SleepState
    /** Pauses when the current song finishes. */
    data object EndOfSong : SleepState
}

/**
 * Our own media-session commands. A session has standard commands (play,
 * seek, ...); anything app-specific travels as a custom command: a name plus
 * a Bundle of arguments. State comes back the same way, in the session's extras.
 */
internal object SleepProtocol {
    val SET = SessionCommand("com.example.audioplay.SLEEP_SET", Bundle.EMPTY)
    val CANCEL = SessionCommand("com.example.audioplay.SLEEP_CANCEL", Bundle.EMPTY)

    const val ARG_MINUTES = "minutes"
    const val ARG_END_OF_SONG = "endOfSong"

    private const val EXTRA_ENDS_AT = "sleep.endsAtMs"
    private const val EXTRA_END_OF_SONG = "sleep.endOfSong"

    fun toExtras(state: SleepState): Bundle = when (state) {
        SleepState.Off -> Bundle.EMPTY
        is SleepState.At -> Bundle().apply { putLong(EXTRA_ENDS_AT, state.endsAtMs) }
        SleepState.EndOfSong -> Bundle().apply { putBoolean(EXTRA_END_OF_SONG, true) }
    }

    fun fromExtras(extras: Bundle): SleepState = when {
        extras.getBoolean(EXTRA_END_OF_SONG) -> SleepState.EndOfSong
        extras.containsKey(EXTRA_ENDS_AT) -> SleepState.At(extras.getLong(EXTRA_ENDS_AT))
        else -> SleepState.Off
    }
}

package com.example.audioplay.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand

/**
 * Where the list playing was started from: a list in the app (an album, a
 * playlist...), so the player can lead back to it. The UI sends it just
 * before loading the list (see playNow); the service sets it itself only
 * when it starts the library (PlaybackService.playLibrary). The service
 * keeps it with the list, saves it, and publishes it in the session's
 * extras; only the UI reads it (see PlaySource).
 */
internal object SourceProtocol {
    val SET = SessionCommand("com.example.audioplay.SOURCE_SET", Bundle.EMPTY)

    const val ARG_SOURCE = "source"

    private const val EXTRA_SOURCE = "playing.source"

    fun put(extras: Bundle, source: String?) = extras.putString(EXTRA_SOURCE, source)

    fun from(extras: Bundle): String? = extras.getString(EXTRA_SOURCE)
}

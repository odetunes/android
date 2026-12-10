package com.example.audioplay.playback

import android.os.Bundle

/**
 * Whether the service is still loading the saved playback at start-up, in
 * the session's extras. Until it's loaded the player is empty, which is not
 * the same as empty because the song was closed: the UI keeps the player as
 * it was meanwhile (coming back to the app restarts a service that stopped
 * in the background).
 */
internal object RestoreProtocol {
    private const val EXTRA_RESTORING = "playback.restoring"

    fun putRestoring(extras: Bundle, restoring: Boolean) = extras.putBoolean(EXTRA_RESTORING, restoring)

    fun isRestoring(extras: Bundle): Boolean = extras.getBoolean(EXTRA_RESTORING)
}

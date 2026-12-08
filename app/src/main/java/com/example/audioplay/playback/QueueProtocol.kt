package com.example.audioplay.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand

/**
 * The queue's own command, from our UI to the service (which owns the queue,
 * see QueueScope): Clear. Play next and Add to queue are Media3's standard
 * "add songs" (see ScopedPlayer); whether a queue is active comes back in the
 * session's extras.
 */
internal object QueueProtocol {
    val CLEAR = SessionCommand("com.example.audioplay.QUEUE_CLEAR", Bundle.EMPTY)

    val commands = listOf(CLEAR)

    private const val EXTRA_ACTIVE = "queue.active"

    fun putActive(extras: Bundle, active: Boolean) = extras.putBoolean(EXTRA_ACTIVE, active)

    fun isActive(extras: Bundle): Boolean = extras.getBoolean(EXTRA_ACTIVE)
}

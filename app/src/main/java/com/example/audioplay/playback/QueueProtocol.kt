package com.example.audioplay.playback

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.session.SessionCommand

/**
 * The queue's own commands, from our UI to the service (which owns the
 * queue, see QueueScope): Clear, Close (the player, queue and all), and
 * Undo of a Play next or Add to queue.
 * Play next and Add to queue are Media3's standard "add songs" (see
 * ScopedPlayer), their songs marked with the add's id ([inAdd]) so Undo
 * finds exactly them; whether a queue is active comes back in the
 * session's extras.
 */
internal object QueueProtocol {
    val CLEAR = SessionCommand("com.example.audioplay.QUEUE_CLEAR", Bundle.EMPTY)

    /**
     * The app's ✕ (mini player, or swiping it down): stops and empties the
     * player, queue and all. The system's ✕ (MediaButtons.CLOSE) does the
     * same but keeps what was playing for next time (PlaybackService.stop).
     */
    val CLOSE_PLAYER = SessionCommand("com.example.audioplay.CLOSE_PLAYER", Bundle.EMPTY)

    /** Takes back the add whose id is in the arguments (see [undoArgs]). */
    val UNDO_ADD = SessionCommand("com.example.audioplay.QUEUE_UNDO_ADD", Bundle.EMPTY)

    val commands = listOf(CLEAR, CLOSE_PLAYER, UNDO_ADD)

    private const val EXTRA_ACTIVE = "queue.active"
    private const val ARG_ADD = "add"
    private const val EXTRA_ADD = "queue.add"

    fun undoArgs(addId: String) = Bundle().apply { putString(ARG_ADD, addId) }

    fun addId(args: Bundle): String? = args.getString(ARG_ADD)

    /** This song as part of the add [id]: it keeps the mark wherever it moves in the queue. */
    fun MediaItem.inAdd(id: String): MediaItem {
        val extras = Bundle(requestMetadata.extras ?: Bundle.EMPTY).apply { putString(EXTRA_ADD, id) }
        return buildUpon().setRequestMetadata(requestMetadata.buildUpon().setExtras(extras).build()).build()
    }

    /** The add this song came in with, if it came in with one from our UI. */
    val MediaItem.addId: String? get() = requestMetadata.extras?.getString(EXTRA_ADD)

    fun putActive(extras: Bundle, active: Boolean) = extras.putBoolean(EXTRA_ACTIVE, active)

    fun isActive(extras: Bundle): Boolean = extras.getBoolean(EXTRA_ACTIVE)
}

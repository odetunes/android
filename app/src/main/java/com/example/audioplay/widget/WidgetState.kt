package com.example.audioplay.widget

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** What the widget shows: the current song and whether it's playing. */
data class WidgetSong(
    val key: String,
    val title: String,
    val artist: String?,
    /** The song's content:// uri, for its cover art. */
    val uri: Uri?,
    val playing: Boolean,
)

/**
 * The widget's data, written by the playback service and read when the
 * widget is drawn. Kept in a small file because the widget may be redrawn
 * (after a reboot, a launcher restart) while the service isn't running.
 *
 * Changes run one at a time, in the order they were asked for, off the main
 * thread: a later change can never be overwritten by an earlier one.
 */
object WidgetState {

    private const val FILE = "widget"

    private val changes = Dispatchers.Default.limitedParallelism(1)

    /** Shows [song] (null: nothing loaded), redrawing the widget if that changed anything. */
    fun show(context: Context, song: WidgetSong?, scope: CoroutineScope) {
        val app = context.applicationContext
        scope.launch(changes) { if (write(app, song)) PlayerWidget().updateAll(app) }
    }

    /**
     * Shows the current song as not playing. For when the player is gone:
     * the service stopping, or a new process starting, where a saved
     * "playing" is left over from a process that was killed without notice.
     */
    fun showStopped(context: Context, scope: CoroutineScope) {
        val app = context.applicationContext
        scope.launch(changes) {
            val song = read(app) ?: return@launch
            if (write(app, song.copy(playing = false))) PlayerWidget().updateAll(app)
        }
    }

    fun read(context: Context): WidgetSong? {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val key = prefs.getString("key", null) ?: return null
        return WidgetSong(
            key = key,
            title = prefs.getString("title", null).orEmpty(),
            artist = prefs.getString("artist", null),
            uri = prefs.getString("uri", null)?.toUri(),
            playing = prefs.getBoolean("playing", false),
        )
    }

    /** @return true if anything changed (so the widget needs redrawing). */
    private fun write(context: Context, song: WidgetSong?): Boolean {
        if (song == read(context)) return false
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit {
            if (song == null) {
                clear()
            } else {
                putString("key", song.key)
                putString("title", song.title)
                putString("artist", song.artist)
                putString("uri", song.uri?.toString())
                putBoolean("playing", song.playing)
            }
        }
        return true
    }
}

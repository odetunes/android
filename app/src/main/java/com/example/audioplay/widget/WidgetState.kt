package com.example.audioplay.widget

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri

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
 */
object WidgetState {

    private const val FILE = "widget"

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
    fun write(context: Context, song: WidgetSong?): Boolean {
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

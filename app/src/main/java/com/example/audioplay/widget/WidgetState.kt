package com.example.audioplay.widget

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.glance.appwidget.updateAll
import androidx.media3.common.C
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** What the widget shows: the current song, whether it's playing, its time, and the shuffle and repeat buttons. */
data class WidgetSong(
    val key: String,
    val title: String,
    val artist: String?,
    /** The song's content:// uri, for its cover art. */
    val uri: Uri?,
    val playing: Boolean,
    val shuffle: Boolean,
    /** A Player.REPEAT_MODE_* value. */
    val repeatMode: Int,
    val time: WidgetTime,
)

/**
 * Where the song is, for the widget's live playback. Read only at changes
 * (play, pause, a seek, a new song, a new speed): from then on it moves by
 * itself ([positionAt]).
 */
data class WidgetTime(
    /** How far into the song, in ms, at [readAt]. */
    val position: Long,
    /** SystemClock.elapsedRealtime() when [position] was read; 0 when it isn't moving (unused then). */
    val readAt: Long,
    /** The song's length in ms; C.TIME_UNSET while unknown. */
    val duration: Long,
    /** How fast [position] moves: the playback speed while playing, 0 otherwise. */
    val speed: Float,
) {
    /** At normal speed: one second a second, as a Chronometer counts by itself. */
    val counting get() = speed == 1f

    /** How far into the song at [now] (SystemClock.elapsedRealtime()). */
    fun positionAt(now: Long): Long {
        // Not moving; or the phone restarted since it was read (the clock
        // started again): how far it got is unknown, so it stays where it was read.
        if (speed == 0f || now < readAt) return position
        val reached = position + ((now - readAt) * speed).toLong()
        return if (duration == C.TIME_UNSET) reached else reached.coerceAtMost(duration)
    }

    /** The same time, no longer moving: stopped where it had got to. */
    fun stopped() = if (speed == 0f) this else WidgetTime(positionAt(SystemClock.elapsedRealtime()), 0, duration, 0f)
}

/**
 * The widget's data, written by the playback service and watched while the
 * widget is drawn ([updates]). Kept in a small file because the widget may
 * be redrawn (after a reboot, a launcher restart) while the service isn't
 * running.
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
            if (write(app, song.copy(playing = false, time = song.time.stopped()))) PlayerWidget().updateAll(app)
        }
    }

    /**
     * The data now and after every change. Glance keeps drawing a widget for
     * a while after a button press, from what it was given then; watching
     * this keeps that drawing current (the redraw [show] asks for only
     * reaches a widget Glance isn't drawing).
     */
    fun updates(context: Context): Flow<WidgetSong?> = callbackFlow {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        // Called once per changed key; read() sees the whole change, and
        // distinctUntilChanged drops the repeats.
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(read(context)) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(read(context))
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun read(context: Context): WidgetSong? {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val key = prefs.getString("key", null) ?: return null
        return WidgetSong(
            key = key,
            title = prefs.getString("title", null).orEmpty(),
            artist = prefs.getString("artist", null),
            uri = prefs.getString("uri", null)?.toUri(),
            playing = prefs.getBoolean("playing", false),
            shuffle = prefs.getBoolean("shuffle", false),
            repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_OFF),
            time = WidgetTime(
                position = prefs.getLong("position", 0),
                readAt = prefs.getLong("position_read_at", 0),
                duration = prefs.getLong("duration", C.TIME_UNSET),
                speed = prefs.getFloat("speed", 0f),
            ),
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
                putBoolean("shuffle", song.shuffle)
                putInt("repeat", song.repeatMode)
                putLong("position", song.time.position)
                putLong("position_read_at", song.time.readAt)
                putLong("duration", song.time.duration)
                putFloat("speed", song.time.speed)
            }
        }
        return true
    }
}

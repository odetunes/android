package com.example.audioplay.data

import android.util.Log
import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.PlaybackStateEntity
import com.example.audioplay.playback.ListContext
import com.example.audioplay.playback.Loop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the player had loaded when it was last saved. */
data class SavedPlayback(
    val songs: List<Song>,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeatMode: Int,
    /** The list behind the queue, if one was active (then [songs] is the queue). */
    val list: ListContext<Song>? = null,
    /** Where the list was started from (see PlaybackService.source). */
    val source: String? = null,
    /** The current song's A-B repeat; null = none (or that song is gone). */
    val loop: Loop? = null,
)

/** Playback speed and pitch (each 1 = normal), as saved. */
data class SavedSpeed(val speed: Float, val pitch: Float)

/**
 * Persists the play queue and position, and records counted plays.
 *
 * Saves are written one at a time, in the order they were made, in [scope]
 * (one that outlives the service, so the last save as it stops completes):
 * written side by side, an older position could land after a newer one.
 */
class PlaybackStore(db: AppDatabase, scope: CoroutineScope) {

    private val queue = db.queue()
    private val history = db.history()

    private val saves = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (save in saves) {
                // One failed write (a full disk) mustn't stop the ones after it.
                try {
                    save()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Couldn't save playback", e)
                }
            }
        }
    }

    /** [listKeys]: the list behind the queue; empty when there's no queue. */
    fun saveQueue(songKeys: List<String>, listKeys: List<String>, state: PlaybackStateEntity) {
        saves.trySend { queue.save(songKeys, listKeys, state) }
    }

    fun saveState(state: PlaybackStateEntity) {
        saves.trySend { queue.saveState(state) }
    }

    /**
     * The saved playback speed and pitch, or null if nothing was ever saved.
     * Apart from [load]: they stay even when no songs were saved (player closed).
     */
    suspend fun loadSpeed(): SavedSpeed? = queue.loadState()?.let { SavedSpeed(it.speed, it.pitch) }

    /**
     * The saved queue, without songs whose file is gone. If the saved current
     * song is gone, playback resumes at the next one that still exists, from
     * its start. The list behind an active queue loses its gone songs too,
     * still continuing after the same song (see ListContext.filter).
     */
    suspend fun load(): SavedPlayback? {
        val saved = queue.loadSaved() ?: return null
        val (state, rows, listRows) = saved
        if (rows.isEmpty()) return null
        // Mapping a long queue's rows is too much for the main thread.
        return withContext(Dispatchers.Default) {
            val index = rows.indexOfFirst { it.idx >= state.currentIndex }.takeIf { it >= 0 } ?: 0
            val sameSong = rows[index].idx == state.currentIndex
            SavedPlayback(
                songs = rows.map { it.song.toSong() },
                index = index,
                positionMs = if (sameSong) state.positionMs else 0,
                shuffle = state.shuffle,
                repeatMode = state.repeatMode,
                list = state.queueAnchor?.let { anchor ->
                    ListContext(listRows.map { it.song.toSong() }, ListContext.remapAnchor(listRows.map { it.idx }, anchor))
                },
                source = state.source,
                loop = state.loopStartMs?.takeIf { sameSong }?.let { Loop(rows[index].song.key, it, state.loopEndMs) },
            )
        }
    }

    suspend fun recordPlay(songKey: String) = history.recordPlay(songKey, System.currentTimeMillis())

    private companion object {
        const val TAG = "PlaybackStore"
    }
}

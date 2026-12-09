package com.example.audioplay.data

import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.PlayEntity
import com.example.audioplay.data.db.PlaybackStateEntity
import com.example.audioplay.playback.ListContext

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
)

/** Persists the play queue and position, and records counted plays. */
class PlaybackStore(db: AppDatabase) {

    private val queue = db.queue()
    private val history = db.history()

    /** [listKeys]: the list behind the queue; empty when there's no queue. */
    suspend fun saveQueue(songKeys: List<String>, listKeys: List<String>, state: PlaybackStateEntity) =
        queue.save(songKeys, listKeys, state)

    suspend fun saveState(state: PlaybackStateEntity) = queue.saveState(state)

    /**
     * The saved playback speed, or null if nothing was ever saved. Apart from
     * [load]: the speed stays even when no songs were saved (player closed).
     */
    suspend fun loadSpeed(): Float? = queue.loadState()?.speed

    /**
     * The saved queue, without songs whose file is gone. If the saved current
     * song is gone, playback resumes at the next one that still exists, from
     * its start. The list behind an active queue loses its gone songs too,
     * still continuing after the same song (see ListContext.filter).
     */
    suspend fun load(): SavedPlayback? {
        val state = queue.loadState() ?: return null
        val rows = queue.loadQueue()
        if (rows.isEmpty()) return null
        val index = rows.indexOfFirst { it.idx >= state.currentIndex }.takeIf { it >= 0 } ?: 0
        return SavedPlayback(
            songs = rows.map { it.song.toSong() },
            index = index,
            positionMs = if (rows[index].idx == state.currentIndex) state.positionMs else 0,
            shuffle = state.shuffle,
            repeatMode = state.repeatMode,
            list = state.queueAnchor?.let { anchor ->
                val listRows = queue.loadList()
                ListContext(listRows.map { it.song.toSong() }, ListContext.remapAnchor(listRows.map { it.idx }, anchor))
            },
            source = state.source,
        )
    }

    suspend fun recordPlay(songKey: String) =
        history.insert(PlayEntity(songKey = songKey, playedAtMs = System.currentTimeMillis()))
}

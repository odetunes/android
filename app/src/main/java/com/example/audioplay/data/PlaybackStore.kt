package com.example.audioplay.data

import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.PlayEntity
import com.example.audioplay.data.db.PlaybackStateEntity

/** What the player had loaded when it was last saved. */
data class SavedPlayback(
    val songs: List<Song>,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeatMode: Int,
)

/** Persists the play queue and position, and records counted plays. */
class PlaybackStore(db: AppDatabase) {

    private val queue = db.queue()
    private val history = db.history()

    suspend fun saveQueue(songKeys: List<String>, state: PlaybackStateEntity) = queue.save(songKeys, state)

    suspend fun saveState(state: PlaybackStateEntity) = queue.saveState(state)

    /**
     * The saved queue, without songs whose file is gone. If the saved current
     * song is gone, playback resumes at the next one that still exists, from
     * its start.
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
        )
    }

    suspend fun recordPlay(songKey: String) =
        history.insert(PlayEntity(songKey = songKey, playedAtMs = System.currentTimeMillis()))
}

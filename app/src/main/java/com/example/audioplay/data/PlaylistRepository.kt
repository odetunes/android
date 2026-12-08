package com.example.audioplay.data

import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.PlaylistEntity
import com.example.audioplay.data.db.PlaylistEntryEntity
import com.example.audioplay.data.db.PlaylistSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** A song as a playlist holds it: [entryId] identifies this occurrence. */
data class PlaylistItem(val entryId: Long, val song: Song)

/**
 * Playlists (user-made, custom order), Favourites, and the automatic lists
 * built from play history: Recent and Top N.
 */
class PlaylistRepository(db: AppDatabase) {

    private val playlists = db.playlists()
    private val favorites = db.favorites()
    private val history = db.history()

    // Playlists

    fun playlists(): Flow<List<PlaylistSummary>> = playlists.observePlaylists()

    fun songs(playlistId: Long): Flow<List<PlaylistItem>> =
        playlists.observeSongs(playlistId).map { rows -> rows.map { PlaylistItem(it.entryId, it.song.toSong()) } }

    suspend fun create(name: String): Long =
        playlists.insert(PlaylistEntity(name = name.trim(), createdAtMs = System.currentTimeMillis()))

    suspend fun rename(playlistId: Long, name: String) = playlists.rename(playlistId, name.trim())

    suspend fun delete(playlistId: Long) = playlists.delete(playlistId)

    /** Adds songs to the end, in the given order. */
    suspend fun add(playlistId: Long, songKeys: List<String>) = playlists.append(playlistId, songKeys)

    /** Moves an entry to just after [afterEntryId] (null = to the top). */
    suspend fun move(playlistId: Long, entryId: Long, afterEntryId: Long?) =
        playlists.move(playlistId, entryId, afterEntryId)

    /** Removes one entry. @return it, so an Undo can put it back exactly where it was. */
    suspend fun remove(entryId: Long): PlaylistEntryEntity? =
        playlists.entry(entryId)?.also { playlists.deleteEntry(entryId) }

    /** Puts back an entry returned by [remove]: same id, same position. */
    suspend fun restore(entry: PlaylistEntryEntity) = playlists.insertEntries(listOf(entry))

    // Favourites

    fun favoriteKeys(): Flow<Set<String>> = favorites.observeKeys().map { it.toSet() }

    /** Newest favourite first. */
    fun favoriteSongs(): Flow<List<Song>> = favorites.observeSongs().map { rows -> rows.map { it.toSong() } }

    /** @return true if the song is now a favourite. */
    suspend fun toggleFavorite(songKey: String): Boolean = favorites.toggle(songKey, System.currentTimeMillis())

    // From play history

    fun recent(limit: Int = 100): Flow<List<Song>> = history.observeRecent(limit).map { rows -> rows.map { it.toSong() } }

    fun top(limit: Int = 100): Flow<List<Song>> = history.observeTop(limit).map { rows -> rows.map { it.toSong() } }
}

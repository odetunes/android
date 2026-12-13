package com.example.audioplay.ui.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.audioplay.AudioPlayApp
import android.net.Uri
import com.example.audioplay.data.M3uImport
import com.example.audioplay.data.PlaylistCover
import com.example.audioplay.data.PlaylistItem
import com.example.audioplay.data.PlaylistRepository
import com.example.audioplay.data.Song
import com.example.audioplay.data.db.PlaylistEntryEntity
import com.example.audioplay.data.db.PlaylistSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The Playlists tab: Favourite, Recent, Top [TOP_N], and the user's playlists. */
class PlaylistsViewModel(private val repository: PlaylistRepository) : ViewModel() {

    /** The user's playlists; null until first read (not the same as none). */
    val playlists: StateFlow<List<PlaylistSummary>?> =
        repository.playlists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Each playlist's cover, by playlist id. */
    val covers: StateFlow<Map<Long, PlaylistCover>> =
        combine(playlists.filterNotNull(), repository.coverSongs()) { list, songs ->
            list.associate { it.playlist.id to repository.cover(it.playlist, songs[it.playlist.id].orEmpty()) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Eagerly: the song options sheet reads it the moment it opens. */
    val favoriteKeys: StateFlow<Set<String>> =
        repository.favoriteKeys().stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val favoriteCount: StateFlow<Int> = favoriteKeys.map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** The favorite songs on the device; null until first read. */
    val favorites: StateFlow<List<Song>?> =
        repository.favoriteSongs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun recent(): Flow<List<Song>> = repository.recent(RECENT_LIMIT)

    fun top(): Flow<List<Song>> = repository.top(TOP_N)

    fun playlistSongs(playlistId: Long): Flow<List<PlaylistItem>> = repository.songs(playlistId)

    // Changes. The lists above update themselves from the database.
    // Suspending ones return something the caller follows up on (Undo, a
    // message); the others run in viewModelScope, so they finish even if the
    // screen that asked closes straight away (deleting a playlist goes back).

    /** @return true if the song is now a favourite. */
    suspend fun toggleFavorite(song: Song): Boolean = repository.toggleFavorite(song.key)

    /** By song key, for places that have the key but not the Song (the player). */
    suspend fun toggleFavorite(songKey: String): Boolean = repository.toggleFavorite(songKey)

    /** Makes the songs [songKeys] favourites ([on]) or not. */
    suspend fun setFavorite(songKeys: List<String>, on: Boolean) = repository.setFavorite(songKeys, on)

    /** A new playlist holding [songs] (none: empty). @return its id. */
    suspend fun create(name: String, songs: List<Song> = emptyList()): Long = createWithKeys(name, songs.map { it.key })

    /** As [create], with the songs' keys (the queue has those, not Songs). */
    suspend fun createWithKeys(name: String, songKeys: List<String>): Long = repository.create(name, songKeys)

    suspend fun exportM3u(playlistId: Long): String = repository.exportM3u(playlistId)

    suspend fun importM3u(name: String, text: String): M3uImport? = repository.importM3u(name, text)

    fun rename(playlistId: Long, name: String) {
        viewModelScope.launch { repository.rename(playlistId, name) }
    }

    /** @return false if [picture] can't be read as a picture. */
    suspend fun setCover(playlistId: Long, picture: Uri): Boolean = repository.setCover(playlistId, picture)

    fun removeCover(playlistId: Long) {
        viewModelScope.launch { repository.removeCover(playlistId) }
    }

    fun delete(playlistId: Long) {
        viewModelScope.launch { repository.delete(playlistId) }
    }

    suspend fun add(playlistId: Long, songs: List<Song>) = addKeys(playlistId, songs.map { it.key })

    /** As [add], with the songs' keys (the queue has those, not Songs). */
    suspend fun addKeys(playlistId: Long, songKeys: List<String>) = repository.add(playlistId, songKeys)

    suspend fun remove(entryId: Long): PlaylistEntryEntity? = repository.remove(entryId)

    suspend fun restore(entry: PlaylistEntryEntity) = repository.restore(entry)

    /** Moves an entry to just after [afterEntryId] (null = to the top). */
    fun move(playlistId: Long, entryId: Long, afterEntryId: Long?) {
        viewModelScope.launch { repository.move(playlistId, entryId, afterEntryId) }
    }

    companion object {
        const val TOP_N = 50
        const val RECENT_LIMIT = 100

        val Factory = viewModelFactory {
            initializer {
                PlaylistsViewModel((this[APPLICATION_KEY] as AudioPlayApp).playlistRepository)
            }
        }
    }
}

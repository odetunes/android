package com.example.audioplay.ui.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.data.PlaylistItem
import com.example.audioplay.data.PlaylistRepository
import com.example.audioplay.data.Song
import com.example.audioplay.data.db.PlaylistSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The Playlists tab: Favourite, Recent, Top [TOP_N], and the user's playlists. */
class PlaylistsViewModel(private val repository: PlaylistRepository) : ViewModel() {

    val playlists: StateFlow<List<PlaylistSummary>> =
        repository.playlists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteCount: StateFlow<Int> = repository.favoriteKeys().map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun favorites(): Flow<List<Song>> = repository.favoriteSongs()

    fun recent(): Flow<List<Song>> = repository.recent(RECENT_LIMIT)

    fun top(): Flow<List<Song>> = repository.top(TOP_N)

    fun playlistSongs(playlistId: Long): Flow<List<PlaylistItem>> = repository.songs(playlistId)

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

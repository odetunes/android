package com.example.audioplay.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface LibraryState {
    /** Permission not checked yet, or the first query is running. */
    data object Loading : LibraryState
    data object NeedsPermission : LibraryState
    data class Ready(val songs: List<Song>) : LibraryState
}

class LibraryViewModel(private val repository: SongRepository) : ViewModel() {

    /** null = not checked yet. The screen reports the real value on every resume. */
    private val permissionGranted = MutableStateFlow<Boolean?>(null)

    fun onPermissionChecked(granted: Boolean) {
        permissionGranted.value = granted
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<LibraryState> = permissionGranted
        // flatMapLatest: when permission changes, stop the old stream and start
        // the new one. The MediaStore observer only runs while access is granted.
        .flatMapLatest { granted ->
            when (granted) {
                null -> flowOf(LibraryState.Loading)
                false -> flowOf(LibraryState.NeedsPermission)
                // No "Loading" here: when this stream restarts (returning to the
                // app after 5s), the current list stays on screen until the
                // fresh query replaces it. Before the first result, the state is
                // still the initial Loading below.
                true -> repository.library().map { LibraryState.Ready(it) }
            }
        }
        // Keep the stream alive 5s after the screen stops listening, so a
        // rotation (which recreates the screen) doesn't re-query the library.
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState.Loading)

    companion object {
        val Factory = viewModelFactory {
            initializer {
                LibraryViewModel((this[APPLICATION_KEY] as AudioPlayApp).songRepository)
            }
        }
    }
}

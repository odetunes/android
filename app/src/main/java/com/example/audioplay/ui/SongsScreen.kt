package com.example.audioplay.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audioplay.data.Song
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.LibraryRefresh
import com.example.audioplay.ui.common.RefreshBox
import com.example.audioplay.ui.common.SongList
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.songs.SongOptionsRequest
import com.example.audioplay.ui.songs.SongPlace
import kotlinx.coroutines.flow.Flow

/** A screen listing some songs: an artist, album or folder, Favorite, Recent, Top, Hidden. */
@Composable
fun SongsScreen(
    title: String,
    songs: Flow<List<Song>>,
    onBack: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onOptions: (SongOptionsRequest) -> Unit,
    refresh: LibraryRefresh,
    place: SongPlace = SongPlace.Library,
    detail: String? = null,
    empty: String = "No songs here.",
) {
    val list by songs.collectAsStateWithLifecycle(initialValue = emptyList())
    Scaffold(
        topBar = {
            DetailTopBar(title, listOfNotNull(songCount(list.size), detail).joinToString(" · "), onBack)
        },
    ) { padding ->
        RefreshBox(refresh, Modifier.padding(padding)) {
            SongList(list, onPlay, onOptions = { onOptions(SongOptionsRequest(it, place)) }, empty = empty)
        }
    }
}

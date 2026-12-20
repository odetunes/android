package com.example.audioplay.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.ui.common.BarScaffold
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.LibraryRefresh
import com.example.audioplay.ui.common.PlayAllActions
import com.example.audioplay.ui.common.PlayAllButtons
import com.example.audioplay.ui.common.RefreshBox
import com.example.audioplay.ui.common.SongList
import com.example.audioplay.ui.common.rememberButtonsScrolledAway
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.navigation.PlaySource
import com.example.audioplay.ui.songs.SongOptionsRequest
import com.example.audioplay.ui.songs.SongPlace
import kotlinx.coroutines.flow.Flow

/**
 * A screen listing some songs: an artist, album or folder, Favorite, Recent,
 * Top. Play all / Shuffle head the list, and move to the top bar once
 * scrolled away (see PlayAll.kt). [header] (an album's or artist's cover and
 * details, see PageHeader) goes above them; the top bar then shows the title
 * only once the header has scrolled away, as it's in the header till then.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongsScreen(
    title: String,
    songs: Flow<List<Song>>,
    onBack: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onPlayAll: (List<Song>, shuffle: Boolean) -> Unit,
    onOptions: (SongOptionsRequest) -> Unit,
    refresh: LibraryRefresh,
    /** Names the list in a selection (see rememberSelectable). */
    owner: String,
    place: SongPlace = SongPlace.Library,
    detail: String? = null,
    empty: String = stringResource(R.string.common_no_songs),
    header: (@Composable (songs: List<Song>) -> Unit)? = null,
    source: PlaySource? = null,
) {
    // null until the first list arrives: see SongList.
    val loaded by songs.collectAsStateWithLifecycle<List<Song>?>(initialValue = null)
    val list = loaded.orEmpty()
    val listState = rememberLazyListState()
    val buttonsAway by rememberButtonsScrolledAway(listState)
    // Tints the top bar while the list is scrolled under it.
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val playAll = { shuffle: Boolean -> onPlayAll(list, shuffle) }
    BarScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = { look ->
            val showTitle = header == null || buttonsAway
            DetailTopBar(
                if (showTitle) title else "",
                if (showTitle) listOfNotNull(loaded?.let { LocalResources.current.songCount(it.size) }, detail).joinToString(" · ") else null,
                onBack,
                scrollBehavior,
                look,
            ) {
                PlayAllActions(visible = buttonsAway && list.isNotEmpty(), onPlayAll = playAll)
            }
        },
    ) {
        RefreshBox(refresh) {
            SongList(
                loaded,
                onPlay,
                onOptions = { song, selectIn -> onOptions(SongOptionsRequest(song, place, selectIn, from = source)) },
                owner = owner,
                empty = empty,
                state = listState,
                source = source,
                header = {
                    Column {
                        header?.invoke(list)
                        PlayAllButtons(playAll)
                    }
                },
            )
        }
    }
}

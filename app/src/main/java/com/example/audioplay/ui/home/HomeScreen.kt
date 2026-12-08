package com.example.audioplay.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.painterResource
import com.example.audioplay.ui.common.NameDialog
import com.example.audioplay.ui.songs.SongOptionsRequest
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audioplay.R
import com.example.audioplay.data.AlbumGroup
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongArt
import com.example.audioplay.data.SortField
import com.example.audioplay.data.SortKeys
import com.example.audioplay.data.SortOrder
import com.example.audioplay.data.sortedBy
import com.example.audioplay.playback.SleepState
import com.example.audioplay.ui.common.Artwork
import com.example.audioplay.ui.common.CenteredMessage
import com.example.audioplay.ui.common.GroupRow
import com.example.audioplay.ui.common.MainTopBar
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.SongList
import com.example.audioplay.ui.common.SortSheet
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.library.LibraryViewModel
import com.example.audioplay.ui.navigation.AlbumRoute
import com.example.audioplay.ui.navigation.ArtistRoute
import com.example.audioplay.ui.navigation.FavoritesRoute
import com.example.audioplay.ui.navigation.FolderRoute
import com.example.audioplay.ui.navigation.PlaylistRoute
import com.example.audioplay.ui.navigation.RecentRoute
import com.example.audioplay.ui.navigation.Route
import com.example.audioplay.ui.navigation.SearchRoute
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.ui.navigation.TopRoute
import com.example.audioplay.ui.playlists.PlaylistsViewModel

/** Which sort options make sense for each tab. */
private fun Tab.sortFields(): List<SortField> = when (this) {
    Tab.LIBRARY -> SortField.entries
    Tab.ALBUMS -> listOf(SortField.DATE_ADDED, SortField.ALPHABETICAL, SortField.RELEASE_DATE)
    Tab.ARTISTS, Tab.FOLDERS, Tab.PLAYLISTS -> listOf(SortField.DATE_ADDED, SortField.ALPHABETICAL)
}

/** One bottom tab: the shared top bar, then that tab's list. */
@Composable
fun HomeScreen(
    tab: Tab,
    library: LibraryViewModel,
    playlists: PlaylistsViewModel,
    loading: Boolean,
    sleep: SleepState,
    onOpenDrawer: () -> Unit,
    onOpen: (Route) -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onOptions: (SongOptionsRequest) -> Unit,
    onRefresh: () -> Unit,
    onSleep: () -> Unit,
) {
    var sortOpen by rememberSaveable { mutableStateOf(false) }
    val sort by library.sorts.getValue(tab).collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            MainTopBar(
                onOpenDrawer = onOpenDrawer,
                onSearch = { onOpen(SearchRoute) },
                onSort = { sortOpen = true },
                onRefresh = onRefresh,
                onSleep = onSleep,
                sleep = sleep,
            )
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        if (loading) {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            when (tab) {
                Tab.LIBRARY -> {
                    val songs by library.sortedSongs.collectAsStateWithLifecycle()
                    SongList(songs, onPlay, onOptions = { onOptions(SongOptionsRequest(it)) }, modifier, empty = "No music found on this device.")
                }
                Tab.PLAYLISTS -> PlaylistsTab(playlists, sort, onOpen, padding)
                Tab.ARTISTS -> {
                    val artists by library.artists.collectAsStateWithLifecycle()
                    LazyColumn(modifier.fillMaxSize()) {
                        items(artists, key = { "artist:${it.name}" }) { artist ->
                            GroupRow(
                                title = artist.name ?: "Unknown artist",
                                subtitle = songCount(artist.songCount),
                                art = SongArt(artist.cover),
                                onClick = { onOpen(ArtistRoute(artist.name)) },
                            )
                        }
                    }
                }
                Tab.ALBUMS -> {
                    val albums by library.albums.collectAsStateWithLifecycle()
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 150.dp),
                        modifier = modifier.fillMaxSize(),
                        contentPadding = PaddingValues(8.dp),
                    ) {
                        items(albums, key = { it.albumId }) { album ->
                            AlbumCard(album, onClick = { onOpen(AlbumRoute(album.albumId, album.title)) })
                        }
                    }
                }
                Tab.FOLDERS -> {
                    val folders by library.folders.collectAsStateWithLifecycle()
                    LazyColumn(modifier.fillMaxSize()) {
                        items(folders, key = { it.path }) { folder ->
                            GroupRow(
                                title = folder.name,
                                subtitle = "${songCount(folder.songCount)} · ${folder.path}",
                                icon = R.drawable.ic_folder,
                                onClick = { onOpen(FolderRoute(folder.path)) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (sortOpen) {
        SortSheet(
            current = sort,
            fields = tab.sortFields(),
            onChange = { library.setSort(tab, it) },
            onDismiss = { sortOpen = false },
        )
    }
}

@Composable
private fun AlbumCard(album: AlbumGroup, onClick: () -> Unit) {
    Column(
        Modifier
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Artwork(
            SongArt(album.cover),
            size = null,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        OneLine(album.title ?: "Unknown album", Modifier.padding(top = 6.dp))
        Text(
            listOfNotNull(album.artist ?: "Various artists", album.year?.toString()).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun PlaylistsTab(
    viewModel: PlaylistsViewModel,
    sort: SortOrder,
    onOpen: (Route) -> Unit,
    padding: PaddingValues,
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val favoriteCount by viewModel.favoriteCount.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val sorted = remember(playlists, sort) {
        playlists.sortedBy(sort, SortKeys(title = { it.playlist.name }, dateAddedSec = { it.playlist.createdAtMs / 1000 }))
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
        item(key = "favorite") {
            GroupRow("Favorite", songCount(favoriteCount), icon = R.drawable.ic_favorite, onClick = { onOpen(FavoritesRoute) })
        }
        item(key = "recent") {
            GroupRow("Recent", "Recently played", icon = R.drawable.ic_history, onClick = { onOpen(RecentRoute) })
        }
        item(key = "top") {
            GroupRow(
                "Top ${PlaylistsViewModel.TOP_N}",
                "Your most played",
                icon = R.drawable.ic_trending_up,
                onClick = { onOpen(TopRoute) },
            )
        }
        item(key = "header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp),
            ) {
                Text(
                    "Your playlists",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { creating = true }) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text("New playlist")
                }
            }
        }
        if (sorted.isEmpty()) {
            item(key = "empty") {
                CenteredMessage(
                    "Make a playlist here, or long-press any song and choose Add to playlist.",
                    Modifier.padding(vertical = 8.dp),
                )
            }
        }
        items(sorted, key = { "playlist:${it.playlist.id}" }) { summary ->
            GroupRow(
                summary.playlist.name,
                songCount(summary.songCount),
                icon = R.drawable.ic_queue_music,
                onClick = { onOpen(PlaylistRoute(summary.playlist.id, summary.playlist.name)) },
            )
        }
    }

    if (creating) {
        NameDialog(
            title = "New playlist",
            confirmLabel = "Create",
            onConfirm = { name ->
                creating = false
                scope.launch {
                    val id = viewModel.create(name)
                    onOpen(PlaylistRoute(id, name))
                }
            },
            onDismiss = { creating = false },
        )
    }
}

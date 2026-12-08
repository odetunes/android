package com.example.audioplay.ui.home

import com.example.audioplay.ui.common.sectionLabel
import com.example.audioplay.ui.common.rememberFastScrollTarget
import com.example.audioplay.ui.common.FastScroller
import com.example.audioplay.data.SortKeysFor
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import com.example.audioplay.ui.common.rememberButtonsScrolledAway
import com.example.audioplay.ui.common.PlayAllButtons
import com.example.audioplay.ui.common.PlayAllActions
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audioplay.R
import com.example.audioplay.data.AlbumGroup
import com.example.audioplay.data.FolderGroup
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
import com.example.audioplay.ui.common.LibraryRefresh
import com.example.audioplay.ui.common.MainTopBar
import com.example.audioplay.ui.common.NameDialog
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.RefreshBox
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
import com.example.audioplay.ui.songs.SongOptionsRequest
import kotlinx.coroutines.launch

/** Which sort options make sense for each tab. */
private fun Tab.sortFields(): List<SortField> = when (this) {
    Tab.LIBRARY -> SortField.entries
    Tab.ALBUMS -> listOf(SortField.DATE_ADDED, SortField.ALPHABETICAL, SortField.RELEASE_DATE)
    Tab.ARTISTS, Tab.FOLDERS, Tab.PLAYLISTS -> listOf(SortField.DATE_ADDED, SortField.ALPHABETICAL)
}

/**
 * The five tabs under one shared top bar, side by side in a pager: swipe left
 * or right to change tab, or tap one in the bottom bar.
 */
@Composable
fun HomeScreen(
    tab: Tab,
    onTabChange: (Tab) -> Unit,
    library: LibraryViewModel,
    playlists: PlaylistsViewModel,
    loading: Boolean,
    sleep: SleepState,
    onOpenDrawer: () -> Unit,
    onOpen: (Route) -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onPlayAll: (List<Song>, shuffle: Boolean) -> Unit,
    onOptions: (SongOptionsRequest) -> Unit,
    refresh: LibraryRefresh,
    onFolderAction: (FolderGroup, FolderAction) -> Unit,
    onSleep: () -> Unit,
) {
    var sortOpen by rememberSaveable { mutableStateOf(false) }
    val sort by library.sorts.getValue(tab).collectAsStateWithLifecycle()

    // The pager and [tab] follow each other. A bottom-bar tap changes [tab],
    // so the pager slides there; a swipe moves the pager, and once it comes
    // to rest the tab is reported. "At rest" (settledPage), not the page under
    // the finger: a tap from Library to Folder slides past the tabs between,
    // and reporting those would restart the slide each time.
    val pager = rememberPagerState(initialPage = tab.ordinal) { Tab.entries.size }
    LaunchedEffect(tab) {
        if (pager.settledPage != tab.ordinal) pager.animateScrollToPage(tab.ordinal)
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { onTabChange(Tab.entries[it]) }
    }

    // The Library tab's list, here rather than in its page: the shared top
    // bar shows its Play all / Shuffle once they scroll away (see PlayAll.kt).
    val loadedSongs by library.sortedSongs.collectAsStateWithLifecycle()
    val songs = loadedSongs.orEmpty()
    val libraryList = rememberLazyListState()
    val buttonsAway by rememberButtonsScrolledAway(libraryList)
    val playAll = { shuffle: Boolean -> onPlayAll(songs, shuffle) }

    Scaffold(
        topBar = {
            MainTopBar(
                title = tab.label,
                onOpenDrawer = onOpenDrawer,
                onSearch = { onOpen(SearchRoute) },
                onSort = { sortOpen = true },
                onRefresh = refresh.onRefresh,
                onSleep = onSleep,
                sleep = sleep,
            ) {
                PlayAllActions(visible = tab == Tab.LIBRARY && buttonsAway && songs.isNotEmpty(), onPlayAll = playAll)
            }
        },
    ) { padding ->
        if (loading) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else RefreshBox(refresh, Modifier.padding(padding)) {
            HorizontalPager(pager, key = { Tab.entries[it] }) { page ->
                val pageTab = Tab.entries[page]
                when (pageTab) {
                    Tab.LIBRARY -> SongList(
                        loadedSongs,
                        onPlay,
                        onOptions = { onOptions(SongOptionsRequest(it)) },
                        empty = "No music found on this device.",
                        state = libraryList,
                        header = { PlayAllButtons(playAll) },
                        // This page's own sort: during a swipe it isn't the shown tab.
                        sectionLabel = library.sorts.getValue(Tab.LIBRARY).collectAsStateWithLifecycle().value
                            .sectionLabel(SortKeysFor.songs),
                    )
                    Tab.PLAYLISTS -> {
                        // This page's own sort: during a swipe it isn't the shown tab.
                        val playlistSort by library.sorts.getValue(Tab.PLAYLISTS).collectAsStateWithLifecycle()
                        PlaylistsTab(playlists, playlistSort, onOpen)
                    }
                    Tab.ARTISTS -> {
                        val artists by library.artists.collectAsStateWithLifecycle()
                        val artistSort by library.sorts.getValue(Tab.ARTISTS).collectAsStateWithLifecycle()
                        val label = artistSort.sectionLabel(SortKeysFor.artists)
                        val list = rememberLazyListState()
                        Box(Modifier.fillMaxSize()) {
                            LazyColumn(Modifier.fillMaxSize(), state = list) {
                                items(artists, key = { "artist:${it.name}" }) { artist ->
                                    GroupRow(
                                        title = artist.name ?: "Unknown artist",
                                        subtitle = songCount(artist.songCount),
                                        art = SongArt(artist.cover),
                                        onClick = { onOpen(ArtistRoute(artist.name)) },
                                    )
                                }
                            }
                            FastScroller(rememberFastScrollTarget(list)) { i -> artists.getOrNull(i)?.let { label?.invoke(it) } }
                        }
                    }
                    Tab.ALBUMS -> {
                        val albums by library.albums.collectAsStateWithLifecycle()
                        val albumSort by library.sorts.getValue(Tab.ALBUMS).collectAsStateWithLifecycle()
                        val label = albumSort.sectionLabel(SortKeysFor.albums)
                        val grid = rememberLazyGridState()
                        Box(Modifier.fillMaxSize()) {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 150.dp),
                                state = grid,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(8.dp),
                            ) {
                                items(albums, key = { it.albumId }) { album ->
                                    AlbumCard(album, onClick = { onOpen(AlbumRoute(album.albumId, album.title)) })
                                }
                            }
                            FastScroller(rememberFastScrollTarget(grid)) { i -> albums.getOrNull(i)?.let { label?.invoke(it) } }
                        }
                    }
                    Tab.FOLDERS -> {
                        val folders by library.folders.collectAsStateWithLifecycle()
                        val folderSort by library.sorts.getValue(Tab.FOLDERS).collectAsStateWithLifecycle()
                        val label = folderSort.sectionLabel(SortKeysFor.folders)
                        val list = rememberLazyListState()
                        Box(Modifier.fillMaxSize()) {
                            LazyColumn(Modifier.fillMaxSize(), state = list) {
                                items(folders, key = { it.path }) { folder ->
                                    FolderRow(folder, onOpen = { onOpen(FolderRoute(folder.path)) }, onAction = { onFolderAction(folder, it) })
                                }
                            }
                            FastScroller(rememberFastScrollTarget(list)) { i -> folders.getOrNull(i)?.let { label?.invoke(it) } }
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
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val favoriteCount by viewModel.favoriteCount.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val sorted = remember(playlists, sort) {
        playlists.sortedBy(sort, SortKeys(title = { it.playlist.name }, dateAddedSec = { it.playlist.createdAtMs / 1000 }))
    }

    LazyColumn(Modifier.fillMaxSize()) {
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
                    "Make a playlist here, or tap ⋯ on any song and choose Add to playlist.",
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

/** What the Folder tab's ⋯ menu does to a folder. */
enum class FolderAction { SHOW_ONLY, EXCLUDE }

/** A folder in the Folder tab: tap to open; ⋯ or long-press for Show only / Exclude. */
@Composable
private fun FolderRow(folder: FolderGroup, onOpen: () -> Unit, onAction: (FolderAction) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    GroupRow(
        title = folder.name,
        subtitle = "${songCount(folder.songCount)} · ${folder.path}",
        icon = R.drawable.ic_folder,
        onClick = onOpen,
        onLongClick = { menuOpen = true },
        trailing = {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Options for ${folder.name}")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Show only this folder") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_visibility), contentDescription = null) },
                        onClick = { menuOpen = false; onAction(FolderAction.SHOW_ONLY) },
                    )
                    DropdownMenuItem(
                        text = { Text("Exclude folder") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_visibility_off), contentDescription = null) },
                        onClick = { menuOpen = false; onAction(FolderAction.EXCLUDE) },
                    )
                }
            }
        },
    )
}

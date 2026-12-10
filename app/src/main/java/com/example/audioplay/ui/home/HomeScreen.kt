package com.example.audioplay.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audioplay.R
import com.example.audioplay.data.FolderGroup
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongArt
import com.example.audioplay.data.SortField
import com.example.audioplay.data.SortKeys
import com.example.audioplay.data.SortKeysFor
import com.example.audioplay.data.SortOrder
import com.example.audioplay.data.ViewMode
import com.example.audioplay.data.sortedBy
import com.example.audioplay.playback.PlaybackConnection
import com.example.audioplay.playback.SleepState
import com.example.audioplay.ui.common.Artwork
import com.example.audioplay.ui.common.CenteredMessage
import com.example.audioplay.ui.common.FastScroller
import com.example.audioplay.ui.common.GroupRow
import com.example.audioplay.ui.common.LibraryRefresh
import com.example.audioplay.ui.common.LocalPageCover
import com.example.audioplay.ui.common.MainTopBar
import com.example.audioplay.ui.common.NameDialog
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.PlayAllActions
import com.example.audioplay.ui.common.PlayAllButtons
import com.example.audioplay.ui.common.RefreshBox
import com.example.audioplay.ui.common.SectionHeading
import com.example.audioplay.ui.common.SongList
import com.example.audioplay.ui.common.SortSheet
import com.example.audioplay.ui.common.count
import com.example.audioplay.ui.common.pageCoverPadding
import com.example.audioplay.ui.common.plusPageCover
import com.example.audioplay.ui.common.rememberBarBlurStyle
import com.example.audioplay.ui.common.rememberButtonsScrolledAway
import com.example.audioplay.ui.common.rememberFastScrollTarget
import com.example.audioplay.ui.common.sectionLabel
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.library.LibraryViewModel
import com.example.audioplay.ui.navigation.AlbumRoute
import com.example.audioplay.ui.navigation.ArtistRoute
import com.example.audioplay.ui.navigation.FavoritesRoute
import com.example.audioplay.ui.navigation.FolderRoute
import com.example.audioplay.ui.navigation.HeaderButton
import com.example.audioplay.ui.navigation.PlaySource
import com.example.audioplay.ui.navigation.PlaylistRoute
import com.example.audioplay.ui.navigation.RecentRoute
import com.example.audioplay.ui.navigation.Route
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.ui.navigation.TopRoute
import com.example.audioplay.ui.navigation.label
import com.example.audioplay.ui.playlists.PlaylistsViewModel
import com.example.audioplay.ui.queue.QueuePage
import com.example.audioplay.ui.search.SearchPage
import com.example.audioplay.ui.songs.SongOptionsRequest
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch

/** Which sort options make sense for each page; none: no Sort in the ⋯ menu. */
private fun Tab.sortFields(): List<SortField> = when (this) {
    Tab.LIBRARY -> SortField.entries
    Tab.ALBUMS -> listOf(SortField.DATE_ADDED, SortField.ALPHABETICAL, SortField.RELEASE_DATE)
    Tab.ARTISTS, Tab.FOLDERS, Tab.PLAYLISTS -> listOf(SortField.DATE_ADDED, SortField.ALPHABETICAL)
    Tab.FAVORITES, Tab.QUEUE, Tab.SEARCH -> emptyList()
}

/** What the pages need from the app's frame (see AppShell). */
class PageContext(
    val library: LibraryViewModel,
    val playlists: PlaylistsViewModel,
    val connection: PlaybackConnection?,
    val onOpen: (Route) -> Unit,
    val playFrom: (PlaySource?) -> (List<Song>, Int) -> Unit,
    val playAllFrom: (PlaySource?) -> (List<Song>, shuffle: Boolean) -> Unit,
    val onOptions: (SongOptionsRequest) -> Unit,
    val onFolderAction: (FolderGroup, FolderAction) -> Unit,
    val onImportPlaylist: () -> Unit,
)

/**
 * The bottom bar's pages ([tabs], see NavLayout) under one shared top bar,
 * side by side in a pager: swipe left or right to change page, or tap one in
 * the bottom bar.
 *
 * With [onBack], a page that isn't in the bottom bar, opened on its own:
 * the same page and top bar, with Back instead of ☰ (see MainTopBar).
 *
 * With [blurTopBar] (Blur behind bars, where Android allows it), the top bar
 * is see-through: the pages run up under it and show through, blurred; their
 * lists start below it (see PageCover).
 */
@Composable
fun HomeScreen(
    tabs: List<Tab>,
    tab: Tab,
    onTabChange: (Tab) -> Unit,
    header: HeaderButton,
    onHeader: (HeaderButton) -> Unit,
    pages: PageContext,
    loading: Boolean,
    sleep: SleepState,
    onOpenDrawer: () -> Unit,
    refresh: LibraryRefresh,
    onSleep: () -> Unit,
    blurTopBar: Boolean,
    onBack: (() -> Unit)? = null,
) {
    val library = pages.library
    var sortOpen by rememberSaveable { mutableStateOf(false) }
    val sort by library.sorts.getValue(tab).collectAsStateWithLifecycle()

    // The pager and [tab] follow each other. A bottom-bar tap changes [tab],
    // so the pager slides there; a swipe moves the pager, and once it comes
    // to rest the tab is reported. "At rest" (settledPage), not the page under
    // the finger: a tap from Library to Folder slides past the tabs between,
    // and reporting those would restart the slide each time.
    // [tab] is the one saved state: the pager always starts at it and keeps
    // no page number of its own. A saved one would be stale on coming back
    // (e.g. a bar tap from Settings: [tab] is the tapped page, the saved page
    // the one left), and reported at once, it would undo the tap. A new set
    // or order of pages (Settings → Navigation) starts a new pager too.
    val currentTabs by rememberUpdatedState(tabs)
    val reportTab by rememberUpdatedState(onTabChange)
    val pager = remember(tabs) { PagerState(currentPage = tabs.indexOf(tab).coerceAtLeast(0)) { currentTabs.size } }
    LaunchedEffect(tab, pager) {
        val page = tabs.indexOf(tab)
        if (page >= 0 && pager.settledPage != page) pager.animateScrollToPage(page)
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { page -> currentTabs.getOrNull(page)?.let(reportTab) }
    }

    // The Library page's list, here rather than in its page: the shared top
    // bar shows its Play all / Shuffle once they scroll away (see PlayAll.kt).
    val loadedSongs by library.sortedSongs.collectAsStateWithLifecycle()
    val songs = loadedSongs.orEmpty()
    val libraryList = rememberLazyListState()
    val buttonsAway by rememberButtonsScrolledAway(libraryList)
    val playAll = { shuffle: Boolean -> pages.playAllFrom(PlaySource.Library)(songs, shuffle) }

    val topBarHaze = rememberHazeState()
    val topBarColor = MaterialTheme.colorScheme.surface
    val topBarBlur = rememberBarBlurStyle(topBarColor)
    Scaffold(
        topBar = {
            MainTopBar(
                title = tab.label,
                subtitle = tabCount(tab, pages, loadedSongs),
                onOpenDrawer = onOpenDrawer,
                // Not on the header button's own page (opened on its own).
                header = header.takeIf { it != HeaderButton.Page(tab) },
                onHeader = onHeader,
                onSort = if (tab.sortFields().isEmpty()) null else ({ sortOpen = true }),
                view = library.views[tab]?.collectAsStateWithLifecycle()?.value,
                onView = { library.setView(tab, it) },
                onRefresh = refresh.onRefresh,
                onSleep = onSleep,
                sleep = sleep,
                onBack = onBack,
                containerColor = if (blurTopBar) Color.Transparent else topBarColor,
                modifier = if (blurTopBar) Modifier.hazeBlur(HazeInput.Sources(topBarHaze), topBarBlur) else Modifier,
            ) {
                PlayAllActions(visible = tab == Tab.LIBRARY && buttonsAway && songs.isNotEmpty(), onPlayAll = playAll)
            }
        },
    ) { padding ->
        if (loading) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            // Under a see-through bar, its height moves from the frame into the page cover.
            val underBar = if (blurTopBar) padding.calculateTopPadding() else 0.dp
            val direction = LocalLayoutDirection.current
            val frame = PaddingValues(
                start = padding.calculateStartPadding(direction),
                top = padding.calculateTopPadding() - underBar,
                end = padding.calculateEndPadding(direction),
                bottom = padding.calculateBottomPadding(),
            )
            val cover = LocalPageCover.current
            CompositionLocalProvider(LocalPageCover provides cover.copy(top = cover.top + underBar)) {
                RefreshBox(
                    refresh,
                    Modifier
                        .padding(frame)
                        // With the page's own fill inside what the bar blurs, the blur is
                        // solid: the page behind the bar shows only blurred, never sharp.
                        .then(if (blurTopBar) Modifier.hazeSource(topBarHaze).background(MaterialTheme.colorScheme.background) else Modifier),
                ) {
                    HorizontalPager(
                        pager,
                        key = { currentTabs[it] },
                        modifier = if (onBack == null) Modifier.nestedScroll(rememberSwipeToOpenDrawer(pager, onOpenDrawer)) else Modifier,
                    ) { page ->
                        Page(currentTabs[page], pages, loadedSongs, libraryList, playAll, visible = pager.settledPage == page)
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

/**
 * The count under [tab]'s name in the top bar, of what its page lists. null
 * until that's read (never "0 songs" while loading), and for Queue (its page
 * opens with its own count) and Search (nothing listed until you type).
 */
@Composable
private fun tabCount(tab: Tab, pages: PageContext, librarySongs: List<Song>?): String? = when (tab) {
    Tab.LIBRARY -> librarySongs?.let { LocalResources.current.songCount(it.size) }
    // The user's own; not the built-in Favorite, Recent and Top above them.
    Tab.PLAYLISTS -> pages.playlists.playlists.collectAsStateWithLifecycle().value?.let { LocalResources.current.count(R.plurals.count_playlists, it.size) }
    Tab.ARTISTS -> pages.library.artists.collectAsStateWithLifecycle().value?.let { LocalResources.current.count(R.plurals.count_artists, it.size) }
    Tab.ALBUMS -> pages.library.albums.collectAsStateWithLifecycle().value?.let { LocalResources.current.count(R.plurals.count_albums, it.size) }
    Tab.FOLDERS -> pages.library.folders.collectAsStateWithLifecycle().value?.let { LocalResources.current.count(R.plurals.count_folders, it.size) }
    Tab.FAVORITES -> pages.playlists.favorites.collectAsStateWithLifecycle().value?.let { LocalResources.current.songCount(it.size) }
    Tab.QUEUE, Tab.SEARCH -> null
}

/** One page's content. [visible]: the page shown, not one beside it during a swipe. */
@Composable
private fun Page(
    tab: Tab,
    pages: PageContext,
    librarySongs: List<Song>?,
    libraryList: LazyListState,
    libraryPlayAll: (Boolean) -> Unit,
    visible: Boolean,
) {
    val library = pages.library
    val onOpen = pages.onOpen
    when (tab) {
        Tab.LIBRARY -> SongList(
            librarySongs,
            pages.playFrom(PlaySource.Library),
            onOptions = { pages.onOptions(SongOptionsRequest(it)) },
            empty = stringResource(R.string.library_empty),
            state = libraryList,
            source = PlaySource.Library,
            header = { PlayAllButtons(libraryPlayAll) },
            // This page's own sort: during a swipe it isn't the shown tab.
            sectionLabel = library.sorts.getValue(Tab.LIBRARY).collectAsStateWithLifecycle().value
                .sectionLabel(SortKeysFor.songs),
        )
        Tab.PLAYLISTS -> {
            // This page's own sort: during a swipe it isn't the shown tab.
            val playlistSort by library.sorts.getValue(Tab.PLAYLISTS).collectAsStateWithLifecycle()
            PlaylistsTab(pages.playlists, playlistSort, onOpen, pages.onImportPlaylist)
        }
        Tab.ARTISTS -> {
            val artists = library.artists.collectAsStateWithLifecycle().value.orEmpty()
            val artistSort by library.sorts.getValue(Tab.ARTISTS).collectAsStateWithLifecycle()
            val artistView by library.views.getValue(Tab.ARTISTS).collectAsStateWithLifecycle()
            CoverCollection(
                artists,
                artistView,
                key = { "artist:${it.name}" },
                label = artistSort.sectionLabel(SortKeysFor.artists),
                title = { it.name ?: stringResource(R.string.unknown_artist) },
                subtitle = { LocalResources.current.songCount(it.songCount) },
                art = { SongArt(it.cover) },
                round = true,
                onClick = { onOpen(ArtistRoute(it.name)) },
            )
        }
        Tab.ALBUMS -> {
            val albums = library.albums.collectAsStateWithLifecycle().value.orEmpty()
            val albumSort by library.sorts.getValue(Tab.ALBUMS).collectAsStateWithLifecycle()
            val albumView by library.views.getValue(Tab.ALBUMS).collectAsStateWithLifecycle()
            CoverCollection(
                albums,
                albumView,
                key = { it.albumId },
                label = albumSort.sectionLabel(SortKeysFor.albums),
                title = { it.title ?: stringResource(R.string.unknown_album) },
                subtitle = { listOfNotNull(it.artist ?: stringResource(R.string.various_artists), it.year?.toString()).joinToString(" · ") },
                art = { SongArt(it.cover) },
                onClick = { onOpen(AlbumRoute(it.albumId, it.title)) },
            )
        }
        Tab.FOLDERS -> {
            val folders = library.folders.collectAsStateWithLifecycle().value.orEmpty()
            val folderSort by library.sorts.getValue(Tab.FOLDERS).collectAsStateWithLifecycle()
            val label = folderSort.sectionLabel(SortKeysFor.folders)
            val list = rememberLazyListState()
            Box(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = pageCoverPadding()) {
                    items(folders, key = { it.path }) { folder ->
                        FolderRow(
                            folder,
                            onOpen = { onOpen(FolderRoute(folder.path)) },
                            onAction = { pages.onFolderAction(folder, it) },
                        )
                    }
                }
                FastScroller(rememberFastScrollTarget(list)) { i -> folders.getOrNull(i)?.let { label?.invoke(it) } }
            }
        }
        Tab.FAVORITES -> {
            val favorites by pages.playlists.favorites.collectAsStateWithLifecycle()
            val playAll = pages.playAllFrom(PlaySource.Favorites)
            SongList(
                favorites,
                pages.playFrom(PlaySource.Favorites),
                onOptions = { pages.onOptions(SongOptionsRequest(it)) },
                empty = stringResource(R.string.library_favorites_empty),
                source = PlaySource.Favorites,
                header = { PlayAllButtons(onPlayAll = { shuffle -> playAll(favorites.orEmpty(), shuffle) }) },
            )
        }
        Tab.QUEUE -> QueuePage(pages.connection)
        Tab.SEARCH -> {
            val index by library.searchIndex.collectAsStateWithLifecycle()
            SearchPage(
                index,
                visible = visible,
                onOpen = onOpen,
                onPlay = { songs, i, source -> pages.playFrom(source)(songs, i) },
                onOptions = pages.onOptions,
            )
        }
    }
}

/**
 * Swiping right on the first tab opens the sidebar. The pager takes every
 * sideways swipe, so the drawer's own swipe never starts; here the part the
 * pager can't use (rightwards, with no tab before) opens it once it passes
 * [DRAWER_SWIPE]. Material's drawer can't be dragged from outside, so it
 * slides open rather than following the finger.
 */
@Composable
private fun rememberSwipeToOpenDrawer(pager: PagerState, onOpenDrawer: () -> Unit): NestedScrollConnection {
    val threshold = with(LocalDensity.current) { DRAWER_SWIPE.toPx() }
    val open by rememberUpdatedState(onOpenDrawer)
    return remember(pager, threshold) {
        object : NestedScrollConnection {
            // How far this swipe has pulled past the first tab; reset when it ends.
            var pulled = 0f
            var opened = false

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || pager.currentPage != 0 || available.x <= 0f) return Offset.Zero
                pulled += available.x
                if (!opened && pulled >= threshold) {
                    opened = true
                    open()
                }
                // Taken, so the list doesn't also stretch at its edge.
                return Offset(available.x, 0f)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                pulled = 0f
                opened = false
                return Velocity.Zero
            }
        }
    }
}

private val DRAWER_SWIPE = 24.dp

/**
 * A tab of things with covers (artists, albums), as rows or as a grid of
 * covers per [view], with the fast scroller over either. [round] covers for
 * people, as on an artist's page.
 */
@Composable
private fun <T> CoverCollection(
    items: List<T>,
    view: ViewMode,
    key: (T) -> Any,
    label: ((T) -> String)?,
    title: @Composable (T) -> String,
    subtitle: @Composable (T) -> String,
    art: (T) -> SongArt,
    onClick: (T) -> Unit,
    round: Boolean = false,
) {
    val labelAt = { i: Int -> items.getOrNull(i)?.let { label?.invoke(it) } }
    Box(Modifier.fillMaxSize()) {
        when (view) {
            ViewMode.LIST -> {
                val list = rememberLazyListState()
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = pageCoverPadding()) {
                    items(items, key = key) { item ->
                        GroupRow(title(item), subtitle(item), art = art(item), onClick = { onClick(item) })
                    }
                }
                FastScroller(rememberFastScrollTarget(list), label = labelAt)
            }
            ViewMode.GRID -> {
                val grid = rememberLazyGridState()
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    state = grid,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(8.dp).plusPageCover(),
                ) {
                    items(items, key = key) { item ->
                        CoverCard(art(item), title(item), subtitle(item), round, onClick = { onClick(item) })
                    }
                }
                FastScroller(rememberFastScrollTarget(grid), label = labelAt)
            }
        }
    }
}

@Composable
private fun CoverCard(art: SongArt, title: String, subtitle: String, round: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
            Artwork(art, size = null, corner = if (round) maxWidth / 2 else 6.dp, modifier = Modifier.fillMaxSize())
        }
        OneLine(title, Modifier.padding(top = 6.dp))
        Text(
            subtitle,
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
    onImport: () -> Unit,
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val covers by viewModel.covers.collectAsStateWithLifecycle()
    val favoriteCount by viewModel.favoriteCount.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // null until read: the "make a playlist" hint only once there are none.
    val sorted = remember(playlists, sort) {
        playlists?.sortedBy(sort, SortKeys(title = { it.playlist.name }, dateAddedSec = { it.playlist.createdAtMs / 1000 }))
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = pageCoverPadding()) {
        item(key = "favorite") {
            GroupRow(stringResource(R.string.tab_favorites), LocalResources.current.songCount(favoriteCount), icon = R.drawable.ic_favorite, onClick = { onOpen(FavoritesRoute) })
        }
        item(key = "recent") {
            GroupRow(stringResource(R.string.list_recent), stringResource(R.string.playlist_recent_summary), icon = R.drawable.ic_history, onClick = { onOpen(RecentRoute) })
        }
        item(key = "top") {
            GroupRow(
                stringResource(R.string.list_top, PlaylistsViewModel.TOP_N),
                stringResource(R.string.playlist_top_summary),
                icon = R.drawable.ic_trending_up,
                onClick = { onOpen(TopRoute) },
            )
        }
        item(key = "header") {
            // The buttons sit at the end of the heading's line, or on their
            // own line below it when both don't fit (large text).
            FlowRow(
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp),
            ) {
                SectionHeading(stringResource(R.string.playlist_your_playlists))
                Row {
                    // An M3U file from another player or phone (see rememberPlaylistFiles).
                    TextButton(onClick = onImport) {
                        Icon(painterResource(R.drawable.ic_file_download), contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                        Text(stringResource(R.string.playlist_import))
                    }
                    TextButton(onClick = { creating = true }) {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                        Text(stringResource(R.string.playlist_new))
                    }
                }
            }
        }
        if (sorted?.isEmpty() == true) {
            item(key = "empty") {
                CenteredMessage(
                    stringResource(R.string.playlist_list_empty),
                    Modifier.padding(vertical = 8.dp),
                )
            }
        }
        items(sorted.orEmpty(), key = { "playlist:${it.playlist.id}" }) { summary ->
            GroupRow(
                summary.playlist.name,
                LocalResources.current.songCount(summary.songCount),
                art = covers[summary.playlist.id],
                icon = R.drawable.ic_queue_music,
                onClick = { onOpen(PlaylistRoute(summary.playlist.id, summary.playlist.name)) },
            )
        }
    }

    if (creating) {
        NameDialog(
            title = stringResource(R.string.playlist_new),
            confirmLabel = stringResource(R.string.action_create),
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
        subtitle = "${LocalResources.current.songCount(folder.songCount)} · ${folder.path}",
        icon = R.drawable.ic_folder,
        onClick = onOpen,
        onLongClick = { menuOpen = true },
        trailing = {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.common_options_for, folder.name))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.folder_show_only)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_visibility), contentDescription = null) },
                        onClick = { menuOpen = false; onAction(FolderAction.SHOW_ONLY) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.folder_exclude)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_visibility_off), contentDescription = null) },
                        onClick = { menuOpen = false; onAction(FolderAction.EXCLUDE) },
                    )
                }
            }
        },
    )
}

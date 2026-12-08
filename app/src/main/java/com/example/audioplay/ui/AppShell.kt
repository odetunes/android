package com.example.audioplay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.example.audioplay.data.Song
import com.example.audioplay.playback.SleepState
import com.example.audioplay.playback.rememberPlaybackConnection
import com.example.audioplay.playback.playNow
import com.example.audioplay.ui.common.SleepDialog
import com.example.audioplay.ui.home.HomeScreen
import com.example.audioplay.ui.library.AudioPermissionEffect
import com.example.audioplay.ui.library.LibraryState
import com.example.audioplay.ui.library.LibraryViewModel
import com.example.audioplay.ui.library.PermissionPrompt
import com.example.audioplay.ui.navigation.AlbumRoute
import com.example.audioplay.ui.navigation.ArtistRoute
import com.example.audioplay.ui.navigation.FavoritesRoute
import com.example.audioplay.ui.navigation.EqualizerRoute
import com.example.audioplay.ui.navigation.FolderRoute
import com.example.audioplay.ui.navigation.HiddenRoute
import com.example.audioplay.ui.navigation.NowPlayingRoute
import com.example.audioplay.ui.navigation.PlaylistRoute
import com.example.audioplay.ui.navigation.QueueRoute
import com.example.audioplay.ui.navigation.RecentRoute
import com.example.audioplay.ui.navigation.Route
import com.example.audioplay.ui.navigation.SearchRoute
import com.example.audioplay.ui.navigation.SettingsRoute
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.ui.navigation.TabRoute
import com.example.audioplay.ui.navigation.TopRoute
import com.example.audioplay.ui.player.MiniPlayer
import com.example.audioplay.ui.player.PlayerScreen
import com.example.audioplay.ui.equalizer.EqualizerScreen
import com.example.audioplay.ui.playlists.PlaylistScreen
import com.example.audioplay.ui.playlists.PlaylistsViewModel
import com.example.audioplay.ui.queue.QueueScreen
import com.example.audioplay.ui.search.SearchScreen
import com.example.audioplay.ui.settings.SettingsScreen
import com.example.audioplay.ui.settings.ThemeDialog
import com.example.audioplay.ui.songs.SongOptionsHost
import com.example.audioplay.ui.songs.SongOptionsRequest
import com.example.audioplay.ui.songs.SongPlace
import kotlinx.coroutines.launch

/**
 * The app's frame: sidebar, bottom tabs with the mini player above them, and
 * the screen area, which shows whatever is on top of the back stack.
 *
 * Back stack: the first entry is always the current tab; screens opened from
 * it are added on top. Switching tabs resets the stack to that tab.
 */
@Composable
fun AppShell() {
    val library: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory)
    val playlists: PlaylistsViewModel = viewModel(factory = PlaylistsViewModel.Factory)
    val connection = rememberPlaybackConnection()
    val libraryState by library.state.collectAsStateWithLifecycle()
    AudioPermissionEffect(library::onPermissionChecked)

    // Saved across the app being killed in the background (routes are @Serializable).
    val backStack = rememberNavBackStack(TabRoute(Tab.LIBRARY))
    val currentTab = (backStack.firstOrNull() as? TabRoute)?.tab ?: Tab.LIBRARY
    // The full player covers the whole screen: no mini player or tabs under it.
    val playerOpen = backStack.lastOrNull() is NowPlayingRoute

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var sleepDialogOpen by rememberSaveable { mutableStateOf(false) }
    var themeDialogOpen by rememberSaveable { mutableStateOf(false) }
    // The song whose options are open (any screen can open them).
    var songOptions by remember { mutableStateOf<SongOptionsRequest?>(null) }
    val openOptions: (SongOptionsRequest) -> Unit = { songOptions = it }

    fun open(route: Route) {
        backStack.add(route)
    }
    fun back() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }
    fun selectTab(tab: Tab) {
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        backStack[0] = TabRoute(tab)
    }
    fun openFromDrawer(route: Route) {
        scope.launch { drawerState.close() }
        open(route)
    }

    val play: (List<Song>, Int) -> Unit = { songs, index -> connection?.controller?.playNow(songs, index) }
    val refresh: () -> Unit = {
        scope.launch {
            val changed = library.refresh()
            snackbar.showSnackbar(
                when (changed) {
                    null -> "Couldn't read the music library."
                    0 -> "Library is up to date."
                    else -> "Library updated."
                },
            )
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AppDrawer(
                onFavorites = { openFromDrawer(FavoritesRoute) },
                onQueue = { openFromDrawer(QueueRoute) },
                onHidden = { openFromDrawer(HiddenRoute) },
                onTheme = {
                    scope.launch { drawerState.close() }
                    themeDialogOpen = true
                },
                onSettings = { openFromDrawer(SettingsRoute) },
                onEqualizer = { openFromDrawer(EqualizerRoute) },
            )
        },
    ) {
        Scaffold(
            bottomBar = {
                if (!playerOpen) Column {
                    connection?.let { MiniPlayer(it.controller, onOpen = { open(NowPlayingRoute) }) }
                    NavigationBar {
                        Tab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = tab == currentTab,
                                onClick = { selectTab(tab) },
                                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            // consumeWindowInsets: this frame already made room for the system
            // bars, so screens inside must not add that space again.
            val area = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)

            if (libraryState == LibraryState.NeedsPermission) {
                PermissionPrompt(library::onPermissionChecked, area)
                return@Scaffold
            }

            NavDisplay(
                backStack = backStack,
                modifier = area,
                onBack = { back() },
                entryProvider = entryProvider<NavKey> {
                    entry<TabRoute> { route ->
                        HomeScreen(
                            tab = route.tab,
                            library = library,
                            playlists = playlists,
                            loading = libraryState == LibraryState.Loading,
                            sleep = connection?.sleep ?: SleepState.Off,
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onOpen = ::open,
                            onPlay = play,
                            onOptions = openOptions,
                            onRefresh = refresh,
                            onSleep = { sleepDialogOpen = true },
                        )
                    }
                    entry<ArtistRoute> { route ->
                        SongsScreen(
                            title = route.name ?: "Unknown artist",
                            songs = remember(route) { library.artistSongs(route.name) },
                            onBack = ::back,
                            onPlay = play,
                            onOptions = openOptions,
                        )
                    }
                    entry<AlbumRoute> { route ->
                        SongsScreen(
                            title = route.title ?: "Unknown album",
                            songs = remember(route) { library.albumSongs(route.albumId) },
                            onBack = ::back,
                            onPlay = play,
                            onOptions = openOptions,
                        )
                    }
                    entry<FolderRoute> { route ->
                        SongsScreen(
                            title = route.path.trimEnd('/').substringAfterLast('/').ifEmpty { route.path },
                            songs = remember(route) { library.folderSongs(route.path) },
                            onBack = ::back,
                            onPlay = play,
                            onOptions = openOptions,
                            detail = route.path,
                        )
                    }
                    entry<FavoritesRoute> {
                        SongsScreen(
                            title = "Favorite",
                            songs = remember { playlists.favorites() },
                            onBack = ::back,
                            onPlay = play,
                            onOptions = openOptions,
                            empty = "Songs you mark as favorite will show here.",
                        )
                    }
                    entry<RecentRoute> {
                        SongsScreen(
                            title = "Recent",
                            songs = remember { playlists.recent() },
                            onBack = ::back,
                            onPlay = play,
                            onOptions = openOptions,
                            empty = "Songs you play will show here.",
                        )
                    }
                    entry<TopRoute> {
                        SongsScreen(
                            title = "Top ${PlaylistsViewModel.TOP_N}",
                            songs = remember { playlists.top() },
                            onBack = ::back,
                            onPlay = play,
                            onOptions = openOptions,
                            empty = "Your most played songs will show here.",
                        )
                    }
                    entry<PlaylistRoute> { route ->
                        PlaylistScreen(
                            playlistId = route.playlistId,
                            initialName = route.name,
                            viewModel = playlists,
                            onBack = ::back,
                            onPlay = play,
                            onOptions = openOptions,
                        )
                    }
                    entry<HiddenRoute> {
                        SongsScreen(
                            title = "Hidden songs",
                            songs = remember { library.hiddenSongs() },
                            onBack = ::back,
                            onPlay = play,
                            onOptions = openOptions,
                            place = SongPlace.Hidden,
                            empty = "Songs you hide will show here. Long-press one to bring it back.",
                        )
                    }
                    entry<SearchRoute> {
                        val index by library.searchIndex.collectAsStateWithLifecycle()
                        SearchScreen(index, onBack = ::back, onOpen = ::open, onPlay = play, onOptions = openOptions)
                    }
                    entry<NowPlayingRoute> {
                        val favorites by playlists.favoriteKeys.collectAsStateWithLifecycle()
                        PlayerScreen(
                            player = connection?.controller,
                            isFavorite = { it in favorites },
                            onToggleFavorite = { key -> scope.launch { playlists.toggleFavorite(key) } },
                            onClose = ::back,
                            onQueue = { open(QueueRoute) },
                            onEqualizer = { open(EqualizerRoute) },
                            onSleep = { sleepDialogOpen = true },
                        )
                    }
                    entry<EqualizerRoute> {
                        EqualizerScreen(onBack = ::back)
                    }
                    entry<SettingsRoute> {
                        SettingsScreen(onBack = ::back)
                    }
                    entry<QueueRoute> {
                        QueueScreen(connection?.controller, onBack = ::back)
                    }
                },
            )
        }
    }

    SongOptionsHost(
        request = songOptions,
        onDismiss = { songOptions = null },
        player = connection?.controller,
        library = library,
        playlists = playlists,
        snackbar = snackbar,
    )

    if (themeDialogOpen) ThemeDialog(onDismiss = { themeDialogOpen = false })

    if (sleepDialogOpen && connection != null) {
        SleepDialog(
            current = connection.sleep,
            onMinutes = { connection.sleepAfter(it); sleepDialogOpen = false },
            onEndOfSong = { connection.sleepAtEndOfSong(); sleepDialogOpen = false },
            onCancelTimer = { connection.cancelSleep(); sleepDialogOpen = false },
            onDismiss = { sleepDialogOpen = false },
        )
    }

    // Back from a tab other than Library goes to Library before leaving the app.
    BackHandler(enabled = backStack.size == 1 && currentTab != Tab.LIBRARY) { selectTab(Tab.LIBRARY) }
    // Back closes the sidebar first.
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
}

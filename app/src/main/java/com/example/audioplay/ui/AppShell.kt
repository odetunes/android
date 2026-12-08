package com.example.audioplay.ui

import androidx.compose.runtime.key
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Snackbar
import androidx.activity.compose.BackHandler
import com.example.audioplay.ui.common.BlurBehind
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.example.audioplay.data.FolderRule
import com.example.audioplay.data.Song
import com.example.audioplay.playback.SleepState
import com.example.audioplay.playback.playAll
import com.example.audioplay.playback.playNow
import com.example.audioplay.playback.rememberNowPlaying
import com.example.audioplay.ui.common.LocalPlayingSongKey
import com.example.audioplay.playback.rememberPlaybackConnection
import com.example.audioplay.ui.common.LibraryRefresh
import com.example.audioplay.ui.common.SleepDialog
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.equalizer.EqualizerScreen
import com.example.audioplay.ui.home.FolderAction
import com.example.audioplay.ui.home.HomeScreen
import com.example.audioplay.ui.library.AudioPermissionEffect
import com.example.audioplay.ui.library.LibraryState
import com.example.audioplay.ui.library.LibraryViewModel
import com.example.audioplay.ui.library.PermissionPrompt
import com.example.audioplay.ui.navigation.AlbumRoute
import com.example.audioplay.ui.navigation.ArtistRoute
import com.example.audioplay.ui.navigation.EqualizerRoute
import com.example.audioplay.ui.navigation.FavoritesRoute
import com.example.audioplay.ui.navigation.FolderRoute
import com.example.audioplay.ui.navigation.HomeRoute
import com.example.audioplay.ui.navigation.IncludeExcludeRoute
import com.example.audioplay.ui.navigation.PlaylistRoute
import com.example.audioplay.ui.navigation.QueueRoute
import com.example.audioplay.ui.navigation.RecentRoute
import com.example.audioplay.ui.navigation.Route
import com.example.audioplay.ui.navigation.SearchRoute
import com.example.audioplay.ui.navigation.SettingsRoute
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.ui.navigation.TopRoute
import com.example.audioplay.ui.player.MINI_PLAYER_HEIGHT
import com.example.audioplay.ui.player.MiniPlayer
import com.example.audioplay.ui.player.PlayerScreen
import com.example.audioplay.ui.player.PlayerSheet
import com.example.audioplay.ui.player.rememberPlayerSheetState
import com.example.audioplay.ui.playlists.PlaylistScreen
import com.example.audioplay.ui.playlists.PlaylistsViewModel
import com.example.audioplay.ui.queue.QueueScreen
import com.example.audioplay.ui.search.SearchScreen
import com.example.audioplay.ui.settings.IncludeExcludeScreen
import com.example.audioplay.ui.settings.SettingsScreen
import com.example.audioplay.ui.settings.ThemeDialog
import com.example.audioplay.ui.settings.minDurationLabel
import com.example.audioplay.ui.songs.SongOptionsHost
import com.example.audioplay.ui.songs.SongOptionsRequest
import com.example.audioplay.ui.songs.SongPlace
import com.example.audioplay.ui.songs.tell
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
    val backStack = rememberNavBackStack(HomeRoute)
    var currentTab by rememberSaveable { mutableStateOf(Tab.LIBRARY) }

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
        currentTab = tab
    }
    fun openFromDrawer(route: Route) {
        scope.launch { drawerState.close() }
        open(route)
    }

    // The player: one sheet over the app, collapsed to the mini player above
    // the tabs, expanded to the full player (see PlayerSheet).
    val player = connection?.controller
    val nowPlaying = player?.let { rememberNowPlaying(it) }
    val playerSheet = rememberPlayerSheetState()
    // The full player's ⋯ menu opens Queue or Equalizer over it. While that
    // screen (or one opened from it) is up, the sheet and the tabs step aside;
    // Back down to where it was brings the full player back.
    var playerCoveredAt by rememberSaveable { mutableStateOf<Int?>(null) }
    val playerCovered = playerCoveredAt?.let { backStack.size >= it } == true
    LaunchedEffect(playerCovered) { if (!playerCovered) playerCoveredAt = null }
    fun openFromPlayer(route: Route) {
        open(route)
        playerCoveredAt = backStack.size
    }
    val showPlayer = nowPlaying != null && player != null && !playerCovered
    // Closing the player (✕, or swiping the mini player down): stops
    // playback and empties the player. With a queue active it asks first:
    // the queue would be lost.
    var closeConfirmOpen by rememberSaveable { mutableStateOf(false) }
    fun closePlayer() {
        connection?.close()
    }
    // Once closed (here, or ✕ in the system's media controls), the sheet is
    // gone; next time it appears as the mini player again. Only on the
    // change from a song to none: at launch, before the player connects,
    // there's no song yet and the sheet keeps where it was.
    val hasSong = nowPlaying != null
    var hadSong by remember { mutableStateOf(false) }
    LaunchedEffect(hasSong) {
        if (hadSong && !hasSong) playerSheet.reset()
        hadSong = hasSong
    }
    fun requestClosePlayer() {
        if (connection?.queueActive == true) closeConfirmOpen = true else closePlayer()
    }
    var bottomBarHeight by remember { mutableIntStateOf(0) }

    val play: (List<Song>, Int) -> Unit = { songs, index -> connection?.controller?.playNow(songs, index) }
    val playAll: (List<Song>, Boolean) -> Unit = { songs, shuffle -> connection?.controller?.playAll(songs, shuffle) }
    // Rescanning the device: the top bar's Refresh and pull-to-refresh on
    // every list. One at a time; the spinner shows while it runs.
    var refreshing by remember { mutableStateOf(false) }
    val refresh = LibraryRefresh(refreshing) {
        if (refreshing) return@LibraryRefresh
        refreshing = true
        scope.launch {
            val changed = try {
                library.refresh()
            } finally {
                refreshing = false
            }
            snackbar.showSnackbar(
                when (changed) {
                    null -> "Couldn't read the music library."
                    0 -> "Library is up to date."
                    else -> "Library updated."
                },
            )
        }
    }

    // The playing song, for the song rows to mark (see SongRow).
    CompositionLocalProvider(LocalPlayingSongKey provides nowPlaying?.key) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            // No edge-swipe into the sidebar from the full player.
            gesturesEnabled = !(showPlayer && playerSheet.isExpanded),
            drawerContent = {
                AppDrawer(
                    onFavorites = { openFromDrawer(FavoritesRoute) },
                    onQueue = { openFromDrawer(QueueRoute) },
                    onTheme = {
                        scope.launch { drawerState.close() }
                        themeDialogOpen = true
                    },
                    onSettings = { openFromDrawer(SettingsRoute) },
                    onEqualizer = { openFromDrawer(EqualizerRoute) },
                )
            },
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                Scaffold(
                    bottomBar = {
                        if (!playerCovered) Column {
                            // Room for the collapsed player sheet, which is drawn over this spot.
                            if (nowPlaying != null) Spacer(Modifier.height(MINI_PLAYER_HEIGHT))
                            NavigationBar(Modifier.onSizeChanged { bottomBarHeight = it.height }) {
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
                    // A message can be swiped away sideways (Material's
                    // snackbar doesn't do it by itself). Keyed per message, so
                    // each new one starts back in place.
                    snackbarHost = {
                        SnackbarHost(snackbar) { data ->
                            key(data) {
                                SwipeToDismissBox(
                                    state = rememberSwipeToDismissBoxState(),
                                    backgroundContent = {},
                                    onDismiss = { data.dismiss() },
                                ) { Snackbar(data) }
                            }
                        }
                    },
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
                            entry<HomeRoute> {
                                HomeScreen(
                                    tab = currentTab,
                                    // A swipe only changes the tab: home is already on top.
                                    onTabChange = { currentTab = it },
                                    library = library,
                                    playlists = playlists,
                                    loading = libraryState == LibraryState.Loading,
                                    sleep = connection?.sleep ?: SleepState.Off,
                                    onOpenDrawer = { scope.launch { drawerState.open() } },
                                    onOpen = ::open,
                                    onPlay = play,
                                    onPlayAll = playAll,
                                    onOptions = openOptions,
                                    refresh = refresh,
                                    onFolderAction = { folder, action ->
                                        scope.launch {
                                            val before = when (action) {
                                                FolderAction.SHOW_ONLY -> library.showOnlyFolder(folder.path)
                                                FolderAction.EXCLUDE -> library.excludeFolder(folder.path)
                                            }
                                            scope.tell(
                                                snackbar,
                                                when (action) {
                                                    FolderAction.SHOW_ONLY -> "Showing only “${folder.name}”."
                                                    FolderAction.EXCLUDE -> "“${folder.name}” excluded."
                                                },
                                            ) { library.restoreFolderRules(before) }
                                        }
                                    },
                                    onSleep = { sleepDialogOpen = true },
                                )
                            }
                            entry<ArtistRoute> { route ->
                                SongsScreen(
                                    title = route.name ?: "Unknown artist",
                                    songs = remember(route) { library.artistSongs(route.name) },
                                    onBack = ::back,
                                    onPlay = play,
                                    onPlayAll = playAll,
                                    onOptions = openOptions,
                                    refresh = refresh,
                                )
                            }
                            entry<AlbumRoute> { route ->
                                SongsScreen(
                                    title = route.title ?: "Unknown album",
                                    songs = remember(route) { library.albumSongs(route.albumId) },
                                    onBack = ::back,
                                    onPlay = play,
                                    onPlayAll = playAll,
                                    onOptions = openOptions,
                                    refresh = refresh,
                                )
                            }
                            entry<FolderRoute> { route ->
                                SongsScreen(
                                    title = route.path.trimEnd('/').substringAfterLast('/').ifEmpty { route.path },
                                    songs = remember(route) { library.folderSongs(route.path) },
                                    onBack = ::back,
                                    onPlay = play,
                                    onPlayAll = playAll,
                                    onOptions = openOptions,
                                    refresh = refresh,
                                    detail = route.path,
                                )
                            }
                            entry<FavoritesRoute> {
                                SongsScreen(
                                    title = "Favorite",
                                    songs = remember { playlists.favorites() },
                                    onBack = ::back,
                                    onPlay = play,
                                    onPlayAll = playAll,
                                    onOptions = openOptions,
                                    refresh = refresh,
                                    empty = "Songs you mark as favorite will show here.",
                                )
                            }
                            entry<RecentRoute> {
                                SongsScreen(
                                    title = "Recent",
                                    songs = remember { playlists.recent() },
                                    onBack = ::back,
                                    onPlay = play,
                                    onPlayAll = playAll,
                                    onOptions = openOptions,
                                    refresh = refresh,
                                    empty = "Songs you play will show here.",
                                )
                            }
                            entry<TopRoute> {
                                SongsScreen(
                                    title = "Top ${PlaylistsViewModel.TOP_N}",
                                    songs = remember { playlists.top() },
                                    onBack = ::back,
                                    onPlay = play,
                                    onPlayAll = playAll,
                                    onOptions = openOptions,
                                    refresh = refresh,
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
                                    onPlayAll = playAll,
                                    onOptions = openOptions,
                                    refresh = refresh,
                                )
                            }
                            entry<IncludeExcludeRoute> {
                                IncludeExcludeScreen(library, onBack = ::back, onPlay = play, onOptions = openOptions)
                            }
                            entry<SearchRoute> {
                                val index by library.searchIndex.collectAsStateWithLifecycle()
                                SearchScreen(index, onBack = ::back, onOpen = ::open, onPlay = play, onOptions = openOptions)
                            }
                            entry<EqualizerRoute> {
                                EqualizerScreen(onBack = ::back)
                            }
                            entry<SettingsRoute> {
                                val rules by library.folderRules.collectAsStateWithLifecycle()
                                val minDurationMs by library.minDurationMs.collectAsStateWithLifecycle()
                                SettingsScreen(
                                    onBack = ::back,
                                    onIncludeExclude = { open(IncludeExcludeRoute) },
                                    includeExcludeSummary = includeExcludeSummary(rules, minDurationMs),
                                )
                            }
                            entry<QueueRoute> {
                                QueueScreen(connection, onBack = ::back)
                            }
                        },
                    )
                }

                if (showPlayer) {
                    PlayerSheet(
                        state = playerSheet,
                        screenHeight = constraints.maxHeight,
                        bottomBarHeight = bottomBarHeight,
                        onClose = ::requestClosePlayer,
                        mini = {
                            MiniPlayer(
                                player,
                                onOpen = { scope.launch { playerSheet.expand() } },
                                onClose = ::requestClosePlayer,
                            )
                        },
                        full = {
                            val favorites by playlists.favoriteKeys.collectAsStateWithLifecycle()
                            PlayerScreen(
                                player = player,
                                isFavorite = { it in favorites },
                                onToggleFavorite = { key -> scope.launch { playlists.toggleFavorite(key) } },
                                queueActive = connection?.queueActive == true,
                                onClearQueue = { connection?.clearQueue() },
                                onClose = { scope.launch { playerSheet.collapse() } },
                                onQueue = { openFromPlayer(QueueRoute) },
                                onEqualizer = { openFromPlayer(EqualizerRoute) },
                                onSleep = { sleepDialogOpen = true },
                            )
                        },
                    )
                }
            }
        }
    }

    SongOptionsHost(
        request = songOptions,
        onDismiss = { songOptions = null },
        connection = connection,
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

    if (closeConfirmOpen) {
        // Kept or cancelled: the mini player slides back up.
        val keep = {
            closeConfirmOpen = false
            scope.launch { playerSheet.collapse() }
        }
        AlertDialog(
            onDismissRequest = { keep() },
            title = { BlurBehind(); Text("Close the player?") },
            text = { Text("This stops playback and clears the queue (${songCount(player?.mediaItemCount ?: 0)}).") },
            confirmButton = {
                TextButton(onClick = {
                    closeConfirmOpen = false
                    closePlayer()
                }) { Text("Close") }
            },
            dismissButton = { TextButton(onClick = { keep() }) { Text("Cancel") } },
        )
    }

    // Back from a tab other than Library goes to Library before leaving the app.
    BackHandler(enabled = backStack.size == 1 && currentTab != Tab.LIBRARY) { selectTab(Tab.LIBRARY) }
    // Back shrinks the full player back to the mini player.
    BackHandler(enabled = showPlayer && playerSheet.isExpanded) { scope.launch { playerSheet.collapse() } }
    // Back closes the sidebar first.
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
}

/** "All folders", "2 folders only · 1 folder excluded · shorter than 30 s skipped". */
private fun includeExcludeSummary(rules: List<FolderRule>, minDurationMs: Long): String {
    val includes = rules.count { it.include }
    val excludes = rules.size - includes
    return listOfNotNull(
        if (includes == 0) "All folders" else if (includes == 1) "1 folder only" else "$includes folders only",
        if (excludes > 0) (if (excludes == 1) "1 folder excluded" else "$excludes folders excluded") else null,
        if (minDurationMs > 0) minDurationLabel(minDurationMs).replaceFirstChar { it.lowercase() } + " skipped" else null,
    ).joinToString(" · ")
}

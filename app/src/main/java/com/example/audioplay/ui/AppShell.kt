package com.example.audioplay.ui

import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.example.audioplay.R
import com.example.audioplay.data.ArtworkColors
import com.example.audioplay.data.FolderRule
import com.example.audioplay.data.FolderTree
import com.example.audioplay.data.LengthLimit
import com.example.audioplay.data.MiniPlayerStyle
import com.example.audioplay.data.Song
import com.example.audioplay.data.UiText
import com.example.audioplay.playback.ClosedSongPlayer
import com.example.audioplay.playback.NowPlaying
import com.example.audioplay.playback.ResumeProtocol
import com.example.audioplay.playback.SleepState
import com.example.audioplay.playback.playAll
import com.example.audioplay.playback.playNow
import com.example.audioplay.playback.rememberIsPlaying
import com.example.audioplay.playback.rememberNowPlaying
import com.example.audioplay.playback.rememberPlaybackConnection
import com.example.audioplay.playback.toNowPlaying
import com.example.audioplay.ui.about.AboutScreen
import com.example.audioplay.ui.about.LicensesScreen
import com.example.audioplay.ui.about.ProjectLinks
import com.example.audioplay.ui.about.SupportScreen
import com.example.audioplay.ui.common.AppSnackbarHost
import com.example.audioplay.ui.common.AlbumHeader
import com.example.audioplay.ui.common.AppDialog
import com.example.audioplay.ui.common.AppSnackbarHost
import com.example.audioplay.ui.common.ArtistHeader
import com.example.audioplay.ui.common.DirectPageSlide
import com.example.audioplay.ui.common.LibraryRefresh
import com.example.audioplay.ui.common.LocalHidingLock
import com.example.audioplay.ui.common.LocalIsPlaying
import com.example.audioplay.ui.common.LocalPageCover
import com.example.audioplay.ui.common.LocalPlayingSongKey
import com.example.audioplay.ui.common.LocalReveal
import com.example.audioplay.ui.common.LocalSeeThroughBars
import com.example.audioplay.ui.common.LocalShowBitrate
import com.example.audioplay.ui.common.OverlayBackHandler
import com.example.audioplay.ui.common.PageCover
import com.example.audioplay.ui.common.Reveal
import com.example.audioplay.ui.common.RevealRequest
import com.example.audioplay.ui.common.SleepDialog
import com.example.audioplay.ui.common.count
import com.example.audioplay.ui.common.rememberBarBlurStyle
import com.example.audioplay.ui.common.rememberHidingLock
import com.example.audioplay.ui.common.rememberSystemBlurEnabled
import com.example.audioplay.ui.common.shareSongs
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.equalizer.EqualizerScreen
import com.example.audioplay.ui.home.FolderAction
import com.example.audioplay.ui.home.HomeScreen
import com.example.audioplay.ui.home.PageContext
import com.example.audioplay.ui.library.AudioPermissionEffect
import com.example.audioplay.ui.library.LibraryState
import com.example.audioplay.ui.library.LibraryViewModel
import com.example.audioplay.ui.library.PermissionPrompt
import com.example.audioplay.ui.navigation.AboutRoute
import com.example.audioplay.ui.navigation.AlbumRoute
import com.example.audioplay.ui.navigation.AppNavigationBar
import com.example.audioplay.ui.navigation.AppNavigationRail
import com.example.audioplay.ui.navigation.ArtistRoute
import com.example.audioplay.ui.navigation.EqualizerRoute
import com.example.audioplay.ui.navigation.FavoritesRoute
import com.example.audioplay.ui.navigation.FolderRoute
import com.example.audioplay.ui.navigation.GenreRoute
import com.example.audioplay.ui.navigation.HeaderButton
import com.example.audioplay.ui.navigation.HomeRoute
import com.example.audioplay.ui.navigation.IncludeExcludeRoute
import com.example.audioplay.ui.navigation.LicensesRoute
import com.example.audioplay.ui.navigation.NavLayout
import com.example.audioplay.ui.navigation.NavLayoutStore
import com.example.audioplay.ui.navigation.NavigationRoute
import com.example.audioplay.ui.navigation.PageRoute
import com.example.audioplay.ui.navigation.PlaySource
import com.example.audioplay.ui.navigation.PlaylistRoute
import com.example.audioplay.ui.navigation.QueueRoute
import com.example.audioplay.ui.navigation.RecentRoute
import com.example.audioplay.ui.navigation.Route
import com.example.audioplay.ui.navigation.SearchRoute
import com.example.audioplay.ui.navigation.SettingsRoute
import com.example.audioplay.ui.navigation.StartScreen
import com.example.audioplay.ui.navigation.SupportRoute
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.ui.navigation.TopRoute
import com.example.audioplay.ui.navigation.pageRoute
import com.example.audioplay.ui.navigation.playingFrom
import com.example.audioplay.ui.navigation.route
import com.example.audioplay.ui.navigation.usesNavigationRail
import com.example.audioplay.ui.player.LyricsViewModel
import com.example.audioplay.ui.player.SectionsHost
import com.example.audioplay.ui.player.SectionsRequest
import com.example.audioplay.ui.player.SectionsViewModel
import com.example.audioplay.ui.player.MiniPlayer
import com.example.audioplay.ui.player.MiniPlayerCard
import com.example.audioplay.ui.player.PlayerScreen
import com.example.audioplay.ui.player.PlayerSheet
import com.example.audioplay.ui.player.rememberPlayerSheetState
import com.example.audioplay.ui.playlists.PlaylistScreen
import com.example.audioplay.ui.playlists.PlaylistsViewModel
import com.example.audioplay.ui.playlists.rememberPlaylistFiles
import com.example.audioplay.ui.queue.QueueScreen
import com.example.audioplay.ui.search.SearchScreen
import com.example.audioplay.ui.settings.IncludeExcludeScreen
import com.example.audioplay.ui.settings.NavigationScreen
import com.example.audioplay.ui.settings.SettingsScreen
import com.example.audioplay.ui.settings.lengthLimitLabel
import com.example.audioplay.ui.settings.rememberBackupFiles
import com.example.audioplay.ui.selection.LocalSelection
import com.example.audioplay.ui.selection.Pick
import com.example.audioplay.ui.selection.Selection
import com.example.audioplay.ui.selection.rememberSelectionActions
import com.example.audioplay.ui.selection.selectionBarsMotion
import com.example.audioplay.ui.songs.SongOptionsHost
import com.example.audioplay.ui.songs.SongOptionsRequest
import com.example.audioplay.ui.songs.tell
import com.example.audioplay.ui.theme.ArtworkTheme
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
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
    val lyrics: LyricsViewModel = viewModel(factory = LyricsViewModel.Factory)
    val sections: SectionsViewModel = viewModel(factory = SectionsViewModel.Factory)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    // Messages are shown from callbacks: their texts are looked up there.
    val res = LocalResources.current
    // The player's own messages (a song it couldn't play and skipped).
    val connection = rememberPlaybackConnection(onMessage = { scope.tell(snackbar, it) })
    val libraryState by library.state.collectAsStateWithLifecycle()
    AudioPermissionEffect(library::onPermissionChecked)

    // Saved across the app being killed in the background (routes are @Serializable).
    val backStack = rememberNavBackStack(HomeRoute)
    val context = LocalContext.current
    // Settings → Navigation: the bottom bar's pages and the header button.
    var navLayout by remember { mutableStateOf(NavLayoutStore.get(context)) }
    val bar = navLayout.bar
    // The bar's pages, side by side: the one record of which page is open.
    // The bar, the rail and the top bar show the page it's heading to; a tap
    // in the bar moves it there, and so does a swipe. Saved with the screen.
    val tabPager = rememberPagerState(initialPage = bar.indexOf(StartScreen.tab(context)).coerceAtLeast(0)) { navLayout.bar.size }
    // A tap slides straight to its page, passing no other (see DirectPageSlide).
    val tabSlide = remember(tabPager) { DirectPageSlide<Tab>(tabPager) }
    // The bar's pages as the pager lays them out now; a page index means a place here.
    fun pagerTabs() = tabSlide.pages(navLayout.bar)
    // Read from the pager when called: a tap handler may come from an earlier
    // composition, whose values are out of date by then.
    fun currentOpenTab() = pagerTabs().getOrElse(tabPager.targetPage) { navLayout.bar.first() }
    val openTab = currentOpenTab()
    LaunchedEffect(tabPager) {
        snapshotFlow { pagerTabs().getOrNull(tabPager.settledPage) }.collect { tab -> tab?.let { StartScreen.remember(context, it) } }
    }
    fun setNavLayout(layout: NavLayout) {
        // Pages added, removed or reordered: the open one stays open (the
        // first, if it was removed).
        val open = currentOpenTab()
        NavLayoutStore.set(context, layout)
        navLayout = layout
        tabSlide.reset()
        tabPager.requestScrollToPage(layout.bar.indexOf(open).coerceAtLeast(0))
    }
    // Settings → Start screen: a tab, or null = the last one used.
    var startScreen by remember { mutableStateOf(StartScreen.get(context)) }
    // Back from another tab goes here before leaving the app: the start
    // screen's tab (the bar's first when that's "last used" or not in the bar).
    val homeTab = startScreen?.takeIf { it in bar } ?: bar.first()

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    // The Queue tab is on screen, not as the first tab (see the sidebar's gesturesEnabled).
    val queueTabShown = backStack.size == 1 && tabPager.settledPage > 0 && pagerTabs().getOrNull(tabPager.settledPage) == Tab.QUEUE
    val uriHandler = LocalUriHandler.current
    var sleepDialogOpen by rememberSaveable { mutableStateOf(false) }
    // The song whose options are open (any screen can open them).
    var songOptions by rememberSaveable(stateSaver = SongOptionsRequest.Saver) { mutableStateOf(null) }
    val openOptions: (SongOptionsRequest) -> Unit = { songOptions = it }
    // A song's saved sections: from its options, or the player's ⋯ menu.
    var sectionsFor by rememberSaveable(stateSaver = SectionsRequest.Saver) { mutableStateOf(null) }
    // Rows ticked in a list, to act on together (see Selection); their
    // actions take the mini player's place.
    val selection = rememberSaveable(saver = Selection.Saver) { Selection() }
    val selectionActions = rememberSelectionActions(selection, snackbar, library, playlists, connection)

    // Leaving the page ends a selection, before the next page shows (see selectionPage below too).
    fun open(route: Route) {
        selection.clear()
        backStack.add(route)
    }
    fun back() {
        selection.clear()
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }
    fun selectTab(tab: Tab) {
        selection.clear()
        if (tab !in navLayout.bar) return
        val covered = backStack.size > 1
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        if (!covered && tab == currentOpenTab()) return
        // From a page over the tabs, closing it is the change shown; on the
        // tabs, the pages slide straight there. A tap during the slide redirects it.
        if (covered) {
            tabSlide.reset()
            tabPager.requestScrollToPage(navLayout.bar.indexOf(tab))
        } else {
            scope.launch { tabSlide.slideTo(navLayout.bar, tab) }
        }
    }
    // A page opened from the sidebar (Settings, Equalizer...) isn't part of
    // any tab, so no tab shows as current there, or on pages opened from it.
    // Pages opened from within a tab (an artist from the Artist tab) still
    // belong to it. Where the sidebar's page sits in the back stack; Back
    // below it returns to the tabs.
    var leftTabsAt by rememberSaveable { mutableStateOf<Int?>(null) }
    val inTab = leftTabsAt?.let { backStack.size >= it } != true
    LaunchedEffect(inTab) { if (inTab) leftTabsAt = null }
    fun openFromDrawer(route: Route) {
        scope.launch { drawerState.close() }
        open(route)
        if (leftTabsAt == null) leftTabsAt = backStack.size
    }
    // A page: its tab when it's in the bar, else on its own.
    fun openPage(tab: Tab) {
        if (tab in navLayout.bar) selectTab(tab) else open(tab.pageRoute())
    }
    fun onHeader(button: HeaderButton) = when (button) {
        is HeaderButton.Page -> open(button.tab.pageRoute())
        // As from the sidebar: Settings isn't part of any tab.
        HeaderButton.Settings -> openFromDrawer(SettingsRoute)
    }
    // Leaving the page (another page opened, Back, another tab) ends a
    // selection. Compared with the page it was on, saved: a rotation is no change.
    // By tab, not index: putting the order back after a slide moves its index.
    val page = "${backStack.size}:${backStack.lastOrNull()}:${pagerTabs().getOrNull(tabPager.settledPage)}"
    var selectionPage by rememberSaveable { mutableStateOf(page) }
    LaunchedEffect(page) {
        if (page != selectionPage) {
            selection.clear()
            selectionPage = page
        }
    }
    // Selecting puts the keyboard away (a search's field): the bar takes the screen's bottom.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(selection.active) { if (selection.active) focusManager.clearFocus() }

    // The player: one sheet over the app, collapsed to the mini player above
    // the tabs, expanded to the full player (see PlayerSheet).
    val player = connection?.controller
    val nowPlaying = player?.let { rememberNowPlaying(it) }
    val isPlaying = player?.let { rememberIsPlaying(it) } == true
    val playerSheet = rememberPlayerSheetState()
    // Closed by ✕ in the system's media controls, the player is empty but
    // its song stays in view, as Android's own resume card keeps it; using
    // the player brings its playback back (see ResumeProtocol).
    val closedSong = connection?.closedSong?.takeIf { nowPlaying == null }
    val shownPlayer = remember(player, closedSong) {
        if (player != null && closedSong != null) ClosedSongPlayer(player, closedSong) { connection?.resume(it) } else player
    }
    LaunchedEffect(closedSong != null) {
        if (closedSong == null) return@LaunchedEffect
        // Closed with the full player open: back to the mini player, which keeps the song.
        if (playerSheet.isExpanded) playerSheet.collapse()
        // Opening the full player loads it, for the position, queue and the rest.
        snapshotFlow { playerSheet.isExpanded }.first { it }
        connection?.resume(ResumeProtocol.Then.NOTHING)
    }
    // Selecting, the mini player slides away for the selection's actions;
    // after, it slides back up by itself (see PlayerSheet's shown).
    LaunchedEffect(selection.active) { if (selection.active) playerSheet.dismiss() }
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
    // Closed from elsewhere (✕ in the system's media controls), the player
    // empties at once; the sheet slides away first, as after its own ✕,
    // still showing the song that was playing.
    // Kept until the sheet is gone (see hasSong below).
    var lastSong by remember { mutableStateOf<NowPlaying?>(null) }
    LaunchedEffect(nowPlaying) { if (nowPlaying != null) lastSong = nowPlaying }
    val shownSong = nowPlaying ?: closedSong?.toNowPlaying() ?: lastSong
    // Not waiting for the player: shown as it was while it connects (coming
    // back to the app), its controls waiting for it.
    val showPlayer = shownSong != null && !playerCovered
    // Under the open full player the page is out of sight: its playing
    // row's bars rest (see LocalIsPlaying) instead of moving unseen.
    val pageHidden = showPlayer && playerSheet.isCovering
    // Closing the player (✕, or swiping the mini player down): stops
    // playback and empties the player. With a queue active it asks first:
    // the queue would be lost.
    var closeConfirmOpen by rememberSaveable { mutableStateOf(false) }
    // Asked the player to close, until its song is gone. Per connection: a
    // new one starts without the request.
    var closing by remember(player) { mutableStateOf(false) }
    fun closePlayer() {
        closing = true
        connection?.close()
    }
    // Whether a song is in the player; null while that isn't known: not
    // connected (at launch, and whenever the app is in the background), or
    // the service still loading the saved playback (coming back restarts one
    // that stopped in the background). The sheet keeps where it was, so
    // coming back shows it as it was left.
    val hasSong = connection?.takeUnless { it.restoring }?.let { nowPlaying != null || closedSong != null }
    // The mini player is in view while there's a song, unless it's being closed.
    val miniShown = hasSong == true && !closing && !closeConfirmOpen
    // Once the song is gone (closed here, or ✕ in the system's media
    // controls), the sheet slides away, still showing it; a song back on the
    // way brings it up again (see PlayerSheet's shown).
    var hadSong by remember { mutableStateOf(false) }
    LaunchedEffect(hasSong) {
        if (hasSong == null) return@LaunchedEffect
        if (!hasSong) closing = false
        if (hadSong && !hasSong) {
            playerSheet.dismiss()
            lastSong = null
        }
        hadSong = hasSong
    }
    fun requestClosePlayer() {
        // Nothing to close (already gone, or not connected).
        if (hasSong != true) return
        if (connection?.queueActive == true) closeConfirmOpen = true else closePlayer()
    }
    var bottomBarHeight by remember { mutableIntStateOf(0) }
    val railMode = usesNavigationRail()
    val railShown = railMode && !playerCovered
    var railWidth by remember { mutableIntStateOf(0) }
    val playlistFiles = rememberPlaylistFiles(playlists, onOpen = { open(it) }) { scope.tell(snackbar, it) }
    val onQueueRemoved: (suspend () -> Unit) -> Unit = remember(scope, snackbar, res) {
        { undo ->
            val text = res.getString(R.string.song_removed_from, res.getString(R.string.tab_queue))
            scope.tell(snackbar, text, res.getString(R.string.action_undo), undo)
        }
    }
    val backupFiles = rememberBackupFiles(
        library,
        onStartScreen = { startScreen = it },
        onNavLayout = { navLayout = it },
    ) { scope.tell(snackbar, it) }

    // Playing a list from somewhere in the app: [source] goes with it, so
    // the player can lead back there (see PlaySource). null: from nowhere to go back to.
    fun playFrom(source: PlaySource?): (List<Song>, Int) -> Unit = { songs, index ->
        connection?.controller?.playNow(songs, index, source?.let(PlaySource::encode))
    }
    fun playAllFrom(source: PlaySource?): (List<Song>, Boolean) -> Unit = { songs, shuffle ->
        connection?.controller?.playAll(songs, shuffle, source?.let(PlaySource::encode))
    }
    // An album's, artist's, folder's or playlist's Play all / Shuffle, from its row's ⋮ menu.
    fun playGroup(pick: Pick, shuffle: Boolean) {
        val source = when (pick) {
            is Pick.Album -> PlaySource.Album(pick.albumId, pick.title)
            is Pick.Artist -> PlaySource.Artist(pick.name)
            is Pick.Folder -> PlaySource.Folder(pick.path)
            is Pick.Genre -> PlaySource.Genre(pick.name)
            is Pick.Playlist -> PlaySource.Playlist(pick.id, pick.name)
            else -> null
        }
        scope.launch { playAllFrom(source)(selectionActions.songs(listOf(pick)), shuffle) }
    }

    // Where the list playing is from, as the player's header says it (null:
    // unknown, or the list is gone: plain "Now playing"), and going there.
    val reveal = remember { Reveal() }
    val playSource = remember(connection?.source) { PlaySource.decode(connection?.source) }
    val allPlaylists by playlists.playlists.collectAsStateWithLifecycle()
    val playlistNames = remember(allPlaylists) { allPlaylists.orEmpty().associate { it.playlist.id to it.playlist.name } }
    val librarySongs = (libraryState as? LibraryState.Ready)?.songs
    val playingFrom = remember(playSource, librarySongs, playlistNames) {
        playSource?.playingFrom(librarySongs.orEmpty(), playlistNames, UiText.Res(R.string.list_top, listOf(PlaylistsViewModel.TOP_N)))
    }
    // The player steps down and the list opens (on top, unless it's already
    // the page there), scrolled to the song, which flashes (see Reveal).
    fun openPlayingFrom() {
        val source = playSource ?: return
        val songKey = nowPlaying?.key ?: return
        scope.launch { playerSheet.collapse() }
        val route = source.route(playlistNames)
        if (route == null) openPage(Tab.LIBRARY) else if (backStack.lastOrNull() != route) open(route)
        reveal.request = RevealRequest(source, songKey)
    }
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
                res.getString(
                    when (changed) {
                        null -> R.string.shell_library_read_failed
                        0 -> R.string.shell_library_up_to_date
                        else -> R.string.shell_library_updated
                    },
                ),
            )
        }
    }

    // The playing song, for the song rows to mark (see SongRow).
    // The mini player floats over the bottom of the page (pages run under it);
    // lists leave this much room at their end (see PageCover).
    // Grows and shrinks with it, so lists don't jump.
    val miniStyle by library.miniPlayerStyle.collectAsStateWithLifecycle()
    val cardCorner by library.cardCorner.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val haze = rememberHazeState()
    val barsBlur by library.barsBlur.collectAsStateWithLifecycle()
    val artworkColors by library.artworkColors.collectAsStateWithLifecycle()
    val lockHiding by library.lockHiding.collectAsStateWithLifecycle()
    val hidingLock = rememberHidingLock(lockHiding)
    val showBitrate by library.showBitrate.collectAsStateWithLifecycle()
    val systemBlur = rememberSystemBlurEnabled()
    // The card in a top corner floats over the page, leaving its bottom free.
    val miniAtBottom = miniStyle == MiniPlayerStyle.BAR || !cardCorner.top
    val miniCovers = with(density) { playerSheet.collapsedSize.height.toDp() }
    val miniSpace by animateDpAsState(if (showPlayer && miniAtBottom && !selection.active) miniCovers else 0.dp, label = "miniSpace")
    // Blur behind bars: the bottom bar and the main top bar are see-through,
    // over a blur of the page, which runs on under them (the mini player
    // blurs whenever this is on too). The bottom bar's height joins the cover.
    val seeThroughBars = barsBlur && systemBlur
    val barShown = !railMode && !playerCovered
    val barsHaze = rememberHazeState()
    val barSeeThrough = seeThroughBars && barShown
    // The selection's bar sits on the bottom bar, solid: the page ends above it too.
    var selectionBarHeight by remember { mutableIntStateOf(0) }
    // The selection's bar counts as it slides in and out (0 when gone), so the page's end moves with it.
    val barCover = if (barSeeThrough) with(density) { (bottomBarHeight + selectionBarHeight).toDp() } else 0.dp
    // With Whole app, every screen in colours from the playing song's cover,
    // switched at once (the player fades on its own, below).
    ArtworkTheme(art = shownSong?.art?.takeIf { artworkColors == ArtworkColors.APP }, fade = false) {
        // Read inside the theme, so the bar takes the cover's colours too.
        val barColor = NavigationBarDefaults.containerColor
        val barBlur = rememberBarBlurStyle(barColor)
        CompositionLocalProvider(
            LocalPlayingSongKey provides nowPlaying?.key,
            LocalIsPlaying provides (isPlaying && !pageHidden),
            LocalShowBitrate provides showBitrate,
            LocalPageCover provides PageCover(bottom = miniSpace + barCover),
            LocalReveal provides reveal,
            LocalHidingLock provides hidingLock,
            LocalSeeThroughBars provides seeThroughBars,
            LocalSelection provides selection,
        ) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                // No edge-swipe into the sidebar from the full player. Nor from the Queue
                // tab (but the first): the tabs give it no swipes there (see HomeScreen), and
                // among the tabs a swipe opens the sidebar from the first tab only.
                gesturesEnabled = !(showPlayer && playerSheet.isExpanded) && (drawerState.isOpen || !queueTabShown),
                drawerContent = {
                    AppDrawer(
                        pages = navLayout.sidebarPages,
                        onPage = { openFromDrawer(it.pageRoute()) },
                        onSettings = if (navLayout.settingsInSidebar) ({ openFromDrawer(SettingsRoute) }) else null,
                        onEqualizer = { openFromDrawer(EqualizerRoute) },
                        onAbout = { openFromDrawer(AboutRoute) },
                        onSupport = { openFromDrawer(SupportRoute) },
                        onReportIssue = ProjectLinks.GITHUB_ISSUES?.let { url ->
                            {
                                scope.launch { drawerState.close() }
                                uriHandler.openUri(url)
                            }
                        },
                    )
                },
            ) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // Wide windows (landscape, tablets): the pages in a rail down the
                    // side instead of the bottom bar; hidden with it when a page covers
                    // the player. What the mini player blurs behind it (with the blur
                    // on): the whole page, bars and rail included. Behind the open full player it's out
                    // of sight, so out of TalkBack's reach too: swiping stays in the
                    // player.
                    val pageCovered = showPlayer && playerSheet.isExpanded
                    Row(
                        Modifier
                            .fillMaxSize()
                            .then(if (seeThroughBars) Modifier.hazeSource(haze) else Modifier)
                            .semantics { if (pageCovered) hideFromAccessibility() },
                    ) {
                        if (railShown) {
                            AppNavigationRail(
                                tabs = bar,
                                selected = openTab.takeIf { inTab },
                                onSelect = { selectTab(it) },
                                modifier = Modifier.onSizeChanged { railWidth = it.width },
                            )
                        }
                        Scaffold(
                            // Beside the rail, the page no longer meets the start edge:
                            // the rail made room for the system bars there.
                            modifier = Modifier
                                .weight(1f)
                                .then(
                                    if (railShown) Modifier.consumeWindowInsets(NavigationRailDefaults.windowInsets.only(WindowInsetsSides.Start))
                                    else Modifier,
                                ),
                            bottomBar = {
                                Column {
                                    // Room for the selection's bar (drawn with the player sheet,
                                    // below): the page ends above it, as it rises and sinks.
                                    Spacer(Modifier.height(with(density) { selectionBarHeight.toDp() }))
                                    if (barShown) AppNavigationBar(
                                        tabs = bar,
                                        selected = openTab.takeIf { inTab },
                                        onSelect = { selectTab(it) },
                                        compact = navLayout.compactBar,
                                        modifier = Modifier
                                            .onSizeChanged { bottomBarHeight = it.height }
                                            .then(if (barSeeThrough) Modifier.hazeBlur(HazeInput.Sources(barsHaze), barBlur) else Modifier),
                                        containerColor = if (barSeeThrough) Color.Transparent else barColor,
                                    )
                                }
                            },
                            snackbarHost = {
                                // Above the mini player, not under it.
                                AppSnackbarHost(snackbar, Modifier.padding(bottom = miniSpace))
                            },
                        ) { padding ->
                            // consumeWindowInsets: this frame already made room for the system
                            // bars, so screens inside must not add that space again. With
                            // the keyboard up, the page ends above it (by as much as the
                            // keyboard rises past the bars), so a list's last rows (search
                            // results) can still scroll into view.
                            val area = Modifier
                                .padding(padding)
                                .consumeWindowInsets(padding)
                                .imePadding()

                            if (libraryState == LibraryState.NeedsPermission) {
                                PermissionPrompt(library::onPermissionChecked, library::addPickedFolder, area)
                                return@Scaffold
                            }

                            // The pages run up under the status bar, as Material's screens do:
                            // each page's top bar makes room for it, so a see-through one
                            // blurs right up to the screen's edge. Under a see-through
                            // bottom bar they run on to the screen's bottom too, its height
                            // in the page cover instead. Either way that room is taken, so
                            // screens inside don't add it again.
                            val direction = LocalLayoutDirection.current
                            val taken = PaddingValues(
                                start = padding.calculateStartPadding(direction),
                                end = padding.calculateEndPadding(direction),
                                bottom = padding.calculateBottomPadding(),
                            )
                            val pagesArea = Modifier
                                .padding(
                                    start = padding.calculateStartPadding(direction),
                                    end = padding.calculateEndPadding(direction),
                                    bottom = if (barSeeThrough) 0.dp else padding.calculateBottomPadding(),
                                )
                                .consumeWindowInsets(taken)
                                .imePadding()
                                .then(if (barSeeThrough) Modifier.hazeSource(barsHaze) else Modifier)

                            // The bar's pages; a page not in it opens on its own (PageRoute), with Back.
                            // Built once per connection: a new one each time this redraws (play,
                            // pause, each frame of the mini player sliding) redrew every page.
                            val pages = remember(library, playlists, connection, playlistFiles, onQueueRemoved, res, selectionActions) {
                                PageContext(
                                    library = library,
                                    playlists = playlists,
                                    connection = connection,
                                    onOpen = { open(it) },
                                    playFrom = { playFrom(it) },
                                    playAllFrom = { playAllFrom(it) },
                                    onOptions = openOptions,
                                    onFolderAction = { folder, action ->
                                        selectionActions.changeFolders(listOf(folder.path to folder.name), showOnly = action == FolderAction.SHOW_ONLY)
                                    },
                                    onImportPlaylist = playlistFiles.import,
                                    onQueueRemoved = onQueueRemoved,
                                    onPlayGroup = { pick, shuffle -> playGroup(pick, shuffle) },
                                    onExportPlaylist = { id, name -> playlistFiles.export(id, name) },
                                    onMessage = { scope.tell(snackbar, it) },
                                )
                            }
                            NavDisplay(
                                backStack = backStack,
                                modifier = pagesArea,
                                onBack = { back() },
                                entryProvider = entryProvider<NavKey> {
                                    entry<HomeRoute> {
                                        HomeScreen(
                                            tabs = pagerTabs(),
                                            pager = tabPager,
                                            header = navLayout.header,
                                            onHeader = { onHeader(it) },
                                            pages = pages,
                                            loading = libraryState == LibraryState.Loading,
                                            sleep = connection?.sleep ?: SleepState.Off,
                                            onOpenDrawer = { scope.launch { drawerState.open() } },
                                            refresh = refresh,
                                            onSleep = { sleepDialogOpen = true },
                                        )
                                    }
                                    entry<PageRoute> { route ->
                                        HomeScreen(
                                            tabs = listOf(route.tab),
                                            pager = rememberPagerState { 1 },
                                            header = navLayout.header,
                                            onHeader = { onHeader(it) },
                                            pages = pages,
                                            loading = libraryState == LibraryState.Loading,
                                            sleep = connection?.sleep ?: SleepState.Off,
                                            onOpenDrawer = {},
                                            refresh = refresh,
                                            onSleep = { sleepDialogOpen = true },
                                            onBack = { back() },
                                        )
                                    }
                                    entry<NavigationRoute> {
                                        NavigationScreen(navLayout, onChange = { setNavLayout(it) }, onBack = { back() })
                                    }
                                    entry<ArtistRoute> { route ->
                                        SongsScreen(
                                            title = route.name ?: stringResource(R.string.unknown_artist),
                                            songs = remember(route) { library.artistSongs(route.name) },
                                            onBack = { back() },
                                            onPlay = playFrom(PlaySource.Artist(route.name)),
                                            onPlayAll = playAllFrom(PlaySource.Artist(route.name)),
                                            source = PlaySource.Artist(route.name),
                                            onOptions = openOptions,
                                            refresh = refresh,
                                            owner = route.toString(),
                                            header = { ArtistHeader(route.name ?: stringResource(R.string.unknown_artist), it) },
                                        )
                                    }
                                    entry<AlbumRoute> { route ->
                                        SongsScreen(
                                            title = route.title ?: stringResource(R.string.unknown_album),
                                            songs = remember(route) { library.albumSongs(route.albumId) },
                                            onBack = { back() },
                                            onPlay = playFrom(PlaySource.Album(route.albumId, route.title)),
                                            onPlayAll = playAllFrom(PlaySource.Album(route.albumId, route.title)),
                                            source = PlaySource.Album(route.albumId, route.title),
                                            onOptions = openOptions,
                                            refresh = refresh,
                                            owner = route.toString(),
                                            header = { songs ->
                                                AlbumHeader(route.title ?: stringResource(R.string.unknown_album), songs, onArtist = { open(ArtistRoute(it)) })
                                            },
                                        )
                                    }
                                    entry<FolderRoute> { route ->
                                        SongsScreen(
                                            title = FolderTree.nameOf(route.path),
                                            songs = remember(route) { library.folderSongs(route.path) },
                                            onBack = { back() },
                                            onPlay = playFrom(PlaySource.Folder(route.path)),
                                            onPlayAll = playAllFrom(PlaySource.Folder(route.path)),
                                            source = PlaySource.Folder(route.path),
                                            onOptions = openOptions,
                                            refresh = refresh,
                                            owner = route.toString(),
                                            detail = route.path,
                                        )
                                    }
                                    entry<GenreRoute> { route ->
                                        SongsScreen(
                                            title = route.name ?: stringResource(R.string.unknown_genre),
                                            songs = remember(route) { library.genreSongs(route.name) },
                                            onBack = { back() },
                                            onPlay = playFrom(PlaySource.Genre(route.name)),
                                            onPlayAll = playAllFrom(PlaySource.Genre(route.name)),
                                            source = PlaySource.Genre(route.name),
                                            onOptions = openOptions,
                                            refresh = refresh,
                                            owner = route.toString(),
                                        )
                                    }
                                    entry<FavoritesRoute> {
                                        SongsScreen(
                                            title = stringResource(R.string.tab_favorites),
                                            songs = remember { playlists.favorites.filterNotNull() },
                                            onBack = { back() },
                                            onPlay = playFrom(PlaySource.Favorites),
                                            onPlayAll = playAllFrom(PlaySource.Favorites),
                                            source = PlaySource.Favorites,
                                            onOptions = openOptions,
                                            refresh = refresh,
                                            owner = "favorites",
                                            empty = stringResource(R.string.library_favorites_empty),
                                        )
                                    }
                                    entry<RecentRoute> {
                                        SongsScreen(
                                            title = stringResource(R.string.list_recent),
                                            songs = remember { playlists.recent() },
                                            onBack = { back() },
                                            onPlay = playFrom(PlaySource.Recent),
                                            onPlayAll = playAllFrom(PlaySource.Recent),
                                            source = PlaySource.Recent,
                                            onOptions = openOptions,
                                            refresh = refresh,
                                            owner = "recent",
                                            empty = stringResource(R.string.library_recent_empty),
                                        )
                                    }
                                    entry<TopRoute> {
                                        SongsScreen(
                                            title = stringResource(R.string.list_top, PlaylistsViewModel.TOP_N),
                                            songs = remember { playlists.top() },
                                            onBack = { back() },
                                            onPlay = playFrom(PlaySource.Top),
                                            onPlayAll = playAllFrom(PlaySource.Top),
                                            source = PlaySource.Top,
                                            onOptions = openOptions,
                                            refresh = refresh,
                                            owner = "top",
                                            empty = stringResource(R.string.library_top_empty),
                                        )
                                    }
                                    entry<PlaylistRoute> { route ->
                                        PlaylistScreen(
                                            playlistId = route.playlistId,
                                            initialName = route.name,
                                            viewModel = playlists,
                                            onBack = { back() },
                                            onPlay = playFrom(PlaySource.Playlist(route.playlistId, route.name)),
                                            onPlayAll = playAllFrom(PlaySource.Playlist(route.playlistId, route.name)),
                                            onOptions = openOptions,
                                            onExport = { name -> playlistFiles.export(route.playlistId, name) },
                                            refresh = refresh,
                                            onMessage = { scope.tell(snackbar, it) },
                                        )
                                    }
                                    entry<IncludeExcludeRoute> {
                                        IncludeExcludeScreen(library, onBack = { back() }, onPlay = playFrom(null), onOptions = openOptions)
                                    }
                                    entry<SearchRoute> { route ->
                                        val index by library.searchIndex.collectAsStateWithLifecycle()
                                        SearchScreen(
                                            index,
                                            onBack = { back() },
                                            onOpen = { open(it) },
                                            onPlay = { songs, i, source -> playFrom(source)(songs, i) },
                                            onOptions = openOptions,
                                            onPlayGroup = { pick, shuffle -> playGroup(pick, shuffle) },
                                            initialQuery = route.query,
                                        )
                                    }
                                    entry<EqualizerRoute> {
                                        EqualizerScreen(onBack = { back() })
                                    }
                                    entry<AboutRoute> {
                                        AboutScreen(onBack = { back() }, onLicenses = { open(LicensesRoute) })
                                    }
                                    entry<LicensesRoute> {
                                        LicensesScreen(onBack = { back() })
                                    }
                                    entry<SupportRoute> {
                                        SupportScreen(onBack = { back() })
                                    }
                                    entry<SettingsRoute> {
                                        val rules by library.folderRules.collectAsStateWithLifecycle()
                                        val lengthLimit by library.lengthLimit.collectAsStateWithLifecycle()
                                        val lockButtons by library.lockScreenButtons.collectAsStateWithLifecycle()
                                        val songPrivacy by library.songPrivacy.collectAsStateWithLifecycle()
                                        val skipSilence by library.skipSilence.collectAsStateWithLifecycle()
                                        val hiResOutput by library.hiResOutput.collectAsStateWithLifecycle()
                                        val levelling by library.volumeLevelling.collectAsStateWithLifecycle()
                                        val crossfade by library.crossfade.collectAsStateWithLifecycle()
                                        val seekStep by library.seekStep.collectAsStateWithLifecycle()
                                        val pauseOnUnplug by library.pauseOnUnplug.collectAsStateWithLifecycle()
                                        val pickedFolders by library.pickedFolders.collectAsStateWithLifecycle()
                                        SettingsScreen(
                                            onBack = { back() },
                                            miniPlayerStyle = miniStyle,
                                            lockScreenButtons = lockButtons,
                                            onLockScreenButtons = library::setLockScreenButtons,
                                            songPrivacy = songPrivacy,
                                            onSongPrivacy = library::setSongPrivacy,
                                            barsBlur = barsBlur,
                                            artworkColors = artworkColors,
                                            showBitrate = showBitrate,
                                            onShowBitrate = library::setShowBitrate,
                                            blurAvailable = systemBlur,
                                            onBarsBlur = library::setBarsBlur,
                                            onArtworkColors = library::setArtworkColors,
                                            hiResOutput = hiResOutput,
                                            onHiResOutput = library::setHiResOutput,
                                            skipSilence = skipSilence,
                                            onSkipSilence = library::setSkipSilence,
                                            volumeLevelling = levelling,
                                            onVolumeLevelling = library::setVolumeLevelling,
                                            crossfade = crossfade,
                                            onCrossfade = library::setCrossfade,
                                            seekStep = seekStep,
                                            onSeekStep = library::setSeekStep,
                                            pauseOnUnplug = pauseOnUnplug,
                                            onPauseOnUnplug = library::setPauseOnUnplug,
                                            startScreen = startScreen,
                                            onStartScreen = { tab ->
                                                StartScreen.set(context, tab)
                                                startScreen = tab
                                            },
                                            barTabs = bar,
                                            onNavigation = { open(NavigationRoute) },
                                            onMiniPlayerStyle = library::setMiniPlayerStyle,
                                            onIncludeExclude = { hidingLock.guard { open(IncludeExcludeRoute) } },
                                            lockHiding = lockHiding,
                                            onLockHiding = library::setLockHiding,
                                            includeExcludeSummary = includeExcludeSummary(res, rules, lengthLimit),
                                            // A backup lists what's excluded; a restore can bring it back.
                                            onBackup = { hidingLock.guard(backupFiles.backup) },
                                            onRestore = { hidingLock.guard(backupFiles.restore) },
                                            folders = pickedFolders,
                                            onAddFolder = library::addPickedFolder,
                                            onRemoveFolder = library::removePickedFolder,
                                        )
                                    }
                                    entry<QueueRoute> {
                                        QueueScreen(connection, onBack = { back() }, onRemoved = onQueueRemoved)
                                    }
                                },
                            )
                        }
                    }

                    if (showPlayer) {
                        val direction = LocalLayoutDirection.current
                        val pageEndInset = WindowInsets.systemBars.only(WindowInsetsSides.End).let {
                            it.getLeft(density, direction) + it.getRight(density, direction)
                        }
                        // The mini and full player in colours from the song's cover (unless off).
                        ArtworkTheme(art = shownSong?.art?.takeIf { artworkColors != ArtworkColors.OFF }) {
                            PlayerSheet(
                                state = playerSheet,
                                style = miniStyle,
                                haze = haze,
                                blur = seeThroughBars,
                                corner = cardCorner,
                                onCorner = library::setCardCorner,
                                screenWidth = constraints.maxWidth,
                                screenHeight = constraints.maxHeight,
                                // Every page's top bar is Material's standard one, under the status bar.
                                topBarBottom = WindowInsets.statusBars.getTop(density) +
                                    with(density) { TopAppBarDefaults.TopAppBarExpandedHeight.roundToPx() },
                                // The page's edges: the rail at its start, the system bars
                                // at its end, the bottom bar (or without it the system
                                // bars) at its bottom.
                                startInset = if (railShown) railWidth else 0,
                                endInset = pageEndInset,
                                bottomInset = if (railMode) WindowInsets.systemBars.getBottom(density) else bottomBarHeight,
                                // While selecting, its actions are in the mini player's place.
                                shown = miniShown && !selection.active,
                                onClose = { requestClosePlayer() },
                                mini = {
                                    val song = shownSong ?: return@PlayerSheet
                                    val openPlayer = { scope.launch { playerSheet.expand() }; Unit }
                                    val queueActive = connection?.queueActive == true
                                    // Slides away first, as a swipe down does, then asks to close.
                                    val dismissPlayer = {
                                        scope.launch {
                                            playerSheet.dismiss()
                                            requestClosePlayer()
                                        }
                                        Unit
                                    }
                                    when (miniStyle) {
                                        MiniPlayerStyle.BAR -> MiniPlayer(shownPlayer, song, queueActive, onOpen = openPlayer, onClose = dismissPlayer, hidden = playerSheet.isCovering)
                                        MiniPlayerStyle.CARD -> MiniPlayerCard(shownPlayer, song, queueActive, onOpen = openPlayer, onClose = dismissPlayer, hidden = playerSheet.isCovering)
                                    }
                                },
                                full = {
                                    val song = shownSong ?: return@PlayerSheet
                                    val favorites by playlists.favoriteKeys.collectAsStateWithLifecycle()
                                    // The playing song as the library has it, to share its file (see planShare).
                                    val shareable by produceState<Song?>(null, song.key) {
                                        value = library.song(song.key)?.takeUnless { it.isCueTrack }
                                    }
                                    val pitchFollowsSpeed by library.pitchFollowsSpeed.collectAsStateWithLifecycle()
                                    val loopTipSeen by library.loopTipSeen.collectAsStateWithLifecycle()
                                    PlayerScreen(
                                        nowPlaying = song,
                                        player = shownPlayer,
                                        isFavorite = { it in favorites },
                                        onToggleFavorite = { key -> scope.launch { playlists.toggleFavorite(key) } },
                                        queueActive = connection?.queueActive == true,
                                        onClearQueue = { connection?.clearQueue() },
                                        onClose = { scope.launch { playerSheet.collapse() } },
                                        onQueue = { openFromPlayer(QueueRoute) },
                                        onEqualizer = { openFromPlayer(EqualizerRoute) },
                                        onSleep = { sleepDialogOpen = true },
                                        playingFrom = playingFrom,
                                        onPlayingFrom = { openPlayingFrom() },
                                        lyricsViewModel = lyrics,
                                        pitchFollowsSpeed = pitchFollowsSpeed,
                                        onPitchFollowsSpeedChange = library::setPitchFollowsSpeed,
                                        loop = connection?.loop?.takeIf { it.songKey == song.key },
                                        onLoopButton = { connection?.pressLoopButton() },
                                        loopTipSeen = loopTipSeen,
                                        onLoopTipShown = library::setLoopTipSeen,
                                        onSections = { sectionsFor = SectionsRequest(song.key, song.title) },
                                        onShare = shareable?.let { file -> { shareSongs(context, listOf(file)) } },
                                    )
                                },
                            )
                        }
                    }

                    // The selection's bar, in the mini player's place above the bottom bar.
                    // The two trade places at once: the bar slides up from behind the bottom
                    // bar as the mini player slides down behind it, and back. Same motion as
                    // the mini player's (selectionBarsMotion, shared with the top bar), solid, and
                    // drawn after the player sheet, so it's in front of the mini player, not
                    // hidden behind it. Growing from its top edge, the bar's top shows first:
                    // it moves up as one piece, like the mini player. It starts once the
                    // list has said what it shows (a frame after the long press): before,
                    // the bar has no actions, and starting empty it would also grow sideways.
                    AnimatedVisibility(
                        visible = selection.barsShown,
                        enter = expandVertically(selectionBarsMotion(), expandFrom = Alignment.Top),
                        exit = shrinkVertically(selectionBarsMotion(), shrinkTowards = Alignment.Top),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            // Over the page only: beside the rail, on the bottom bar.
                            .padding(
                                start = with(density) { (if (railShown) railWidth else 0).toDp() },
                                bottom = with(density) { (if (barShown) bottomBarHeight else 0).toDp() },
                            )
                            .onSizeChanged { selectionBarHeight = it.height },
                        label = "selectionBar",
                    ) {
                        // At the screen's bottom (no bottom bar: a rail), it keeps clear of the system's bars.
                        selectionActions.Bar(
                            bottomInsets = !barShown,
                            // Blurred like the bottom bar, where it is.
                            haze = barsHaze.takeIf { barSeeThrough },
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
            selection = selection,
            onSections = { song -> sectionsFor = SectionsRequest(song.key, song.title, song) },
            onOpen = { open(it) },
        )

        selectionActions.Steps()

        SectionsHost(
            request = sectionsFor,
            onDismiss = { sectionsFor = null },
            connection = connection,
            playingKey = nowPlaying?.key,
            sections = sections,
        ) { scope.tell(snackbar, it) }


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
            // Kept or cancelled: the mini player slides back up (see miniShown).
            val keep = { closeConfirmOpen = false }
            AppDialog(
                title = stringResource(R.string.shell_close_player_title),
                onDismissRequest = { keep() },
                text = { Text(stringResource(R.string.shell_close_player_text, res.songCount(player?.mediaItemCount ?: 0))) },
                confirmButton = {
                    TextButton(onClick = {
                        closeConfirmOpen = false
                        closePlayer()
                    }) { Text(stringResource(R.string.action_close)) }
                },
                dismissButton = { TextButton(onClick = { keep() }) { Text(stringResource(R.string.action_cancel)) } },
            )
        }
    }

    BackHandler(enabled = backStack.size == 1 && openTab != homeTab) { selectTab(homeTab) }
    // What's over the page takes Back before the page does (see OverlayBackHandler).
    // Back shrinks the full player back to the mini player.
    OverlayBackHandler(enabled = showPlayer && playerSheet.isExpanded) { scope.launch { playerSheet.collapse() } }
    // Back ends a selection.
    OverlayBackHandler(enabled = selection.active) { selection.clear() }
    // Back closes the sidebar first.
    OverlayBackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
}

/** "All folders", "2 folders only · 1 folder excluded · shorter than 30 s skipped". */
private fun includeExcludeSummary(res: Resources, rules: List<FolderRule>, lengthLimit: LengthLimit): String {
    val includes = rules.count { it.include }
    val excludes = rules.size - includes
    return listOfNotNull(
        if (includes == 0) res.getString(R.string.folder_summary_all) else res.count(R.plurals.folder_summary_only, includes),
        if (excludes > 0) res.count(R.plurals.folder_summary_excluded, excludes) else null,
        // Only when limited: "30 s to 20 min", "At least 30 s"...
        if (lengthLimit != LengthLimit()) lengthLimitLabel(lengthLimit) else null,
    ).joinToString(" · ")
}

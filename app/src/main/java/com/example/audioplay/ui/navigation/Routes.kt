package com.example.audioplay.ui.navigation

import androidx.annotation.DrawableRes
import com.example.audioplay.data.ViewMode
import androidx.navigation3.runtime.NavKey
import com.example.audioplay.R
import kotlinx.serialization.Serializable
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/**
 * Every screen in the app is a Route. The back stack is a plain list of
 * routes (Navigation 3): opening a screen adds one, Back removes the last.
 *
 * Routes are @Serializable so the back stack survives the app being killed in
 * the background: Android saves it and rebuilds the same screens on return.
 * That is also why routes carry ids (an album id), not objects (an album).
 */
@Serializable
sealed interface Route : NavKey

/**
 * The pages the bottom bar can hold (see NavLayout): those in it sit side by
 * side in one pager on [HomeRoute]; the rest open on their own (see
 * [pageRoute]). In this order in the sidebar and in Settings → Navigation.
 *
 * [defaultView]: how the page shows until the user picks List or Grid in the ⋯
 * menu; null = always a list, with no choice (no covers worth a grid).
 */
@Serializable
enum class Tab(@StringRes val labelRes: Int, @DrawableRes val icon: Int, val defaultView: ViewMode? = null) {
    LIBRARY(R.string.tab_library, R.drawable.ic_library_music),
    PLAYLISTS(R.string.tab_playlists, R.drawable.ic_playlist_play),
    ARTISTS(R.string.tab_artists, R.drawable.ic_person, ViewMode.LIST),
    ALBUMS(R.string.tab_albums, R.drawable.ic_album, ViewMode.GRID),
    FOLDERS(R.string.tab_folders, R.drawable.ic_folder),
    GENRES(R.string.tab_genres, R.drawable.ic_guitar, ViewMode.LIST),
    FAVORITES(R.string.tab_favorites, R.drawable.ic_favorite),
    QUEUE(R.string.tab_queue, R.drawable.ic_queue_music),
    SEARCH(R.string.tab_search, R.drawable.ic_search),
}

/** The page's name, in the app's language. */
val Tab.label: String @Composable get() = stringResource(labelRes)

/** Where [tab] opens when it isn't in the bottom bar: a screen of its own, with Back. */
fun Tab.pageRoute(): Route = when (this) {
    Tab.FAVORITES -> FavoritesRoute
    Tab.QUEUE -> QueueRoute
    Tab.SEARCH -> SearchRoute()
    else -> PageRoute(this)
}

/**
 * The home screen with the five tabs. Always the first entry of the back
 * stack. Which tab shows isn't part of the route: switching tabs (tap or
 * swipe) isn't navigation history, so it isn't in the back stack.
 */
@Serializable data object HomeRoute : Route

/** A page that isn't in the bottom bar, on its own (see [pageRoute]). */
@Serializable data class PageRoute(val tab: Tab) : Route

/** [name] null = songs with no artist tag. */
@Serializable data class ArtistRoute(val name: String?) : Route

@Serializable data class AlbumRoute(val albumId: Long, val title: String?) : Route

@Serializable data class FolderRoute(val path: String) : Route

/** [name] null = songs with no genre tag. */
@Serializable data class GenreRoute(val name: String?) : Route

@Serializable data class PlaylistRoute(val playlistId: Long, val name: String) : Route

@Serializable data object FavoritesRoute : Route

@Serializable data object RecentRoute : Route

@Serializable data object TopRoute : Route

@Serializable data object QueueRoute : Route

/** [query]: what the search starts with (reopened from the player: the search a song was played from). */
@Serializable data class SearchRoute(val query: String = "") : Route

/** Settings → Include & exclude (folders, hidden songs, short audio). */
@Serializable data object IncludeExcludeRoute : Route

@Serializable data object SettingsRoute : Route

/** Settings → Navigation: the bottom bar's pages and the header button. */
@Serializable data object NavigationRoute : Route

@Serializable data object EqualizerRoute : Route

@Serializable data object AboutRoute : Route

/** About → Open source licenses. */
@Serializable data object LicensesRoute : Route

@Serializable data object SupportRoute : Route

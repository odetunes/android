package com.example.audioplay.ui.navigation

import androidx.annotation.DrawableRes
import com.example.audioplay.data.ViewMode
import androidx.navigation3.runtime.NavKey
import com.example.audioplay.R
import kotlinx.serialization.Serializable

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

/** The five bottom tabs, side by side in one pager on [HomeRoute]. */
@Serializable
/**
 * [defaultView]: how the tab shows until the user picks List or Grid in the ⋯
 * menu; null = always a list, with no choice (no covers worth a grid).
 */
enum class Tab(val label: String, @DrawableRes val icon: Int, val defaultView: ViewMode? = null) {
    LIBRARY("Library", R.drawable.ic_library_music),
    PLAYLISTS("Playlists", R.drawable.ic_playlist_play),
    ARTISTS("Artist", R.drawable.ic_person, ViewMode.LIST),
    ALBUMS("Album", R.drawable.ic_album, ViewMode.GRID),
    FOLDERS("Folder", R.drawable.ic_folder),
}

/**
 * The home screen with the five tabs. Always the first entry of the back
 * stack. Which tab shows isn't part of the route: switching tabs (tap or
 * swipe) isn't navigation history, so it isn't in the back stack.
 */
@Serializable data object HomeRoute : Route

/** [name] null = songs with no artist tag. */
@Serializable data class ArtistRoute(val name: String?) : Route

@Serializable data class AlbumRoute(val albumId: Long, val title: String?) : Route

@Serializable data class FolderRoute(val path: String) : Route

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

@Serializable data object EqualizerRoute : Route

@Serializable data object AboutRoute : Route

@Serializable data object SupportRoute : Route

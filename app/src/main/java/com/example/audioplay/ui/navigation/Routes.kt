package com.example.audioplay.ui.navigation

import androidx.annotation.DrawableRes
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

/** The five bottom tabs. Always the first entry of the back stack. */
@Serializable
enum class Tab(val label: String, @DrawableRes val icon: Int) {
    LIBRARY("Library", R.drawable.ic_library_music),
    PLAYLISTS("Playlists", R.drawable.ic_playlist_play),
    ARTISTS("Artist", R.drawable.ic_person),
    ALBUMS("Album", R.drawable.ic_album),
    FOLDERS("Folder", R.drawable.ic_folder),
}

@Serializable data class TabRoute(val tab: Tab) : Route

/** [name] null = songs with no artist tag. */
@Serializable data class ArtistRoute(val name: String?) : Route

@Serializable data class AlbumRoute(val albumId: Long, val title: String?) : Route

@Serializable data class FolderRoute(val path: String) : Route

@Serializable data class PlaylistRoute(val playlistId: Long, val name: String) : Route

@Serializable data object FavoritesRoute : Route

@Serializable data object RecentRoute : Route

@Serializable data object TopRoute : Route

@Serializable data object QueueRoute : Route

@Serializable data object SearchRoute : Route

@Serializable data object HiddenRoute : Route

@Serializable data object SettingsRoute : Route

/** The full player. */
@Serializable data object NowPlayingRoute : Route

@Serializable data object EqualizerRoute : Route

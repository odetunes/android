package com.example.audioplay.ui.navigation

import com.example.audioplay.data.Song
import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.example.audioplay.R
import androidx.annotation.StringRes
import com.example.audioplay.data.UiText

/**
 * Where in the app a list was played from: the player's header names it
 * ("Playing from album") and leads back to it. Sent to the playback service
 * with the list and saved with it (as [encode]'s text), so it's still known
 * after the app restarts. The names in @SerialName are what's saved: keep them.
 */
@Serializable
sealed interface PlaySource {
    @Serializable @SerialName("library")
    data object Library : PlaySource

    @Serializable @SerialName("album")
    data class Album(val albumId: Long, val title: String?) : PlaySource

    /** [name] null = songs with no artist tag. */
    @Serializable @SerialName("artist")
    data class Artist(val name: String?) : PlaySource

    @Serializable @SerialName("folder")
    data class Folder(val path: String) : PlaySource

    /** [name] null = songs with no genre tag. */
    @Serializable @SerialName("genre")
    data class Genre(val name: String?) : PlaySource

    /** [name] as it was then; the header shows the current one. */
    @Serializable @SerialName("playlist")
    data class Playlist(val playlistId: Long, val name: String) : PlaySource

    @Serializable @SerialName("favorites")
    data object Favorites : PlaySource

    @Serializable @SerialName("recent")
    data object Recent : PlaySource

    @Serializable @SerialName("top")
    data object Top : PlaySource

    @Serializable @SerialName("search")
    data class Search(val query: String) : PlaySource

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(source: PlaySource): String = json.encodeToString(serializer(), source)

        /** null if [text] is null or not a source this version knows. */
        fun decode(text: String?): PlaySource? = text?.let {
            try {
                json.decodeFromString(serializer(), it)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}

/**
 * Whether [other] is the same list: by id where there is one, as a playlist
 * may have been renamed (or an album retitled) since it was played.
 */
fun PlaySource.isSameList(other: PlaySource): Boolean = when {
    this is PlaySource.Playlist && other is PlaySource.Playlist -> playlistId == other.playlistId
    this is PlaySource.Album && other is PlaySource.Album -> albumId == other.albumId
    else -> this == other
}

/**
 * The player's header: [kind] (R.string.playing_from_album: "Playing from
 * album") over the list's [name].
 */
data class PlayingFrom(@StringRes val kind: Int, val name: UiText)

/**
 * What the header says for this source, or null if the list is gone (its
 * songs left the library, the playlist was deleted): the header is then
 * the plain "Now playing".
 *
 * @param songs the library (listed songs).
 * @param playlists every playlist's current name, by id.
 * @param topLabel the Top list's name ("Top 50").
 */
fun PlaySource.playingFrom(songs: List<Song>, playlists: Map<Long, String>, topLabel: UiText): PlayingFrom? = when (this) {
    PlaySource.Library -> PlayingFrom(R.string.playing_from, UiText.Res(R.string.tab_library))
    PlaySource.Favorites -> PlayingFrom(R.string.playing_from, UiText.Res(R.string.tab_favorites))
    PlaySource.Recent -> PlayingFrom(R.string.playing_from, UiText.Res(R.string.list_recent))
    PlaySource.Top -> PlayingFrom(R.string.playing_from, topLabel)
    is PlaySource.Search -> PlayingFrom(R.string.playing_from_search, UiText.Res(R.string.quoted, listOf(query)))
    is PlaySource.Playlist -> playlists[playlistId]?.let { PlayingFrom(R.string.playing_from_playlist, UiText.Plain(it)) }
    is PlaySource.Album ->
        PlayingFrom(R.string.playing_from_album, title?.let(UiText::Plain) ?: UiText.Res(R.string.unknown_album))
            .takeIf { songs.any { it.albumId == albumId } }
    is PlaySource.Artist ->
        PlayingFrom(R.string.playing_from_artist, name?.let(UiText::Plain) ?: UiText.Res(R.string.unknown_artist))
            .takeIf { songs.any { it.artist == name } }
    is PlaySource.Folder ->
        PlayingFrom(R.string.playing_from_folder, UiText.Plain(path.trimEnd('/').ifEmpty { path }))
            .takeIf { songs.any { it.folder == path } }
    is PlaySource.Genre ->
        PlayingFrom(R.string.playing_from_genre, name?.let(UiText::Plain) ?: UiText.Res(R.string.unknown_genre))
            .takeIf { songs.any { it.genre == name } }
}

/** The screen that shows this source's list; null for the Library tab (not a screen of its own). */
fun PlaySource.route(playlists: Map<Long, String>): Route? = when (this) {
    PlaySource.Library -> null
    PlaySource.Favorites -> FavoritesRoute
    PlaySource.Recent -> RecentRoute
    PlaySource.Top -> TopRoute
    is PlaySource.Search -> SearchRoute(query)
    is PlaySource.Playlist -> PlaylistRoute(playlistId, playlists[playlistId] ?: name)
    is PlaySource.Album -> AlbumRoute(albumId, title)
    is PlaySource.Artist -> ArtistRoute(name)
    is PlaySource.Folder -> FolderRoute(path)
    is PlaySource.Genre -> GenreRoute(name)
}


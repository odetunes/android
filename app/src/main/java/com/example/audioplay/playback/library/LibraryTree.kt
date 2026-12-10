package com.example.audioplay.playback.library

import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.example.audioplay.data.SearchIndex
import com.example.audioplay.data.Song
import com.example.audioplay.data.albumOrder
import com.example.audioplay.data.groupAlbums
import com.example.audioplay.data.groupArtists
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.audioplay.R
import com.example.audioplay.data.UiText

/** A playlist as the car lists it. */
data class PlaylistRef(val id: Long, val name: String, val songCount: Int)

/** What the browse tree reads: loaded on each request (see PlaybackService). */
interface LibrarySource {
    suspend fun songs(): List<Song>
    suspend fun playlists(): List<PlaylistRef>
    suspend fun playlistSongs(id: Long): List<Song>
    suspend fun favorites(): List<Song>
    suspend fun recent(): List<Song>
}

/**
 * The library as Android Auto (and other media browsers) sees it:
 *
 *   root
 *   ├─ Playlists: Favorites, Recently played, then each playlist
 *   ├─ Albums (a grid of covers)
 *   ├─ Artists
 *   └─ Songs
 *
 * Every node and song has a media id. A song's is its list's id, [SEP], then
 * the song's key, so a song tapped in a list plays that list from there
 * ([playable]); in the player it's the plain key again, as everywhere else.
 * [SEP] can't be in a node id (or in practice a tag), and the key comes last,
 * so a key may hold any character.
 *
 * Main-safe: every request does its work on [Dispatchers.Default].
 *
 * [text] puts the app's own words (the lists' names, "Unknown artist",
 * counts) into the app's language: the service looks them up in its
 * resources.
 */
class LibraryTree(
    private val source: LibrarySource,
    private val artUri: (Song) -> Uri?,
    private val text: (UiText) -> String,
) {

    suspend fun item(id: String): MediaItem? = onDefault {
        when (id) {
            ROOT -> node(ROOT, text(UiText.Res(R.string.app_name)))
            PLAYLISTS -> node(PLAYLISTS, text(UiText.Res(R.string.auto_playlists)))
            ALBUMS -> node(ALBUMS, text(UiText.Res(R.string.auto_albums)), grid = true)
            ARTISTS -> node(ARTISTS, text(UiText.Res(R.string.auto_artists)))
            SONGS -> node(SONGS, text(UiText.Res(R.string.auto_songs)))
            FAVORITES -> node(FAVORITES, text(UiText.Res(R.string.auto_favorites)))
            RECENT -> node(RECENT, text(UiText.Res(R.string.auto_recent)))
            else -> when {
                SEP in id -> songs(id.substringBefore(SEP))?.let { list ->
                    val key = id.substringAfter(SEP)
                    list.firstOrNull { it.key == key }?.let { songItem(id.substringBefore(SEP), it) }
                }
                id.startsWith(PLAYLIST) -> source.playlists().firstOrNull { PLAYLIST + it.id == id }?.let { node(id, it.name) }
                id.startsWith(ALBUM) -> groupAlbums(source.songs()).firstOrNull { ALBUM + it.albumId == id }
                    ?.let { node(id, it.title ?: unknownAlbum, it.artist, artUri(it.cover)) }
                id.startsWith(ARTIST) -> groupArtists(source.songs()).firstOrNull { artistId(it.name) == id }
                    ?.let { node(id, it.name ?: unknownArtist, songCount(it.songCount), artUri(it.cover)) }
                else -> null
            }
        }
    }

    /** A node's children, or null if [parentId] isn't a node. */
    suspend fun children(parentId: String): List<MediaItem>? = onDefault {
        when (parentId) {
            ROOT -> listOf(PLAYLISTS, ALBUMS, ARTISTS, SONGS).map { item(it)!! }
            PLAYLISTS -> listOf(item(FAVORITES)!!, item(RECENT)!!) +
                source.playlists().map { node(PLAYLIST + it.id, it.name, songCount(it.songCount)) }
            ALBUMS -> groupAlbums(source.songs()).sortedBy { (it.title ?: "").lowercase() }
                .map { node(ALBUM + it.albumId, it.title ?: unknownAlbum, it.artist ?: variousArtists, artUri(it.cover)) }
            ARTISTS -> groupArtists(source.songs()).sortedBy { (it.name ?: "").lowercase() }
                .map { node(artistId(it.name), it.name ?: unknownArtist, songCount(it.songCount), artUri(it.cover)) }
            else -> songs(parentId)?.map { songItem(parentId, it) }
        }
    }

    /** The songs of a song list (a node whose children are songs), in play order. */
    suspend fun songs(listId: String): List<Song>? = onDefault {
        when {
            listId == SONGS -> source.songs().sortedBy { it.title.lowercase() }
            listId == FAVORITES -> source.favorites()
            listId == RECENT -> source.recent()
            listId.startsWith(PLAYLIST) -> listId.removePrefix(PLAYLIST).toLongOrNull()?.let { source.playlistSongs(it) }
            listId.startsWith(ALBUM) -> listId.removePrefix(ALBUM).toLongOrNull()
                ?.let { id -> albumOrder(source.songs().filter { it.albumId == id }) }
            listId.startsWith(ARTIST) -> source.songs().filter { artistId(it.artist) == listId }.sortedBy { it.title.lowercase() }
            listId.startsWith(SEARCH) -> search(listId.removePrefix(SEARCH)).songs
            else -> null
        }
    }

    /**
     * What a tapped song plays: its whole list, from that song. Null if [id]
     * isn't a song in a list.
     */
    suspend fun playable(id: String): Pair<List<Song>, Int>? = onDefault {
        if (SEP !in id) return@onDefault null
        val list = songs(id.substringBefore(SEP)) ?: return@onDefault null
        val index = list.indexOfFirst { it.key == id.substringAfter(SEP) }
        if (index < 0) null else list to index
    }

    /** The car's search box: matching albums and artists (to open), then songs. */
    suspend fun searchResults(query: String): List<MediaItem> = onDefault {
        val found = search(query)
        found.albums.map { node(ALBUM + it.albumId, it.title ?: unknownAlbum, it.artist ?: variousArtists, artUri(it.cover)) } +
            found.artists.map { node(artistId(it.name), it.name ?: unknownArtist, songCount(it.songCount), artUri(it.cover)) } +
            found.songs.map { songItem(SEARCH + query, it) }
    }

    /**
     * "Play … on Ode Tunes": an artist or album named exactly, else every
     * matching song. A blank query (just "play music") plays the whole library.
     */
    suspend fun voiceSearch(query: String): List<Song> = onDefault {
        val songs = source.songs()
        if (query.isBlank()) return@onDefault songs.sortedBy { it.title.lowercase() }
        val wanted = SearchIndex.fold(query.trim())
        songs.filter { it.artist?.let(SearchIndex::fold) == wanted }.takeIf { it.isNotEmpty() }?.let { return@onDefault it }
        songs.filter { it.album?.let(SearchIndex::fold) == wanted }.takeIf { it.isNotEmpty() }?.let { return@onDefault albumOrder(it) }
        search(query).songs
    }

    /**
     * Runs [block] off the main thread: grouping, sorting and searching a
     * whole library is too slow for it, and media browsers ask on it.
     */
    private suspend fun <T> onDefault(block: suspend CoroutineScope.() -> T): T = withContext(Dispatchers.Default, block)

    private suspend fun search(query: String) = source.songs().let { SearchIndex(it, groupAlbums(it), groupArtists(it)).query(query) }

    @OptIn(UnstableApi::class)
    private fun node(id: String, title: String, subtitle: String? = null, art: Uri? = null, grid: Boolean = false): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setArtworkUri(art)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .apply {
                        // Its children (the albums) shown as a grid of covers.
                        if (grid) setExtras(Bundle().apply {
                            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
                        })
                    }
                    .build(),
            )
            .build()

    private fun songItem(listId: String, song: Song): MediaItem =
        MediaItem.Builder()
            .setMediaId(listId + SEP + song.key)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .setAlbumTitle(song.album)
                    .setArtworkUri(artUri(song))
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build(),
            )
            .build()

    private fun songCount(n: Int) = text(UiText.Count(R.plurals.count_songs, n))

    private val unknownAlbum get() = text(UiText.Res(R.string.unknown_album))
    private val unknownArtist get() = text(UiText.Res(R.string.unknown_artist))
    private val variousArtists get() = text(UiText.Res(R.string.various_artists))

    companion object {
        const val ROOT = "root"
        const val PLAYLISTS = "playlists"
        const val ALBUMS = "albums"
        const val ARTISTS = "artists"
        const val SONGS = "songs"
        const val FAVORITES = "favorites"
        const val RECENT = "recent"
        private const val PLAYLIST = "playlist:"
        private const val ALBUM = "album:"
        private const val ARTIST = "artist:"
        private const val SEARCH = "search:"

        /** Between a list's id and a song's key in a song's media id. */
        const val SEP = '\u001F'

        /** "artist:" alone for songs with no artist tag. */
        fun artistId(name: String?) = ARTIST + (name ?: "")
    }
}

package com.example.audioplay.playback.library

import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.example.audioplay.data.AlbumGroup
import com.example.audioplay.data.ArtistGroup
import com.example.audioplay.data.SearchIndex
import com.example.audioplay.data.SearchResults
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

/** What the browse tree reads, on each request (see PlaybackService). */
interface LibrarySource {
    /**
     * The library's songs. The same list (the same object) while the library
     * is unchanged lets the tree keep what it worked out from it (see Catalog).
     */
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
 * Main-safe: every request does its work on [Dispatchers.Default]. A car
 * asks for long lists a page at a time: only that page's items are made, and
 * the grouping, sorting and search index are kept between requests (Catalog).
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
                id.startsWith(ALBUM) -> catalog().albums.firstOrNull { ALBUM + it.albumId == id }
                    ?.let { node(id, it.title ?: unknownAlbum, it.artist, artUri(it.cover)) }
                id.startsWith(ARTIST) -> catalog().artists.firstOrNull { artistId(it.name) == id }?.let(::artistNode)
                else -> null
            }
        }
    }

    /**
     * A node's children, or null if [parentId] isn't a node: page [page] of
     * [pageSize] (the default: all of them).
     */
    suspend fun children(parentId: String, page: Int = 0, pageSize: Int = Int.MAX_VALUE): List<MediaItem>? = onDefault {
        when (parentId) {
            ROOT -> listOf(PLAYLISTS, ALBUMS, ARTISTS, SONGS).page(page, pageSize).map { item(it)!! }
            PLAYLISTS -> (listOf(item(FAVORITES)!!, item(RECENT)!!) +
                source.playlists().map { node(PLAYLIST + it.id, it.name, songCount(it.songCount)) }).page(page, pageSize)
            ALBUMS -> catalog().albumsByTitle.page(page, pageSize).map(::albumNode)
            ARTISTS -> catalog().artistsByName.page(page, pageSize).map(::artistNode)
            else -> songs(parentId)?.page(page, pageSize)?.map { songItem(parentId, it) }
        }
    }

    /** The songs of a song list (a node whose children are songs), in play order. */
    suspend fun songs(listId: String): List<Song>? = onDefault {
        when {
            listId == SONGS -> catalog().songsByTitle
            listId == FAVORITES -> source.favorites()
            listId == RECENT -> source.recent()
            listId.startsWith(PLAYLIST) -> listId.removePrefix(PLAYLIST).toLongOrNull()?.let { source.playlistSongs(it) }
            listId.startsWith(ALBUM) -> listId.removePrefix(ALBUM).toLongOrNull()
                ?.let { id -> albumOrder(catalog().songs.filter { it.albumId == id }) }
            listId.startsWith(ARTIST) -> catalog().songsByTitle.filter { artistId(it.artist) == listId }
            listId.startsWith(SEARCH) -> catalog().search(listId.removePrefix(SEARCH)).songs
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

    /** How many results the car's search box has for [query] (see searchResults). */
    suspend fun searchCount(query: String): Int = onDefault {
        catalog().search(query).let { it.albums.size + it.artists.size + it.songs.size }
    }

    /**
     * The car's search box: matching albums and artists (to open), then songs;
     * page [page] of [pageSize] (the default: all of them).
     */
    suspend fun searchResults(query: String, page: Int = 0, pageSize: Int = Int.MAX_VALUE): List<MediaItem> = onDefault {
        val found = catalog().search(query)
        (found.albums + found.artists + found.songs).page(page, pageSize).map {
            when (it) {
                is AlbumGroup -> albumNode(it)
                is ArtistGroup -> artistNode(it)
                else -> songItem(SEARCH + query, it as Song)
            }
        }
    }

    /**
     * "Play … on Ode Tunes": an artist or album named exactly, else every
     * matching song. A blank query (just "play music") plays the whole library.
     */
    suspend fun voiceSearch(query: String): List<Song> = onDefault {
        val catalog = catalog()
        val songs = catalog.songs
        if (query.isBlank()) return@onDefault catalog.songsByTitle
        val wanted = SearchIndex.fold(query.trim())
        songs.filter { it.artist?.let(SearchIndex::fold) == wanted }.takeIf { it.isNotEmpty() }?.let { return@onDefault it }
        songs.filter { it.album?.let(SearchIndex::fold) == wanted }.takeIf { it.isNotEmpty() }?.let { return@onDefault albumOrder(it) }
        catalog.search(query).songs
    }

    /**
     * Runs [block] off the main thread: grouping, sorting and searching a
     * whole library is too slow for it, and media browsers ask on it.
     */
    private suspend fun <T> onDefault(block: suspend CoroutineScope.() -> T): T = withContext(Dispatchers.Default, block)

    /**
     * What the tree works out from the library's songs, each part when first
     * needed, kept until the source gives another list.
     */
    private class Catalog(val songs: List<Song>) {
        val albums by lazy { groupAlbums(songs) }
        val artists by lazy { groupArtists(songs) }
        val songsByTitle by lazy { songs.sortedBy { it.title.lowercase() } }
        val albumsByTitle by lazy { albums.sortedBy { (it.title ?: "").lowercase() } }
        val artistsByName by lazy { artists.sortedBy { (it.name ?: "").lowercase() } }
        private val index by lazy { SearchIndex(songs, albums, artists) }

        // The car asks for a search's count, then its pages: one search for all.
        @Volatile private var last: Pair<String, SearchResults>? = null

        fun search(query: String): SearchResults =
            last?.takeIf { it.first == query }?.second ?: index.query(query).also { last = query to it }
    }

    @Volatile private var catalog: Catalog? = null

    private suspend fun catalog(): Catalog {
        val songs = source.songs()
        return catalog?.takeIf { it.songs === songs } ?: Catalog(songs).also { catalog = it }
    }

    private fun <T> List<T>.page(page: Int, pageSize: Int): List<T> {
        val from = page.toLong() * pageSize
        return if (from >= size) emptyList() else subList(from.toInt(), minOf(size.toLong(), from + pageSize).toInt())
    }

    private fun albumNode(album: AlbumGroup) =
        node(ALBUM + album.albumId, album.title ?: unknownAlbum, album.artist ?: variousArtists, artUri(album.cover))

    private fun artistNode(artist: ArtistGroup) =
        node(artistId(artist.name), artist.name ?: unknownArtist, songCount(artist.songCount), artUri(artist.cover))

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

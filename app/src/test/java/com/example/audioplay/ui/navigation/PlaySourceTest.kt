package com.example.audioplay.ui.navigation

import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.data.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaySourceTest {

    private fun song(artist: String?, albumId: Long, folder: String, genre: String? = null) = Song(
        key = "k$albumId$folder", mediaStoreId = 0, title = "t", artist = artist, album = "a",
        albumId = albumId, durationMs = 1000, dateAddedSec = 0, folder = folder, year = null, track = null, bitrate = null,
        genre = genre,
    )

    private val library = listOf(song("M83", 7, "Music/Live/", genre = "Synthpop"), song(null, 8, "Music/"))
    private val playlists = mapOf(3L to "Road trip (renamed)")
    private val top = UiText.Res(R.string.list_top, listOf(50))

    private fun header(source: PlaySource) = source.playingFrom(library, playlists, top)

    @Test
    fun `every kind reads back as it was saved`() {
        val all = listOf(
            PlaySource.Library, PlaySource.Favorites, PlaySource.Recent, PlaySource.Top,
            PlaySource.Album(7, "Hurry Up"), PlaySource.Album(9, null), PlaySource.Artist(null),
            PlaySource.Artist("M83"), PlaySource.Folder("Music/Live/"), PlaySource.Playlist(3, "Road trip"),
            PlaySource.Search("daft"), PlaySource.Genre("Synthpop"), PlaySource.Genre(null),
        )
        all.forEach { assertEquals(it, PlaySource.decode(PlaySource.encode(it))) }
    }

    @Test
    fun `unknown or damaged text is no source`() {
        assertNull(PlaySource.decode(null))
        assertNull(PlaySource.decode(""))
        assertNull(PlaySource.decode("""{"type":"from-a-later-version"}"""))
        assertNull(PlaySource.decode("not json"))
    }

    @Test
    fun `the header names the kind of list and the list`() {
        assertEquals(PlayingFrom(R.string.playing_from_album, UiText.Plain("Hurry Up")), header(PlaySource.Album(7, "Hurry Up")))
        assertEquals(PlayingFrom(R.string.playing_from_artist, UiText.Plain("M83")), header(PlaySource.Artist("M83")))
        assertEquals(PlayingFrom(R.string.playing_from_artist, UiText.Res(R.string.unknown_artist)), header(PlaySource.Artist(null)))
        assertEquals(PlayingFrom(R.string.playing_from_folder, UiText.Plain("Music/Live")), header(PlaySource.Folder("Music/Live/")))
        assertEquals(PlayingFrom(R.string.playing_from_genre, UiText.Plain("Synthpop")), header(PlaySource.Genre("Synthpop")))
        assertEquals(PlayingFrom(R.string.playing_from_genre, UiText.Res(R.string.unknown_genre)), header(PlaySource.Genre(null)))
        assertEquals(PlayingFrom(R.string.playing_from_search, UiText.Res(R.string.quoted, listOf("daft"))), header(PlaySource.Search("daft")))
        assertEquals(PlayingFrom(R.string.playing_from, UiText.Res(R.string.tab_library)), header(PlaySource.Library))
        assertEquals(PlayingFrom(R.string.playing_from, top), header(PlaySource.Top))
    }

    @Test
    fun `a playlist shows its current name`() {
        assertEquals(PlayingFrom(R.string.playing_from_playlist, UiText.Plain("Road trip (renamed)")), header(PlaySource.Playlist(3, "Road trip")))
    }

    @Test
    fun `a list that's gone has no header`() {
        assertNull(header(PlaySource.Playlist(4, "Deleted")))
        assertNull(header(PlaySource.Album(99, "Gone")))
        assertNull(header(PlaySource.Artist("Nobody")))
        assertNull(header(PlaySource.Folder("Music/Gone/")))
        assertNull(header(PlaySource.Genre("Polka")))
    }

    @Test
    fun `each source opens its screen, the Library tab none`() {
        assertNull(PlaySource.Library.route(playlists))
        assertEquals(PlaylistRoute(3, "Road trip (renamed)"), PlaySource.Playlist(3, "Road trip").route(playlists))
        assertEquals(AlbumRoute(7, "Hurry Up"), PlaySource.Album(7, "Hurry Up").route(playlists))
        assertEquals(SearchRoute("daft"), PlaySource.Search("daft").route(playlists))
        assertEquals(FavoritesRoute, PlaySource.Favorites.route(playlists))
        assertEquals(GenreRoute("Synthpop"), PlaySource.Genre("Synthpop").route(playlists))
        assertEquals(GenreRoute(null), PlaySource.Genre(null).route(playlists))
    }

    @Test
    fun `the same playlist or album matches by id, whatever its name now`() {
        assertTrue(PlaySource.Playlist(3, "Old").isSameList(PlaySource.Playlist(3, "New")))
        assertTrue(PlaySource.Album(7, "A").isSameList(PlaySource.Album(7, null)))
        assertFalse(PlaySource.Playlist(3, "X").isSameList(PlaySource.Playlist(4, "X")))
        assertFalse(PlaySource.Search("daft").isSameList(PlaySource.Search("daf")))
        assertFalse(PlaySource.Favorites.isSameList(PlaySource.Recent))
    }
}

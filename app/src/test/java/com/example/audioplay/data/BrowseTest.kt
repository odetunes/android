package com.example.audioplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrowseTest {

    private var nextId = 0L
    private fun song(
        title: String,
        artist: String? = "A",
        album: String? = "Al",
        albumId: Long = 1,
        added: Long = 0,
        duration: Long = 1000,
        year: Int? = null,
        track: Int? = null,
        folder: String = "Music/",
        genre: String? = null,
    ) = Song(
        key = "k${nextId}", mediaStoreId = nextId++, title = title, artist = artist, album = album,
        albumId = albumId, durationMs = duration, dateAddedSec = added, folder = folder, year = year, track = track,
        bitrate = null, genre = genre,
    )

    private fun List<Song>.titles() = map { it.title }

    // Sorting

    @Test fun `alphabetical ignores case and accents`() {
        val songs = listOf(song("zeta"), song("Émile"), song("alpha"), song("Echo"))
        assertEquals(listOf("alpha", "Echo", "Émile", "zeta"), songs.sortedBy(SortOrder.DEFAULT, SortKeysFor.songs).titles())
    }

    @Test fun `descending reverses, ties broken alphabetically`() {
        val songs = listOf(song("b", added = 5), song("a", added = 5), song("c", added = 9))
        val sorted = songs.sortedBy(SortOrder(SortField.DATE_ADDED, ascending = false), SortKeysFor.songs)
        assertEquals(listOf("c", "a", "b"), sorted.titles())
    }

    @Test fun `unknown release year sorts last in both directions`() {
        val songs = listOf(song("none"), song("old", year = 1970), song("new", year = 2020))
        assertEquals(listOf("old", "new", "none"), songs.sortedBy(SortOrder(SortField.RELEASE_DATE, true), SortKeysFor.songs).titles())
        assertEquals(listOf("new", "old", "none"), songs.sortedBy(SortOrder(SortField.RELEASE_DATE, false), SortKeysFor.songs).titles())
    }

    @Test fun `sort order survives being stored`() {
        val order = SortOrder(SortField.DURATION, ascending = false)
        assertEquals(order, SortOrder.decode(order.encode()))
        assertNull(SortOrder.decode("NOT_A_FIELD:asc"))
        assertNull(SortOrder.decode(null))
    }

    // Grouping

    @Test fun `album with one artist shows it, mixed artists show none`() {
        val albums = groupAlbums(
            listOf(
                song("a", artist = "X", albumId = 1), song("b", artist = "X", albumId = 1),
                song("c", artist = "X", albumId = 2), song("d", artist = "Y", albumId = 2),
            ),
        ).associateBy { it.albumId }
        assertEquals("X", albums.getValue(1).artist)
        assertNull(albums.getValue(2).artist) // "Various artists"
        assertEquals(2, albums.getValue(2).songCount)
    }

    @Test fun `album order follows disc and track, untracked last`() {
        val songs = listOf(song("untracked"), song("d2t1", track = 2001), song("d1t2", track = 1002), song("d1t1", track = 1001))
        assertEquals(listOf("d1t1", "d1t2", "d2t1", "untracked"), albumOrder(songs).titles())
    }

    @Test fun `album cover is its first track`() {
        val album = groupAlbums(listOf(song("second", track = 2), song("first", track = 1))).single()
        assertEquals("first", album.cover.title)
    }

    @Test fun `genres group by name, untagged songs together`() {
        val genres = groupGenres(
            listOf(
                song("a", genre = "Jazz", added = 5), song("b", genre = "Jazz", added = 9),
                song("c", genre = null), song("d", genre = null), song("e", genre = "Rock"),
            ),
        ).associateBy { it.name }
        assertEquals(setOf("Jazz", null, "Rock"), genres.keys)
        assertEquals(2, genres.getValue("Jazz").songCount)
        assertEquals(9L, genres.getValue("Jazz").latestAddedSec)
        assertEquals(2, genres.getValue(null).songCount)
    }

    @Test fun `artists group untagged songs together`() {
        val artists = groupArtists(listOf(song("a", artist = null), song("b", artist = null), song("c", artist = "X")))
        assertEquals(2, artists.single { it.name == null }.songCount)
    }

    @Test fun `folder name is the last part of its path`() {
        val folder = groupFolders(listOf(song("a", folder = "Music/Live/"), song("b", folder = "Music/Live/"))).single()
        assertEquals("Live", folder.name)
        assertEquals(2, folder.songCount)
    }

    // Search

    @Test fun `search ignores case and accents and needs every word`() {
        val songs = listOf(
            song("Halo", artist = "Beyoncé", album = "I Am... Sasha Fierce", albumId = 1),
            song("Bohemian Rhapsody", artist = "Queen", album = "Live Aid", albumId = 2),
            song("Love of My Life", artist = "Queen", album = "A Night at the Opera", albumId = 3),
        )
        val index = SearchIndex(songs, groupAlbums(songs), groupArtists(songs))

        assertEquals(listOf("Halo"), index.query("beyonce").songs.titles())
        assertEquals(listOf("Bohemian Rhapsody"), index.query("queen live").songs.titles())
        assertEquals(listOf("Live Aid"), index.query("queen live").albums.map { it.title })
        assertEquals(listOf("Queen"), index.query("QUEEN").artists.map { it.name })
        assertEquals(SearchResults.NONE, index.query("   "))
    }
}

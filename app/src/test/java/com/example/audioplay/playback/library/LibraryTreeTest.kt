package com.example.audioplay.playback.library

import com.example.audioplay.data.Song
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryTreeTest {

    private fun song(key: String, title: String, artist: String? = null, album: String? = null, albumId: Long = 0, track: Int? = null) =
        Song(key, 0, title, artist, album, albumId, 1000, 0, "Music/", null, track, null)

    private val a1 = song("k/1", "Zebra", "Queen", "Live", albumId = 7, track = 2)
    private val a2 = song("k|2", "Apple", "Queen", "Live", albumId = 7, track = 1)
    private val b = song("k3", "Mango", "Abba", "Gold", albumId = 8)
    private val untagged = song("k4", "Hum")

    private val tree = LibraryTree(
        object : LibrarySource {
            override suspend fun songs() = listOf(a1, a2, b, untagged)
            override suspend fun playlists() = listOf(PlaylistRef(5, "Road trip", 2))
            override suspend fun playlistSongs(id: Long) = if (id == 5L) listOf(b, a1) else emptyList()
            override suspend fun favorites() = listOf(b)
            override suspend fun recent() = listOf(a2)
        },
        artUri = { null },
        text = { it.toString() },
    )

    private fun inList(list: String, key: String) = list + LibraryTree.SEP + key

    @Test fun `a song tapped in an album plays the album in track order from it`() = runTest {
        val (songs, index) = tree.playable(inList("album:7", "k/1"))!!
        assertEquals(listOf(a2, a1), songs)
        assertEquals(1, index)
    }

    @Test fun `keys may hold any character`() = runTest {
        assertEquals(listOf(b, a1) to 1, tree.playable(inList("playlist:5", "k/1")))
        assertEquals(a2, tree.playable(inList("songs", "k|2"))!!.let { it.first[it.second] })
    }

    @Test fun `songs with no artist have their own artist list`() = runTest {
        assertEquals(listOf(untagged), tree.songs(LibraryTree.artistId(null)))
    }

    @Test fun `playlists list Favorites, Recently played, then the playlists`() = runTest {
        assertEquals(listOf("favorites", "recent", "playlist:5"), tree.children(LibraryTree.PLAYLISTS)!!.map { it.mediaId })
    }

    @Test fun `a page of a list is that part of it`() = runTest {
        val all = tree.children(LibraryTree.SONGS)!!.map { it.mediaId }
        assertEquals(all.subList(2, 4), tree.children(LibraryTree.SONGS, page = 1, pageSize = 2)!!.map { it.mediaId })
        assertEquals(emptyList<String>(), tree.children(LibraryTree.SONGS, page = 2, pageSize = 2)!!.map { it.mediaId })
    }

    @Test fun `search counts albums, artists and songs, and pages through them in that order`() = runTest {
        assertEquals(4, tree.searchCount("queen"))
        assertEquals(listOf("album:7", "artist:Queen"), tree.searchResults("queen", page = 0, pageSize = 2).map { it.mediaId })
    }

    @Test fun `a song not in its list, or not a song, plays nothing`() = runTest {
        assertNull(tree.playable(inList("album:8", "k/1")))
        assertNull(tree.playable("albums"))
    }

    @Test fun `voice search prefers an exact artist, then album, then any match`() = runTest {
        assertEquals(listOf(a1, a2), tree.voiceSearch("queen"))
        assertEquals(listOf(a2, a1), tree.voiceSearch("Live"))
        assertEquals(listOf(b), tree.voiceSearch("mang"))
        assertEquals(4, tree.voiceSearch(" ").size) // "play music": everything
    }
}

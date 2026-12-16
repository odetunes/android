package com.example.audioplay.ui.search

import com.example.audioplay.data.SearchIndex
import com.example.audioplay.data.SearchResults
import com.example.audioplay.data.Song
import com.example.audioplay.data.groupAlbums
import com.example.audioplay.data.groupArtists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the Search screen finds for what's typed (SearchIndex, which the screen queries). */
class SearchMatchingTest {

    private fun song(key: String, title: String, artist: String?, album: String?, albumId: Long) = Song(
        key = key, mediaStoreId = 1, title = title, artist = artist, album = album, albumId = albumId,
        durationMs = 1, dateAddedSec = 0, folder = "Music/", year = null, track = null, bitrate = null,
    )

    private val songs = listOf(
        song("1", "Halo", "Beyoncé", "I Am... Sasha Fierce", 1),
        song("2", "Crazy in Love", "Beyoncé", "Dangerously in Love", 2),
        song("3", "Bohemian Rhapsody", "Queen", "A Night at the Opera", 3),
        song("4", "We Will Rock You (Live)", "Queen", "Live Killers", 4),
        song("5", "Untitled", null, null, 5),
        song("6", "Ágætis byrjun", "Sigur Rós", "Ágætis byrjun", 6),
    )
    private val index = SearchIndex(songs, groupAlbums(songs), groupArtists(songs))

    private fun SearchResults.songKeys() = this.songs.map { it.key }

    @Test fun `nothing typed, or only spaces, finds nothing`() {
        assertEquals(SearchResults.NONE, index.query(""))
        assertEquals(SearchResults.NONE, index.query("   "))
        assertTrue(index.query(" ").isEmpty)
    }

    @Test fun `case doesn't matter`() {
        assertEquals(listOf("3"), index.query("BOHEMIAN").songKeys())
        assertEquals(listOf("3"), index.query("bohemian rhapsody").songKeys())
    }

    @Test fun `accents don't matter, either way`() {
        assertEquals(listOf("1", "2"), index.query("beyonce").songKeys())
        assertEquals(listOf("1", "2"), index.query("BEYONCÉ").songKeys())
        assertEquals(listOf("6"), index.query("agætis").songKeys())
        assertEquals(listOf("6"), index.query("sigur ros").songKeys())
    }

    @Test fun `an accent typed as a separate mark matches the same`() {
        // "é" as e + combining acute, as some keyboards send it.
        assertEquals(listOf("1", "2"), index.query("Beyoncé").songKeys())
    }

    @Test fun `every word must match, anywhere in the song`() {
        assertEquals(listOf("4"), index.query("queen live").songKeys())
        assertEquals(listOf("4"), index.query("live queen").songKeys())
        assertEquals(emptyList<String>(), index.query("queen halo").songKeys())
    }

    @Test fun `a word matches inside another, not only at its start`() {
        assertEquals(listOf("3"), index.query("hemian").songKeys())
    }

    @Test fun `a song matches on its title, artist or album`() {
        assertEquals(listOf("1"), index.query("halo").songKeys())
        assertEquals(listOf("3", "4"), index.query("queen").songKeys())
        assertEquals(listOf("3"), index.query("opera").songKeys())
    }

    @Test fun `extra spaces between words are ignored`() {
        assertEquals(listOf("4"), index.query("  queen    live ").songKeys())
    }

    @Test fun `albums match on title or artist, artists on their name`() {
        val r = index.query("love")
        assertEquals(listOf(2L), r.albums.map { it.albumId })
        assertEquals(emptyList<String?>(), r.artists.map { it.name })
        val queen = index.query("queen")
        assertEquals(listOf(3L, 4L), queen.albums.map { it.albumId })
        assertEquals(listOf("Queen"), queen.artists.map { it.name })
    }

    @Test fun `a song with no artist or album still matches on its title, and finds no unnamed group by chance`() {
        assertEquals(listOf("5"), index.query("untitled").songKeys())
        // The unknown artist and album aren't named "null".
        val r = index.query("null")
        assertTrue(r.isEmpty)
    }

    @Test fun `results keep the library's order`() {
        assertEquals(listOf("1", "2", "3", "6"), index.query("a").songKeys())
    }

    @Test fun `nothing matching is empty, not an error`() {
        val r = index.query("zzz")
        assertTrue(r.isEmpty)
        assertTrue(SearchIndex(emptyList(), emptyList(), emptyList()).query("a").isEmpty)
    }

    @Test fun `punctuation is matched as typed`() {
        assertEquals(listOf("4"), index.query("(live)").songKeys())
        assertEquals(listOf("1"), index.query("am...").songKeys())
    }

    @Test fun `folding lowercases and strips accents only`() {
        assertEquals("beyonce", SearchIndex.fold("Beyoncé"))
        assertEquals("sigur ros", SearchIndex.fold("Sigur Rós"))
        assertEquals("ægætis", SearchIndex.fold("ÆGÆTIS"))
    }
}

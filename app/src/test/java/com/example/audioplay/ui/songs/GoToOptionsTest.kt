package com.example.audioplay.ui.songs

import com.example.audioplay.data.Song
import com.example.audioplay.ui.navigation.PlaySource
import com.example.audioplay.ui.songs.SongAction.GO_TO_ALBUM
import com.example.audioplay.ui.songs.SongAction.GO_TO_ARTIST
import org.junit.Assert.assertEquals
import org.junit.Test

class GoToOptionsTest {

    private fun song(artist: String? = "M83", album: String? = "Hurry Up", albumId: Long = 7) = Song(
        key = "k", mediaStoreId = 0, title = "t", artist = artist, album = album,
        albumId = albumId, durationMs = 1000, dateAddedSec = 0, folder = "Music/", year = null, track = null, bitrate = null,
    )

    @Test fun `a song with an album and an artist offers both, album first`() {
        assertEquals(listOf(GO_TO_ALBUM, GO_TO_ARTIST), goToOptions(song(), from = null))
    }

    @Test fun `no album tag, no Go to album`() {
        assertEquals(listOf(GO_TO_ARTIST), goToOptions(song(album = null), from = null))
    }

    @Test fun `no artist tag, no Go to artist`() {
        assertEquals(listOf(GO_TO_ALBUM), goToOptions(song(artist = null), from = null))
    }

    @Test fun `neither tag, neither option`() {
        assertEquals(emptyList<SongAction>(), goToOptions(song(artist = null, album = null), from = null))
    }

    @Test fun `on the song's own album page, only Go to artist`() {
        assertEquals(listOf(GO_TO_ARTIST), goToOptions(song(), PlaySource.Album(7, "Hurry Up")))
    }

    @Test fun `on another album's page, both`() {
        assertEquals(listOf(GO_TO_ALBUM, GO_TO_ARTIST), goToOptions(song(), PlaySource.Album(8, "Hurry Up")))
    }

    @Test fun `on the song's own artist page, only Go to album`() {
        assertEquals(listOf(GO_TO_ALBUM), goToOptions(song(), PlaySource.Artist("M83")))
    }

    @Test fun `on another artist's page, both`() {
        assertEquals(listOf(GO_TO_ALBUM, GO_TO_ARTIST), goToOptions(song(), PlaySource.Artist("M83, Susanne Sundfør")))
    }

    @Test fun `other lists offer both`() {
        assertEquals(listOf(GO_TO_ALBUM, GO_TO_ARTIST), goToOptions(song(), PlaySource.Folder("Music/")))
        assertEquals(listOf(GO_TO_ALBUM, GO_TO_ARTIST), goToOptions(song(), PlaySource.Favorites))
    }
}

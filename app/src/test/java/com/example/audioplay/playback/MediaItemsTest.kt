package com.example.audioplay.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.Song
import com.example.audioplay.data.songUri
import com.example.audioplay.playback.crossfade.crossfadesInto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaItemsTest {

    private fun song(
        key: String = "k1",
        title: String = "Song",
        artist: String? = "Artist",
        album: String? = "Album",
        durationMs: Long = 200_000,
        track: Int? = null,
        mediaStoreId: Long? = 5,
        documentUri: String? = null,
        cueTrack: Int? = null,
        startMs: Long = 0,
        endMs: Long? = null,
    ) = Song(
        key = key, mediaStoreId = mediaStoreId, title = title, artist = artist, album = album, albumId = 1,
        durationMs = durationMs, dateAddedSec = 0, folder = "Music/", year = null, track = track, bitrate = null,
        documentUri = documentUri, cueTrack = cueTrack, startMs = startMs, endMs = endMs,
    )

    @Test fun `the song's key, address and tags go into the item`() {
        val item = song().toMediaItem()
        assertEquals("k1", item.mediaId)
        assertEquals(songUri(5), item.localConfiguration?.uri)
        assertEquals(songUri(5), item.requestMetadata.mediaUri)
        assertEquals("Song", item.mediaMetadata.title)
        assertEquals("Artist", item.mediaMetadata.artist)
        assertEquals("Album", item.mediaMetadata.albumTitle)
        assertEquals(200_000L, item.mediaMetadata.durationMs)
        assertEquals(true, item.mediaMetadata.isPlayable)
        assertEquals(false, item.mediaMetadata.isBrowsable)
    }

    @Test fun `no artwork is set, the player reads the file's own`() {
        val metadata = song().toMediaItem().mediaMetadata
        assertNull(metadata.artworkUri)
        assertNull(metadata.artworkData)
    }

    @Test fun `a song from a picked folder plays from its folder address`() {
        val address = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2Fa.flac"
        val item = song(mediaStoreId = null, documentUri = address).toMediaItem()
        assertEquals(Uri.parse(address), item.localConfiguration?.uri)
        assertEquals(Uri.parse(address), item.requestMetadata.mediaUri)
    }

    @Test fun `missing artist and album stay missing`() {
        val metadata = song(artist = null, album = null).toMediaItem().mediaMetadata
        assertNull(metadata.artist)
        assertNull(metadata.albumTitle)
    }

    @Test fun `disc and track come apart`() {
        val metadata = song(track = 2_013).toMediaItem().mediaMetadata
        assertEquals(2, metadata.discNumber)
        assertEquals(13, metadata.trackNumber)
    }

    @Test fun `a track without a disc number is disc 0`() {
        val metadata = song(track = 7).toMediaItem().mediaMetadata
        assertEquals(0, metadata.discNumber)
        assertEquals(7, metadata.trackNumber)
    }

    @Test fun `no track number leaves both unset`() {
        val metadata = song(track = null).toMediaItem().mediaMetadata
        assertNull(metadata.discNumber)
        assertNull(metadata.trackNumber)
    }

    @Test fun `an unknown length is left unset`() {
        assertNull(song(durationMs = 0).toMediaItem().mediaMetadata.durationMs)
        assertNull(song(durationMs = -1).toMediaItem().mediaMetadata.durationMs)
    }

    @Test fun `a whole file plays whole`() {
        assertEquals(MediaItem.ClippingConfiguration.UNSET, song().toMediaItem().clippingConfiguration)
    }

    @Test fun `one track of an album file plays only its part`() {
        val clip = song(cueTrack = 3, startMs = 61_000, endMs = 245_500).toMediaItem().clippingConfiguration
        assertEquals(61_000L, clip.startPositionMs)
        assertEquals(245_500L, clip.endPositionMs)
    }

    @Test fun `the album file's last track plays to the file's end`() {
        val clip = song(cueTrack = 9, startMs = 1_800_000, endMs = null).toMediaItem().clippingConfiguration
        assertEquals(1_800_000L, clip.startPositionMs)
        assertEquals(C.TIME_END_OF_SOURCE, clip.endPositionMs)
    }

    @Test fun `the first track of an album file starts at 0`() {
        val clip = song(cueTrack = 1, startMs = 0, endMs = 60_000).toMediaItem().clippingConfiguration
        assertEquals(0L, clip.startPositionMs)
        assertEquals(60_000L, clip.endPositionMs)
    }

    @Test fun `unicode tags pass through unchanged`() {
        val metadata = song(title = "Für Elise 🎹", artist = "ベートーヴェン").toMediaItem().mediaMetadata
        assertEquals("Für Elise 🎹", metadata.title)
        assertEquals("ベートーヴェン", metadata.artist)
    }

    @Test fun `an album's next track, as items, plays on without a crossfade`() {
        val one = song(key = "a", track = 1_003).toMediaItem()
        val next = song(key = "b", track = 1_004).toMediaItem()
        val otherDisc = song(key = "c", track = 2_004).toMediaItem()
        assertFalse(crossfadesInto(one, next, 200_000, 6_000))
        assertTrue(crossfadesInto(one, otherDisc, 200_000, 6_000))
        // Discless albums: both disc 0.
        assertFalse(crossfadesInto(song(key = "d", track = 3).toMediaItem(), song(key = "e", track = 4).toMediaItem(), 200_000, 6_000))
    }
}

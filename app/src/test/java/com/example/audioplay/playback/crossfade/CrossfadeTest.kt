package com.example.audioplay.playback.crossfade

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossfadeTest {

    @Test fun `fades are equal power and end where they should`() {
        val fadeIn = Fade.In(lengthUs = 6_000_000)
        val fadeOut = Fade.Out(endUs = 200_000_000, lengthUs = 6_000_000)
        assertEquals(0f, fadeIn.gain(0), 0.0001f)
        assertEquals(1f, fadeIn.gain(6_000_000), 0.0001f)
        assertEquals(1f, fadeOut.gain(194_000_000), 0.0001f)
        assertEquals(0f, fadeOut.gain(200_000_000), 0.0001f)
        // Halfway through, each at √½: their combined power stays level.
        val inMid = fadeIn.gain(3_000_000)
        val outMid = fadeOut.gain(197_000_000)
        assertEquals(1f, inMid * inMid + outMid * outMid, 0.001f)
    }

    @Test fun `a fade in is over once its length has played, a fade out never`() {
        assertFalse(Fade.In(1_000_000).isDoneAt(999_999))
        assertTrue(Fade.In(1_000_000).isDoneAt(1_000_000))
        assertFalse(Fade.Out(10_000_000, 1_000_000).isDoneAt(10_000_000))
    }

    private fun song(album: String?, disc: Int?, track: Int?, durationMs: Long? = 200_000, albumArtist: String? = null) = MediaItem.Builder()
        .setMediaMetadata(
            MediaMetadata.Builder().setAlbumTitle(album).setDiscNumber(disc).setTrackNumber(track)
                .setAlbumArtist(albumArtist).setDurationMs(durationMs).build(),
        )
        .build()

    @Test fun `an album's next track plays on without a fade`() {
        assertFalse(crossfadesInto(song("Live", 1, 3), song("Live", 1, 4), 200_000, 6_000))
        // Not the next track, another disc, or another album: a fade.
        assertTrue(crossfadesInto(song("Live", 1, 3), song("Live", 1, 7), 200_000, 6_000))
        assertTrue(crossfadesInto(song("Live", 1, 9), song("Live", 2, 10), 200_000, 6_000))
        assertTrue(crossfadesInto(song("Live", 1, 3), song("Gold", 1, 4), 200_000, 6_000))
        assertTrue(crossfadesInto(song(null, null, null), song(null, null, null), 200_000, 6_000))
    }

    @Test fun `a song too short to fade, or of unknown length, doesn't`() {
        assertFalse(crossfadesInto(song("A", null, null), song("B", null, null), 10_000, 6_000))
        assertFalse(crossfadesInto(song("A", null, null), song("B", null, null, 3_000), 200_000, 6_000))
        assertFalse(crossfadesInto(song("A", null, null), song("B", null, null, null), 200_000, 6_000))
    }

    @Test fun `fades past their ends stay at their limits`() {
        assertEquals(0f, Fade.In(1_000_000).gain(-500_000), 0f)
        assertEquals(1f, Fade.In(1_000_000).gain(5_000_000), 0f)
        assertEquals(0f, Fade.Out(10_000_000, 1_000_000).gain(12_000_000), 0f)
        assertEquals(1f, Fade.Out(10_000_000, 1_000_000).gain(0), 0f)
    }

    @Test fun `fades only rise in and only fall out`() {
        val fadeIn = Fade.In(6_000_000)
        val fadeOut = Fade.Out(endUs = 100_000_000, lengthUs = 6_000_000)
        val steps = (0..60).map { it * 100_000L }
        steps.zipWithNext().forEach { (a, b) ->
            assertTrue(fadeIn.gain(b) >= fadeIn.gain(a))
            assertTrue(fadeOut.gain(94_000_000 + b) <= fadeOut.gain(94_000_000 + a))
        }
    }

    @Test fun `songs exactly twice the fade long still fade`() {
        assertTrue(crossfadesInto(song("A", null, null), song("B", null, null, 12_000), 12_000, 6_000))
        assertFalse(crossfadesInto(song("A", null, null), song("B", null, null, 12_000), 11_999, 6_000))
        assertFalse(crossfadesInto(song("A", null, null), song("B", null, null, 11_999), 12_000, 6_000))
    }

    @Test fun `a song whose own length isn't known doesn't fade`() {
        assertFalse(crossfadesInto(song("A", null, null), song("B", null, null), C.TIME_UNSET, 6_000))
    }

    @Test fun `an unknown next length doesn't fade even with no fade length`() {
        assertFalse(crossfadesInto(song("A", null, null), song("B", null, null, null), 200_000, 0))
    }

    @Test fun `the same album title by another album artist is another album`() {
        assertTrue(crossfadesInto(song("Greatest Hits", 1, 3, albumArtist = "X"), song("Greatest Hits", 1, 4, albumArtist = "Y"), 200_000, 6_000))
        assertFalse(crossfadesInto(song("Greatest Hits", 1, 3, albumArtist = "X"), song("Greatest Hits", 1, 4, albumArtist = "X"), 200_000, 6_000))
        assertTrue(crossfadesInto(song("Greatest Hits", 1, 3, albumArtist = "X"), song("Greatest Hits", 1, 4), 200_000, 6_000))
    }

    @Test fun `songs with no album fade even with following track numbers`() {
        assertTrue(crossfadesInto(song(null, 1, 3), song(null, 1, 4), 200_000, 6_000))
    }

    @Test fun `an album's next track without disc numbers plays on without a fade`() {
        assertFalse(crossfadesInto(song("Live", null, 3), song("Live", null, 4), 200_000, 6_000))
        // Disc 0 is what a song without one gets (see toMediaItem).
        assertFalse(crossfadesInto(song("Live", 0, 3), song("Live", 0, 4), 200_000, 6_000))
        // One with a disc number and one without: not known to follow.
        assertTrue(crossfadesInto(song("Live", 1, 3), song("Live", null, 4), 200_000, 6_000))
    }

    @Test fun `the same album out of order, repeated, or without track numbers fades`() {
        assertTrue(crossfadesInto(song("Live", 1, 4), song("Live", 1, 3), 200_000, 6_000)) // backwards
        assertTrue(crossfadesInto(song("Live", 1, 4), song("Live", 1, 4), 200_000, 6_000)) // the same track again
        assertTrue(crossfadesInto(song("Live", 1, null), song("Live", 1, 4), 200_000, 6_000))
        assertTrue(crossfadesInto(song("Live", 1, 3), song("Live", 1, null), 200_000, 6_000))
    }

    @Test fun `a too-short next track of the same album doesn't fade either`() {
        assertFalse(crossfadesInto(song("Live", 1, 3), song("Live", 1, 4, 5_000), 200_000, 6_000))
    }
}

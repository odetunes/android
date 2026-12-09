package com.example.audioplay.playback.crossfade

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

    @Test fun `full volume outside the fade needs no work`() {
        assertTrue(Fade.In(1_000_000).isUnity(1_000_000, 2_000_000))
        assertFalse(Fade.In(1_000_000).isUnity(500_000, 1_500_000))
        assertTrue(Fade.Out(10_000_000, 1_000_000).isUnity(0, 9_000_000))
        assertFalse(Fade.Out(10_000_000, 1_000_000).isUnity(8_500_000, 9_500_000))
    }

    private fun song(album: String?, disc: Int?, track: Int?, durationMs: Long? = 200_000) = MediaItem.Builder()
        .setMediaMetadata(
            MediaMetadata.Builder().setAlbumTitle(album).setDiscNumber(disc).setTrackNumber(track)
                .setDurationMs(durationMs).build(),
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
}

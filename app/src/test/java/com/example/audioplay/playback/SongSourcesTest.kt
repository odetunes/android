package com.example.audioplay.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Test

class SongSourcesTest {

    @Test
    fun `a whole file's length is the library's`() {
        assertEquals(95_708_000L, fileLengthUs(item(95_708)))
        assertEquals(95_708_000L, fileLengthUs(part = false, durationMs = 95_708, fileDurationMs = null))
    }

    @Test
    fun `an unknown length stays unknown`() {
        assertEquals(C.TIME_UNSET, fileLengthUs(item(null)))
        assertEquals(C.TIME_UNSET, fileLengthUs(item(0)))
    }

    @Test
    fun `a cue sheet's track gives its whole file's length, not its own`() {
        assertEquals(3_600_000_000L, fileLengthUs(part = true, durationMs = 200_000, fileDurationMs = 3_600_000))
    }

    @Test
    fun `a cue sheet's track whose file's length is unknown gives none`() {
        assertEquals(C.TIME_UNSET, fileLengthUs(part = true, durationMs = 200_000, fileDurationMs = null))
        assertEquals(C.TIME_UNSET, fileLengthUs(part = true, durationMs = 200_000, fileDurationMs = 0))
        val clipped = MediaItem.Builder()
            .setMediaMetadata(MediaMetadata.Builder().setDurationMs(200_000).build())
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(60_000).build())
            .build()
        assertEquals(C.TIME_UNSET, fileLengthUs(clipped))
    }

    private fun item(durationMs: Long?) =
        MediaItem.Builder().setMediaMetadata(MediaMetadata.Builder().setDurationMs(durationMs).build()).build()
}

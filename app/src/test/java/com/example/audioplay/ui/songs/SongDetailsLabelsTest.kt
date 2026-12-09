package com.example.audioplay.ui.songs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongDetailsLabelsTest {

    @Test
    fun `track shows its disc only when there is one`() {
        assertEquals("Disc 1 · 2", trackLabel(1002))
        assertEquals("7", trackLabel(7))
    }

    @Test
    fun `sample rate in kHz, a decimal only when needed`() {
        assertEquals("44.1 kHz", sampleRateLabel(44_100))
        assertEquals("48 kHz", sampleRateLabel(48_000))
    }

    @Test
    fun `format from the extension`() {
        assertEquals("FLAC", formatLabel("external_primary/Music/a.song.flac"))
        assertNull(formatLabel("external_primary/Music/noext"))
    }
}

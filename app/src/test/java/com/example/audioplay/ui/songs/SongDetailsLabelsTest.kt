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
    fun `location drops the internal storage part, keeps an SD card's name`() {
        assertEquals("Music/a.mp3", locationLabel("external_primary/Music/a.mp3"))
        assertEquals("Music/a.mp3", locationLabel("/storage/emulated/0/Music/a.mp3"))
        assertEquals("1234-5678/Music/a.mp3", locationLabel("1234-5678/Music/a.mp3"))
    }

    @Test
    fun `format from the extension`() {
        assertEquals("FLAC", formatLabel("external_primary/Music/a.song.flac"))
        assertNull(formatLabel("external_primary/Music/noext"))
    }
}

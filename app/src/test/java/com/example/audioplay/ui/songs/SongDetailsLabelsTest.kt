package com.example.audioplay.ui.songs

import com.example.audioplay.R
import com.example.audioplay.data.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongDetailsLabelsTest {

    @Test
    fun `track shows its disc only when there is one`() {
        assertEquals(UiText.Res(R.string.song_track_disc, listOf(1, 2)), trackLabel(1002))
        assertEquals(UiText.Plain("7"), trackLabel(7))
    }

    @Test
    fun `sample rate in kHz, a decimal only when needed`() {
        assertEquals(UiText.Res(R.string.song_sample_rate, listOf("44.1")), sampleRateLabel(44_100))
        assertEquals(UiText.Res(R.string.song_sample_rate, listOf("48")), sampleRateLabel(48_000))
    }

    @Test
    fun `format from the extension`() {
        assertEquals("FLAC", formatLabel("external_primary/Music/a.song.flac"))
        assertNull(formatLabel("external_primary/Music/noext"))
    }
}

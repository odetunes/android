package com.example.audioplay.playback.gain

import androidx.media3.common.Metadata
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.example.audioplay.data.VolumeLevelling
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplayGainTest {

    private fun txxx(key: String, value: String) = TextInformationFrame("TXXX", key, listOf(value))

    @Test fun `reads ID3 TXXX frames, any case`() {
        val gain = ReplayGain.from(Metadata(txxx("replaygain_track_gain", "-6.20 dB"), txxx("REPLAYGAIN_TRACK_PEAK", "0.988")))
        assertEquals(ReplayGain(ReplayGain.Gain(-6.2f, 0.988f), null), gain)
    }

    @Test fun `reads Vorbis comments and M4A freeform atoms`() {
        assertEquals(-3.1f, ReplayGain.from(Metadata(VorbisComment("REPLAYGAIN_ALBUM_GAIN", "-3.10 dB")))!!.album!!.db, 0.001f)
        assertEquals(2.5f, ReplayGain.from(Metadata(InternalFrame("com.apple.iTunes", "replaygain_track_gain", "+2.50 dB")))!!.track!!.db, 0.001f)
    }

    @Test fun `Opus R128 values are moved to the ReplayGain level`() {
        // -512 / 256 = -2 dB against -23 LUFS = +3 dB against ReplayGain's level.
        assertEquals(3f, ReplayGain.from(Metadata(VorbisComment("R128_TRACK_GAIN", "-512")))!!.track!!.db, 0.001f)
    }

    @Test fun `no tags means no values`() {
        assertNull(ReplayGain.from(null))
        assertNull(ReplayGain.from(Metadata(txxx("COMMENT", "hi"))))
    }

    @Test fun `factor uses the mode's gain, else the other`() {
        val gain = ReplayGain(track = ReplayGain.Gain(-20f, null), album = null)
        assertEquals(0.1f, gain.factor(VolumeLevelling.TRACK), 0.0001f)
        assertEquals(0.1f, gain.factor(VolumeLevelling.ALBUM), 0.0001f)
        assertEquals(1f, gain.factor(VolumeLevelling.OFF), 0f)
    }

    @Test fun `a boost stops where the peak would clip`() {
        // +6 dB would double it, but its peak of 0.8 only leaves room for 1.25x.
        assertEquals(1.25f, ReplayGain(ReplayGain.Gain(6f, 0.8f), null).factor(VolumeLevelling.TRACK), 0.0001f)
    }
}

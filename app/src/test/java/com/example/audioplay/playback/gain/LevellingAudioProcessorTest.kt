package com.example.audioplay.playback.gain

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import com.example.audioplay.data.VolumeLevelling
import com.example.audioplay.playback.pcm16
import com.example.audioplay.playback.process
import com.example.audioplay.playback.start
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LevellingAudioProcessorTest {

    /** −6.02 dB: half the amplitude. */
    private val halfGain = ReplayGain(ReplayGain.Gain(-6.0206f, null), null)

    private val levelling = LevellingAudioProcessor().apply { mode = VolumeLevelling.TRACK }

    private fun playing(periodUid: Any?) = levelling.start(pcm16(2), periodUid)

    private fun assertNear(expected: IntArray, actual: ShortArray) {
        assertEquals(expected.size, actual.size)
        expected.indices.forEach { assertEquals("sample $it", expected[it].toDouble(), actual[it].toDouble(), 1.0) }
    }

    private fun assertUntouched(vararg samples: Int) =
        assertArrayEquals(ShortArray(samples.size) { samples[it].toShort() }, levelling.process(*samples))

    @Test fun `takes 16-bit PCM and puts out the same format`() {
        assertEquals(pcm16(2), LevellingAudioProcessor().configure(pcm16(2)))
    }

    @Test fun `refuses any other encoding`() {
        assertThrows(UnhandledAudioFormatException::class.java) {
            LevellingAudioProcessor().configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        }
    }

    @Test fun `a tagged song plays at its gain`() {
        levelling.noteStream("song A", halfGain)
        playing("song A")
        assertNear(intArrayOf(500, -500, 0, 16_000), levelling.process(1_000, -1_000, 0, 32_000))
    }

    @Test fun `off leaves a tagged song alone`() {
        levelling.noteStream("song A", halfGain)
        levelling.mode = VolumeLevelling.OFF
        playing("song A")
        assertUntouched(1_000, -1_000, 32_767)
    }

    @Test fun `a song without tags, or never noted, is left alone`() {
        levelling.noteStream("untagged", null)
        playing("untagged")
        assertUntouched(1_000, -32_768)
        playing("never noted")
        assertUntouched(1_000, -32_768)
        playing(null)
        assertUntouched(1_000, -32_768)
    }

    @Test fun `a song noted without a period is not kept`() {
        levelling.noteStream(null, halfGain)
        playing(null)
        assertUntouched(1_000)
    }

    @Test fun `the gain changes at the flush for the next song`() {
        levelling.noteStream("A", halfGain)
        levelling.noteStream("B", null)
        playing("A")
        assertNear(intArrayOf(500), levelling.process(1_000))
        playing("B")
        assertUntouched(1_000)
        playing("A") // a seek back into A
        assertNear(intArrayOf(500), levelling.process(1_000))
    }

    @Test fun `a new mode applies from the next buffer`() {
        val gains = ReplayGain(track = ReplayGain.Gain(-6.0206f, null), album = ReplayGain.Gain(-12.0412f, null))
        levelling.noteStream("A", gains)
        playing("A")
        assertNear(intArrayOf(500), levelling.process(1_000))
        levelling.mode = VolumeLevelling.ALBUM
        assertNear(intArrayOf(250), levelling.process(1_000))
        levelling.mode = VolumeLevelling.OFF
        assertUntouched(1_000)
    }

    @Test fun `album mode falls back to the track gain`() {
        levelling.mode = VolumeLevelling.ALBUM
        levelling.noteStream("A", halfGain)
        playing("A")
        assertNear(intArrayOf(500), levelling.process(1_000))
    }

    @Test fun `a boost that would overflow is held at the limit, not wrapped round`() {
        levelling.noteStream("A", ReplayGain(ReplayGain.Gain(12f, null), null))
        playing("A")
        assertArrayEquals(shortArrayOf(32_767, -32_768, 3_981), levelling.process(20_000, -20_000, 1_000))
    }

    @Test fun `noting a song again replaces its tags`() {
        levelling.noteStream("A", halfGain)
        levelling.noteStream("A", null)
        playing("A")
        assertUntouched(1_000)
    }

    @Test fun `only the 16 songs noted last are kept`() {
        (1..17).forEach { levelling.noteStream("song $it", halfGain) }
        playing("song 1")
        assertUntouched(1_000)
        playing("song 2")
        assertNear(intArrayOf(500), levelling.process(1_000))
        playing("song 17")
        assertNear(intArrayOf(500), levelling.process(1_000))
    }

    @Test fun `a reset forgets the song playing`() {
        levelling.noteStream("A", halfGain)
        playing("A")
        levelling.reset()
        levelling.configure(pcm16(2))
        assertUntouched(1_000)
    }

    @Test fun `an empty buffer puts out nothing`() {
        levelling.noteStream("A", halfGain)
        playing("A")
        assertTrue(levelling.process().isEmpty())
    }
}

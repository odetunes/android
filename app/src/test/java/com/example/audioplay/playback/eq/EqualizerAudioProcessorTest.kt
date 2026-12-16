package com.example.audioplay.playback.eq

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import com.example.audioplay.playback.pcm16
import com.example.audioplay.playback.process
import com.example.audioplay.playback.start
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerAudioProcessorTest {

    private fun settings(preampDb: Float = 0f, vararg gains: Pair<Int, Float>) = EqSettings(
        enabled = true,
        preampDb = preampDb,
        bands = EqSettings.BAND_FREQUENCIES_HZ.map { hz -> EqBand(hz, gains.toMap()[hz] ?: 0f) },
    )

    /** −6.02 dB: exactly half the amplitude. */
    private val half = settings(preampDb = -6.0206f)
    private val boosted = settings(0f, 1_000 to 9f)

    private fun processor(s: EqSettings, channels: Int = 1) = EqualizerAudioProcessor(s).apply { start(pcm16(channels)) }

    /** An impulse and some silence after it: the filters' ringing shows in the tail. */
    private val impulse = IntArray(64) { if (it == 0) 16_000 else 0 }

    private fun assertNear(expected: IntArray, actual: ShortArray) {
        assertEquals(expected.size, actual.size)
        expected.indices.forEach { assertEquals("sample $it", expected[it].toDouble(), actual[it].toDouble(), 1.0) }
    }

    @Test fun `takes 16-bit PCM and puts out the same format`() {
        val eq = EqualizerAudioProcessor()
        assertEquals(pcm16(2), eq.configure(pcm16(2)))
        assertTrue(eq.isActive)
    }

    @Test fun `refuses any other encoding`() {
        for (encoding in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_8BIT)) {
            assertThrows(UnhandledAudioFormatException::class.java) {
                EqualizerAudioProcessor().configure(AudioProcessor.AudioFormat(44_100, 2, encoding))
            }
        }
    }

    @Test fun `turned off passes every sample through untouched`() {
        val samples = intArrayOf(0, 1, -1, 12_345, -32_768, 32_767)
        val eq = processor(EqSettings.FLAT.copy(bands = EqSettings.FLAT.bands.map { it.copy(gainDb = 6f) }))
        assertArrayEquals(ShortArray(samples.size) { samples[it].toShort() }, eq.process(*samples))
    }

    @Test fun `on with everything at zero passes samples through untouched`() {
        val samples = intArrayOf(0, 7, -7, 32_767, -32_768)
        assertArrayEquals(ShortArray(samples.size) { samples[it].toShort() }, processor(settings()).process(*samples))
    }

    @Test fun `the preamp alone scales every sample`() {
        assertNear(intArrayOf(500, -500, 8_000, 0), processor(half).process(1_000, -1_000, 16_000, 0))
    }

    @Test fun `a boost that would overflow is held at the limit, not wrapped round`() {
        val out = processor(settings(preampDb = 12f)).process(20_000, -20_000, 32_767, -32_768)
        assertArrayEquals(shortArrayOf(32_767, -32_768, 32_767, -32_768), out)
    }

    @Test fun `new settings apply from the next buffer`() {
        val eq = processor(EqSettings.FLAT)
        assertArrayEquals(shortArrayOf(1_000), eq.process(1_000))
        eq.settings = half
        assertNear(intArrayOf(500), eq.process(1_000))
        eq.settings = EqSettings.FLAT
        assertArrayEquals(shortArrayOf(1_000), eq.process(1_000))
    }

    @Test fun `an empty buffer puts out nothing`() {
        assertEquals(0, processor(boosted).process().size)
    }

    @Test fun `each channel is filtered on its own`() {
        // Left gets an impulse, right silence: right must stay silent while left rings.
        val stereo = IntArray(impulse.size * 2) { if (it % 2 == 0) impulse[it / 2] else 0 }
        val out = processor(boosted, channels = 2).process(*stereo)
        assertTrue(out.filterIndexed { i, _ -> i % 2 == 1 }.all { it == 0.toShort() })
        assertTrue(out.filterIndexed { i, _ -> i % 2 == 0 }.drop(1).any { it != 0.toShort() })
    }

    @Test fun `a band's filter carries over between buffers, and a flush starts it fresh`() {
        val eq = processor(boosted)
        val first = eq.process(*impulse)
        // Straight on: the ringing from the first impulse is still there.
        assertFalse(first.contentEquals(eq.process(*impulse)))
        eq.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertArrayEquals(first, eq.process(*impulse))
    }

    @Test fun `a new sample rate takes effect at the flush`() {
        val eq = processor(boosted)
        eq.process(*impulse)
        eq.start(pcm16(sampleRate = 48_000))
        val fresh = EqualizerAudioProcessor(boosted).apply { start(pcm16(sampleRate = 48_000)) }
        assertArrayEquals(fresh.process(*impulse), eq.process(*impulse))
        // And it differs from 44.1 kHz, so the rate really changed.
        assertFalse(processor(boosted).process(*impulse).contentEquals(fresh.apply { flush(AudioProcessor.StreamMetadata.DEFAULT) }.process(*impulse)))
    }

    @Test fun `after a reset it starts fresh`() {
        val eq = processor(boosted)
        val first = eq.process(*impulse)
        eq.reset()
        eq.start(pcm16())
        assertArrayEquals(first, eq.process(*impulse))
    }
}

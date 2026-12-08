package com.example.audioplay.playback.eq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

class EqFilterBankTest {

    private val rate = 44_100

    private fun settings(vararg gains: Pair<Int, Float>, preampDb: Float = 0f) = EqSettings(
        enabled = true,
        preampDb = preampDb,
        bands = EqSettings.BAND_FREQUENCIES_HZ.map { hz -> EqBand(hz, gains.toMap()[hz] ?: 0f) },
    )

    /** Plays a sine at [hz] through the bank and returns how much louder (dB) it came out. */
    private fun gainAt(hz: Double, s: EqSettings): Double {
        val bank = EqFilterBank(rate, channelCount = 1).apply { set(s) }
        var peakIn = 0.0
        var peakOut = 0.0
        for (n in 0 until rate) { // one second
            val x = 0.25 * sin(2 * PI * hz * n / rate)
            val y = bank.process(x, 0)
            if (n > rate / 2) { // after the filters settle
                peakIn = maxOf(peakIn, abs(x))
                peakOut = maxOf(peakOut, abs(y))
            }
        }
        return 20 * log10(peakOut / peakIn)
    }

    @Test
    fun `a boosted band raises its centre frequency by its gain`() {
        assertEquals(6.0, gainAt(1_000.0, settings(1_000 to 6f)), 0.3)
    }

    @Test
    fun `a cut band lowers its centre frequency by its gain`() {
        assertEquals(-9.0, gainAt(250.0, settings(250 to -9f)), 0.3)
    }

    @Test
    fun `a band leaves frequencies far from it nearly alone`() {
        assertTrue(abs(gainAt(8_000.0, settings(125 to 12f))) < 0.5)
    }

    @Test
    fun `preamp scales everything`() {
        assertEquals(-4.0, gainAt(3_000.0, settings(preampDb = -4f)), 0.1)
    }

    @Test
    fun `all zero is flat and skipped`() {
        val bank = EqFilterBank(rate, 2).apply { set(settings()) }
        assertTrue(bank.isFlat)
        assertEquals(0.5, bank.process(0.5, 1), 0.0)
    }

    @Test
    fun `turned off is flat even with gains set`() {
        val bank = EqFilterBank(rate, 2).apply { set(settings(1_000 to 6f).copy(enabled = false)) }
        assertTrue(bank.isFlat)
    }

    @Test
    fun `a band too close to the top of the sample rate is left out, not unstable`() {
        // 16 kHz at an 22.05 kHz sample rate is past its usable range.
        val bank = EqFilterBank(22_050, 1).apply { set(settings(16_000 to 12f)) }
        var peak = 0.0
        for (n in 0 until 22_050) peak = maxOf(peak, abs(bank.process(0.25 * sin(2 * PI * 5_000.0 * n / 22_050), 0)))
        assertTrue(peak < 0.3)
    }

    @Test
    fun `settings survive saving and loading`() {
        val s = settings(31 to -3.5f, 16_000 to 2f, preampDb = -2f)
        assertEquals(s, EqSettings.decode(s.encode()))
        assertEquals(EqSettings.FLAT, EqSettings.decode("garbage"))
    }
}

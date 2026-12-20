package com.example.audioplay.playback.eq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

class EqFilterBankTest {

    private val rate = 44_100

    private fun settings(vararg gains: Pair<Int, Float>, preampDb: Float = 0f, bassDb: Float = 0f) = EqSettings(
        enabled = true,
        preampDb = preampDb,
        bands = EqSettings.BAND_FREQUENCIES_HZ.map { hz -> EqBand(hz, gains.toMap()[hz] ?: 0f) },
        bassDb = bassDb,
    )

    /** Plays a sine at [hz] (peak [level]) through the bank and returns how much louder (dB) it came out. */
    private fun gainAt(hz: Double, s: EqSettings, level: Double = 0.25): Double {
        val bank = EqFilterBank(rate, channelCount = 1).apply { set(s) }
        var peakIn = 0.0
        var peakOut = 0.0
        for (n in 0 until rate) { // one second
            val x = level * sin(2 * PI * hz * n / rate)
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
    fun `bass boost keeps the low notes and lowers the rest by its amount`() {
        val s = settings(bassDb = 6f)
        assertEquals(0.0, gainAt(30.0, s), 0.3)
        assertEquals(-3.0, gainAt(100.0, s), 0.3) // half way at its frequency
        assertEquals(-6.0, gainAt(1_000.0, s), 0.1)
        assertEquals(-6.0, gainAt(8_000.0, s), 0.1)
    }

    @Test
    fun `bass boost adds to the bands and the preamp`() {
        val s = settings(1_000 to 4f, preampDb = -2f, bassDb = 6f)
        assertEquals(-4.0, gainAt(1_000.0, s), 0.3) // -2 preamp, -6 for the bass, +4 band
        assertEquals(-2.0, gainAt(30.0, s), 0.3)
    }

    @Test
    fun `full bass boost can't push a full-scale low note past full scale`() {
        val s = settings(bassDb = EqSettings.MAX_GAIN_DB)
        listOf(20.0, 40.0, 62.0, 100.0, 200.0).forEach { hz ->
            assertTrue("$hz Hz", gainAt(hz, s, level = 1.0) <= 0.05)
        }
    }

    @Test
    fun `bass boost alone is not flat, and at 0 dB it changes nothing`() {
        assertFalse(EqFilterBank(rate, 2).apply { set(settings(bassDb = 0.5f)) }.isFlat)
        assertEquals(6.0, gainAt(1_000.0, settings(1_000 to 6f, bassDb = 0f)), 0.3)
        assertEquals(0.0, gainAt(40.0, settings(1_000 to 6f, bassDb = 0f)), 0.1)
    }

    @Test
    fun `turned off ignores the bass boost too`() {
        val bank = EqFilterBank(rate, 2).apply { set(settings(bassDb = 8f).copy(enabled = false)) }
        assertTrue(bank.isFlat)
    }

    @Test
    fun `settings survive saving and loading`() {
        val s = settings(31 to -3.5f, 16_000 to 2f, preampDb = -2f, bassDb = 4.5f)
        assertEquals(s, EqSettings.decode(s.encode()))
        assertEquals(EqSettings.FLAT, EqSettings.decode("garbage"))
        assertEquals(EqSettings.FLAT, EqSettings.decode(EqSettings.FLAT.encode() + "|1.0"))
    }

    @Test
    fun `settings saved before the bass boost load with none`() {
        val old = "1|-2.0|" + EqSettings.BAND_FREQUENCIES_HZ.joinToString(",") { "$it:1.0" }
        val s = EqSettings.decode(old)
        assertTrue(s.enabled)
        assertEquals(-2f, s.preampDb)
        assertEquals(List(10) { 1f }, s.bands.map { it.gainDb })
        assertEquals(0f, s.bassDb)
    }

    @Test
    fun `a saved bass boost out of range is held in range`() {
        val base = EqSettings.FLAT.encode().substringBeforeLast('|')
        assertEquals(EqSettings.MAX_GAIN_DB, EqSettings.decode("$base|40.0").bassDb)
        assertEquals(0f, EqSettings.decode("$base|-3.0").bassDb)
    }
}

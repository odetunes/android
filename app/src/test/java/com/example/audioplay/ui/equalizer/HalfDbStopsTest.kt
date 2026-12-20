package com.example.audioplay.ui.equalizer

import com.example.audioplay.playback.eq.EqSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class HalfDbStopsTest {

    /** Where a slider with [stops] between the ends of [range] can stop (as Material spaces them). */
    private fun stopValues(range: ClosedFloatingPointRange<Float>, stops: Int): List<Float> =
        (0..stops + 1).map { range.start + (range.endInclusive - range.start) * it / (stops + 1) }

    @Test
    fun `a band slider stops every half dB from -12 to +12`() {
        val max = EqSettings.MAX_GAIN_DB
        val stops = halfDbStops(-max..max)
        assertEquals(47, stops)
        assertEquals((-24..24).map { it / 2f }, stopValues(-max..max, stops))
    }

    @Test
    fun `a slider from 0 stops every half dB too`() {
        val stops = halfDbStops(0f..EqSettings.MAX_GAIN_DB)
        assertEquals(23, stops)
        assertEquals((0..24).map { it / 2f }, stopValues(0f..EqSettings.MAX_GAIN_DB, stops))
    }

    @Test
    fun `one key press moves exactly half a dB`() {
        val max = EqSettings.MAX_GAIN_DB
        val stops = stopValues(-max..max, halfDbStops(-max..max))
        stops.zipWithNext { a, b -> assertEquals(0.5f, b - a, 1e-5f) }
    }
}

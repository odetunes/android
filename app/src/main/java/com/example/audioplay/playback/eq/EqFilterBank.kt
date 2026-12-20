package com.example.audioplay.playback.eq

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The equalizer's maths, with no Android in it (so it's unit-tested on the JVM).
 *
 * Each band is a "peaking" filter: it raises or lowers a bell-shaped region
 * of frequencies around its centre and leaves the rest alone. Chaining one
 * per band gives a graphic equalizer. The bass boost is one more filter, a
 * "low shelf": it raises everything below its frequency by the same amount,
 * like a tone control's bass knob.
 *
 * Every filter is a biquad: each output sample is a weighted sum of the last
 * two inputs and the last two outputs (five coefficients). The coefficients
 * come from the RBJ "Audio EQ Cookbook" formulas, the standard ones nearly
 * every software EQ uses. They depend on the sample rate, so a song at
 * 44.1 kHz and one at 48 kHz get different numbers for the same setting.
 */
class EqFilterBank(private val sampleRate: Int, private val channelCount: Int) {

    private class Coefficients(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)

    private var bands: Array<Coefficients> = emptyArray()
    private var preamp = 1.0

    /** Filter memory: [band][channel], two values each (transposed direct form II). */
    private var z1 = Array(0) { DoubleArray(channelCount) }
    private var z2 = Array(0) { DoubleArray(channelCount) }

    /** True when the settings change nothing (every gain 0 dB): processing can be skipped. */
    var isFlat = true
        private set

    /**
     * Applies new settings. Bands at or above 45% of the sample rate are left
     * out: a filter that close to the highest representable frequency
     * (half the sample rate) is unstable.
     *
     * The bass boost also lowers the level by as much as it raises the bass
     * (as the built-in presets do with the preamp), so the low notes end up
     * no louder than before and a loud song can't clip: the rest plays
     * quieter instead.
     */
    fun set(settings: EqSettings) {
        val flat = !settings.enabled ||
            (settings.preampDb == 0f && settings.bassDb == 0f && settings.bands.all { it.gainDb == 0f })
        preamp = if (flat) 1.0 else dbToLinear(settings.preampDb - settings.bassDb)
        // Every band and the bass shelf stay in the chain, even at 0 dB
        // (where they change nothing), so the set of filters is stable while
        // a slider moves.
        val usable = if (flat) emptyList() else settings.bands.filter { it.frequencyHz < sampleRate * 0.45 }
        val newBands = if (flat) {
            emptyArray()
        } else {
            (
                usable.map { peaking(it.frequencyHz.toDouble(), it.gainDb.toDouble(), BAND_Q) } +
                    lowShelf(EqSettings.BASS_FREQUENCY_HZ.toDouble(), settings.bassDb.toDouble())
                ).toTypedArray()
        }
        // Keep the filters' memory when only gains changed, so dragging a
        // slider doesn't click; start fresh when the set of bands changes.
        if (newBands.size != bands.size) {
            z1 = Array(newBands.size) { DoubleArray(channelCount) }
            z2 = Array(newBands.size) { DoubleArray(channelCount) }
        }
        bands = newBands
        isFlat = flat
    }

    /** Forgets the filter memory (after a seek, so the old position doesn't ring into the new one). */
    fun reset() {
        z1.forEach { it.fill(0.0) }
        z2.forEach { it.fill(0.0) }
    }

    /**
     * Processes one sample (range -1..1) of [channel] and returns the result,
     * which may exceed -1..1 when bands boost; the caller limits it.
     */
    fun process(sample: Double, channel: Int): Double {
        var x = sample * preamp
        for (i in bands.indices) {
            val c = bands[i]
            val zi1 = z1[i]
            val zi2 = z2[i]
            val y = c.b0 * x + zi1[channel]
            zi1[channel] = c.b1 * x - c.a1 * y + zi2[channel]
            zi2[channel] = c.b2 * x - c.a2 * y
            x = y
        }
        return x
    }

    private fun peaking(f0: Double, gainDb: Double, q: Double): Coefficients {
        val a = 10.0.pow(gainDb / 40)
        val w0 = 2 * PI * f0 / sampleRate
        val alpha = sin(w0) / (2 * q)
        val cosW0 = cos(w0)
        val a0 = 1 + alpha / a
        return Coefficients(
            b0 = (1 + alpha * a) / a0,
            b1 = (-2 * cosW0) / a0,
            b2 = (1 - alpha * a) / a0,
            a1 = (-2 * cosW0) / a0,
            a2 = (1 - alpha / a) / a0,
        )
    }

    /**
     * The cookbook's low shelf with slope S = 1, the steepest that doesn't
     * overshoot: [gainDb] below [f0] (half of it at [f0]), nothing far above.
     */
    private fun lowShelf(f0: Double, gainDb: Double): Coefficients {
        val a = 10.0.pow(gainDb / 40)
        val w0 = 2 * PI * f0 / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / 2 * sqrt(2.0) // S = 1
        val twoSqrtAAlpha = 2 * sqrt(a) * alpha
        val a0 = (a + 1) + (a - 1) * cosW0 + twoSqrtAAlpha
        return Coefficients(
            b0 = a * ((a + 1) - (a - 1) * cosW0 + twoSqrtAAlpha) / a0,
            b1 = 2 * a * ((a - 1) - (a + 1) * cosW0) / a0,
            b2 = a * ((a + 1) - (a - 1) * cosW0 - twoSqrtAAlpha) / a0,
            a1 = -2 * ((a - 1) + (a + 1) * cosW0) / a0,
            a2 = ((a + 1) + (a - 1) * cosW0 - twoSqrtAAlpha) / a0,
        )
    }

    companion object {
        /** One octave wide: neighbouring octave bands overlap smoothly, with no dips between them. */
        val BAND_Q = sqrt(2.0) / (2.0 - 1.0)

        fun dbToLinear(db: Float): Double = 10.0.pow(db / 20.0)
    }
}

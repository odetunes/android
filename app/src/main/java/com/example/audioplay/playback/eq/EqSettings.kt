package com.example.audioplay.playback.eq

/** One band: its centre frequency and how much it's raised (+) or lowered (−). */
data class EqBand(val frequencyHz: Int, val gainDb: Float)

/**
 * The equalizer as the user set it. Off, or every gain at 0 dB, means the
 * sound passes through untouched.
 */
data class EqSettings(
    val enabled: Boolean,
    /** Applied before the bands: lowering it makes room for boosts without clipping. */
    val preampDb: Float,
    val bands: List<EqBand>,
    /**
     * Bass boost, 0…[MAX_GAIN_DB]: raises the low notes (a shelf below
     * [BASS_FREQUENCY_HZ]) on top of the bands. Presets leave it as it is.
     */
    val bassDb: Float = 0f,
) {
    /** For saving: "1|-3.0|31:0.0,62:2.5,...|4.0" (the bass boost last). */
    fun encode(): String =
        "${if (enabled) 1 else 0}|$preampDb|" + bands.joinToString(",") { "${it.frequencyHz}:${it.gainDb}" } + "|$bassDb"

    companion object {
        /**
         * The band layout: the standard 10-band graphic EQ, one band per
         * octave (ISO 266 centres), 31 Hz to 16 kHz.
         */
        val BAND_FREQUENCIES_HZ = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)

        /** Each band and the preamp range over ±this. Beyond it, boosts mostly add clipping. */
        const val MAX_GAIN_DB = 12f

        /** Where the bass boost is half its strength: fully below ~50 Hz, fading out by ~400 Hz. */
        const val BASS_FREQUENCY_HZ = 100

        val FLAT = EqSettings(enabled = false, preampDb = 0f, bands = BAND_FREQUENCIES_HZ.map { EqBand(it, 0f) })

        /** Anything unreadable falls back to [FLAT]: a broken saved value must never break playback. */
        fun decode(text: String?): EqSettings {
            if (text.isNullOrEmpty()) return FLAT
            return try {
                // Saved before the bass boost: three parts.
                val parts = text.split('|')
                if (parts.size !in 3..4) return FLAT
                val (enabled, preamp, bands) = parts
                EqSettings(
                    enabled = enabled == "1",
                    preampDb = preamp.toFloat().coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB),
                    bands = bands.split(',').map { band ->
                        val (hz, db) = band.split(':')
                        EqBand(hz.toInt(), db.toFloat().coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB))
                    },
                    bassDb = parts.getOrNull(3)?.toFloat()?.coerceIn(0f, MAX_GAIN_DB) ?: 0f,
                )
            } catch (_: NumberFormatException) {
                FLAT
            } catch (_: IndexOutOfBoundsException) {
                FLAT // a part missing (the destructuring reads past the end)
            }
        }
    }
}

package com.example.audioplay.playback.eq

/**
 * A named set of slider positions. Built-in ones ship with the app; the
 * user's own are saved in the database. [key] tells them apart in lists.
 */
data class EqPreset(
    val key: String,
    val name: String,
    val preampDb: Float,
    /** One per band, in [EqSettings.BAND_FREQUENCIES_HZ] order. */
    val gainsDb: List<Float>,
    /** The user's preset's database id; null for a built-in one. */
    val userId: Long? = null,
) {
    val builtIn get() = userId == null
}

object EqPresets {

    /**
     * Built-in presets: common starting points, not rules. Each lowers the
     * preamp by its biggest boost, so it can never push a loud song into
     * clipping (it plays a little quieter instead).
     *
     * Bands: 31 62 125 250 500 1k 2k 4k 8k 16k (Hz).
     */
    val BUILT_IN: List<EqPreset> = listOf(
        builtIn("Flat", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        builtIn("Bass Boost", 6, 6, 5, 3, 1, 0, 0, 0, 0, 0),
        builtIn("Treble Boost", 0, 0, 0, 0, 0, 1, 2, 4, 5, 6),
        builtIn("Vocal", -2, -2, -1, 1, 3, 4, 4, 3, 1, 0),
        builtIn("Rock", 5, 4, 2, -1, -2, -1, 2, 3, 4, 4),
        builtIn("Pop", -1, 1, 3, 4, 3, 1, -1, -1, 1, 2),
        builtIn("Jazz", 3, 2, 1, 2, -1, -1, 0, 1, 2, 3),
        builtIn("Classical", 4, 3, 2, 1, -1, -1, 0, 2, 3, 4),
        builtIn("Electronic", 5, 4, 1, 0, -2, 1, 0, 1, 4, 5),
        builtIn("Acoustic", 4, 4, 3, 1, 2, 2, 3, 3, 3, 2),
    )

    private fun builtIn(name: String, vararg gains: Int): EqPreset {
        require(gains.size == EqSettings.BAND_FREQUENCIES_HZ.size)
        val maxBoost = gains.max().coerceAtLeast(0)
        return EqPreset(
            key = "builtin:" + name.lowercase().replace(' ', '-'),
            name = name,
            preampDb = -maxBoost.toFloat(),
            gainsDb = gains.map { it.toFloat() },
        )
    }

    /** [settings] with [preset]'s sliders (on/off stays as it is). */
    fun apply(settings: EqSettings, preset: EqPreset): EqSettings = settings.copy(
        preampDb = preset.preampDb,
        bands = EqSettings.BAND_FREQUENCIES_HZ.mapIndexed { i, hz -> EqBand(hz, preset.gainsDb.getOrElse(i) { 0f }) },
    )

    /**
     * Which preset the sliders currently match, or null for "Custom". Worked
     * out from the values rather than stored, so it can never be out of date:
     * touch a slider and it's Custom; move it back and the preset shows again.
     */
    fun matching(settings: EqSettings, presets: List<EqPreset>): EqPreset? =
        presets.firstOrNull { preset ->
            preset.preampDb == settings.preampDb && preset.gainsDb == settings.bands.map { it.gainDb }
        }
}

package com.example.audioplay.playback.eq

import androidx.annotation.StringRes
import com.example.audioplay.R
import com.example.audioplay.data.UiText

/**
 * A named set of slider positions. Built-in ones ship with the app; the
 * user's own are saved in the database. [key] tells them apart in lists
 * (a built-in one's never changes); [name] is the user's own words, or a
 * built-in one's name in the app's language.
 */
data class EqPreset(
    val key: String,
    val name: UiText,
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
        builtIn("flat", R.string.eq_preset_flat, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        builtIn("bass-boost", R.string.eq_preset_bass_boost, 6, 6, 5, 3, 1, 0, 0, 0, 0, 0),
        builtIn("treble-boost", R.string.eq_preset_treble_boost, 0, 0, 0, 0, 0, 1, 2, 4, 5, 6),
        builtIn("vocal", R.string.eq_preset_vocal, -2, -2, -1, 1, 3, 4, 4, 3, 1, 0),
        builtIn("rock", R.string.eq_preset_rock, 5, 4, 2, -1, -2, -1, 2, 3, 4, 4),
        builtIn("pop", R.string.eq_preset_pop, -1, 1, 3, 4, 3, 1, -1, -1, 1, 2),
        builtIn("jazz", R.string.eq_preset_jazz, 3, 2, 1, 2, -1, -1, 0, 1, 2, 3),
        builtIn("classical", R.string.eq_preset_classical, 4, 3, 2, 1, -1, -1, 0, 2, 3, 4),
        builtIn("electronic", R.string.eq_preset_electronic, 5, 4, 1, 0, -2, 1, 0, 1, 4, 5),
        builtIn("acoustic", R.string.eq_preset_acoustic, 4, 4, 3, 1, 2, 2, 3, 3, 3, 2),
    )

    /** Every slider at 0 dB. */
    val FLAT: EqPreset = BUILT_IN.first()

    /** Reset: the Flat preset and no bass boost, turned on (like choosing a preset). */
    fun reset(settings: EqSettings): EqSettings = apply(settings, FLAT).copy(enabled = true, bassDb = 0f)

    /** Whether there's nothing for Reset to change in the sound's shape (on/off aside). */
    fun isReset(settings: EqSettings): Boolean =
        settings.bassDb == 0f && matching(settings, listOf(FLAT)) != null

    /** [id]: the key's stable part, as it's always been (the English name, lowercase, dashed). */
    private fun builtIn(id: String, @StringRes name: Int, vararg gains: Int): EqPreset {
        require(gains.size == EqSettings.BAND_FREQUENCIES_HZ.size)
        val maxBoost = gains.max().coerceAtLeast(0)
        return EqPreset(
            key = "builtin:$id",
            name = UiText.Res(name),
            preampDb = (-maxBoost).toFloat(), // negated as an Int: 0 stays 0, not -0.0f
            gainsDb = gains.map { it.toFloat() },
        )
    }

    /** [settings] with [preset]'s sliders (on/off and the bass boost stay as they are). */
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

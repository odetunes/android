package com.example.audioplay.playback.eq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EqPresetsTest {

    private val bassBoost = EqPresets.BUILT_IN.first { it.key == "builtin:bass-boost" }

    @Test
    fun `every built-in preset has one gain per band and can't clip`() {
        EqPresets.BUILT_IN.forEach { preset ->
            assertEquals(preset.key, EqSettings.BAND_FREQUENCIES_HZ.size, preset.gainsDb.size)
            // Preamp + the biggest boost never goes above 0 dB.
            assertTrue(preset.key, preset.preampDb + preset.gainsDb.max() <= 0f)
            assertTrue(preset.builtIn)
        }
        assertEquals(EqPresets.BUILT_IN.size, EqPresets.BUILT_IN.map { it.key }.toSet().size)
    }

    @Test
    fun `applying a preset sets the sliders and keeps on-off`() {
        val applied = EqPresets.apply(EqSettings.FLAT, bassBoost)
        assertEquals(bassBoost.gainsDb, applied.bands.map { it.gainDb })
        assertEquals(EqSettings.BAND_FREQUENCIES_HZ, applied.bands.map { it.frequencyHz })
        assertEquals(-6f, applied.preampDb)
        assertEquals(EqSettings.FLAT.enabled, applied.enabled)
    }

    @Test
    fun `the matching preset is found from the values`() {
        assertEquals("builtin:flat", EqPresets.matching(EqSettings.FLAT, EqPresets.BUILT_IN)?.key)
        val applied = EqPresets.apply(EqSettings.FLAT, bassBoost)
        assertEquals(bassBoost, EqPresets.matching(applied, EqPresets.BUILT_IN))
    }

    @Test
    fun `touching a slider makes it Custom, moving it back restores the preset`() {
        val applied = EqPresets.apply(EqSettings.FLAT, bassBoost)
        val touched = applied.copy(bands = applied.bands.mapIndexed { i, b -> if (i == 3) b.copy(gainDb = 4f) else b })
        assertNull(EqPresets.matching(touched, EqPresets.BUILT_IN))
        val back = touched.copy(bands = applied.bands)
        assertEquals(bassBoost, EqPresets.matching(back, EqPresets.BUILT_IN))
    }
}

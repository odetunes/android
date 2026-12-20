package com.example.audioplay.ui.settings

import com.example.audioplay.R
import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryUseTest {

    @Test
    fun `an app exempt from battery saving is unrestricted, else optimised`() {
        assertEquals(BatteryUse.UNRESTRICTED, BatteryUse.of(exempt = true))
        assertEquals(BatteryUse.OPTIMISED, BatteryUse.of(exempt = false))
    }

    @Test
    fun `each state has its own summary`() {
        assertEquals(R.string.settings_background_play_unrestricted, BatteryUse.UNRESTRICTED.summary)
        assertEquals(R.string.settings_background_play_optimised, BatteryUse.OPTIMISED.summary)
    }
}

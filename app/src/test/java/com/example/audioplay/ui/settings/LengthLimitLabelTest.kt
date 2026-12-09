package com.example.audioplay.ui.settings

import com.example.audioplay.data.LengthLimit
import org.junit.Assert.assertEquals
import org.junit.Test

class LengthLimitLabelTest {

    @Test
    fun `lengths read as seconds, minutes or hours`() {
        assertEquals("15 s", lengthLabel(15_000))
        assertEquals("1 min", lengthLabel(60_000))
        assertEquals("20 min", lengthLabel(20 * 60_000L))
        assertEquals("1 hour", lengthLabel(60 * 60_000L))
    }

    @Test
    fun `the range in words, for each end set or not`() {
        assertEquals("Any length", lengthLimitLabel(LengthLimit()))
        assertEquals("At least 30 s", lengthLimitLabel(LengthLimit(minDurationMs = 30_000)))
        assertEquals("Up to 20 min", lengthLimitLabel(LengthLimit(maxDurationMs = 20 * 60_000L)))
        assertEquals("30 s to 20 min", lengthLimitLabel(LengthLimit(30_000, 20 * 60_000L)))
    }
}

package com.example.audioplay.ui.settings

import com.example.audioplay.R
import com.example.audioplay.data.LengthLimit
import com.example.audioplay.data.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

class LengthLimitLabelTest {

    private val s30 = UiText.Res(R.string.include_length_seconds, listOf(30L))
    private val min20 = UiText.Res(R.string.common_length_minutes, listOf(20L))

    @Test
    fun `lengths read as seconds, minutes or hours`() {
        assertEquals(UiText.Res(R.string.include_length_seconds, listOf(15L)), lengthLabel(15_000))
        assertEquals(UiText.Res(R.string.common_length_minutes, listOf(1L)), lengthLabel(60_000))
        assertEquals(min20, lengthLabel(20 * 60_000L))
        assertEquals(UiText.Count(R.plurals.include_length_hours, 1), lengthLabel(60 * 60_000L))
    }

    @Test
    fun `the range in words, for each end set or not`() {
        assertEquals(UiText.Res(R.string.include_length_any), lengthLimitLabel(LengthLimit()))
        assertEquals(UiText.Res(R.string.include_length_at_least, listOf(s30)), lengthLimitLabel(LengthLimit(minDurationMs = 30_000)))
        assertEquals(UiText.Res(R.string.include_length_up_to, listOf(min20)), lengthLimitLabel(LengthLimit(maxDurationMs = 20 * 60_000L)))
        assertEquals(UiText.Res(R.string.include_length_range, listOf(s30, min20)), lengthLimitLabel(LengthLimit(30_000, 20 * 60_000L)))
    }
}

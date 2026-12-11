package com.example.audioplay.widget

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetTimeTest {

    @Test fun `moves at the playback speed from where it was read`() {
        val normal = WidgetTime(position = 10_000, readAt = 1_000, duration = 60_000, speed = 1f)
        assertEquals(15_000, normal.positionAt(6_000))
        assertTrue(normal.counting)
        val fast = normal.copy(speed = 2f)
        assertEquals(20_000, fast.positionAt(6_000))
        assertFalse(fast.counting)
    }

    @Test fun `stays put when paused, or when the clock went back (a restart)`() {
        val paused = WidgetTime(position = 10_000, readAt = 0, duration = 60_000, speed = 0f)
        assertEquals(10_000, paused.positionAt(99_000))
        val beforeRestart = WidgetTime(position = 10_000, readAt = 50_000, duration = 60_000, speed = 1f)
        assertEquals(10_000, beforeRestart.positionAt(2_000))
    }

    @Test fun `never goes past the song's end, unless its length is unknown`() {
        val time = WidgetTime(position = 55_000, readAt = 0, duration = 60_000, speed = 1f)
        assertEquals(60_000, time.positionAt(30_000))
        assertEquals(85_000, time.copy(duration = C.TIME_UNSET).positionAt(30_000))
    }
}

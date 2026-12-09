package com.example.audioplay.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

/** Only the plain rule: MediaButtons itself builds Android Bundles, absent on the JVM. */
class MediaButtonsTest {

    @Test
    fun `repeat cycles off, one, all, as the full player does`() {
        assertEquals(Player.REPEAT_MODE_ONE, nextRepeatMode(Player.REPEAT_MODE_OFF))
        assertEquals(Player.REPEAT_MODE_ALL, nextRepeatMode(Player.REPEAT_MODE_ONE))
        assertEquals(Player.REPEAT_MODE_OFF, nextRepeatMode(Player.REPEAT_MODE_ALL))
    }
}

package com.example.audioplay.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopTest {

    @Test
    fun `B marked before A swaps them`() {
        assertEquals(Loop("s", 2_000, 9_000), Loop("s", 9_000, 2_000).normalized(60_000))
    }

    @Test
    fun `B ends a moment before the song does`() {
        assertEquals(Loop("s", 50_000, 60_000 - Loop.END_MARGIN_MS), Loop("s", 50_000, 70_000).normalized(60_000))
    }

    @Test
    fun `an unknown length leaves B where it is`() {
        assertEquals(Loop("s", 50_000, 70_000), Loop("s", 50_000, 70_000).normalized(null))
    }

    @Test
    fun `too short a part was marked by accident`() {
        assertNull(Loop("s", 1_000, 1_000 + Loop.MIN_LENGTH_MS - 1).normalized(60_000))
        // A past the song's end leaves nothing.
        assertNull(Loop("s", 61_000, 62_000).normalized(60_000))
        assertEquals(Loop("s", 1_000, 1_000 + Loop.MIN_LENGTH_MS), Loop("s", 1_000, 1_000 + Loop.MIN_LENGTH_MS).normalized(60_000))
    }

    @Test
    fun `only A marked stays as it is`() {
        assertEquals(Loop("s", 3_000, null), Loop("s", 3_000, null).normalized(60_000))
        assertEquals(Loop("s", 0, null), Loop("s", -5, null).normalized(null))
    }

    @Test
    fun `inside the part is from just before A up to B`() {
        val loop = Loop("s", 10_000, 20_000)
        assertTrue(loop.contains(10_000))
        assertTrue(loop.contains(10_000 - Loop.SLACK_MS))
        assertTrue(loop.contains(19_999))
        assertFalse(loop.contains(20_000))
        assertFalse(loop.contains(10_000 - Loop.SLACK_MS - 1))
        // With only A, the whole song plays.
        assertTrue(Loop("s", 10_000, null).contains(0))
    }
}

package com.example.audioplay.playback

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayPositionTest {

    /** A play order over playlist indices, as a timeline gives it (shuffled or not). */
    private fun order(vararg indices: Int): Pair<Int, (Int) -> Int> {
        val nextOf = indices.toList().zipWithNext().toMap()
        return indices.first() to { i -> nextOf[i] ?: C.INDEX_UNSET }
    }

    @Test
    fun inListOrderTheNumberIsTheIndexPlusOne() {
        val (first, next) = order(0, 1, 2, 3)
        assertEquals(3, playOrderNumber(first, next, current = 2))
    }

    @Test
    fun shuffledItCountsInTheOrderSongsComeIn() {
        val (first, next) = order(2, 0, 3, 1)
        assertEquals(1, playOrderNumber(first, next, current = 2))
        assertEquals(3, playOrderNumber(first, next, current = 3))
        assertEquals(4, playOrderNumber(first, next, current = 1))
    }

    @Test
    fun aSongNotInTheOrderHasNoNumber() {
        val (first, next) = order(0, 1)
        assertNull(playOrderNumber(first, next, current = 5))
    }
}

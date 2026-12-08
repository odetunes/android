package com.example.audioplay.playback

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

class QueueShuffleOrderTest {

    private fun order(count: Int, first: Int = C.INDEX_UNSET) = QueueShuffleOrder.shuffled(count, first, Random(7))

    private fun play(o: Any) = (o as QueueShuffleOrder).playOrder()

    private fun assertPermutation(o: List<Int>, size: Int) = assertEquals((0 until size).toList(), o.sorted())

    @Test
    fun `new queue starts with the tapped song and holds every song once`() {
        val o = order(20, first = 13).playOrder()
        assertEquals(13, o.first())
        assertPermutation(o, 20)
    }

    @Test
    fun `next and previous walk the play order`() {
        val o = order(5)
        val walk = generateSequence(o.firstIndex) { o.getNextIndex(it).takeIf { n -> n != C.INDEX_UNSET } }.toList()
        assertEquals(o.playOrder(), walk)
        assertEquals(C.INDEX_UNSET, o.getPreviousIndex(o.firstIndex))
        assertEquals(o.playOrder().last(), o.lastIndex)
    }

    @Test
    fun `play next goes right after the current song in play order`() {
        val o = order(10, first = 4)
        val current = 4
        // Play next = insert at current + 1 in the queue.
        val after = play(o.cloneAndInsert(current + 1, 1))
        assertPermutation(after, 11)
        assertEquals(current + 1, after[after.indexOf(current) + 1])
    }

    @Test
    fun `play next keeps everyone else's relative order`() {
        val o = order(10, first = 2)
        val after = play(o.cloneAndInsert(3, 1)).filter { it != 3 }.map { if (it > 3) it - 1 else it }
        assertEquals(o.playOrder(), after)
    }

    @Test
    fun `added to the queue plays last, in the order added`() {
        val o = order(6)
        val after = play(o.cloneAndInsert(6, 3))
        assertEquals(o.playOrder() + listOf(6, 7, 8), after)
    }

    @Test
    fun `remove drops the songs and renumbers the rest`() {
        val o = order(8)
        val after = play(o.cloneAndRemove(2, 4))
        val expected = o.playOrder().filter { it !in 2..3 }.map { if (it >= 4) it - 2 else it }
        assertEquals(expected, after)
    }

    @Test
    fun `moved songs keep their place in play order`() {
        val o = order(6)
        // Queue a b c d e f → move b (1) to the end: a c d e f b.
        val after = play(o.cloneAndMove(1, 2, 5))
        val newIndex = mapOf(0 to 0, 1 to 5, 2 to 1, 3 to 2, 4 to 3, 5 to 4)
        assertEquals(o.playOrder().map { newIndex.getValue(it) }, after)
    }

    @Test
    fun `inserting into an empty queue shuffles it`() {
        val o = QueueShuffleOrder(Random(1)).cloneAndInsert(0, 30)
        assertPermutation(play(o), 30)
    }

    @Test
    fun `clear empties it`() {
        assertEquals(0, order(5).cloneAndClear().length)
    }
}

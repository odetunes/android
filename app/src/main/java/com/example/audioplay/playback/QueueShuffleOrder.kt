package com.example.audioplay.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import java.util.Random

/**
 * The order songs play in while shuffle is on.
 *
 * ExoPlayer keeps the queue in its normal order and, separately, a
 * ShuffleOrder: a permutation of queue positions. It never changes the
 * permutation itself; after every queue change it asks the current one for an
 * updated copy (cloneAndInsert, cloneAndRemove, ...). So these rules decide
 * where songs go:
 *
 * - **A new queue** (tapping a song): shuffled, with the tapped song first.
 *   Otherwise songs placed before it in the shuffled order would be skipped.
 * - **Inserted mid-queue** (Play next, at current + 1): right after the song
 *   before them in the queue, so after the current song in the shuffled order
 *   too. ExoPlayer's default puts them at random places instead.
 * - **Added at the end** (Add to queue): at the end of the shuffled order.
 * - **Moved** songs keep their place in the shuffled order.
 * - Songs inserted together keep their own order.
 *
 * Immutable: every change returns a new instance, which ExoPlayer can hand
 * between its threads safely.
 */
@OptIn(UnstableApi::class)
class QueueShuffleOrder private constructor(
    /** shuffled[p] = the queue index that plays p-th. */
    private val shuffled: IntArray,
    private val random: Random,
) : ShuffleOrder {

    /** The inverse: positionOf[queue index] = where it plays. */
    private val positionOf = IntArray(shuffled.size).also { inv ->
        shuffled.forEachIndexed { position, index -> inv[index] = position }
    }

    /** An empty order, for a player with an empty queue. */
    constructor(random: Random = Random()) : this(IntArray(0), random)

    /** For tests and debugging: queue indices in play order. */
    fun playOrder(): List<Int> = shuffled.toList()

    override fun getLength() = shuffled.size

    override fun getNextIndex(index: Int): Int =
        shuffled.getOrNull(positionOf[index] + 1) ?: C.INDEX_UNSET

    override fun getPreviousIndex(index: Int): Int =
        shuffled.getOrNull(positionOf[index] - 1) ?: C.INDEX_UNSET

    override fun getFirstIndex() = shuffled.firstOrNull() ?: C.INDEX_UNSET

    override fun getLastIndex() = shuffled.lastOrNull() ?: C.INDEX_UNSET

    override fun cloneAndSet(insertionCount: Int, startIndex: Int): ShuffleOrder =
        copy(shuffledQueue(insertionCount, startIndex))

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder {
        if (shuffled.isEmpty()) return copy(shuffledQueue(insertionCount, C.INDEX_UNSET))
        // Where the new songs go in play order.
        val at = when (insertionIndex) {
            shuffled.size -> shuffled.size // appended to the queue
            0 -> 0
            else -> positionOf[insertionIndex - 1] + 1
        }
        // Queue indices at or after the insertion move up by insertionCount.
        val order = IntArray(shuffled.size + insertionCount)
        for (p in 0 until at) order[p] = shuffled[p].let { if (it >= insertionIndex) it + insertionCount else it }
        for (k in 0 until insertionCount) order[at + k] = insertionIndex + k
        for (p in at until shuffled.size) order[p + insertionCount] = shuffled[p].let { if (it >= insertionIndex) it + insertionCount else it }
        return copy(order)
    }

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder {
        val count = indexToExclusive - indexFrom
        val order = IntArray(shuffled.size - count)
        var p = 0
        for (index in shuffled) {
            if (index in indexFrom until indexToExclusive) continue
            order[p++] = if (index >= indexToExclusive) index - count else index
        }
        return copy(order)
    }

    override fun cloneAndMove(indexFrom: Int, indexToExclusive: Int, newIndexFrom: Int): ShuffleOrder {
        // Where each old queue index ends up after the move.
        val queue = (0 until shuffled.size).toMutableList()
        val moved = queue.subList(indexFrom, indexToExclusive).toList()
        repeat(moved.size) { queue.removeAt(indexFrom) }
        queue.addAll(newIndexFrom, moved)
        val newIndexOf = IntArray(queue.size).also { map -> queue.forEachIndexed { new, old -> map[old] = new } }
        return copy(IntArray(shuffled.size) { newIndexOf[shuffled[it]] })
    }

    override fun cloneAndClear(): ShuffleOrder = copy(IntArray(0))

    private fun copy(order: IntArray) = QueueShuffleOrder(order, Random(random.nextLong()))

    /** 0 until count, shuffled (Fisher-Yates), with [first] moved to the front if it's in range. */
    private fun shuffledQueue(count: Int, first: Int): IntArray {
        val order = IntArray(count) { it }
        for (i in count - 1 downTo 1) {
            val j = random.nextInt(i + 1)
            order[i] = order[j].also { order[j] = order[i] }
        }
        if (first in 0 until count) {
            val at = order.indexOf(first)
            System.arraycopy(order, 0, order, 1, at)
            order[0] = first
        }
        return order
    }

    companion object {
        /** A fresh shuffle of a queue of [count] songs, [first] playing first. */
        fun shuffled(count: Int, first: Int, random: Random = Random()): QueueShuffleOrder =
            QueueShuffleOrder(random).cloneAndSet(count, first) as QueueShuffleOrder
    }
}

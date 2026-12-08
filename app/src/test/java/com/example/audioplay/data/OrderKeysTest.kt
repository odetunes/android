package com.example.audioplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderKeysTest {

    private fun assertStrictlySorted(keys: List<String>) {
        keys.zipWithNext().forEach { (a, b) -> assertTrue("'$a' should sort before '$b'", a < b) }
    }

    @Test fun `first key`() = assertEquals("a0", OrderKeys.between(null, null))

    @Test fun `2000 appends stay sorted and short`() {
        val keys = mutableListOf<String>()
        var last: String? = null
        repeat(2000) { last = OrderKeys.between(last, null)!!; keys += last }
        assertStrictlySorted(keys)
        assertTrue("longest key ${keys.maxOf { it.length }}", keys.maxOf { it.length } <= 4)
    }

    @Test fun `2000 prepends stay sorted`() {
        val keys = ArrayDeque<String>()
        var first: String? = null
        repeat(2000) { first = OrderKeys.between(null, first)!!; keys.addFirst(first) }
        assertStrictlySorted(keys)
    }

    @Test fun `500 inserts into the same gap stay strictly inside it`() {
        val lo = "a0"
        var hi = "a1"
        val keys = mutableListOf(hi)
        repeat(500) {
            val k = OrderKeys.between(lo, hi)!!
            assertTrue(k > lo && k < hi)
            keys.add(0, k)
            hi = k // always insert right after lo: the worst case for key growth
        }
        assertStrictlySorted(listOf(lo) + keys)
    }

    @Test fun `500 inserts always just before hi`() {
        var lo = "a0"
        val hi = "a1"
        repeat(500) {
            val k = OrderKeys.between(lo, hi)!!
            assertTrue(k > lo && k < hi)
            lo = k
        }
    }

    @Test fun `random inserts keep the list sorted`() {
        val rnd = java.util.Random(42)
        val list = mutableListOf(OrderKeys.between(null, null)!!)
        repeat(3000) {
            val at = rnd.nextInt(list.size + 1)
            val k = OrderKeys.between(list.getOrNull(at - 1), list.getOrNull(at))!!
            list.add(at, k)
        }
        assertStrictlySorted(list)
    }

    @Test fun `refuses out-of-order or equal bounds`() {
        assertNull(OrderKeys.between("a1", "a0"))
        assertNull(OrderKeys.between("a1", "a1"))
    }

    @Test fun `spaced keys are sorted`() = assertStrictlySorted(OrderKeys.spaced(5000))
}

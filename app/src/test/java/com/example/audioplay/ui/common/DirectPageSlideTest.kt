package com.example.audioplay.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

class DirectPageSlideTest {

    private val tabs = listOf("A", "B", "C", "D", "E")

    @Test fun `a later page goes right after the one in view, which keeps its place`() {
        assertEquals(listOf("A", "E", "B", "C", "D"), besideOrder(tabs, "A", "E"))
        assertEquals(listOf("A", "B", "E", "C", "D"), besideOrder(tabs, "B", "E"))
        assertEquals(listOf("A", "D", "B", "C", "E"), besideOrder(tabs, "A", "D"))
    }

    @Test fun `an earlier page goes right before the one in view, which keeps its place`() {
        assertEquals(listOf("B", "C", "D", "A", "E"), besideOrder(tabs, "E", "A"))
        assertEquals(listOf("A", "C", "B", "D", "E"), besideOrder(tabs, "D", "B"))
    }

    @Test fun `the page in view keeps its index, so the slide starts where it is`() {
        for (from in tabs) for (to in tabs) {
            assertEquals("$from to $to", tabs.indexOf(from), besideOrder(tabs, from, to).indexOf(from))
        }
    }

    @Test fun `every page is still there once`() {
        for (from in tabs) for (to in tabs) assertEquals(tabs.sorted(), besideOrder(tabs, from, to).sorted())
    }

    @Test fun `neighbours, the same page, or a missing one keep the order`() {
        assertEquals(tabs, besideOrder(tabs, "A", "B"))
        assertEquals(tabs, besideOrder(tabs, "C", "B"))
        assertEquals(tabs, besideOrder(tabs, "C", "C"))
        assertEquals(tabs, besideOrder(tabs, "A", "Z"))
        assertEquals(tabs, besideOrder(tabs, "Z", "A"))
    }
}

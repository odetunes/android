package com.example.audioplay.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirstChangeTest {

    @Test fun `the same keys need no write`() {
        assertNull(firstChange(listOf("a", "b"), listOf("a", "b")))
        assertNull(firstChange(emptyList(), emptyList()))
    }

    @Test fun `songs added at the end are written from the end`() {
        assertEquals(2, firstChange(listOf("a", "b"), listOf("a", "b", "c", "d")))
    }

    @Test fun `songs removed at the end are cleared from there`() {
        assertEquals(1, firstChange(listOf("a", "b", "c"), listOf("a")))
        assertEquals(0, firstChange(listOf("a"), emptyList()))
    }

    @Test fun `a change in the middle rewrites from it`() {
        assertEquals(1, firstChange(listOf("a", "b", "c"), listOf("a", "c")))
        assertEquals(0, firstChange(listOf("a", "b"), listOf("x", "a", "b")))
    }
}

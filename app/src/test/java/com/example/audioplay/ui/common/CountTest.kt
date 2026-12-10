package com.example.audioplay.ui.common

import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** Counts' numbers (the words around them, "1 song" / "2 songs", are Android's plurals). */
class CountTest {
    private val saved = Locale.getDefault()

    @After
    fun restoreLocale() = Locale.setDefault(saved)

    @Test
    fun `large counts follow the phone's number format`() {
        Locale.setDefault(Locale.US)
        assertEquals("1,248", formatCount(1248))
        Locale.setDefault(Locale.GERMANY)
        assertEquals("1.248", formatCount(1248))
    }

    @Test
    fun `small counts are plain digits`() {
        Locale.setDefault(Locale.US)
        assertEquals("0", formatCount(0))
        assertEquals("1", formatCount(1))
    }
}

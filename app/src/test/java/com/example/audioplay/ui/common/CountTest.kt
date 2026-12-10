package com.example.audioplay.ui.common

import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class CountTest {
    private val saved = Locale.getDefault()

    @After
    fun restoreLocale() = Locale.setDefault(saved)

    @Test
    fun `one is singular, any other number plural`() {
        Locale.setDefault(Locale.US)
        assertEquals("1 song", songCount(1))
        assertEquals("0 albums", countOf(0, "album"))
    }

    @Test
    fun `large counts follow the phone's number format`() {
        Locale.setDefault(Locale.US)
        assertEquals("1,248 songs", songCount(1248))
        Locale.setDefault(Locale.GERMANY)
        assertEquals("1.248 songs", songCount(1248))
    }
}

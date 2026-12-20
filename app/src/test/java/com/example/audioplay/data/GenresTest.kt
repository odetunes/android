package com.example.audioplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GenresTest {

    @Test fun `a name stays as written, trimmed`() {
        assertEquals("Bollywood", genreName("  Bollywood "))
        assertEquals("Lo-fi Hip Hop", genreName("Lo-fi Hip Hop"))
    }

    @Test fun `nothing tagged is no genre`() {
        assertNull(genreName(null))
        assertNull(genreName(""))
        assertNull(genreName("   "))
    }

    @Test fun `an ID3v1 number, bare or in brackets, is its name`() {
        assertEquals("Rock", genreName("17"))
        assertEquals("Rock", genreName("(17)"))
        assertEquals("Blues", genreName("(0)"))
    }

    @Test fun `a name after the number wins`() {
        assertEquals("Indie Rock", genreName("(17)Indie Rock"))
    }

    @Test fun `remix and cover references`() {
        assertEquals("Remix", genreName("(RX)"))
        assertEquals("Cover", genreName("(CR)"))
    }

    @Test fun `a number off the list stays as written`() {
        assertEquals("300", genreName("300"))
        assertNull(genreName("(255)"))
    }

    @Test fun `the ID3v1 list with Winamp's additions`() {
        assertEquals("Classical", id3v1Genre(32))
        assertEquals("Folk", id3v1Genre(80))
        assertEquals("Goa", id3v1Genre(126))
        assertEquals("Synthpop", id3v1Genre(147))
        assertEquals("Psybient", id3v1Genre(191))
        assertNull(id3v1Genre(192))
        assertNull(id3v1Genre(255))
    }
}

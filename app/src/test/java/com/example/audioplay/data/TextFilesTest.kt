package com.example.audioplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextFilesTest {

    @Test
    fun `files decode as UTF-8 or by byte-order mark`() {
        assertEquals("[00:01.00]Á", TextFiles.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "[00:01.00]Á".toByteArray()))
        assertEquals("Hi", TextFiles.decode("Hi".toByteArray(Charsets.UTF_16)))
        assertEquals("Hi", TextFiles.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hi".toByteArray(Charsets.UTF_16LE)))
    }

    @Test
    fun `a file up to the limit is read whole`() {
        val text = "a".repeat(20_000) // longer than one read
        assertEquals(text, TextFiles.read(text.byteInputStream(), maxBytes = 20_000))
    }

    @Test
    fun `a file past the limit is refused`() {
        assertNull(TextFiles.read("a".repeat(20_001).byteInputStream(), maxBytes = 20_000))
    }

    @Test
    fun `the limit counts bytes, not characters`() {
        assertNull(TextFiles.read("é".byteInputStream(), maxBytes = 1)) // two bytes in UTF-8
    }
}

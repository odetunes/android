package com.example.audioplay.data

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmbeddedCuesTest {

    private val sheet = "FILE \"a.flac\" WAVE\nTRACK 01 AUDIO\nINDEX 01 00:00:00\n"

    @Test
    fun `a FLAC file's CUESHEET comment is its cue sheet, past a picture`() {
        val flac = flac(block(6, ByteArray(5000)), comments("TITLE=x", "cuesheet=$sheet"))
        assertEquals(sheet, read(flac))
    }

    @Test
    fun `an ID3v2 tag before the FLAC stream is skipped`() {
        val id3 = "ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, 1, 0) + ByteArray(128) // size 128, syncsafe
        assertEquals(sheet, read(id3 + flac(comments("CUESHEET=$sheet"))))
    }

    @Test
    fun `a FLAC file without one, or another file, has none`() {
        assertNull(read(flac(comments("TITLE=x"))))
        assertNull(read(flac(block(6, ByteArray(10)), last = true)))
        assertNull(read("not a flac file".toByteArray()))
    }

    @Test
    fun `a damaged comment block gives none, not a crash`() {
        val (type, body) = comments("CUESHEET=$sheet")
        assertNull(read(flac(type to body.copyOf(body.size - 20))))
    }

    private fun read(bytes: ByteArray): String? {
        val file = File.createTempFile("cue", ".flac")
        try {
            file.writeBytes(bytes)
            return RandomAccessFile(file, "r").use { readFlacCueSheet(it.channel as FileChannel) }
        } finally {
            file.delete()
        }
    }

    /** "fLaC", a STREAMINFO block, then [blocks], the last one marked last unless [last] says the blocks given end without it. */
    private fun flac(vararg blocks: Pair<Int, ByteArray>, last: Boolean = true): ByteArray {
        val all = listOf(0 to ByteArray(34)) + blocks
        var out = "fLaC".toByteArray()
        all.forEachIndexed { i, (type, body) ->
            val isLast = last && i == all.lastIndex
            out += byteArrayOf((type or if (isLast) 0x80 else 0).toByte(), (body.size shr 16).toByte(), (body.size shr 8).toByte(), body.size.toByte())
            out += body
        }
        return out
    }

    private fun block(type: Int, body: ByteArray) = type to body

    /** A Vorbis comment block (type 4). */
    private fun comments(vararg entries: String): Pair<Int, ByteArray> {
        var body = le(6) + "vendor".toByteArray() + le(entries.size)
        for (e in entries) body += le(e.toByteArray().size) + e.toByteArray()
        return 4 to body
    }

    private fun le(value: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

    @Test
    fun `only the CUESHEET key itself counts, after any number of other comments`() {
        val flac = flac(comments("CUESHEETX=nope", "CUE=nope", "ARTIST=a", "TITLE=b", "cueSheet=$sheet"))
        assertEquals(sheet, read(flac))
        assertNull(read(flac(comments("CUESHEETX=nope"))))
    }

    @Test
    fun `an empty CUESHEET comment is an empty sheet, which parses to none`() {
        val text = read(flac(comments("CUESHEET=")))
        assertEquals("", text)
        assertNull(CueSheet.parse(text!!))
    }

    @Test
    fun `a sheet with accented and non-Latin titles is read as UTF-8`() {
        val accented = "FILE \"Альбом.flac\" WAVE\nTRACK 01 AUDIO\nTITLE \"Déjà vu\"\nINDEX 01 00:00:00\n"
        assertEquals(accented, read(flac(comments("CUESHEET=$accented"))))
    }

    @Test
    fun `a vendor string or comment running past its block gives none, not a crash`() {
        val (_, body) = comments("CUESHEET=$sheet")
        val longVendor = body.copyOf().also { ByteBuffer.wrap(it, 0, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(1 shl 20) }
        assertNull(read(flac(4 to longVendor)))
        // A count far past the comments there: they are read until the block ends.
        val (_, titleOnly) = comments("TITLE=x")
        val hugeCount = titleOnly.copyOf().also { ByteBuffer.wrap(it, 10, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(-1) }
        assertNull(read(flac(4 to hugeCount)))
        val found = body.copyOf().also { ByteBuffer.wrap(it, 10, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(-1) }
        assertEquals(sheet, read(flac(4 to found)))
    }

    @Test
    fun `a FLAC file cut off inside its metadata gives none`() {
        val whole = flac(block(6, ByteArray(5000)), comments("CUESHEET=$sheet"))
        assertNull(read(whole.copyOf(2000)))
        assertNull(read(whole.copyOf(3)))
    }
}

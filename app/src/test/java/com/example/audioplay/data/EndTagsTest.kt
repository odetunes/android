package com.example.audioplay.data

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EndTagsTest {

    /** Stands in for the audio before the tags. */
    private val audio = ByteArray(1000) { it.toByte() }

    @Test
    fun `an APEv2 tag gives the song's tags`() {
        val tags = read(
            audio + apeTag(
                text("Title", "Déjà vu ✓"),
                text("Artist", "Artist A\u0000Artist B"),
                text("Album", "An Album"),
                text("Track", "7/12"),
                text("Disc", "2/2"),
                text("Year", "2019-06-01"),
            ),
        )
        assertEquals(FileTags("Déjà vu ✓", "Artist A, Artist B", "An Album", 2019, 2007), tags)
    }

    @Test
    fun `keys are read in any case, and a year may be a date`() {
        val tags = read(audio + apeTag(text("title", "T"), text("TRACK", "5"), text("date", "2022")))
        assertEquals(FileTags("T", null, null, 2022, 5), tags)
    }

    @Test
    fun `an APE tag before an ID3v1 tag is the one read`() {
        val tags = read(audio + apeTag(text("Title", "From APE")) + id3v1("From ID3v1", track = 3))
        assertEquals("From APE", tags?.title)
    }

    @Test
    fun `an ID3v1 tag alone gives its fields and track`() {
        assertEquals(FileTags("Song", "Band", "Record", 1999, 3), read(audio + id3v1("Song", track = 3)))
    }

    @Test
    fun `an APE genre is read, an ID3v1 number named`() {
        assertEquals("Bollywood", read(audio + apeTag(text("Title", "T"), text("Genre", "Bollywood")))?.genre)
        assertEquals("Rock", read(audio + apeTag(text("Title", "T"), text("genre", "(17)")))?.genre)
    }

    @Test
    fun `an ID3v1 tag's genre byte is its name, 255 none`() {
        assertEquals("Jazz", read(audio + id3v1("Song", track = 3, genre = 8))?.genre)
        assertNull(read(audio + id3v1("Song", track = 3))?.genre)
    }

    @Test
    fun `a file without tags has none`() {
        assertNull(read(audio))
        assertNull(read(ByteArray(10)))
    }

    @Test
    fun `a damaged tag gives none, not a crash`() {
        val tag = apeTag(text("Title", "T"))
        // A size larger than the file.
        val footer = tag.size - 32
        val broken = tag.copyOf().also { ByteBuffer.wrap(it, footer + 12, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(1 shl 30) }
        assertNull(read(audio + broken))
        // Items cut short: what can be read is kept.
        assertEquals(FileTags(null, null, null, null, null), read(audio + apeTag(text("Title", "T"), itemCount = 5, cut = 4)))
    }

    @Test
    fun `the front cover is read from its binary item`() {
        val picture = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
        val file = audio + apeTag(text("Title", "T"), binary("Cover Art (Front)", "cover.jpg".toByteArray() + 0.toByte() + picture))
        assertArrayEquals(picture, withFile(file) { readEndTagCover(it) })
        assertNull(withFile(audio + apeTag(text("Title", "T"))) { readEndTagCover(it) })
    }

    @Test
    fun `an APE tag's Cuesheet item is the file's cue sheet`() {
        val sheet = "FILE \"a.ape\" WAVE\nTRACK 01 AUDIO\nINDEX 01 00:00:00\n"
        assertEquals(sheet, withFile(audio + apeTag(text("Title", "T"), text("CUESHEET", sheet))) { readApeCueSheet(it) })
        assertNull(withFile(audio + apeTag(text("Title", "T"))) { readApeCueSheet(it) })
    }

    private fun read(bytes: ByteArray) = withFile(bytes) { readEndTags(it) }

    private fun <T> withFile(bytes: ByteArray, read: (java.nio.channels.FileChannel) -> T): T {
        val file = File.createTempFile("tags", ".ape")
        try {
            file.writeBytes(bytes)
            return RandomAccessFile(file, "r").use { read(it.channel) }
        } finally {
            file.delete()
        }
    }

    private fun text(key: String, value: String) = item(key, value.toByteArray(Charsets.UTF_8), flags = 0)

    private fun binary(key: String, value: ByteArray) = item(key, value, flags = 2)

    private fun item(key: String, value: ByteArray, flags: Int): ByteArray =
        le(value.size) + le(flags) + key.toByteArray(Charsets.US_ASCII) + 0.toByte() + value

    /** An APEv2 tag: header, items, footer. [cut] drops bytes from the items' end, as damage. */
    private fun apeTag(vararg items: ByteArray, itemCount: Int = items.size, cut: Int = 0): ByteArray {
        val body = items.fold(ByteArray(0)) { all, item -> all + item }.let { it.copyOf(it.size - cut) }
        fun headerOrFooter(isHeader: Boolean) = "APETAGEX".toByteArray() + le(2000) + le(body.size + 32) + le(itemCount) +
            le(if (isHeader) 0xA0000000.toInt() else 0x80000000.toInt()) + ByteArray(8)
        return headerOrFooter(true) + body + headerOrFooter(false)
    }

    private fun id3v1(title: String, track: Int, genre: Int = 0xFF): ByteArray {
        fun field(text: String, size: Int) = text.toByteArray(Charsets.ISO_8859_1).copyOf(size)
        return "TAG".toByteArray() + field(title, 30) + field("Band", 30) + field("Record", 30) + field("1999", 4) +
            ByteArray(28) + 0.toByte() + track.toByte() + genre.toByte()
    }

    private fun le(value: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

    /** An APEv1 tag: items and footer only, version 1000. */
    private fun apeV1Tag(vararg items: ByteArray): ByteArray {
        val body = items.fold(ByteArray(0)) { all, item -> all + item }
        return body + "APETAGEX".toByteArray() + le(1000) + le(body.size + 32) + le(items.size) + le(0) + ByteArray(8)
    }

    @Test
    fun `an APEv1 tag, without a header, gives the song's tags`() {
        assertEquals(FileTags("Old", "Band", null, null, 1), read(audio + apeV1Tag(text("Title", "Old"), text("Artist", "Band"), text("Track", "1"))))
    }

    @Test
    fun `the tags at the end start at the APE tag's header, else its items, else the ID3v1 tag`() {
        fun start(bytes: ByteArray) = withFile(bytes) { endTagsStart(it) }
        assertEquals(1000L, start(audio + apeTag(text("Title", "T"))))
        assertEquals(1000L, start(audio + apeTag(text("Title", "T")) + id3v1("T", track = 1)))
        assertEquals(1000L, start(audio + apeV1Tag(text("Title", "T"))))
        assertEquals(1000L, start(audio + id3v1("T", track = 1)))
        assertEquals(1000L, start(audio))
    }

    @Test
    fun `an ID3v1 tag without a track number, or with a blank year, leaves them out`() {
        // ID3v1.0: the comment runs to its end, no zero before the last byte.
        val v10 = "TAG".toByteArray() + "Song".toByteArray().copyOf(30) + "Band".toByteArray().copyOf(30) +
            ByteArray(30) + "    ".toByteArray() + "comment comment comment commen".toByteArray() + 0xFF.toByte()
        assertEquals(FileTags("Song", "Band", null, null, null), read(audio + v10))
    }

    @Test
    fun `ID3v1 fields are Latin-1, trimmed of padding spaces`() {
        val tag = "TAG".toByteArray() + "Café      ".toByteArray(Charsets.ISO_8859_1).copyOf(30) +
            "  Band  ".toByteArray().copyOf(30) + ByteArray(30) + "1999".toByteArray() + ByteArray(30) + 0xFF.toByte() // no genre
        assertEquals(FileTags("Café", "Band", null, 1999, null), read(audio + tag))
    }

    @Test
    fun `a disc number may be under DiscNumber, and a track without one has disc 0`() {
        assertEquals(3004, read(audio + apeTag(text("Track", "4"), text("DiscNumber", "3/3")))?.track)
        assertEquals(4, read(audio + apeTag(text("Track", "04/10")))?.track)
        assertNull(read(audio + apeTag(text("Disc", "2"), text("Title", "T")))?.track)
    }

    @Test
    fun `a year out of range or not a number is no year`() {
        assertNull(read(audio + apeTag(text("Year", "0000"), text("Title", "T")))?.year)
        assertNull(read(audio + apeTag(text("Year", "unknown"), text("Title", "T")))?.year)
    }

    @Test
    fun `a read-only text item is still read, a binary item with a text key is not`() {
        val readOnly = item("Title", "Locked".toByteArray(), flags = 1)
        assertEquals("Locked", read(audio + apeTag(readOnly))?.title)
        assertNull(read(audio + apeTag(binary("Title", "Bytes".toByteArray()), text("Album", "A")))?.title)
    }

    @Test
    fun `items it doesn't know, such as a cover, are passed over to the ones after`() {
        val tags = read(audio + apeTag(binary("Cover Art (Front)", "c.jpg".toByteArray() + 0 + ByteArray(5000)), text("Comment", "x"), text("Title", "After")))
        assertEquals("After", tags?.title)
    }

    @Test
    fun `a cue sheet item that is binary, or a cover without a picture, gives none`() {
        assertNull(withFile(audio + apeTag(binary("Cuesheet", "FILE x".toByteArray()))) { readApeCueSheet(it) })
        assertNull(withFile(audio + apeTag(binary("Cover Art (Back)", "b.jpg".toByteArray() + 0 + byteArrayOf(1)))) { readEndTagCover(it) })
    }

    @Test
    fun `a footer with an item count beyond reason is no tag`() {
        val tag = apeTag(text("Title", "T"), itemCount = 5_000)
        assertNull(read(audio + tag))
    }

    @Test
    fun `the cue sheet item keeps UTF-8 titles`() {
        val sheet = "FILE \"Альбом.ape\" WAVE\nTRACK 01 AUDIO\nTITLE \"Déjà vu\"\nINDEX 01 00:00:00\n"
        assertEquals(sheet, withFile(audio + apeTag(text("Cuesheet", sheet))) { readApeCueSheet(it) })
    }
}

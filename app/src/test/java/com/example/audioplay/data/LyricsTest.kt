package com.example.audioplay.data

import com.example.audioplay.data.Lyrics.Line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsTest {

    @Test
    fun `timed lines make synced lyrics, metadata dropped`() {
        val lyrics = Lyrics.parse(
            """
            [ar:M83]
            [ti:Midnight City]
            [00:12.40]Waiting in a car
            [00:15.5]Waiting for a ride in the dark
            [01:02.123]The night city grows
            """.trimIndent(),
        )
        assertEquals(
            Lyrics.Synced(
                listOf(
                    Line(12_400, "Waiting in a car"),
                    Line(15_500, "Waiting for a ride in the dark"),
                    Line(62_123, "The night city grows"),
                ),
            ),
            lyrics,
        )
    }

    @Test
    fun `a line with several times repeats, sorted by time`() {
        val lyrics = Lyrics.parse("[00:30.00][00:10.00]Chorus\n[00:20.00]Verse") as Lyrics.Synced
        assertEquals(listOf(Line(10_000, "Chorus"), Line(20_000, "Verse"), Line(30_000, "Chorus")), lyrics.lines)
    }

    @Test
    fun `offset moves every line earlier, never below zero`() {
        val lyrics = Lyrics.parse("[offset:+500]\n[00:00.20]A\n[00:02.00]B") as Lyrics.Synced
        assertEquals(listOf(Line(0, "A"), Line(1_500, "B")), lyrics.lines)
        val later = Lyrics.parse("[offset:-500]\n[00:02.00]B") as Lyrics.Synced
        assertEquals(listOf(Line(2_500, "B")), later.lines)
    }

    @Test
    fun `an empty timed line is a gap`() {
        val lyrics = Lyrics.parse("[00:01.00]Words\n[00:05.00]") as Lyrics.Synced
        assertEquals(listOf(Line(1_000, "Words"), Line(5_000, "")), lyrics.lines)
    }

    @Test
    fun `text without times is plain, section labels kept`() {
        assertEquals(
            Lyrics.Plain("[Chorus]\nWaiting in a car\n\nWaiting for a ride"),
            Lyrics.parse("\n[Chorus]\r\nWaiting in a car\r\n\r\nWaiting for a ride\n\n"),
        )
    }

    @Test
    fun `no words is no lyrics`() {
        assertNull(Lyrics.parse("  \n\n"))
        assertNull(Lyrics.parse("[ar:Someone]\n[ti:Song]"))
        assertNull(Lyrics.parse("[00:01.00]\n[00:02.00]"))
    }

    @Test
    fun `line at a position is the last one started`() {
        val lyrics = Lyrics.Synced(listOf(Line(1_000, "a"), Line(2_000, "b"), Line(3_000, "c")))
        assertEquals(-1, lyrics.lineAt(999))
        assertEquals(0, lyrics.lineAt(1_000))
        assertEquals(1, lyrics.lineAt(2_999))
        assertEquals(2, lyrics.lineAt(60_000))
        assertEquals(-1, Lyrics.Synced(emptyList()).lineAt(5_000))
    }

    @Test
    fun `USLT frame text after language and description`() {
        // UTF-8, "eng", description "d", null, text.
        val utf8 = byteArrayOf(3) + "eng".toByteArray() + "d".toByteArray() + 0 + "Héllo\nworld".toByteArray()
        assertEquals("Héllo\nworld", Lyrics.usltText(utf8))
        // UTF-16 with byte-order marks, empty description.
        val utf16 = byteArrayOf(1) + "eng".toByteArray() +
            "".toByteArray(Charsets.UTF_16) + byteArrayOf(0, 0) + "Hi".toByteArray(Charsets.UTF_16)
        assertEquals("Hi", Lyrics.usltText(utf16))
        // Latin-1, no description, trailing null.
        val latin = byteArrayOf(0) + "eng".toByteArray() + 0 + "Café".toByteArray(Charsets.ISO_8859_1) + 0
        assertEquals("Café", Lyrics.usltText(latin))
        assertNull(Lyrics.usltText(byteArrayOf(3, 'e'.code.toByte())))
    }

    @Test
    fun `a track's part of an album's lyrics is timed from the track's start`() {
        val album = Lyrics.Synced(
            listOf(Lyrics.Line(10_000, "One"), Lyrics.Line(200_000, "Two"), Lyrics.Line(250_000, ""), Lyrics.Line(400_000, "Three")),
        )
        assertEquals(Lyrics.Synced(listOf(Lyrics.Line(0, "Two"), Lyrics.Line(50_000, ""))), album.part(200_000, 400_000))
        assertEquals(Lyrics.Synced(listOf(Lyrics.Line(100_000, "Three"))), album.part(300_000, null))
        // Music only: no words sung.
        assertEquals(null, album.part(240_000, 390_000))
    }

    private fun synced(text: String) = (Lyrics.parse(text) as Lyrics.Synced).lines

    @Test
    fun `times may lack a fraction, use a colon before it, or run past 99 minutes`() {
        assertEquals(
            listOf(Line(1_500, "b"), Line(62_000, "a"), Line(6_000_000, "c"), Line(6_000_007, "d")),
            synced("[1:02]a\n[00:01:50]b\n[100:00.00]c\n[100:00.007]d"),
        )
    }

    @Test
    fun `times separated by spaces, and spaces around the words, are allowed`() {
        assertEquals(listOf(Line(1_000, "Words"), Line(2_000, "Words")), synced("  [00:01.00] [00:02.00]   Words   "))
    }

    @Test
    fun `brackets later in a line are words`() {
        assertEquals(listOf(Line(1_000, "Hello [world] (yeah)")), synced("[00:01.00]Hello [world] (yeah)"))
        assertEquals(listOf(Line(1_000, "[Chorus]")), synced("[00:01.00][Chorus]"))
    }

    @Test
    fun `lines at the same time keep the file's order`() {
        assertEquals(listOf(Line(1_000, "first"), Line(1_000, "second")), synced("[00:01.00]first\n[00:01.00]second"))
    }

    @Test
    fun `in synced lyrics, lines without a time are dropped`() {
        assertEquals(listOf(Line(1_000, "Sung")), synced("Lyrics by Someone\n[00:01.00]Sung\nTranscribed by Me"))
    }

    @Test
    fun `offset may come after the lines, with spaces, and a bad one is ignored`() {
        assertEquals(listOf(Line(500, "A")), synced("[00:01.00]A\n[offset:500]"))
        assertEquals(listOf(Line(800, "A")), synced("[offset: +200]\n[00:01.00]A"))
        assertEquals(listOf(Line(1_000, "A")), synced("[offset:soon]\n[00:01.00]A"))
    }

    @Test
    fun `other metadata tags are dropped wherever they are`() {
        assertEquals(
            listOf(Line(1_000, "A"), Line(2_000, "B")),
            synced("[ti:Song]\n[00:01.00]A\n[by:someone]\n[length:03:20]\n[re:Editor]\n[ve:1.0]\n[#:comment]\n[00:02.00]B"),
        )
    }

    @Test
    fun `a time tag with a damaged time makes the line plain`() {
        // "[00:1x.00]" is no time: with no timed lines, all is plain.
        assertEquals(Lyrics.Plain("[00:1x.00]Words"), Lyrics.parse("[00:1x.00]Words"))
        // An unclosed bracket is words too.
        assertEquals(Lyrics.Plain("[00:01.00 Words"), Lyrics.parse("[00:01.00 Words"))
    }

    @Test
    fun `a single line of plain text is plain lyrics`() {
        assertEquals(Lyrics.Plain("Just one line"), Lyrics.parse("Just one line"))
    }

    @Test
    fun `line at a position with lines at the same time is the later one`() {
        val lyrics = Lyrics.Synced(listOf(Line(1_000, "a"), Line(1_000, "b"), Line(2_000, "c")))
        assertEquals(1, lyrics.lineAt(1_000))
        assertEquals(-1, lyrics.lineAt(-1))
    }

    @Test
    fun `a track's part includes a line at its start and leaves out one at its end`() {
        val album = Lyrics.Synced(listOf(Line(100_000, "Start"), Line(200_000, "Next track")))
        assertEquals(Lyrics.Synced(listOf(Line(0, "Start"))), album.part(100_000, 200_000))
        assertEquals(Lyrics.Synced(listOf(Line(0, "Next track"))), album.part(200_000, null))
        assertNull(album.part(300_000, null))
    }

    @Test
    fun `USLT text in UTF-16 big-endian, or with a UTF-16 description`() {
        val be = byteArrayOf(2) + "eng".toByteArray() + "d".toByteArray(Charsets.UTF_16BE) + byteArrayOf(0, 0) +
            "Hi".toByteArray(Charsets.UTF_16BE)
        assertEquals("Hi", Lyrics.usltText(be))
        val described = byteArrayOf(1) + "eng".toByteArray() + "ab".toByteArray(Charsets.UTF_16) + byteArrayOf(0, 0) +
            "Words".toByteArray(Charsets.UTF_16)
        assertEquals("Words", Lyrics.usltText(described))
    }

    @Test
    fun `USLT with an unknown encoding, no end to its description, or no words is none`() {
        assertNull(Lyrics.usltText(byteArrayOf(9) + "eng".toByteArray() + 0 + "x".toByteArray()))
        assertNull(Lyrics.usltText(byteArrayOf(3) + "eng".toByteArray() + "never ends".toByteArray()))
        assertNull(Lyrics.usltText(byteArrayOf(3) + "eng".toByteArray() + 0 + "  \n ".toByteArray()))
        assertNull(Lyrics.usltText(byteArrayOf(3) + "eng".toByteArray() + 0))
    }

    @Test
    fun `lyrics read from a Windows-1252 lrc file keep their accents`() {
        val bytes = "[00:01.00]Caf".toByteArray() + 0xE9.toByte() + " d".toByteArray() + 0xE9.toByte() + "j".toByteArray() + 0xE0.toByte()
        assertEquals(listOf(Line(1_000, "Café déjà")), synced(TextFiles.decode(bytes)))
    }


    @Test
    fun `enhanced LRC word times are left out of a line's words`() {
        assertEquals(
            Lyrics.Synced(listOf(Line(12_000, "Waiting in a car"), Line(15_000, "Waiting"))),
            Lyrics.parse("[00:12.00]<00:12.00>Waiting <00:12.50>in <00:12.80>a <00:13.00>car\n[00:15.00]<00:15.00>Waiting<00:16.00>"),
        )
    }

    @Test
    fun `angle brackets that aren't times stay in the words`() {
        assertEquals(Lyrics.Synced(listOf(Line(1_000, "<3 you"))), Lyrics.parse("[00:01.00]<3 you"))
    }

    @Test
    fun `a section label with a colon stays in plain lyrics`() {
        assertEquals(Lyrics.Plain("[Chorus: Beyoncé]\nWords"), Lyrics.parse("[Chorus: Beyoncé]\nWords"))
        assertEquals(Lyrics.Plain("[Verse 1: Jay-Z]\nMore"), Lyrics.parse("[Verse 1: Jay-Z]\nMore"))
    }

    @Test
    fun `the standard LRC tags are dropped, in any case`() {
        val text = "[AR:a]\n[al:b]\n[au:c]\n[by:d]\n[length: 03:20]\n[re:e]\n[ve:1]\n[tool:f]\n[la:en]\n[id:x]\n[#:note]\nWords"
        assertEquals(Lyrics.Plain("Words"), Lyrics.parse(text))
    }

    @Test
    fun `offset is read in any case`() {
        assertEquals(Lyrics.Synced(listOf(Line(800, "Hi"))), Lyrics.parse("[OFFSET:+200]\n[00:01.00]Hi"))
    }

}

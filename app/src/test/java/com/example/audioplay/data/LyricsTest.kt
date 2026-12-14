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
}

package com.example.audioplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CueSheetTest {

    @Test
    fun `reads the album, its files and their audio tracks`() {
        val text = """
            REM GENRE Rock
            REM DATE 1997
            REM DISCNUMBER 2
            PERFORMER "The Band"
            TITLE "The Album"
            FILE "The Album.flac" WAVE
              TRACK 01 AUDIO
                TITLE "First"
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                TITLE "Second"
                PERFORMER "Guest"
                INDEX 00 04:10:50
                INDEX 01 04:12:00
              TRACK 03 DATA
                INDEX 01 08:00:00
        """.trimIndent()
        assertEquals(
            CueSheet(
                title = "The Album",
                performer = "The Band",
                year = 1997,
                disc = 2,
                files = listOf(
                    CueSheet.File(
                        "The Album.flac",
                        listOf(
                            CueSheet.Track(1, "First", null, 0),
                            // INDEX 01 is the start; the pregap before it ends the track before.
                            CueSheet.Track(2, "Second", "Guest", 252_000),
                        ),
                    ),
                ),
            ),
            CueSheet.parse(text),
        )
    }

    @Test
    fun `bare values, Windows line ends and lower-case commands are read`() {
        val text = "title Album\r\nfile Album.ape WAVE\r\ntrack 1 audio\r\ntitle One\r\nindex 1 0:00:00\r\n"
        val sheet = CueSheet.parse(text)
        assertEquals("Album", sheet?.title)
        assertEquals(listOf(CueSheet.File("Album.ape", listOf(CueSheet.Track(1, "One", null, 0)))), sheet?.files)
    }

    @Test
    fun `a track with only INDEX 00 starts there`() {
        val sheet = CueSheet.parse("FILE \"a.wav\" WAVE\nTRACK 01 AUDIO\nINDEX 00 00:02:00\n")
        assertEquals(2_000L, sheet?.files?.single()?.tracks?.single()?.startMs)
    }

    @Test
    fun `frames are 75 a second, rounded the same way every time`() {
        assertEquals(0L, CueSheet.timeMs("00:00:00"))
        assertEquals(13L, CueSheet.timeMs("00:00:01"))
        assertEquals(1_987L, CueSheet.timeMs("00:01:74"))
        assertEquals(6_000_000L, CueSheet.timeMs("100:00:00"))
        assertNull(CueSheet.timeMs("00:60:00"))
        assertNull(CueSheet.timeMs("00:00:75"))
        assertNull(CueSheet.timeMs("1:2"))
    }

    @Test
    fun `text with no audio tracks is no cue sheet`() {
        assertNull(CueSheet.parse(""))
        assertNull(CueSheet.parse("Just some text\nwith lines"))
        assertNull(CueSheet.parse("FILE \"a.bin\" BINARY\nTRACK 01 MODE1/2352\nINDEX 01 00:00:00\n"))
    }

    @Test
    fun `a track whose pregap ends the file before starts at its INDEX 01 in the next file`() {
        val text = """
            FILE "01.wav" WAVE
              TRACK 01 AUDIO
                TITLE "One"
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                TITLE "Two"
                PERFORMER "Guest"
                INDEX 00 03:58:20
            FILE "02.wav" WAVE
                INDEX 01 00:00:00
              TRACK 03 AUDIO
                TITLE "Three"
                INDEX 00 04:01:00
            FILE "03.wav" WAVE
                INDEX 01 00:00:00
        """.trimIndent()
        assertEquals(
            listOf(
                CueSheet.File("01.wav", listOf(CueSheet.Track(1, "One", null, 0))),
                CueSheet.File("02.wav", listOf(CueSheet.Track(2, "Two", "Guest", 0))),
                CueSheet.File("03.wav", listOf(CueSheet.Track(3, "Three", null, 0))),
            ),
            CueSheet.parse(text)?.files,
        )
    }

    @Test
    fun `a track carried into the next file with no INDEX 01 there is dropped`() {
        val text = "FILE \"01.wav\" WAVE\nTRACK 01 AUDIO\nINDEX 01 00:00:00\nTRACK 02 AUDIO\nINDEX 00 03:00:00\n" +
            "FILE \"02.wav\" WAVE\nTRACK 03 AUDIO\nINDEX 01 00:00:00\n"
        assertEquals(
            listOf(
                CueSheet.File("01.wav", listOf(CueSheet.Track(1, null, null, 0))),
                CueSheet.File("02.wav", listOf(CueSheet.Track(3, null, null, 0))),
            ),
            CueSheet.parse(text)?.files,
        )
    }

    @Test
    fun `a track with INDEX 01 stays in its file when the next FILE comes`() {
        val text = "FILE \"01.wav\" WAVE\nTRACK 01 AUDIO\nINDEX 00 00:00:00\nINDEX 01 00:02:00\nFILE \"02.wav\" WAVE\nTRACK 02 AUDIO\nINDEX 01 00:00:00\n"
        assertEquals(
            listOf(
                CueSheet.File("01.wav", listOf(CueSheet.Track(1, null, null, 2_000))),
                CueSheet.File("02.wav", listOf(CueSheet.Track(2, null, null, 0))),
            ),
            CueSheet.parse(text)?.files,
        )
    }

    @Test
    fun `a tab between a command and its value separates them`() {
        val sheet = CueSheet.parse("REM\tDATE\t2001\nFILE\t\"a.flac\"\tWAVE\nTRACK\t01 AUDIO\nTITLE\t\"One\"\nINDEX\t01 00:00:00\n")
        assertEquals(listOf(CueSheet.File("a.flac", listOf(CueSheet.Track(1, "One", null, 0)))), sheet?.files)
        assertEquals(2001, sheet?.year)
        assertEquals("a.flac", CueSheet.parse("FILE a.flac\tWAVE\nTRACK 01 AUDIO\nINDEX 01 00:00:00\n")?.files?.single()?.name)
    }

    @Test
    fun `a byte-order mark before the first line is ignored`() {
        val sheet = CueSheet.parse("\uFEFFFILE \"a.flac\" WAVE\nTRACK 01 AUDIO\nINDEX 01 00:00:00\nTRACK 02 AUDIO\nINDEX 01 01:00:00\n")
        assertEquals(2, sheet?.files?.single()?.tracks?.size)
    }

    @Test
    fun `a title missing its closing quote keeps its words`() {
        val track = CueSheet.parse("FILE \"a.flac\" WAVE\nTRACK 01 AUDIO\nTITLE \"Unclosed title\nINDEX 01 00:00:00\n")
            ?.files?.single()?.tracks?.single()
        assertEquals("Unclosed title", track?.title)
        // A lone quote is no title.
        assertNull(CueSheet.parse("FILE \"a.flac\" WAVE\nTRACK 01 AUDIO\nTITLE \"\nINDEX 01 00:00:00\n")?.files?.single()?.tracks?.single()?.title)
    }
}

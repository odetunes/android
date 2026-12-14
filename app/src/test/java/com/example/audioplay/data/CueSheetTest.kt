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
}

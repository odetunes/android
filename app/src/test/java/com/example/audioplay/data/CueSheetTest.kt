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
    fun `one file per track, each track's INDEX 01 under its own FILE, gives each file its track`() {
        val text = """
            FILE "01.wav" WAVE
              TRACK 01 AUDIO
                TITLE "One"
                INDEX 01 00:00:00
            FILE "02.wav" WAVE
              TRACK 02 AUDIO
                TITLE "Two"
                INDEX 00 00:00:00
                INDEX 01 00:01:00
        """.trimIndent()
        assertEquals(
            listOf(
                CueSheet.File("01.wav", listOf(CueSheet.Track(1, "One", null, 0))),
                CueSheet.File("02.wav", listOf(CueSheet.Track(2, "Two", null, 1_000))),
            ),
            CueSheet.parse(text)?.files,
        )
    }

    @Test
    fun `one sheet with two album files keeps each file's tracks apart`() {
        val text = """
            TITLE "Box"
            FILE "CD1.flac" WAVE
              TRACK 01 AUDIO
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                INDEX 01 03:00:00
            FILE "CD2.flac" WAVE
              TRACK 01 AUDIO
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                INDEX 01 05:00:00
        """.trimIndent()
        val files = CueSheet.parse(text)?.files
        assertEquals(listOf("CD1.flac", "CD2.flac"), files?.map { it.name })
        assertEquals(listOf(listOf(0L, 180_000L), listOf(0L, 300_000L)), files?.map { f -> f.tracks.map { it.startMs } })
        assertEquals("Box", CueSheet.parse(text)?.title)
    }

    @Test
    fun `tracks before any FILE line belong to no file and are dropped`() {
        val text = "TRACK 01 AUDIO\nINDEX 01 00:00:00\nFILE \"a.flac\" WAVE\nTRACK 02 AUDIO\nINDEX 01 00:00:00\n"
        assertEquals(listOf(CueSheet.File("a.flac", listOf(CueSheet.Track(2, null, null, 0)))), CueSheet.parse(text)?.files)
        assertNull(CueSheet.parse("TRACK 01 AUDIO\nINDEX 01 00:00:00\n"))
    }

    @Test
    fun `a FILE line with no tracks adds no file`() {
        val text = "FILE \"empty.wav\" WAVE\nFILE \"a.flac\" WAVE\nTRACK 01 AUDIO\nINDEX 01 00:00:00\n"
        assertEquals(listOf("a.flac"), CueSheet.parse(text)?.files?.map { it.name })
    }

    @Test
    fun `old Mac line ends, blank lines, tabs and extra spaces are read`() {
        val text = "\r\n\tTITLE   \"Album\"  \r\r  FILE \"a.flac\"  WAVE\r\t\tTRACK  01   AUDIO\r\t\t\tINDEX   01    00:02:00   \r"
        val sheet = CueSheet.parse(text)
        assertEquals("Album", sheet?.title)
        assertEquals(listOf(CueSheet.File("a.flac", listOf(CueSheet.Track(1, null, null, 2_000)))), sheet?.files)
    }

    @Test
    fun `REM DATE and DISCNUMBER are read in their common forms`() {
        fun sheet(rem: String) = CueSheet.parse("$rem\nFILE \"a.flac\" WAVE\nTRACK 01 AUDIO\nINDEX 01 00:00:00\n")
        assertEquals(2001, sheet("REM DATE \"2001\"")?.year)
        assertEquals(2001, sheet("REM DATE 2001-05-01")?.year)
        assertEquals(2001, sheet("rem date 2001/05/01")?.year)
        assertNull(sheet("REM DATE unknown")?.year)
        assertNull(sheet("REM DATE")?.year)
        assertNull(sheet("REM DATE 0000")?.year)
        assertEquals(1, sheet("REM DISCNUMBER 1/2")?.disc)
        assertEquals(3, sheet("REM DISCNUMBER \"3\"")?.disc)
        assertNull(sheet("REM DISCNUMBER 0")?.disc)
        assertNull(sheet("REM DISCNUMBER one")?.disc)
        assertNull(sheet("REM COMMENT \"ExactAudioCopy v1.6\"")?.year)
    }

    @Test
    fun `REM lines inside a track don't change the album`() {
        val text = "REM DATE 1999\nFILE \"a.flac\" WAVE\nTRACK 01 AUDIO\nREM DATE 2005\nREM DISCNUMBER 4\nINDEX 01 00:00:00\n"
        val sheet = CueSheet.parse(text)
        assertEquals(1999, sheet?.year)
        assertNull(sheet?.disc)
    }

    @Test
    fun `album TITLE and PERFORMER after FILE but before the first TRACK are the album's`() {
        val sheet = CueSheet.parse("FILE \"a.flac\" WAVE\nTITLE \"Album\"\nPERFORMER \"Band\"\nTRACK 01 AUDIO\nINDEX 01 00:00:00\n")
        assertEquals("Album", sheet?.title)
        assertEquals("Band", sheet?.performer)
        assertEquals(CueSheet.Track(1, null, null, 0), sheet?.files?.single()?.tracks?.single())
    }

    @Test
    fun `missing titles and performers are null, empty quotes too`() {
        val text = "TITLE \"\"\nPERFORMER \"  \"\nFILE \"a.flac\" WAVE\nTRACK 01 AUDIO\nTITLE \"\"\nINDEX 01 00:00:00\n"
        val sheet = CueSheet.parse(text)
        assertNull(sheet?.title)
        assertNull(sheet?.performer)
        assertEquals(CueSheet.Track(1, null, null, 0), sheet?.files?.single()?.tracks?.single())
    }

    @Test
    fun `quoted values keep inner quotes and drop what follows the closing one`() {
        val text = "FILE \"a.flac\" WAVE\nTRACK 01 AUDIO\nTITLE \"Say \"Hi\" now\"\nPERFORMER \"Band\" extra\nINDEX 01 00:00:00\n"
        val track = CueSheet.parse(text)?.files?.single()?.tracks?.single()
        assertEquals("Say \"Hi\" now", track?.title)
        assertEquals("Band", track?.performer)
    }

    @Test
    fun `unicode titles are kept as written`() {
        val track = CueSheet.parse("FILE \"Альбом.flac\" WAVE\nTRACK 01 AUDIO\nTITLE \"夜に駆ける — Déjà vu\"\nINDEX 01 00:00:00\n")
            ?.files?.single()
        assertEquals("Альбом.flac", track?.name)
        assertEquals("夜に駆ける — Déjà vu", track?.tracks?.single()?.title)
    }

    @Test
    fun `a bare file name may hold spaces, its type after the last one`() {
        assertEquals("My Album.flac", CueSheet.parse("FILE My Album.flac WAVE\nTRACK 01 AUDIO\nINDEX 01 00:00:00\n")?.files?.single()?.name)
        assertEquals("album.flac", CueSheet.parse("FILE album.flac\nTRACK 01 AUDIO\nINDEX 01 00:00:00\n")?.files?.single()?.name)
        // A path in the name is kept: CueTracks takes the name from it.
        assertEquals("CD1\\a.flac", CueSheet.parse("FILE \"CD1\\a.flac\" WAVE\nTRACK 01 AUDIO\nINDEX 01 00:00:00\n")?.files?.single()?.name)
    }

    @Test
    fun `a track with no usable INDEX or number is dropped, the others kept`() {
        val text = """
            FILE "a.flac" WAVE
              TRACK 01 AUDIO
                TITLE "No index"
              TRACK 02 AUDIO
                TITLE "Bad time"
                INDEX 01 99:99:99
              TRACK XX AUDIO
                TITLE "Bad number"
                INDEX 01 01:00:00
              TRACK 04 AUDIO
                TITLE "Good"
                INDEX 01 02:00:00
        """.trimIndent()
        assertEquals(listOf(CueSheet.Track(4, "Good", null, 120_000)), CueSheet.parse(text)?.files?.single()?.tracks)
    }

    @Test
    fun `a bad INDEX 01 falls back to INDEX 00, and INDEX 02 is ignored`() {
        val text = "FILE \"a.flac\" WAVE\nTRACK 01 AUDIO\nINDEX 00 00:01:00\nINDEX 01 xx\nINDEX 02 00:09:00\n"
        assertEquals(1_000L, CueSheet.parse(text)?.files?.single()?.tracks?.single()?.startMs)
    }

    @Test
    fun `INDEX 01 before INDEX 00 still starts the track`() {
        val text = "FILE \"a.flac\" WAVE\nTRACK 01 AUDIO\nINDEX 01 00:05:00\nINDEX 00 00:03:00\n"
        assertEquals(5_000L, CueSheet.parse(text)?.files?.single()?.tracks?.single()?.startMs)
    }

    @Test
    fun `a data track before the audio, as on an enhanced CD, is skipped`() {
        val text = "FILE \"a.bin\" BINARY\nTRACK 01 MODE1/2352\nINDEX 01 00:00:00\nTRACK 02 AUDIO\nTITLE \"Song\"\nINDEX 01 10:00:00\n"
        assertEquals(listOf(CueSheet.Track(2, "Song", null, 600_000)), CueSheet.parse(text)?.files?.single()?.tracks)
    }

    @Test
    fun `lines it doesn't know are skipped`() {
        val text = """
            CATALOG 0123456789012
            CDTEXTFILE "a.cdt"
            FILE "a.flac" WAVE
              TRACK 01 AUDIO
                FLAGS DCP
                ISRC USABC1234567
                SONGWRITER "Writer"
                PREGAP 00:02:00
                INDEX 01 00:00:00
                POSTGAP 00:01:00
        """.trimIndent()
        assertEquals(listOf(CueSheet.Track(1, null, null, 0)), CueSheet.parse(text)?.files?.single()?.tracks)
    }

    @Test
    fun `frame times keep their meeting point and reject damaged forms`() {
        // Every frame is a distinct, rising ms value: one track's end meets the next's start.
        val ms = (0..74).map { CueSheet.timeMs("00:00:%02d".format(it))!! }
        assertEquals(ms.sorted().distinct(), ms)
        assertEquals(60_000L, CueSheet.timeMs("01:00:00"))
        assertNull(CueSheet.timeMs("-1:00:00"))
        assertNull(CueSheet.timeMs("00:00:-1"))
        assertNull(CueSheet.timeMs("aa:00:00"))
        assertNull(CueSheet.timeMs("00:00:00:00"))
        assertNull(CueSheet.timeMs(""))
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

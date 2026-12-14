package com.example.audioplay.data

import org.junit.Assert.assertEquals
import org.junit.Test

class M3uTest {

    @Test
    fun `writes extended M3U with length and artist - title`() {
        val text = M3u.write(
            listOf(
                M3u.Entry("/storage/emulated/0/Music/a.mp3", 245, "M83", "Midnight City"),
                M3u.Entry("/storage/emulated/0/Music/b.mp3", 60, null, "Untitled"),
            ),
        )
        assertEquals(
            "#EXTM3U\n#EXTINF:245,M83 - Midnight City\n/storage/emulated/0/Music/a.mp3\n" +
                "#EXTINF:60,Untitled\n/storage/emulated/0/Music/b.mp3\n",
            text,
        )
    }

    @Test
    fun `reads song lines, skipping comments, blanks and a BOM, as plain paths`() {
        val text = "\uFEFF#EXTM3U\n#EXTINF:1,x\n/sdcard/Music/a.mp3\n\nfile:///storage/emulated/0/My%20Music/b.mp3\r\nMusic\\c.flac\n"
        assertEquals(
            listOf("/sdcard/Music/a.mp3", "/storage/emulated/0/My Music/b.mp3", "Music/c.flac"),
            M3u.read(text).map { it.path },
        )
    }

    @Test
    fun `an address decodes its escapes as UTF-8, keeping a lone percent and a plus`() {
        val text = "file:///Music/Caf%C3%A9.mp3\nfile:///Music/100%.mp3\nfile:///Music/50%25 off.mp3\nfile:///Music/A+B.mp3\n"
        assertEquals(
            listOf("/Music/Café.mp3", "/Music/100%.mp3", "/Music/50% off.mp3", "/Music/A+B.mp3"),
            M3u.read(text).map { it.path },
        )
    }

    @Test
    fun `matches by full path, else by name preferring the closest folders, skipping the rest`() {
        val library = listOf(
            M3u.Known("k1", "/storage/emulated/0/Music/Rock/song.mp3"),
            M3u.Known("k2", "/storage/emulated/0/Music/Pop/song.mp3"),
            M3u.Known("k3", "/storage/emulated/0/Music/other.mp3"),
        )
        val lines = listOf(
            "/storage/emulated/0/Music/other.mp3", // full path
            "/sdcard/Old phone/Pop/song.mp3", // same name twice: Pop matches further up
            "Rock/song.mp3", // relative to the playlist's folder
            "/storage/emulated/0/Music/missing.mp3", // not here
        ).map { M3u.Line(it) }
        assertEquals(listOf("k3", "k2", "k1"), M3u.match(lines, library))
    }

    @Test
    fun `reads each line's EXTINF label`() {
        val text = "#EXTM3U\n#EXTINF:241,Artist - Second\n/Music/Album.flac\n/Music/b.mp3\n"
        assertEquals(
            listOf(M3u.Line("/Music/Album.flac", "Artist - Second"), M3u.Line("/Music/b.mp3", null)),
            M3u.read(text),
        )
    }

    @Test
    fun `tracks of one album file are told apart by their label, else the first is taken`() {
        val file = "/storage/emulated/0/Music/Album.flac"
        val library = listOf(
            M3u.Known("t1", file, cueTrack = 1, title = "First", artist = "Artist"),
            M3u.Known("t2", file, cueTrack = 2, title = "Second", artist = "Artist"),
        )
        val lines = listOf(
            M3u.Line(file, "Artist - Second"),
            M3u.Line("/sdcard/Music/Album.flac", "First"), // by name, title alone
            M3u.Line(file, "Unknown"),
        )
        assertEquals(listOf("t2", "t1", "t1"), M3u.match(lines, library))
        assertEquals("t2", M3u.matcher(library)(M3u.Wanted(file, cueTrack = 2)))
    }
}

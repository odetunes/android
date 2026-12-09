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
            M3u.read(text),
        )
    }

    @Test
    fun `stored paths become full paths`() {
        assertEquals("/storage/emulated/0/Music/a.mp3", M3u.absolutePath("external_primary/Music/a.mp3"))
        assertEquals("/storage/1234-5678/Music/a.mp3", M3u.absolutePath("1234-5678/Music/a.mp3"))
        assertEquals("/storage/emulated/0/Music/a.mp3", M3u.absolutePath("/storage/emulated/0/Music/a.mp3"))
    }

    @Test
    fun `matches by full path, else by name preferring the closest folders, skipping the rest`() {
        val library = listOf(
            "k1" to "external_primary/Music/Rock/song.mp3",
            "k2" to "external_primary/Music/Pop/song.mp3",
            "k3" to "external_primary/Music/other.mp3",
        )
        val lines = listOf(
            "/storage/emulated/0/Music/other.mp3", // full path
            "/sdcard/Old phone/Pop/song.mp3", // same name twice: Pop matches further up
            "Rock/song.mp3", // relative to the playlist's folder
            "/storage/emulated/0/Music/missing.mp3", // not here
        )
        assertEquals(listOf("k3", "k2", "k1"), M3u.match(lines, library))
    }
}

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

    private val library = listOf(
        M3u.Known("rock", "/storage/emulated/0/Music/Rock/song.mp3"),
        M3u.Known("cafe", "/storage/emulated/0/Music/Café.mp3"),
        M3u.Known("my", "/storage/emulated/0/Music/mysong.mp3"),
    )

    private fun keys(text: String) = M3u.match(M3u.read(text), library)

    @Test
    fun `Windows, relative and dotted paths are matched by name`() {
        assertEquals(listOf("rock"), keys("C:\\Users\\Me\\Music\\Rock\\song.mp3"))
        assertEquals(listOf("rock"), keys("..\\Rock\\song.mp3"))
        assertEquals(listOf("rock"), keys("./song.mp3"))
        assertEquals(listOf("rock"), keys("song.mp3"))
    }

    @Test
    fun `a full path matches whatever its case`() {
        assertEquals(listOf("rock"), keys("/STORAGE/emulated/0/music/ROCK/Song.MP3"))
    }

    @Test
    fun `a name only partly the same matches nothing`() {
        assertEquals(emptyList<String>(), keys("/sdcard/Music/ong.mp3\n/sdcard/Music/song.mp3.bak\n/sdcard/Music/Song"))
    }

    @Test
    fun `web addresses and unknown lines are skipped, the songs around them kept`() {
        assertEquals(listOf("rock", "my"), keys("#EXTM3U\nsong.mp3\nhttp://radio.example/stream\nnonsense\nmysong.mp3\n"))
    }

    @Test
    fun `a song listed twice is in the playlist twice`() {
        assertEquals(listOf("rock", "my", "rock"), keys("song.mp3\nmysong.mp3\nsong.mp3"))
    }

    @Test
    fun `file addresses with a host or a single slash still give the song`() {
        assertEquals(listOf("cafe", "rock"), keys("file://localhost/storage/emulated/0/Music/Caf%C3%A9.mp3\nfile:/storage/emulated/0/Music/Rock/song.mp3"))
    }

    @Test
    fun `an empty playlist, or one of only comments, has no songs`() {
        assertEquals(emptyList<M3u.Line>(), M3u.read(""))
        assertEquals(emptyList<M3u.Line>(), M3u.read("#EXTM3U\n#PLAYLIST:Mine\n\n   \n"))
    }

    @Test
    fun `an EXTINF line in any case gives its label, through other comments, and one without a comma none`() {
        assertEquals(
            listOf(M3u.Line("/a.mp3", "A - B"), M3u.Line("/b.mp3", null), M3u.Line("/c.mp3", "Title, with comma")),
            M3u.read("#extinf:1,A - B\n#EXTALB:Album\n/a.mp3\n#EXTINF:20\n/b.mp3\n#EXTINF:-1 tvg-id=\"x\",Title, with comma\n/c.mp3"),
        )
    }

    @Test
    fun `a playlist saved by an older Windows tool keeps its accented names`() {
        val bytes = "#EXTM3U\r\nC:\\Music\\Caf".toByteArray() + 0xE9.toByte() + ".mp3\r\n".toByteArray()
        assertEquals(listOf("cafe"), keys(TextFiles.decode(bytes)))
    }

    @Test
    fun `a UTF-16 playlist with a byte-order mark is read`() {
        assertEquals(listOf("cafe"), keys(TextFiles.decode("#EXTM3U\r\nCafé.mp3\r\n".toByteArray(Charsets.UTF_16))))
    }

    @Test
    fun `an empty playlist is written as just its header, and a blank artist leaves the title alone`() {
        assertEquals("#EXTM3U\n", M3u.write(emptyList()))
        assertEquals("#EXTM3U\n#EXTINF:3,Title\n/a.mp3\n", M3u.write(listOf(M3u.Entry("/a.mp3", 3, "  ", "Title"))))
    }

    @Test
    fun `a written playlist reads back to the same songs, album tracks included`() {
        val file = "/storage/emulated/0/Music/Album.flac"
        val songs = listOf(
            M3u.Known("t2", file, cueTrack = 2, title = "Second", artist = "Artist"),
            M3u.Known("t1", file, cueTrack = 1, title = "First", artist = "Artist"),
            M3u.Known("x", "/storage/emulated/0/Music/Déjà vu.mp3", title = "Déjà vu", artist = "Beyoncé"),
        )
        val order = listOf(songs[2], songs[0], songs[1])
        val text = M3u.write(order.map { M3u.Entry(it.path, 100, it.artist, it.title!!) })
        assertEquals(listOf("x", "t2", "t1"), M3u.match(M3u.read(text), songs))
    }

    @Test
    fun `a wanted track number not in the file falls back to the label, else the first track`() {
        val file = "/Music/Album.flac"
        val tracks = listOf(M3u.Known("t1", file, 1, "First", "A"), M3u.Known("t2", file, 2, "Second", "A"))
        val find = M3u.matcher(tracks)
        assertEquals("t2", find(M3u.Wanted(file, cueTrack = 9, label = "second")))
        assertEquals("t1", find(M3u.Wanted(file, cueTrack = 9)))
        assertEquals(null, find(M3u.Wanted("/Music/Other.flac")))
    }

    @Test
    fun `among same-named files sharing as many folders, the first in the library is taken`() {
        val same = listOf(M3u.Known("a", "/x/A/song.mp3"), M3u.Known("b", "/x/B/song.mp3"))
        assertEquals(listOf("a"), M3u.match(listOf(M3u.Line("/other/C/song.mp3")), same))
    }
}

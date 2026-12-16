package com.example.audioplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CueTracksTest {

    private fun file(path: String, durationMs: Long = 600_000, title: String = "Album image") = ScannedFile(
        mediaStoreId = 1, path = path, title = title, artist = "Tag artist", album = "Tag album", albumId = 7,
        durationMs = durationMs, sizeBytes = 1000, dateAddedSec = 0, folder = "Music/", year = 2001, track = null, bitrate = 900_000,
    )

    private fun sheet(fileName: String, vararg starts: Long, title: String? = "Album", performer: String? = "Band") = CueSheet(
        title = title,
        performer = performer,
        year = 1999,
        disc = null,
        files = listOf(CueSheet.File(fileName, starts.mapIndexed { i, ms -> CueSheet.Track(i + 1, "Song ${i + 1}", null, ms) })),
    )

    private fun cue(path: String, sheet: CueSheet) = FoundCue(sheet, path, cueUri = "content://cue", embedded = false)

    @Test
    fun `a cue file splits its album file into tracks`() {
        val album = file("v/Music/Album.flac")
        val other = file("v/Music/Other.mp3")
        val songs = CueTracks.expand(listOf(album, other), listOf(cue("v/Music/Album.cue", sheet("Album.flac", 0, 200_000, 450_000))))

        assertEquals(listOf("Song 1", "Song 2", "Song 3", "Album image"), songs.map { it.title })
        val (first, second, last) = songs
        assertEquals(listOf(0L, 200_000L, 450_000L), listOf(first.startMs, second.startMs, last.startMs))
        assertEquals(listOf(200_000L, 450_000L, null), listOf(first.endMs, second.endMs, last.endMs))
        assertEquals(listOf(200_000L, 250_000L, 150_000L), listOf(first.durationMs, second.durationMs, last.durationMs))
        // Each track carries its whole file's length, for the player.
        assertEquals(listOf(600_000L, 600_000L, 600_000L), songs.take(3).map { it.fileDurationMs })
        assertEquals(null, other.fileDurationMs)
        assertEquals(listOf(1, 2, 3), songs.take(3).map { it.cueTrack })
        assertEquals(listOf(1, 2, 3), songs.take(3).map { it.track })
        // The cue sheet's album, artist and year; the file's album id and bitrate.
        assertEquals("Album", second.album)
        assertEquals("Band", second.artist)
        assertEquals(1999, second.year)
        assertEquals(7L, second.albumId)
        assertEquals(900_000, second.bitrate)
        assertEquals("content://cue", second.cueUri)
        assertSame(other, songs.last())
    }

    @Test
    fun `the file's own tags fill what the cue sheet leaves out`() {
        val songs = CueTracks.expand(
            listOf(file("v/a.flac")),
            listOf(cue("v/a.cue", sheet("a.flac", 0, 1_000, title = null, performer = null))),
        )
        assertEquals("Tag album", songs[0].album)
        assertEquals("Tag artist", songs[0].artist)
    }

    @Test
    fun `a cue sheet naming another type finds the file with the same name`() {
        val songs = CueTracks.expand(listOf(file("v/Music/Album.flac")), listOf(cue("v/Music/Album.cue", sheet("Album.wav", 0, 1_000))))
        assertEquals(2, songs.size)
    }

    @Test
    fun `a file name with a folder or another case still matches`() {
        val songs = CueTracks.expand(listOf(file("v/Music/Album.flac")), listOf(cue("v/Music/x.cue", sheet("CD1\\album.FLAC", 0, 1_000))))
        assertEquals(2, songs.size)
    }

    @Test
    fun `a file in another folder is not the one named`() {
        val files = listOf(file("v/Other/Album.flac"))
        assertEquals(files, CueTracks.expand(files, listOf(cue("v/Music/Album.cue", sheet("Album.flac", 0, 1_000)))))
    }

    @Test
    fun `tracks that don't fit the file keep it whole`() {
        val files = listOf(file("v/a.flac", durationMs = 300_000))
        // A start after the file's end.
        assertEquals(files, CueTracks.expand(files, listOf(cue("v/a.cue", sheet("a.flac", 0, 400_000)))))
        // Two tracks starting together.
        assertEquals(files, CueTracks.expand(files, listOf(cue("v/a.cue", sheet("a.flac", 0, 0)))))
    }

    @Test
    fun `one track for a file adds nothing`() {
        val files = listOf(file("v/a.flac"))
        assertEquals(files, CueTracks.expand(files, listOf(cue("v/a.cue", sheet("a.flac", 0)))))
    }

    @Test
    fun `a cue file beside the audio wins over the one inside the audio file`() {
        val files = listOf(file("v/a.flac"))
        val inside = FoundCue(sheet("whatever.wav", 0, 1_000, 2_000), "v/a.flac", cueUri = null, embedded = true)
        val beside = cue("v/a.cue", sheet("a.flac", 0, 5_000))
        assertEquals(2, CueTracks.expand(files, listOf(inside, beside)).size)
        val alone = CueTracks.expand(files, listOf(inside))
        assertEquals(3, alone.size)
        assertNull(alone[0].cueUri)
    }

    @Test
    fun `the last track's length waits for the file's`() {
        val songs = CueTracks.expand(listOf(file("v/a.ape", durationMs = 0)), listOf(cue("v/a.cue", sheet("a.ape", 0, 1_000))))
        assertEquals(listOf(1_000L, 0L), songs.map { it.durationMs })
        assertEquals(listOf(null, null), songs.map { it.fileDurationMs })
    }

    @Test
    fun `a disc number comes from the cue sheet, else the file's tags`() {
        val tagged = file("v/a.flac").copy(track = 2005)
        val songs = CueTracks.expand(listOf(tagged), listOf(cue("v/a.cue", sheet("a.flac", 0, 1_000))))
        assertEquals(listOf(2001, 2002), songs.map { it.track })
    }

    @Test
    fun `a track without a title gets its number`() {
        val untitled = CueSheet(null, null, null, null, listOf(CueSheet.File("a.flac", listOf(CueSheet.Track(1, null, null, 0), CueSheet.Track(2, null, null, 9)))))
        assertEquals(listOf("Track 01", "Track 02"), CueTracks.expand(listOf(file("v/a.flac")), listOf(cue("v/a.cue", untitled))).map { it.title })
    }

    private fun tracks(vararg pairs: Pair<Int, Long>) = pairs.map { (n, ms) -> CueSheet.Track(n, "Song $n", null, ms) }

    @Test
    fun `one cue sheet naming two album files splits both`() {
        val cd1 = file("v/Box/CD1.flac")
        val cd2 = file("v/Box/CD2.flac")
        val sheet = CueSheet(
            "Box", "Band", null, null,
            listOf(CueSheet.File("CD1.flac", tracks(1 to 0L, 2 to 100_000L)), CueSheet.File("CD2.flac", tracks(1 to 0L, 2 to 200_000L, 3 to 300_000L))),
        )
        val songs = CueTracks.expand(listOf(cd1, cd2), listOf(cue("v/Box/Box.cue", sheet)))
        assertEquals(listOf("v/Box/CD1.flac", "v/Box/CD1.flac", "v/Box/CD2.flac", "v/Box/CD2.flac", "v/Box/CD2.flac"), songs.map { it.path })
        assertEquals(listOf(0L, 100_000L, 0L, 200_000L, 300_000L), songs.map { it.startMs })
    }

    @Test
    fun `tracks listed out of time order are put in time order, keeping their numbers`() {
        val sheet = CueSheet(null, null, null, null, listOf(CueSheet.File("a.flac", tracks(2 to 100_000L, 1 to 0L, 3 to 250_000L))))
        val songs = CueTracks.expand(listOf(file("v/a.flac")), listOf(cue("v/a.cue", sheet)))
        assertEquals(listOf(1, 2, 3), songs.map { it.cueTrack })
        assertEquals(listOf(100_000L, 150_000L, 350_000L), songs.map { it.durationMs })
    }

    @Test
    fun `two tracks with the same number keep the file whole`() {
        val files = listOf(file("v/a.flac"))
        val sheet = CueSheet(null, null, null, null, listOf(CueSheet.File("a.flac", tracks(1 to 0L, 1 to 100_000L))))
        assertEquals(files, CueTracks.expand(files, listOf(cue("v/a.cue", sheet))))
    }

    @Test
    fun `a first track starting after zero starts there, the hidden start belonging to no song`() {
        val songs = CueTracks.expand(listOf(file("v/a.flac")), listOf(cue("v/a.cue", sheet("a.flac", 32_000, 100_000))))
        assertEquals(listOf(32_000L, 100_000L), songs.map { it.startMs })
        assertEquals(68_000L, songs.first().durationMs)
    }

    @Test
    fun `a track's own performer wins over the album's`() {
        val sheet = CueSheet(
            "Album", "Band", null, null,
            listOf(CueSheet.File("a.flac", listOf(CueSheet.Track(1, "One", "Guest", 0), CueSheet.Track(2, "Two", null, 1_000)))),
        )
        assertEquals(listOf("Guest", "Band"), CueTracks.expand(listOf(file("v/a.flac")), listOf(cue("v/a.cue", sheet))).map { it.artist })
    }

    @Test
    fun `between two cue files for one album, the first found wins`() {
        val files = listOf(file("v/a.flac"))
        val first = cue("v/a.cue", sheet("a.flac", 0, 1_000))
        val second = cue("v/b.cue", sheet("a.flac", 0, 1_000, 2_000))
        assertEquals(2, CueTracks.expand(files, listOf(first, second)).size)
        assertEquals(3, CueTracks.expand(files, listOf(second, first)).size)
    }

    @Test
    fun `a name matching two files of other types is left alone, an exact name is taken`() {
        val flac = file("v/a.flac")
        val mp3 = file("v/a.mp3")
        // a.wav could be either: neither is split.
        assertEquals(listOf(flac, mp3), CueTracks.expand(listOf(flac, mp3), listOf(cue("v/a.cue", sheet("a.wav", 0, 1_000)))))
        // a.mp3 is named: only it is split.
        val songs = CueTracks.expand(listOf(flac, mp3), listOf(cue("v/a.cue", sheet("a.mp3", 0, 1_000))))
        assertEquals(listOf("v/a.flac", "v/a.mp3", "v/a.mp3"), songs.map { it.path })
    }

    @Test
    fun `a file name only differing in a part of its name is not the one named`() {
        val files = listOf(file("v/Album (Remaster).flac"))
        assertEquals(files, CueTracks.expand(files, listOf(cue("v/a.cue", sheet("Album.flac", 0, 1_000)))))
    }

    @Test
    fun `a cue sheet inside an audio file splits only that file, by its first file with tracks`() {
        val a = file("v/a.flac")
        val b = file("v/b.flac")
        val sheet = CueSheet(
            null, null, null, null,
            listOf(CueSheet.File("one.wav", tracks(1 to 0L)), CueSheet.File("two.wav", tracks(1 to 0L, 2 to 5_000L))),
        )
        val songs = CueTracks.expand(listOf(a, b), listOf(FoundCue(sheet, "v/a.flac", cueUri = null, embedded = true)))
        assertEquals(listOf("v/a.flac", "v/a.flac", "v/b.flac"), songs.map { it.path })
        assertEquals(listOf(0L, 5_000L), songs.take(2).map { it.startMs })
    }

    @Test
    fun `no cue sheets, or none matching, gives the files unchanged`() {
        val files = listOf(file("v/a.flac"), file("v/b.flac"))
        assertSame(files, CueTracks.expand(files, emptyList()))
        assertSame(files, CueTracks.expand(files, listOf(cue("v/x.cue", sheet("nothing.flac", 0, 1_000)))))
    }

    @Test
    fun `a split album's tracks keep the file's place among the other files`() {
        val before = file("v/1.mp3")
        val after = file("v/3.mp3")
        val songs = CueTracks.expand(listOf(before, file("v/2.flac"), after), listOf(cue("v/2.cue", sheet("2.flac", 0, 1_000))))
        assertEquals(listOf("v/1.mp3", "v/2.flac", "v/2.flac", "v/3.mp3"), songs.map { it.path })
    }
}

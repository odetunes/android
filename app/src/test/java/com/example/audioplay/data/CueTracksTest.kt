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
}

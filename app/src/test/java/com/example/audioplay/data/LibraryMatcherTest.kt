package com.example.audioplay.data

import com.example.audioplay.data.db.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryMatcherTest {

    private val now = 1_000L

    private fun file(id: Long, path: String, title: String = "Song $id", size: Long = 1000 + id) = ScannedFile(
        mediaStoreId = id, path = path, title = title, artist = "Artist", album = "Album", albumId = 1,
        durationMs = 180_000, sizeBytes = size, dateAddedSec = 0, folder = "Music/", year = null, track = null, bitrate = null,
    )

    /** Runs a scan over [existing] and returns the full resulting table. */
    private fun scan(existing: List<SongEntity>, files: List<ScannedFile>): List<SongEntity> {
        var n = existing.size
        val changes = LibraryMatcher.match(existing, files, now) { "k${++n}" }
        val table = existing.associateBy { it.key }.toMutableMap()
        changes.forEach { table[it.key] = it }
        return table.values.toList()
    }

    private fun List<SongEntity>.keyOf(path: String) = single { it.path == path && it.removedAtMs == null }.key

    @Test fun `first scan gives every file a new key`() {
        val table = scan(emptyList(), listOf(file(1, "v/a.mp3"), file(2, "v/b.mp3")))
        assertEquals(2, table.size)
        assertNotEquals(table.keyOf("v/a.mp3"), table.keyOf("v/b.mp3"))
    }

    @Test fun `unchanged rescan writes nothing`() {
        val files = listOf(file(1, "v/a.mp3"), file(2, "v/b.mp3"))
        val table = scan(emptyList(), files)
        assertTrue(LibraryMatcher.match(table, files, now) { error("no new keys expected") }.isEmpty())
    }

    @Test fun `rebuilt media database (new ids, same paths) keeps keys`() {
        val table = scan(emptyList(), listOf(file(1, "v/a.mp3"), file(2, "v/b.mp3")))
        val after = scan(table, listOf(file(51, "v/a.mp3", title = "Song 1", size = 1001), file(52, "v/b.mp3", title = "Song 2", size = 1002)))
        assertEquals(table.keyOf("v/a.mp3"), after.keyOf("v/a.mp3"))
        assertEquals(table.keyOf("v/b.mp3"), after.keyOf("v/b.mp3"))
        assertEquals(51L, after.single { it.path == "v/a.mp3" }.mediaStoreId)
    }

    @Test fun `moved file keeps its key by fingerprint`() {
        val table = scan(emptyList(), listOf(file(1, "v/a.mp3")))
        val after = scan(table, listOf(file(9, "v/Moved/a.mp3", title = "Song 1", size = 1001)))
        assertEquals(table.keyOf("v/a.mp3"), after.keyOf("v/Moved/a.mp3"))
        assertEquals(1, after.size) // no extra row, no removed row
    }

    @Test fun `deleted file is marked removed, not deleted`() {
        val table = scan(emptyList(), listOf(file(1, "v/a.mp3"), file(2, "v/b.mp3")))
        val after = scan(table, listOf(file(1, "v/a.mp3")))
        val removed = after.single { it.path == "v/b.mp3" }
        assertEquals(now, removed.removedAtMs)
    }

    @Test fun `file that comes back gets its old key`() {
        val table = scan(emptyList(), listOf(file(1, "v/a.mp3")))
        val gone = scan(table, emptyList())
        val back = scan(gone, listOf(file(7, "v/a.mp3", title = "Song 1", size = 1001)))
        assertEquals(table.keyOf("v/a.mp3"), back.keyOf("v/a.mp3"))
        assertEquals(1, back.size)
    }

    @Test fun `copy of a file elsewhere is a new song and the original keeps its key`() {
        val table = scan(emptyList(), listOf(file(1, "v/a.mp3")))
        // Identical content (same fingerprint) at a second path, original still present.
        val after = scan(table, listOf(file(1, "v/a.mp3"), file(2, "v/Copy/a.mp3", title = "Song 1", size = 1001)))
        assertEquals(table.keyOf("v/a.mp3"), after.keyOf("v/a.mp3"))
        assertNotEquals(after.keyOf("v/a.mp3"), after.keyOf("v/Copy/a.mp3"))
    }

    @Test fun `a fingerprint match never takes a song another file matches by path`() {
        // b is the same content as a. a moves away while b stays: b must keep b's
        // key (path) and the moved a must keep a's key (fingerprint).
        val a = file(1, "v/a.mp3", title = "Same", size = 5)
        val b = file(2, "v/b.mp3", title = "Same", size = 5)
        val table = scan(emptyList(), listOf(a, b))
        val after = scan(table, listOf(b, a.copy(mediaStoreId = 3, path = "v/x/a.mp3")))
        assertEquals(table.keyOf("v/b.mp3"), after.keyOf("v/b.mp3"))
        assertEquals(table.keyOf("v/a.mp3"), after.keyOf("v/x/a.mp3"))
    }

    @Test fun `tag edit in place keeps the key and updates the row`() {
        val table = scan(emptyList(), listOf(file(1, "v/a.mp3")))
        val after = scan(table, listOf(file(1, "v/a.mp3", title = "Renamed")))
        assertEquals(table.keyOf("v/a.mp3"), after.keyOf("v/a.mp3"))
        assertEquals("Renamed", after.single().title)
    }

    @Test fun `a match's changes say whether a present song would be marked gone`() {
        fun removes(table: List<SongEntity>, files: List<ScannedFile>) =
            LibraryMatcher.removesSongs(LibraryMatcher.match(table, files, nowMs = 1) { "new" }, files)
        val table = scan(emptyList(), listOf(file(1, "v/a.mp3"), file(2, "v/b.mp3")))
        assertTrue(removes(table, listOf(file(1, "v/a.mp3"))))
        assertFalse(removes(table, listOf(file(1, "v/a.mp3"), file(2, "v/b.mp3"))))
        // Already gone: nothing new to remove.
        val gone = scan(table, listOf(file(1, "v/a.mp3")))
        assertFalse(removes(gone, listOf(file(1, "v/a.mp3"))))
        // Split into tracks by a cue sheet: the file is still there.
        val split = listOf(file(1, "v/a.mp3"), file(2, "v/b.mp3").copy(cueTrack = 1), file(2, "v/b.mp3").copy(cueTrack = 2, startMs = 9))
        assertFalse(removes(table, split))
    }

    @Test fun `a file missing from one of two scans is not removed`() {
        val a = file(1, "v/a.mp3")
        val b = file(2, "v/b.mp3")
        val table = scan(emptyList(), listOf(a, b))
        // Missing from the first scan (being rewritten), back in the second.
        val afterBlip = scan(table, LibraryMatcher.confirmed(first = listOf(b), second = listOf(a, b)))
        assertEquals(table.keyOf("v/a.mp3"), afterBlip.keyOf("v/a.mp3"))
        // Missing from the second only: still there.
        val afterLateBlip = scan(table, LibraryMatcher.confirmed(first = listOf(a, b), second = listOf(b)))
        assertEquals(table.keyOf("v/a.mp3"), afterLateBlip.keyOf("v/a.mp3"))
    }

    @Test fun `a file missing from both scans is removed`() {
        val a = file(1, "v/a.mp3")
        val b = file(2, "v/b.mp3")
        val table = scan(emptyList(), listOf(a, b))
        val after = scan(table, LibraryMatcher.confirmed(first = listOf(b), second = listOf(b)))
        assertTrue(after.single { it.path == "v/a.mp3" }.removedAtMs != null)
    }

    @Test fun `the second scan's details win for a file in both`() {
        val merged = LibraryMatcher.confirmed(
            first = listOf(file(1, "v/a.mp3", title = "Old")),
            second = listOf(file(1, "v/a.mp3", title = "New")),
        )
        assertEquals(listOf("New"), merged.map { it.title })
    }

    @Test fun `tracks of one album file keep their keys, told apart by number`() {
        val image = file(1, "v/Album.flac")
        val tracks = (1..3).map { n -> image.copy(title = "T$n", cueTrack = n, startMs = n * 1000L, durationMs = 1000) }
        val table = scan(emptyList(), tracks)
        val keys = tracks.map { t -> table.single { it.cueTrack == t.cueTrack }.key }
        assertEquals(3, keys.toSet().size)
        // A rescan writes nothing; a retitled track keeps its key.
        assertTrue(LibraryMatcher.match(table, tracks, now) { error("no new keys expected") }.isEmpty())
        val retitled = scan(table, tracks.map { if (it.cueTrack == 2) it.copy(title = "New") else it })
        assertEquals(keys[1], retitled.single { it.title == "New" }.key)
    }

    @Test fun `a file split by a new cue sheet leaves its whole-file song removed, and gets it back when unsplit`() {
        val image = file(1, "v/Album.flac")
        val whole = scan(emptyList(), listOf(image))
        val wholeKey = whole.keyOf("v/Album.flac")
        val split = scan(whole, (1..2).map { n -> image.copy(cueTrack = n, startMs = n * 1000L, durationMs = 1000) })
        assertTrue(split.single { it.key == wholeKey }.removedAtMs != null)
        val back = scan(split, listOf(image))
        assertEquals(wholeKey, back.single { it.removedAtMs == null }.key)
    }
}

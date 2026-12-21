package com.example.audioplay.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.ScannedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/** The songs table, and LISTED_SONG: the one rule for which songs every list shows. */
@RunWith(AndroidJUnit4::class)
class SongDaoTest {

    private val db = testDatabase()
    private val dao = db.songs()
    private val filters = db.libraryFilters()

    @After fun close() = db.close()

    private suspend fun listed() = dao.observeVisible().first().map { it.key }

    private suspend fun include(folder: String) = filters.upsert(FolderRuleEntity(folder, include = true, addedAtMs = 0))
    private suspend fun exclude(folder: String) = filters.upsert(FolderRuleEntity(folder, include = false, addedAtMs = 0))
    private suspend fun limit(min: Long, max: Long = 0) = filters.setOptions(LibraryOptionsEntity(minDurationMs = min, maxDurationMs = max))

    // Which songs are listed

    @Test fun `an empty library lists nothing`() = runTest {
        assertEquals(emptyList<String>(), listed())
    }

    @Test fun `songs whose file is gone are not listed`() = runTest {
        db.putSongs(song("a"), song("b", removedAtMs = 5))
        assertEquals(listOf("a"), listed())
    }

    @Test fun `hidden songs are not listed, and come back when unhidden`() = runTest {
        db.putSongs(song("a"), song("b"))
        db.hidden().hide(listOf(HiddenSongEntity("b", 1)))
        assertEquals(listOf("a"), listed())
        db.hidden().unhide(listOf("b"))
        assertEquals(listOf("a", "b"), listed())
    }

    @Test fun `with no include rule every folder is listed`() = runTest {
        db.putSongs(song("a", folder = "Music/"), song("b", folder = "Podcasts/"), song("c", folder = "Download/x/"))
        assertEquals(listOf("a", "b", "c"), listed())
    }

    @Test fun `an include rule lists only that folder and its subfolders`() = runTest {
        db.putSongs(song("a", folder = "Music/"), song("b", folder = "Music/Live/2019/"), song("c", folder = "Podcasts/"))
        include("Music/")
        assertEquals(listOf("a", "b"), listed())
    }

    @Test fun `several include rules list each of their folders`() = runTest {
        db.putSongs(song("a", folder = "Music/"), song("b", folder = "Podcasts/"), song("c", folder = "Download/"))
        include("Music/")
        include("Podcasts/")
        assertEquals(listOf("a", "b"), listed())
    }

    @Test fun `an exclude rule leaves out that folder and its subfolders`() = runTest {
        db.putSongs(song("a", folder = "Music/"), song("b", folder = "Music/Ringtones/"), song("c", folder = "Music/Ringtones/Old/"))
        exclude("Music/Ringtones/")
        assertEquals(listOf("a"), listed())
    }

    @Test fun `an exclude rule inside an included folder leaves out only its part`() = runTest {
        db.putSongs(song("a", folder = "Music/"), song("b", folder = "Music/Voice/"), song("c", folder = "Podcasts/"))
        include("Music/")
        exclude("Music/Voice/")
        assertEquals(listOf("a"), listed())
    }

    @Test fun `exclude wins over an include rule inside it`() = runTest {
        db.putSongs(song("a", folder = "Music/"), song("b", folder = "Music/Live/"))
        exclude("Music/")
        include("Music/Live/")
        assertEquals(emptyList<String>(), listed())
    }

    @Test fun `an exclude rule alone keeps every other folder`() = runTest {
        db.putSongs(song("a", folder = "Music/"), song("b", folder = "Podcasts/"))
        exclude("Podcasts/")
        assertEquals(listOf("a"), listed())
    }

    @Test fun `a rule covers only its own folder, not one whose name starts the same`() = runTest {
        db.putSongs(song("a", folder = "Music/"), song("b", folder = "Musical/"))
        include("Music/")
        assertEquals(listOf("a"), listed())
    }

    @Test fun `underscore and percent in folder names are plain characters, not wildcards`() = runTest {
        db.putSongs(song("a", folder = "My_Music/"), song("b", folder = "MyXMusic/"), song("c", folder = "100%/"), song("d", folder = "100X/"))
        include("My_Music/")
        include("100%/")
        assertEquals(listOf("a", "c"), listed())
    }

    @Test fun `folder names with non-Latin letters match`() = runTest {
        db.putSongs(song("a", folder = "Музыка/Live/"), song("b", folder = "音楽/"))
        include("Музыка/")
        assertEquals(listOf("a"), listed())
    }

    @Test fun `before Android 10 the rules match the absolute path`() = runTest {
        db.putSongs(
            song("a", folder = null, path = "/storage/emulated/0/Music/a.mp3"),
            song("b", folder = null, path = "/storage/emulated/0/Podcasts/b.mp3"),
        )
        include("/storage/emulated/0/Music/")
        assertEquals(listOf("a"), listed())
        // One rule per folder: excluding it replaces the include rule.
        exclude("/storage/emulated/0/Music/")
        assertEquals(listOf("b"), listed())
    }

    @Test fun `no length limit set lists every length`() = runTest {
        db.putSongs(song("a", durationMs = 1), song("b", durationMs = 10 * 60 * 60_000))
        assertEquals(listOf("a", "b"), listed())
    }

    @Test fun `songs shorter than the minimum are left out, ones exactly at it kept`() = runTest {
        db.putSongs(song("a", durationMs = 29_999), song("b", durationMs = 30_000), song("c", durationMs = 30_001))
        limit(min = 30_000)
        assertEquals(listOf("b", "c"), listed())
    }

    @Test fun `songs longer than the maximum are left out, ones exactly at it kept`() = runTest {
        db.putSongs(song("a", durationMs = 599_999), song("b", durationMs = 600_000), song("c", durationMs = 600_001))
        limit(min = 0, max = 600_000)
        assertEquals(listOf("a", "b"), listed())
    }

    @Test fun `minimum and maximum together keep the range between`() = runTest {
        db.putSongs(song("a", durationMs = 10_000), song("b", durationMs = 60_000), song("c", durationMs = 900_000))
        limit(min = 30_000, max = 600_000)
        assertEquals(listOf("b"), listed())
    }

    @Test fun `songs of unknown length are kept whatever the limits`() = runTest {
        db.putSongs(song("a", durationMs = 0), song("b", durationMs = -1))
        limit(min = 30_000, max = 600_000)
        assertEquals(listOf("a", "b"), listed())
    }

    @Test fun `limits set back to 0 list every length again`() = runTest {
        db.putSongs(song("a", durationMs = 1_000))
        limit(min = 30_000)
        assertEquals(emptyList<String>(), listed())
        limit(min = 0, max = 0)
        assertEquals(listOf("a"), listed())
    }

    @Test fun `the library is sorted by title, ignoring case`() = runTest {
        db.putSongs(song("1", title = "beta"), song("2", title = "Alpha"), song("3", title = "Gamma"), song("4", title = "alpha2"))
        assertEquals(listOf("Alpha", "alpha2", "beta", "Gamma"), dao.observeVisible().first().map { it.title })
    }

    @Test fun `the library follows rule, length and hidden changes live`() = runBlocking {
        db.putSongs(song("a", folder = "Music/", durationMs = 10_000), song("b", folder = "Podcasts/"), song("c", folder = "Music/"))
        val seen = Channel<List<String>>(Channel.UNLIMITED)
        val job = launch(Dispatchers.Default) { dao.observeVisible().collect { rows -> seen.send(rows.map { it.key }) } }
        suspend fun next() = withTimeout(5_000) { seen.receive() }
        assertEquals(listOf("a", "b", "c"), next())
        exclude("Podcasts/")
        assertEquals(listOf("a", "c"), next())
        limit(min = 30_000)
        assertEquals(listOf("c"), next())
        db.hidden().hide(listOf(HiddenSongEntity("c", 1)))
        assertEquals(emptyList<String>(), next())
        job.cancel()
    }

    // Single-song reads

    @Test fun `present addresses include hidden songs but not ones whose file is gone`() = runTest {
        db.putSongs(song("a"), song("b"), song("c", removedAtMs = 1))
        db.hidden().hide(listOf(HiddenSongEntity("b", 1)))
        assertEquals(setOf("a", "b"), dao.observePresentAddresses().first().map { it.key }.toSet())
    }

    @Test fun `present paths list every present song with its path, track and tags`() = runTest {
        db.putSongs(song("a", artist = "X", cueTrack = 2), song("b", removedAtMs = 1))
        assertEquals(listOf(SongPathColumns("a", "external_primary/Music/a.mp3", 2, "a", "X")), dao.presentPaths())
    }

    @Test fun `a song's file is told even when its file is gone, and null for an unknown song`() = runTest {
        db.putSongs(song("a", startMs = 5_000, cueTrack = 3, removedAtMs = 1))
        assertEquals(SongFileColumns("external_primary/Music/a.mp3", 1_000, 3, 5_000, null), dao.file("a"))
        assertNull(dao.file("nope"))
    }

    @Test fun `a song's address is MediaStore's id or its folder address`() = runTest {
        db.putSongs(song("a", mediaStoreId = 7), song("b", mediaStoreId = null, documentUri = "content://tree/b"))
        assertEquals(SongAddress(7, null), dao.address("a"))
        assertEquals(SongAddress(null, "content://tree/b"), dao.address("b"))
        assertNull(dao.address("nope"))
    }

    @Test fun `a song's source is null once its file is gone`() = runTest {
        db.putSongs(song("a", mediaStoreId = 7, startMs = 90_000), song("b", removedAtMs = 1))
        assertEquals(SongSource(7, null, 90_000), dao.source("a"))
        assertNull(dao.source("b"))
        assertNull(dao.source("nope"))
    }

    @Test fun `a song something points at can't be deleted, only marked gone`() = runTest {
        db.putSongs(song("a"), song("b"), song("c"), song("d"))
        db.playlists().create(PlaylistEntity(name = "P", createdAtMs = 0), listOf("a"))
        db.favorites().toggle("b", 0)
        db.history().recordPlay("c", 0)
        for (key in listOf("a", "b", "c")) {
            assertThrows(SQLiteConstraintException::class.java) {
                db.openHelper.writableDatabase.execSQL("DELETE FROM songs WHERE key = ?", arrayOf(key))
            }
        }
        db.openHelper.writableDatabase.execSQL("DELETE FROM songs WHERE key = 'd'") // nothing points at it
        assertEquals(listOf("a", "b", "c"), db.backup().keys().sorted())
    }

    // Applying a scan

    private fun scanned(path: String, id: Long = 1, title: String = path, sizeBytes: Long = 1_000, cueTrack: Int? = null) = ScannedFile(
        mediaStoreId = id, path = path, title = title, artist = null, album = null, albumId = 0, durationMs = 60_000,
        sizeBytes = sizeBytes, dateAddedSec = 0, folder = "Music/", year = null, track = null, bitrate = null, cueTrack = cueTrack,
    )

    private var keyCount = 0

    /** New keys k0, k1, ... across the test's scans, as UUIDs would be. */
    private fun keys(): () -> String = { "k${keyCount++}" }

    private suspend fun allSongs() = db.backup().keys().sorted()

    @Test fun `a first scan adds every file as a new song`() = runTest {
        assertEquals(2, dao.applyScan(listOf(scanned("v/a.mp3"), scanned("v/b.mp3", id = 2)), 0, allowRemovals = false, keys()))
        assertEquals(listOf("v/a.mp3", "v/b.mp3"), dao.presentPaths().map { it.path }.sorted())
    }

    @Test fun `scanning an unchanged library writes nothing`() = runTest {
        val files = listOf(scanned("v/a.mp3"), scanned("v/b.mp3", id = 2))
        dao.applyScan(files, 0, allowRemovals = false, keys())
        assertEquals(0, dao.applyScan(files, 10, allowRemovals = false, keys()))
        assertEquals(listOf("k0", "k1"), allSongs())
    }

    @Test fun `a changed file keeps its key and is updated`() = runTest {
        dao.applyScan(listOf(scanned("v/a.mp3", title = "Old")), 0, allowRemovals = false, keys())
        assertEquals(1, dao.applyScan(listOf(scanned("v/a.mp3", title = "New")), 0, allowRemovals = false, keys()))
        assertEquals(listOf("k0" to "New"), dao.observeVisible().first().map { it.key to it.title })
    }

    @Test fun `a scan that would remove songs is held back whole without permission`() = runTest {
        dao.applyScan(listOf(scanned("v/a.mp3"), scanned("v/b.mp3", id = 2)), 0, allowRemovals = false, keys())
        // b is missing and c is new: neither is written.
        assertNull(dao.applyScan(listOf(scanned("v/a.mp3"), scanned("v/c.mp3", id = 3)), 5, allowRemovals = false, keys()))
        assertEquals(listOf("v/a.mp3", "v/b.mp3"), dao.presentPaths().map { it.path }.sorted())
    }

    @Test fun `a removal allowed marks the song gone, keeping its row`() = runTest {
        dao.applyScan(listOf(scanned("v/a.mp3"), scanned("v/b.mp3", id = 2)), 0, allowRemovals = false, keys())
        assertEquals(1, dao.applyScan(listOf(scanned("v/a.mp3")), 5, allowRemovals = true, keys()))
        assertEquals(listOf("k0"), dao.observePresentAddresses().first().map { it.key })
        assertEquals(listOf("k0", "k1"), allSongs())
        val removedAt = db.openHelper.readableDatabase.query("SELECT removedAtMs FROM songs WHERE key = 'k1'").use { it.moveToFirst(); it.getLong(0) }
        assertEquals(5L, removedAt)
    }

    @Test fun `a file that comes back gets its old key, playlist place and favourite`() = runTest {
        dao.applyScan(listOf(scanned("v/a.mp3")), 0, allowRemovals = false, keys())
        db.playlists().create(PlaylistEntity(name = "P", createdAtMs = 0), listOf("k0"))
        db.favorites().toggle("k0", 1)
        dao.applyScan(emptyList(), 5, allowRemovals = true, keys())
        assertEquals(emptyList<String>(), dao.observePresentAddresses().first().map { it.key })
        dao.applyScan(listOf(scanned("v/a.mp3", id = 99)), 9, allowRemovals = false, keys())
        assertEquals(listOf("k0"), dao.observePresentAddresses().first().map { it.key })
        assertEquals(listOf("k0"), db.playlists().songs(1).map { it.song.key })
        assertEquals(listOf("k0"), db.favorites().observeSongs().first().map { it.key })
    }

    @Test fun `a whole file split into its tracks is not held back as a removal`() = runTest {
        dao.applyScan(listOf(scanned("v/album.flac")), 0, allowRemovals = false, keys())
        val tracks = listOf(scanned("v/album.flac", title = "One", cueTrack = 1), scanned("v/album.flac", title = "Two", cueTrack = 2))
        assertEquals(3, dao.applyScan(tracks, 5, allowRemovals = false, keys()))
        assertEquals(listOf(1, 2), dao.presentPaths().map { it.cueTrack }.sortedBy { it })
    }
}

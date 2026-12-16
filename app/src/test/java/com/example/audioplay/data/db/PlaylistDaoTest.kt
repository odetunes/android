package com.example.audioplay.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistDaoTest {

    private val db = testDatabase().apply { putSongs(song("a"), song("b"), song("c"), song("d")) }
    private val dao = db.playlists()

    @After fun close() = db.close()

    private suspend fun create(name: String = "P", vararg keys: String, cover: String? = null) =
        dao.create(PlaylistEntity(name = name, createdAtMs = 0, cover = cover), keys.toList())

    private suspend fun keys(id: Long) = dao.songs(id).map { it.song.key }
    private suspend fun entryIds(id: Long) = dao.songs(id).map { it.entryId }

    @Test fun `a new playlist holds its songs in the given order`() = runTest {
        val id = create("P", "c", "a", "b")
        assertEquals(listOf("c", "a", "b"), keys(id))
        assertEquals(listOf("c", "a", "b"), dao.observeSongs(id).first().map { it.song.key })
    }

    @Test fun `a new playlist may be empty`() = runTest {
        val id = create("P")
        assertEquals(emptyList<String>(), keys(id))
        assertNull(dao.lastPosition(id))
        assertEquals(listOf(PlaylistSummary(PlaylistEntity(id, "P", 0), 0)), dao.observePlaylists().first())
    }

    @Test fun `a playlist may hold the same song twice, as two entries`() = runTest {
        val id = create("P", "a", "b", "a")
        assertEquals(listOf("a", "b", "a"), keys(id))
        assertEquals(3, entryIds(id).toSet().size)
    }

    @Test fun `playlists are listed by name ignoring case, with how many listed songs each holds`() = runTest {
        create("beta", "a", "a")
        create("Alpha", "a", "b", "c")
        create("Gamma")
        db.markRemoved("b")
        db.hidden().hide(listOf(HiddenSongEntity("c", 0)))
        assertEquals(listOf("Alpha" to 1, "beta" to 2, "Gamma" to 0), dao.observePlaylists().first().map { it.playlist.name to it.songCount })
    }

    @Test fun `songs not listed are left out of a playlist but their entries are kept`() = runTest {
        val id = create("P", "a", "b", "c", "d")
        db.markRemoved("b")
        db.hidden().hide(listOf(HiddenSongEntity("c", 0)))
        db.libraryFilters().upsert(FolderRuleEntity("Music/", include = false, addedAtMs = 0))
        db.putSongs(song("d", folder = "Other/"))
        assertEquals(listOf("d"), keys(id))
        assertEquals(4, dao.entryPositions(id).size)
        db.libraryFilters().delete("Music/")
        db.hidden().unhide(listOf("c"))
        assertEquals(listOf("a", "c", "d"), keys(id))
    }

    @Test fun `a playlist's songs are only its own`() = runTest {
        val p = create("P", "a")
        val q = create("Q", "b")
        assertEquals(listOf("a"), keys(p))
        assertEquals(listOf("b"), keys(q))
        assertEquals(emptyList<String>(), keys(999))
    }

    @Test fun `renaming changes the name only`() = runTest {
        val id = create("Old", "a")
        dao.rename(id, "New")
        assertEquals(listOf("New" to 1), dao.observePlaylists().first().map { it.playlist.name to it.songCount })
    }

    @Test fun `deleting a playlist deletes its entries and tells its picture`() = runTest {
        val id = create("P", "a", "b", cover = "pic.jpg")
        val other = create("Q", "a")
        assertEquals("pic.jpg", dao.delete(id))
        assertEquals(listOf("Q"), dao.observePlaylists().first().map { it.playlist.name })
        assertEquals(emptyList<EntryPosition>(), dao.entryPositions(id))
        assertEquals(listOf("a"), keys(other))
    }

    @Test fun `deleting a playlist with the automatic cover, or none at all, tells no picture`() = runTest {
        assertNull(dao.delete(create("P", "a")))
        assertNull(dao.delete(12345))
    }

    @Test fun `setting a cover tells the one it replaces`() = runTest {
        val id = create("P")
        assertNull(dao.setCover(id, "one.jpg"))
        assertEquals("one.jpg", dao.setCover(id, "two.jpg"))
        assertEquals("two.jpg", dao.setCover(id, null))
        assertNull(dao.cover(id))
    }

    @Test fun `covers in use lists only playlists' chosen pictures`() = runTest {
        create("P", cover = "p.jpg")
        create("Q")
        create("R", cover = "r.jpg")
        assertEquals(listOf("p.jpg", "r.jpg"), dao.covers().sorted())
    }

    @Test fun `cover songs are every playlist's listed songs in playlist order`() = runTest {
        val p = create("P", "b", "a", "c")
        val q = create("Q", "d", "a")
        db.markRemoved("c")
        assertEquals(
            listOf(p to "b", p to "a", q to "d", q to "a"),
            dao.observeCoverSongs().first().map { it.playlistId to it.songKey },
        )
    }

    @Test fun `appending adds after the last entry, in order`() = runTest {
        val id = create("P", "a")
        dao.append(id, listOf("c", "b"))
        dao.append(id, listOf("a"))
        assertEquals(listOf("a", "c", "b", "a"), keys(id))
        val positions = dao.entryPositions(id).map { it.position }
        assertEquals(positions.sorted(), positions)
        assertEquals(positions.last(), dao.lastPosition(id))
    }

    @Test fun `appending nothing changes nothing`() = runTest {
        val id = create("P", "a")
        dao.append(id, emptyList())
        assertEquals(listOf("a"), keys(id))
    }

    @Test fun `appending to an empty playlist starts it`() = runTest {
        val id = create("P")
        dao.append(id, listOf("b", "a"))
        assertEquals(listOf("b", "a"), keys(id))
    }

    @Test fun `many appends stay in order`() = runTest {
        val id = create("P")
        val many = List(300) { listOf("a", "b", "c", "d")[it % 4] }
        for (chunk in many.chunked(7)) dao.append(id, chunk)
        assertEquals(many, keys(id))
    }

    @Test fun `moving to the top, the middle and the end`() = runTest {
        val id = create("P", "a", "b", "c", "d")
        val (a, b, c, d) = entryIds(id)
        dao.move(id, d, null)
        assertEquals(listOf("d", "a", "b", "c"), keys(id))
        dao.move(id, d, b)
        assertEquals(listOf("a", "b", "d", "c"), keys(id))
        dao.move(id, a, c)
        assertEquals(listOf("b", "d", "c", "a"), keys(id))
    }

    @Test fun `moving writes only the moved entry`() = runTest {
        val id = create("P", "a", "b", "c")
        val before = dao.entryPositions(id)
        dao.move(id, before[0].id, before[1].id)
        val after = dao.entryPositions(id).associate { it.id to it.position }
        assertEquals(before[1].position, after[before[1].id])
        assertEquals(before[2].position, after[before[2].id])
    }

    @Test fun `moving after itself or to where it is leaves the order`() = runTest {
        val id = create("P", "a", "b", "c")
        val (_, b, _) = entryIds(id)
        dao.move(id, b, b) // its own place: the anchor isn't among the others
        assertEquals(listOf("a", "b", "c"), keys(id))
        dao.move(id, b, entryIds(id)[0])
        assertEquals(listOf("a", "b", "c"), keys(id))
    }

    @Test fun `moving after an entry that is gone leaves the order alone`() = runTest {
        val id = create("P", "a", "b", "c")
        val (a, _, c) = entryIds(id)
        dao.deleteEntry(a)
        dao.move(id, c, a)
        assertEquals(listOf("b", "c"), keys(id))
    }

    @Test fun `moving between entries whose order keys leave no room re-spaces the playlist`() = runTest {
        val id = create("P")
        // Two entries with the same key: nothing fits between them.
        dao.insertEntries(
            listOf(
                PlaylistEntryEntity(id = 1, playlistId = id, songKey = "a", position = "a5"),
                PlaylistEntryEntity(id = 2, playlistId = id, songKey = "b", position = "a5"),
                PlaylistEntryEntity(id = 3, playlistId = id, songKey = "c", position = "a6"),
            ),
        )
        dao.move(id, 3, 1)
        assertEquals(listOf("a", "c", "b"), keys(id))
        val positions = dao.entryPositions(id).map { it.position }
        assertEquals(positions.distinct().sorted(), positions)
    }

    @Test fun `moving an entry whose song is not listed still places it among all entries`() = runTest {
        val id = create("P", "a", "b", "c")
        val (a, b, c) = entryIds(id)
        db.markRemoved("b")
        dao.move(id, c, null)
        assertEquals(listOf(c, a, b), dao.entryPositions(id).map { it.id })
    }

    @Test fun `an entry removed and put back takes its old place with its id`() = runTest {
        val id = create("P", "a", "b", "c")
        val (_, b, _) = entryIds(id)
        val entry = dao.entry(b)!!
        dao.deleteEntry(b)
        assertEquals(listOf("a", "c"), keys(id))
        assertNull(dao.entry(b))
        dao.insertEntries(listOf(entry))
        assertEquals(listOf("a", "b", "c"), keys(id))
        assertEquals(b, entryIds(id)[1])
    }

    @Test fun `entries with equal positions keep the order they were added in`() = runTest {
        val id = create("P")
        dao.insertEntries(listOf("c", "a", "b").map { PlaylistEntryEntity(playlistId = id, songKey = it, position = "a0") })
        assertEquals(listOf("c", "a", "b"), keys(id))
    }

    @Test fun `positions compare by character code, so upper case sorts before lower`() = runTest {
        val id = create("P")
        dao.insertEntries(listOf("a" to "a1", "b" to "aZ", "c" to "aa").map { (k, p) -> PlaylistEntryEntity(playlistId = id, songKey = k, position = p) })
        assertEquals(listOf("a", "b", "c"), keys(id))
        assertTrue(dao.lastPosition(id) == "aa")
    }
}

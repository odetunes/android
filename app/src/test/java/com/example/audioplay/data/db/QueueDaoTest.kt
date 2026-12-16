package com.example.audioplay.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The saved player list, the list behind a queue, and where playback was. */
@RunWith(AndroidJUnit4::class)
class QueueDaoTest {

    private val db = testDatabase().apply { putSongs(song("a"), song("b"), song("c"), song("d")) }
    private val dao = db.queue()

    @After fun close() = db.close()

    private fun state(index: Int = 0, anchor: Int? = null, positionMs: Long = 0) =
        PlaybackStateEntity(currentIndex = index, positionMs = positionMs, shuffle = false, repeatMode = 0, queueAnchor = anchor)

    private suspend fun saved() = dao.loadSaved()!!
    private fun List<QueuedSong>.view() = map { it.idx to it.song.key }

    /** The saved rows as they are, songs gone or not. */
    private fun rows(table: String) =
        db.openHelper.readableDatabase.query("SELECT idx, songKey FROM $table ORDER BY idx").use { c ->
            buildList { while (c.moveToNext()) add(c.getInt(0) to c.getString(1)) }
        }

    @Test fun `nothing saved loads as nothing`() = runTest {
        assertNull(dao.loadSaved())
        assertNull(dao.loadState())
    }

    @Test fun `a saved list loads back in order with its state`() = runTest {
        val state = PlaybackStateEntity(
            currentIndex = 2, positionMs = 61_000, shuffle = true, repeatMode = 2, speed = 1.25f, pitch = 0.8f,
            source = "playlist:3", loopStartMs = 1_000, loopEndMs = 5_000,
        )
        dao.save(listOf("c", "a", "b"), emptyList(), state)
        val saved = saved()
        assertEquals(state, saved.state)
        assertEquals(listOf(0 to "c", 1 to "a", 2 to "b"), saved.queue.view())
        assertEquals(emptyList<QueuedSong>(), saved.list)
    }

    @Test fun `a list may hold the same song more than once`() = runTest {
        dao.save(listOf("a", "a", "b", "a"), emptyList(), state())
        assertEquals(listOf("a", "a", "b", "a"), saved().queue.map { it.song.key })
    }

    @Test fun `the list behind a queue loads only while a queue is active`() = runTest {
        dao.save(listOf("d"), listOf("a", "b", "c"), state(anchor = 1))
        assertEquals(listOf(0 to "a", 1 to "b", 2 to "c"), saved().list.view())
        dao.save(listOf("d"), listOf("a", "b", "c"), state(anchor = null))
        assertEquals(emptyList<QueuedSong>(), saved().list)
    }

    @Test fun `songs whose file is gone are skipped on loading, keeping the others' places`() = runTest {
        dao.save(listOf("a", "b", "c"), listOf("d", "b"), state(anchor = 0))
        db.markRemoved("b")
        assertEquals(listOf(0 to "a", 2 to "c"), saved().queue.view())
        assertEquals(listOf(0 to "d"), saved().list.view())
        // Still saved, for when the file comes back.
        assertEquals(listOf(0 to "a", 1 to "b", 2 to "c"), rows("queue"))
    }

    @Test fun `hidden songs and ones outside the folder rules still load`() = runTest {
        db.hidden().hide(listOf(HiddenSongEntity("a", 0)))
        db.libraryFilters().upsert(FolderRuleEntity("Music/", include = false, addedAtMs = 0))
        dao.save(listOf("a", "b"), emptyList(), state())
        assertEquals(listOf("a", "b"), saved().queue.map { it.song.key })
    }

    @Test fun `unknown songs are saved but not loaded`() = runTest {
        dao.save(listOf("a", "nope"), emptyList(), state())
        assertEquals(listOf("a"), saved().queue.map { it.song.key })
    }

    @Test fun `a longer list adds at its end`() = runTest {
        dao.save(listOf("a", "b"), emptyList(), state())
        dao.save(listOf("a", "b", "c", "d"), emptyList(), state())
        assertEquals(listOf(0 to "a", 1 to "b", 2 to "c", 3 to "d"), rows("queue"))
    }

    @Test fun `a shorter list drops the rest`() = runTest {
        dao.save(listOf("a", "b", "c"), listOf("a", "b", "c"), state(anchor = 0))
        dao.save(listOf("a"), listOf("a", "b"), state(anchor = 0))
        assertEquals(listOf(0 to "a"), rows("queue"))
        assertEquals(listOf(0 to "a", 1 to "b"), rows("queue_list"))
    }

    @Test fun `a change in the middle rewrites from there`() = runTest {
        dao.save(listOf("a", "b", "c", "d"), emptyList(), state())
        dao.save(listOf("a", "d", "c"), emptyList(), state())
        assertEquals(listOf(0 to "a", 1 to "d", 2 to "c"), rows("queue"))
        dao.save(listOf("b", "a", "d", "c"), emptyList(), state())
        assertEquals(listOf(0 to "b", 1 to "a", 2 to "d", 3 to "c"), rows("queue"))
    }

    @Test fun `saving empty lists clears them`() = runTest {
        dao.save(listOf("a", "b"), listOf("c"), state(anchor = 0))
        dao.save(emptyList(), emptyList(), state())
        assertEquals(emptyList<Pair<Int, String>>(), rows("queue"))
        assertEquals(emptyList<Pair<Int, String>>(), rows("queue_list"))
        assertEquals(emptyList<QueuedSong>(), saved().queue)
    }

    @Test fun `a list that is saved again unchanged stays as it was`() = runTest {
        dao.save(listOf("a", "b"), listOf("c"), state(anchor = 0, positionMs = 1))
        dao.save(listOf("a", "b"), listOf("c"), state(anchor = 0, positionMs = 2))
        assertEquals(listOf(0 to "a", 1 to "b"), rows("queue"))
        assertEquals(listOf(0 to "c"), rows("queue_list"))
        assertEquals(2L, saved().state.positionMs)
    }

    @Test fun `the queue and the list behind it are saved apart`() = runTest {
        dao.save(listOf("a"), listOf("b", "c"), state(anchor = 0))
        dao.save(listOf("a", "d"), listOf("b", "c"), state(anchor = 0))
        assertEquals(listOf(0 to "a", 1 to "d"), rows("queue"))
        assertEquals(listOf(0 to "b", 1 to "c"), rows("queue_list"))
    }

    @Test fun `saving the state alone keeps the lists`() = runTest {
        dao.save(listOf("a", "b"), emptyList(), state(index = 0))
        dao.saveState(state(index = 1, positionMs = 500))
        val saved = saved()
        assertEquals(listOf("a", "b"), saved.queue.map { it.song.key })
        assertEquals(1, saved.state.currentIndex)
        assertEquals(500L, saved.state.positionMs)
    }

    @Test fun `a state saved with no songs loads with an empty list`() = runTest {
        dao.saveState(state().copy(speed = 2f))
        assertEquals(emptyList<QueuedSong>(), saved().queue)
        assertEquals(2f, dao.loadState()!!.speed)
    }

    @Test fun `a long list saves and loads whole`() = runTest {
        val keys = List(2_000) { listOf("a", "b", "c", "d")[it % 4] }
        dao.save(keys, keys, state(anchor = 5))
        assertEquals(keys, saved().queue.map { it.song.key })
        assertEquals(keys, saved().list.map { it.song.key })
    }
}

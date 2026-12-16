package com.example.audioplay.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.db.PlaybackStateEntity
import com.example.audioplay.data.db.markRemoved
import com.example.audioplay.data.db.putSongs
import com.example.audioplay.data.db.song
import com.example.audioplay.data.db.testDatabase
import com.example.audioplay.playback.ListContext
import com.example.audioplay.playback.Loop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackStoreTest {

    private val db = testDatabase().apply { putSongs(song("a"), song("b"), song("c"), song("d")) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = PlaybackStore(db, scope)

    @After fun close() {
        scope.cancel()
        db.close()
    }

    private fun state(index: Int = 0, positionMs: Long = 0, anchor: Int? = null, loopStartMs: Long? = null, loopEndMs: Long? = null) =
        PlaybackStateEntity(
            currentIndex = index, positionMs = positionMs, shuffle = true, repeatMode = 1, queueAnchor = anchor,
            source = "tab:songs", loopStartMs = loopStartMs, loopEndMs = loopEndMs,
        )

    /** Saves are written in the background, one at a time: waits for the last one, marked by its position. */
    private suspend fun awaitSaved(positionMs: Long) = withTimeout(5_000) {
        while (db.queue().loadState()?.positionMs != positionMs) delay(10)
    }

    private fun save(keys: List<String>, list: List<String> = emptyList(), state: PlaybackStateEntity) = runBlocking {
        store.saveQueue(keys, list, state)
        awaitSaved(state.positionMs)
    }

    private fun List<Song>.keys() = map { it.key }

    @Test fun `nothing saved loads as nothing`() = runBlocking {
        assertNull(store.load())
        assertNull(store.loadSpeed())
    }

    @Test fun `a saved list loads back where it was`() = runBlocking {
        save(listOf("a", "b", "c"), state = state(index = 1, positionMs = 42_000))
        val saved = store.load()!!
        assertEquals(listOf("a", "b", "c"), saved.songs.keys())
        assertEquals(1, saved.index)
        assertEquals(42_000L, saved.positionMs)
        assertEquals(true, saved.shuffle)
        assertEquals(1, saved.repeatMode)
        assertEquals("tab:songs", saved.source)
        assertNull(saved.list)
        assertNull(saved.loop)
    }

    @Test fun `saves land in the order they were made`() = runBlocking {
        for (i in 1..50L) {
            store.saveQueue(listOf("a", "b", "c", "d").take((i % 4 + 1).toInt()), emptyList(), state(positionMs = i))
            store.saveState(state(positionMs = 1_000 + i))
        }
        store.saveQueue(listOf("d", "c"), emptyList(), state(index = 1, positionMs = 9_999))
        awaitSaved(9_999)
        val saved = store.load()!!
        assertEquals(listOf("d", "c"), saved.songs.keys())
        assertEquals(1, saved.index)
    }

    @Test fun `songs whose file is gone are left out, the current one keeping its place`() = runBlocking {
        save(listOf("a", "b", "c", "d"), state = state(index = 2, positionMs = 5_000))
        db.markRemoved("a")
        db.markRemoved("b")
        val saved = store.load()!!
        assertEquals(listOf("c", "d"), saved.songs.keys())
        assertEquals(0, saved.index)
        assertEquals(5_000L, saved.positionMs)
    }

    @Test fun `if the current song is gone, playback resumes at the next one from its start`() = runBlocking {
        save(listOf("a", "b", "c"), state = state(index = 1, positionMs = 5_000))
        db.markRemoved("b")
        val saved = store.load()!!
        assertEquals(listOf("a", "c"), saved.songs.keys())
        assertEquals(1, saved.index)
        assertEquals(0L, saved.positionMs)
    }

    @Test fun `if the current song was the last and is gone, playback starts over at the first`() = runBlocking {
        save(listOf("a", "b", "c"), state = state(index = 2, positionMs = 5_000))
        db.markRemoved("c")
        val saved = store.load()!!
        assertEquals(0, saved.index)
        assertEquals(0L, saved.positionMs)
    }

    @Test fun `if every song is gone, there is nothing to resume`() = runBlocking {
        save(listOf("a", "b"), state = state(positionMs = 5))
        db.markRemoved("a")
        db.markRemoved("b")
        assertNull(store.load())
    }

    @Test fun `an empty list saved loads as nothing, but speed and pitch stay`() = runBlocking {
        save(emptyList(), state = state(positionMs = 7).copy(speed = 1.5f, pitch = 0.75f))
        assertNull(store.load())
        assertEquals(SavedSpeed(1.5f, 0.75f), store.loadSpeed())
    }

    @Test fun `speed and pitch saved with the state alone`() = runBlocking {
        store.saveState(state(positionMs = 3).copy(speed = 2f))
        awaitSaved(3)
        assertEquals(SavedSpeed(2f, 1f), store.loadSpeed())
    }

    @Test fun `the list behind a queue loads with its anchor`() = runBlocking {
        save(listOf("d"), list = listOf("a", "b", "c"), state = state(anchor = 1, positionMs = 1))
        assertEquals(ListContext(listOf("a", "b", "c"), 1), store.load()!!.list!!.map { it.key })
    }

    @Test fun `the list behind a queue loses its gone songs, the anchor following`() = runBlocking {
        save(listOf("d"), list = listOf("a", "b", "c"), state = state(anchor = 1, positionMs = 1))
        db.markRemoved("b")
        // The anchor's song is gone: the song before it is the anchor now.
        assertEquals(ListContext(listOf("a", "c"), 0), store.load()!!.list!!.map { it.key })
        db.markRemoved("a")
        assertEquals(ListContext(listOf("c"), -1), store.load()!!.list!!.map { it.key })
    }

    @Test fun `a queue started with nothing playing keeps anchor -1`() = runBlocking {
        save(listOf("d"), list = listOf("a", "b"), state = state(anchor = -1, positionMs = 1))
        assertEquals(ListContext(listOf("a", "b"), -1), store.load()!!.list!!.map { it.key })
    }

    @Test fun `the current song's A-B repeat comes back with it`() = runBlocking {
        save(listOf("a", "b"), state = state(index = 1, positionMs = 1, loopStartMs = 10_000, loopEndMs = 20_000))
        assertEquals(Loop("b", 10_000, 20_000), store.load()!!.loop)
    }

    @Test fun `an A-B repeat with only A set comes back so`() = runBlocking {
        save(listOf("a"), state = state(positionMs = 1, loopStartMs = 10_000))
        assertEquals(Loop("a", 10_000, null), store.load()!!.loop)
    }

    @Test fun `the A-B repeat is dropped when its song is gone`() = runBlocking {
        save(listOf("a", "b"), state = state(index = 0, positionMs = 1, loopStartMs = 10_000, loopEndMs = 20_000))
        db.markRemoved("a")
        val saved = store.load()!!
        assertEquals(listOf("b"), saved.songs.keys())
        assertNull(saved.loop)
    }

    @Test fun `a counted play is recorded`() = runBlocking {
        store.recordPlay("a")
        store.recordPlay("a")
        assertEquals(2, db.backup().plays().single().plays)
    }
}

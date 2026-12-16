package com.example.audioplay.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Play counts (song_plays), Recent and Top. */
@RunWith(AndroidJUnit4::class)
class HistoryDaoTest {

    private val db = testDatabase().apply { putSongs(song("a"), song("b"), song("c"), song("d")) }
    private val dao = db.history()

    @After fun close() = db.close()

    private suspend fun plays() = db.backup().plays().associate { it.songKey to (it.plays to it.lastPlayedAtMs) }
    private suspend fun recent(limit: Int = 100) = dao.observeRecent(limit).first().map { it.key }
    private suspend fun top(limit: Int = 100) = dao.observeTop(limit).first().map { it.key }

    @Test fun `a first play counts one, each later one more`() = runTest {
        dao.recordPlay("a", 10)
        assertEquals(mapOf("a" to (1 to 10L)), plays())
        dao.recordPlay("a", 20)
        dao.recordPlay("a", 30)
        assertEquals(mapOf("a" to (3 to 30L)), plays())
    }

    @Test fun `a play recorded with an earlier time still counts but keeps the later time`() = runTest {
        dao.recordPlay("a", 50)
        dao.recordPlay("a", 10)
        assertEquals(mapOf("a" to (2 to 50L)), plays())
    }

    @Test fun `merging adds songs never played here`() = runTest {
        dao.merge(listOf(SongPlaysEntity("a", 4, 40)))
        assertEquals(mapOf("a" to (4 to 40L)), plays())
    }

    @Test fun `merging keeps the higher count and the later time of each`() = runTest {
        dao.recordPlay("a", 100)
        repeat(4) { dao.recordPlay("b", 10) }
        dao.merge(listOf(SongPlaysEntity("a", 5, 50), SongPlaysEntity("b", 2, 200)))
        assertEquals(mapOf("a" to (5 to 100L), "b" to (4 to 200L)), plays())
    }

    @Test fun `merging the same counts twice changes nothing`() = runTest {
        val rows = listOf(SongPlaysEntity("a", 3, 30), SongPlaysEntity("b", 1, 10))
        dao.merge(rows)
        dao.merge(rows)
        assertEquals(mapOf("a" to (3 to 30L), "b" to (1 to 10L)), plays())
    }

    @Test fun `merging nothing changes nothing`() = runTest {
        dao.recordPlay("a", 1)
        dao.merge(emptyList())
        assertEquals(mapOf("a" to (1 to 1L)), plays())
    }

    @Test fun `recent is most recently played first`() = runTest {
        dao.recordPlay("a", 10)
        dao.recordPlay("b", 30)
        dao.recordPlay("c", 20)
        dao.recordPlay("a", 40)
        assertEquals(listOf("a", "b", "c"), recent())
    }

    @Test fun `top is most played first, ties to the more recently played`() = runTest {
        dao.merge(listOf(SongPlaysEntity("a", 2, 10), SongPlaysEntity("b", 5, 5), SongPlaysEntity("c", 2, 30), SongPlaysEntity("d", 1, 99)))
        assertEquals(listOf("b", "c", "a", "d"), top())
    }

    @Test fun `recent and top take at most the limit`() = runTest {
        dao.merge(listOf(SongPlaysEntity("a", 1, 1), SongPlaysEntity("b", 2, 2), SongPlaysEntity("c", 3, 3)))
        assertEquals(listOf("c", "b"), recent(2))
        assertEquals(listOf("c", "b"), top(2))
        assertEquals(emptyList<String>(), top(0))
    }

    @Test fun `songs not listed are left out of recent and top, and the limit counts listed ones`() = runTest {
        dao.merge(listOf(SongPlaysEntity("a", 1, 1), SongPlaysEntity("b", 2, 2), SongPlaysEntity("c", 3, 3), SongPlaysEntity("d", 4, 4)))
        db.markRemoved("d")
        db.hidden().hide(listOf(HiddenSongEntity("c", 0)))
        assertEquals(listOf("b", "a"), recent(2))
        assertEquals(listOf("b", "a"), top(2))
        // Still counted, for when they come back.
        assertEquals(4, plays().size)
    }

    @Test fun `songs never played are in neither list`() = runTest {
        assertEquals(emptyList<String>(), recent())
        assertEquals(emptyList<String>(), top())
    }
}

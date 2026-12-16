package com.example.audioplay.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FavoriteDaoTest {

    private val db = testDatabase().apply { putSongs(song("a"), song("b"), song("c")) }
    private val dao = db.favorites()

    @After fun close() = db.close()

    private suspend fun favorites() = dao.observeSongs().first().map { it.key }

    @Test fun `toggling adds, then removes`() = runTest {
        assertTrue(dao.toggle("a", 1))
        assertEquals(listOf("a"), dao.observeKeys().first())
        assertFalse(dao.toggle("a", 2))
        assertEquals(emptyList<String>(), dao.observeKeys().first())
        assertTrue(dao.toggle("a", 3))
    }

    @Test fun `favourites are newest first`() = runTest {
        dao.toggle("b", 10)
        dao.toggle("a", 30)
        dao.toggle("c", 20)
        assertEquals(listOf("a", "c", "b"), favorites())
    }

    @Test fun `favourites not listed are left out of the list but kept`() = runTest {
        dao.add(listOf(FavoriteEntity("a", 1), FavoriteEntity("b", 2), FavoriteEntity("c", 3)))
        db.markRemoved("a")
        db.hidden().hide(listOf(HiddenSongEntity("b", 0)))
        assertEquals(listOf("c"), favorites())
        assertEquals(setOf("a", "b", "c"), dao.observeKeys().first().toSet())
    }

    @Test fun `adding keeps an existing favourite's time`() = runTest {
        dao.toggle("a", 10)
        dao.toggle("b", 20)
        dao.add(listOf(FavoriteEntity("a", 99), FavoriteEntity("c", 5)))
        assertEquals(listOf("b", "a", "c"), favorites())
    }

    @Test fun `adding nothing, or removing what isn't a favourite, changes nothing`() = runTest {
        dao.toggle("a", 1)
        dao.add(emptyList())
        dao.remove(listOf("b"))
        dao.remove(emptyList())
        assertEquals(listOf("a"), favorites())
    }

    @Test fun `removing several at once`() = runTest {
        dao.add(listOf(FavoriteEntity("a", 1), FavoriteEntity("b", 2), FavoriteEntity("c", 3)))
        dao.remove(listOf("a", "c"))
        assertEquals(listOf("b"), favorites())
    }
}

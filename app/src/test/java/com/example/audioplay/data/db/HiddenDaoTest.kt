package com.example.audioplay.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HiddenDaoTest {

    private val db = testDatabase().apply { putSongs(song("a"), song("b"), song("c")) }
    private val dao = db.hidden()

    @After fun close() = db.close()

    private suspend fun hidden() = dao.observeSongs().first().map { it.key }

    @Test fun `hidden songs are most recently hidden first`() = runTest {
        dao.hide(listOf(HiddenSongEntity("a", 10), HiddenSongEntity("c", 30), HiddenSongEntity("b", 20)))
        assertEquals(listOf("c", "b", "a"), hidden())
    }

    @Test fun `hiding again keeps the first time`() = runTest {
        dao.hide(listOf(HiddenSongEntity("a", 10), HiddenSongEntity("b", 20)))
        dao.hide(listOf(HiddenSongEntity("a", 99)))
        assertEquals(listOf("b", "a"), hidden())
    }

    @Test fun `hidden songs whose file is gone are left out, but stay hidden`() = runTest {
        dao.hide(listOf(HiddenSongEntity("a", 10), HiddenSongEntity("b", 20)))
        db.markRemoved("b")
        assertEquals(listOf("a"), hidden())
        assertEquals(listOf("a", "b"), db.backup().hidden().map { it.songKey })
    }

    @Test fun `a hidden song is shown whatever the folder rules and length limit`() = runTest {
        db.libraryFilters().upsert(FolderRuleEntity("Music/", include = false, addedAtMs = 0))
        db.libraryFilters().setOptions(LibraryOptionsEntity(minDurationMs = 999_999_999))
        dao.hide(listOf(HiddenSongEntity("a", 10)))
        assertEquals(listOf("a"), hidden())
    }

    @Test fun `unhiding several, and ones not hidden, at once`() = runTest {
        dao.hide(listOf(HiddenSongEntity("a", 10), HiddenSongEntity("b", 20)))
        dao.unhide(listOf("a", "c"))
        assertEquals(listOf("b"), hidden())
        dao.unhide(emptyList())
        assertEquals(listOf("b"), hidden())
    }

    @Test fun `hiding keeps the song's playlist places, favourite and plays`() = runTest {
        val id = db.playlists().create(PlaylistEntity(name = "P", createdAtMs = 0), listOf("a"))
        db.favorites().toggle("a", 1)
        db.history().recordPlay("a", 1)
        dao.hide(listOf(HiddenSongEntity("a", 10)))
        dao.unhide(listOf("a"))
        assertEquals(listOf("a"), db.playlists().songs(id).map { it.song.key })
        assertEquals(listOf("a"), db.favorites().observeSongs().first().map { it.key })
        assertEquals(listOf("a"), db.history().observeTop(10).first().map { it.key })
    }
}

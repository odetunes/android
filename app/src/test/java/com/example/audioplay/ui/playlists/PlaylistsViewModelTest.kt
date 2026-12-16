package com.example.audioplay.ui.playlists

import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.db.putSongs
import com.example.audioplay.data.toSong
import com.example.audioplay.data.db.song
import com.example.audioplay.data.db.testDatabase
import com.example.audioplay.ui.MainDispatcherRule
import com.example.audioplay.ui.TestApp
import com.example.audioplay.ui.make
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Playlists tab's view model: what it shows, and each change a screen asks of it. */
@RunWith(AndroidJUnit4::class)
class PlaylistsViewModelTest {

    @get:Rule val main = MainDispatcherRule()

    private val db = testDatabase().apply {
        putSongs(song("a", title = "Alpha"), song("b", title = "Beta"), song("c", title = "Gamma"))
    }
    private val app = TestApp(db)
    private val store = ViewModelStore()
    // Made in the test (lazily), once the main dispatcher is the test's.
    private val vm by lazy { store.make { app.playlistsViewModel() } }

    @After fun close() {
        store.clear()
        db.close()
    }

    private suspend fun names() = vm.playlists.filterNotNull().first().map { it.playlist.name }
    private suspend fun keys(id: Long) = vm.playlistSongs(id).first().map { it.song.key }

    @Test fun `the playlists are unknown until read, then none is an empty list`() = runTest {
        assertNull(vm.playlists.value)
        assertEquals(emptyList<String>(), names())
    }

    @Test fun `a new playlist shows with its songs and count`() = runTest {
        val songs = vm.favorites.value // not read yet
        assertNull(songs)
        val all = db.songs().observeVisible().first().map { it.toSong() }
        val id = vm.create(" Road trip ", all.filter { it.key != "b" })
        val summary = vm.playlists.first { it?.isNotEmpty() == true }!!.single()
        assertEquals("Road trip", summary.playlist.name)
        assertEquals(2, summary.songCount)
        assertEquals(listOf("a", "c"), keys(id))
    }

    @Test fun `a playlist made from the queue's keys keeps their order and repeats`() = runTest {
        val id = vm.createWithKeys("Queue", listOf("c", "a", "c"))
        assertEquals(listOf("c", "a", "c"), keys(id))
    }

    @Test fun `an empty playlist is made empty`() = runTest {
        val id = vm.create("Empty")
        assertEquals(emptyList<String>(), keys(id))
    }

    @Test fun `songs added go after those there, each time`() = runTest {
        val id = vm.createWithKeys("P", listOf("a"))
        vm.addKeys(id, listOf("b"))
        vm.addKeys(id, listOf("a", "c"))
        assertEquals(listOf("a", "b", "a", "c"), keys(id))
    }

    @Test fun `renaming is saved, trimmed`() = runTest {
        val id = vm.create("Old")
        vm.rename(id, "  New ")
        assertEquals(listOf("New"), vm.playlists.first { it?.singleOrNull()?.playlist?.name == "New" }!!.map { it.playlist.name })
    }

    @Test fun `deleting a playlist removes it and only it`() = runTest {
        val keep = vm.create("Keep")
        val gone = vm.createWithKeys("Gone", listOf("a"))
        vm.delete(gone)
        assertEquals(listOf("Keep"), vm.playlists.first { it?.size == 1 }!!.map { it.playlist.name })
        assertEquals(keep, vm.playlists.value!!.single().playlist.id)
    }

    @Test fun `removing one copy of a song leaves the other, and undo puts it back in its place`() = runTest {
        val id = vm.createWithKeys("P", listOf("a", "b", "a"))
        val entries = vm.playlistSongs(id).first()
        val removed = vm.remove(entries[2].entryId)!!
        assertEquals(listOf("a", "b"), keys(id))
        assertEquals(entries[0].entryId, vm.playlistSongs(id).first().first().entryId)
        vm.restore(removed)
        assertEquals(entries.map { it.entryId }, vm.playlistSongs(id).first().map { it.entryId })
    }

    @Test fun `removing an entry already gone gives nothing to undo`() = runTest {
        assertNull(vm.remove(12345))
    }

    @Test fun `moving an entry to the top, and after another`() = runTest {
        val id = vm.createWithKeys("P", listOf("a", "b", "c"))
        val (a, b, c) = vm.playlistSongs(id).first().map { it.entryId }
        vm.move(id, c, null)
        assertEquals(listOf("c", "a", "b"), vm.playlistSongs(id).first { it.first().entryId == c }.map { it.song.key })
        vm.move(id, c, b)
        assertEquals(listOf(a, b, c), vm.playlistSongs(id).first { it.last().entryId == c }.map { it.entryId })
    }

    @Test fun `favourites are toggled by song or key, counted, and listed`() = runTest {
        val alpha = db.songs().observeVisible().first().first { it.key == "a" }.toSong()
        assertTrue(vm.toggleFavorite(alpha))
        assertTrue(vm.toggleFavorite("b"))
        assertEquals(setOf("a", "b"), vm.favoriteKeys.first { it.size == 2 })
        assertEquals(2, vm.favoriteCount.first { it == 2 })
        assertEquals(setOf("a", "b"), vm.favorites.filterNotNull().first { it.size == 2 }.map { it.key }.toSet())
        assertFalse(vm.toggleFavorite("a"))
        assertEquals(setOf("b"), vm.favoriteKeys.first { it.size == 1 })
    }

    @Test fun `setting several favourites on and off`() = runTest {
        vm.setFavorite(listOf("a", "c"), on = true)
        assertEquals(setOf("a", "c"), vm.favoriteKeys.first { it.size == 2 })
        vm.setFavorite(listOf("a", "b"), on = false)
        assertEquals(setOf("c"), vm.favoriteKeys.first { it.size == 1 })
    }

    @Test fun `each playlist has a cover, by its id`() = runTest {
        val one = vm.createWithKeys("One", listOf("a", "b"))
        val two = vm.create("Two")
        val covers = vm.covers.first { it.size == 2 }
        assertEquals(setOf(one, two), covers.keys)
        assertEquals(listOf("a", "b"), covers.getValue(one).songs.map { it.cacheKey })
        assertEquals(emptyList<String>(), covers.getValue(two).songs.map { it.cacheKey })
        assertNull(covers.getValue(one).custom)
    }

    @Test fun `recent and top come from what was played`() = runTest {
        db.history().recordPlay("a", 10)
        db.history().recordPlay("b", 20)
        db.history().recordPlay("a", 5)
        assertEquals(listOf("b", "a"), vm.recent().first().map { it.key })
        assertEquals(listOf("a", "b"), vm.top().first().map { it.key })
        assertEquals(50, PlaylistsViewModel.TOP_N)
        assertEquals(100, PlaylistsViewModel.RECENT_LIMIT)
    }

    @Test fun `an exported playlist imports back as a new one with the same songs`() = runTest {
        val id = vm.createWithKeys("Mix", listOf("b", "a"))
        val text = vm.exportM3u(id)
        val imported = vm.importM3u("Mix copy", text)!!
        assertEquals(2, imported.found)
        assertEquals(2, imported.listed)
        assertEquals(listOf("b", "a"), keys(imported.playlistId!!))
    }

    @Test fun `text that isn't a playlist imports nothing`() = runTest {
        assertNull(vm.importM3u("Notes", "#EXTM3U\n# only comments\n"))
    }
}

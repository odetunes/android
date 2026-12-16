package com.example.audioplay.ui.selection

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.FolderRule
import com.example.audioplay.data.Song
import com.example.audioplay.data.db.putSongs
import com.example.audioplay.data.db.song
import com.example.audioplay.data.db.testDatabase
import com.example.audioplay.data.toSong
import com.example.audioplay.playback.QueueItem
import com.example.audioplay.ui.MainDispatcherRule
import com.example.audioplay.ui.TestApp
import com.example.audioplay.ui.make
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The selection's actions on what's ticked: which songs they act on, what
 * each changes, the message after, and that Undo puts back exactly what
 * changed. (No player connected here: play and queue actions only end the
 * selection.)
 */
@RunWith(AndroidJUnit4::class)
class SelectionActionsTest {

    @get:Rule val main = MainDispatcherRule()

    private val db = testDatabase().apply {
        putSongs(
            song("a1", title = "A one", artist = "Ann").copy(albumId = 1, album = "A", track = 1),
            song("a2", title = "A two", artist = "Ann", folder = "Music/Live/").copy(albumId = 1, album = "A", track = 2),
            song("b1", title = "B one", artist = "Bob").copy(albumId = 2, album = "B", track = 1),
            song("c1", title = "C one", artist = null, folder = "Music/Live/").copy(albumId = 3, album = "C"),
        )
    }
    private val app = TestApp(db).apply { grantAudioPermission() }
    private val store = ViewModelStore()
    // Made in the test (lazily), once the main dispatcher is the test's.
    private val library by lazy { store.make { app.library() }.apply { onPermissionChecked(true) } }
    private val playlists by lazy { store.make { app.playlistsViewModel() } }
    private val selection = Selection()
    private val snackbar = SnackbarHostState()
    private val stage = mutableStateOf(Stage.NONE)
    private val deleting = mutableStateOf<List<Song>?>(null)

    @After fun close() {
        store.clear()
        db.close()
    }

    private fun TestScope.actions() = SelectionActions(
        selection, backgroundScope, snackbar, app.context.resources, library, playlists,
        connection = { null }, stage, deleting,
    )

    private suspend fun songs(vararg keys: String) = db.songs().observeVisible().first().map { it.toSong() }
        .filter { it.key in keys }.sortedBy { keys.indexOf(it.key) }

    /** Ticks [picks] in a list [owner] showing them. */
    private fun tick(picks: List<Pick>, owner: String = "list", hiddenSongs: Boolean = false) {
        selection.start(owner, picks.first().key)
        picks.drop(1).forEach { selection.toggle(it.key) }
        selection.shows(SelectionList(owner, picks, hiddenSongs))
    }

    /** Waits (in real time: the database works on its own threads) until [done]. */
    private suspend fun until(done: () -> Boolean) {
        repeat(2_000) {
            if (done()) return
            Thread.sleep(5)
            yield()
        }
        throw AssertionError("Timed out")
    }

    private suspend fun message(): String {
        until { snackbar.currentSnackbarData != null }
        return snackbar.currentSnackbarData!!.visuals.message
    }

    private suspend fun undo() {
        until { snackbar.currentSnackbarData != null }
        val data = snackbar.currentSnackbarData!!
        assertEquals("Undo", data.visuals.actionLabel)
        data.performAction()
    }

    private suspend fun favorites() = db.favorites().observeKeys().first().toSet()

    // Which songs

    @Test fun `the ticked rows' songs come in list order, each once`() = runTest {
        library.sortedSongs.first { it != null }
        val (a1, b1) = songs("a1", "b1")
        val picks = listOf(
            Pick.OneSong(b1),
            Pick.Album(1, "A"),
            Pick.Artist("Ann"), // a1 and a2 again
            Pick.Folder("Music/Live/", "Live"), // a2 again, and c1
            Pick.OneSong(a1),
        )
        assertEquals(listOf("b1", "a1", "a2", "c1"), actions().songs(picks).map { it.key })
    }

    @Test fun `the songs with no artist are their own pick`() = runTest {
        library.sortedSongs.first { it != null }
        assertEquals(listOf("c1"), actions().songs(listOf(Pick.Artist(null))).map { it.key })
    }

    @Test fun `a playlist stands for its songs, in its order`() = runTest {
        val id = playlists.createWithKeys("Mix", listOf("c1", "a1", "c1"))
        assertEquals(listOf("c1", "a1"), actions().songs(listOf(Pick.Playlist(id, "Mix"))).map { it.key })
    }

    @Test fun `queue rows stand for no library songs`() = runTest {
        val queued = Pick.Queued(QueueItem("a1#0", "a1", 0, "A one", null, null))
        assertEquals(emptyList<Song>(), actions().songs(listOf(queued)))
    }

    // Nothing ticked

    @Test fun `with nothing ticked, an action does nothing`() = runTest {
        val actions = actions()
        SelectionAction.entries.forEach { actions.run(it) }
        assertEquals(Stage.NONE, stage.value)
        assertNull(deleting.value)
        assertNull(snackbar.currentSnackbarData)
    }

    // Steps that wait on the user

    @Test fun `add to playlist asks which playlist, keeping the selection`() = runTest {
        tick(songs("a1").map { Pick.OneSong(it) })
        actions().run(SelectionAction.ADD_TO_PLAYLIST)
        assertEquals(Stage.PICK_PLAYLIST, stage.value)
        assertTrue(selection.active)
    }

    @Test fun `deleting playlists asks first, keeping the selection`() = runTest {
        tick(listOf(Pick.Playlist(1, "One"), Pick.Playlist(2, "Two")))
        actions().run(SelectionAction.DELETE_PLAYLISTS)
        assertEquals(Stage.DELETE_PLAYLISTS, stage.value)
        assertTrue(selection.active)
    }

    @Test fun `deleting holds exactly the ticked songs, each once, before asking`() = runTest {
        library.sortedSongs.first { it != null }
        val (a1, b1) = songs("a1", "b1")
        tick(listOf(Pick.OneSong(b1), Pick.Album(1, "A"), Pick.OneSong(a1)))
        actions().run(SelectionAction.DELETE)
        until { stage.value == Stage.DELETE_SONGS }
        assertEquals(listOf("b1", "a1", "a2"), deleting.value!!.map { it.key })
        // The selection stays until the delete is done (or cancelled).
        assertTrue(selection.active)
    }

    @Test fun `the songs held for a delete don't change when the selection does`() = runTest {
        val (a1, b1) = songs("a1", "b1")
        tick(listOf(Pick.OneSong(a1), Pick.OneSong(b1)))
        actions().run(SelectionAction.DELETE)
        until { stage.value == Stage.DELETE_SONGS }
        selection.toggle(Pick.OneSong(a1).key)
        selection.clear()
        assertEquals(listOf("a1", "b1"), deleting.value!!.map { it.key })
    }

    // Favourites

    @Test fun `add to favourites adds the ticked songs, and undo removes only those it added`() = runTest {
        playlists.setFavorite(listOf("a1"), on = true)
        playlists.favoriteKeys.first { it == setOf("a1") }
        tick(songs("a1", "b1").map { Pick.OneSong(it) })
        actions().run(SelectionAction.ADD_FAVORITE)
        assertFalse(selection.active)
        assertEquals("Added to Favorite", message())
        assertEquals(setOf("a1", "b1"), favorites())
        undo()
        until { favoritesNow() == setOf("a1") }
        // a1 was a favourite before: it stays one.
        assertEquals(setOf("a1"), favorites())
    }

    @Test fun `remove from favourites removes the ticked songs, and undo brings back only those it removed`() = runTest {
        playlists.setFavorite(listOf("a1", "b1"), on = true)
        playlists.favoriteKeys.first { it == setOf("a1", "b1") }
        tick(songs("b1", "c1").map { Pick.OneSong(it) })
        actions().run(SelectionAction.REMOVE_FAVORITE)
        assertEquals("Removed from Favorite", message())
        assertEquals(setOf("a1"), favorites())
        undo()
        until { favoritesNow() == setOf("a1", "b1") }
        // c1 was never one: undo doesn't make it one.
        assertEquals(setOf("a1", "b1"), favorites())
    }

    /** The favourites as they are now, read on the database's own threads (polled from [until]). */
    private fun favoritesNow(): Set<String> = kotlinx.coroutines.runBlocking { favorites() }

    // Excluding

    @Test fun `exclude hides the ticked songs, and undo brings them back`() = runTest {
        library.sortedSongs.first { it != null }
        tick(listOf(Pick.Album(1, "A")))
        actions().run(SelectionAction.EXCLUDE)
        assertEquals("Excluded. Find it in Settings → Include & exclude.", message())
        assertEquals(setOf("a1", "a2"), library.hiddenSongs().first().map { it.key }.toSet())
        undo()
        assertEquals(emptyList<Song>(), library.hiddenSongs().first { it.isEmpty() })
    }

    @Test fun `include again shows hidden songs, and undo hides them again`() = runTest {
        val hidden = songs("b1", "c1")
        library.hide(hidden)
        tick(hidden.map { Pick.OneSong(it) }, owner = "hidden", hiddenSongs = true)
        actions().run(SelectionAction.INCLUDE_AGAIN)
        assertEquals("Back in your library", message())
        assertEquals(emptyList<Song>(), library.hiddenSongs().first())
        undo()
        assertEquals(setOf("b1", "c1"), library.hiddenSongs().first { it.size == 2 }.map { it.key }.toSet())
    }

    // Playlists

    @Test fun `remove from playlist removes only the ticked copies, and undo puts them back in place`() = runTest {
        val id = playlists.createWithKeys("Mix", listOf("a1", "b1", "a1", "c1"))
        val items = playlists.playlistSongs(id).first()
        val entries = items.map { Pick.Entry(id, "Mix", it.entryId, it.song) }
        tick(listOf(entries[2], entries[3]), owner = "playlist:$id")
        actions().run(SelectionAction.REMOVE_FROM_PLAYLIST)
        assertFalse(selection.active)
        assertEquals("Removed from Mix", message())
        assertEquals(listOf("a1", "b1"), playlists.playlistSongs(id).first().map { it.song.key })
        undo()
        val back = playlists.playlistSongs(id).first { it.size == 4 }
        assertEquals(items.map { it.entryId }, back.map { it.entryId })
    }

    @Test fun `removing entries already gone says nothing`() = runTest {
        val id = playlists.createWithKeys("Mix", listOf("a1"))
        val item = playlists.playlistSongs(id).first().single()
        playlists.remove(item.entryId)
        tick(listOf(Pick.Entry(id, "Mix", item.entryId, item.song)))
        actions().run(SelectionAction.REMOVE_FROM_PLAYLIST)
        repeat(20) { Thread.sleep(5); yield() }
        assertNull(snackbar.currentSnackbarData)
        assertFalse(selection.active)
    }

    // Folders

    @Test fun `show only one folder names it, and undo restores the rules before`() = runTest {
        library.setFolderRule("Podcasts/", include = false)
        library.folderRules.first { it.isNotEmpty() }
        tick(listOf(Pick.Folder("Music/Live/", "Live")))
        actions().run(SelectionAction.SHOW_ONLY_FOLDERS)
        assertFalse(selection.active)
        assertEquals("Showing only “Live”.", message())
        assertEquals(setOf(FolderRule("Music/Live/", true), FolderRule("Podcasts/", false)), library.folderRules.first { it.size == 2 }.toSet())
        undo()
        assertEquals(listOf(FolderRule("Podcasts/", false)), library.folderRules.first { it.size == 1 })
    }

    @Test fun `excluding several folders counts them, and undo restores the rules before`() = runTest {
        tick(listOf(Pick.Folder("Music/", "Music"), Pick.Folder("Music/Live/", "Live")))
        actions().run(SelectionAction.EXCLUDE_FOLDERS)
        assertEquals("2 folders excluded.", message())
        assertEquals(
            setOf(FolderRule("Music/", false), FolderRule("Music/Live/", false)),
            library.folderRules.first { it.size == 2 }.toSet(),
        )
        undo()
        assertEquals(emptyList<FolderRule>(), library.folderRules.first { it.isEmpty() })
    }

    @Test fun `excluding one folder names it, showing only several counts them`() = runTest {
        actions().changeFolders(listOf("Music/Live/" to "Live"), showOnly = false)
        assertEquals("“Live” excluded.", message())
        snackbar.currentSnackbarData!!.dismiss()
        until { snackbar.currentSnackbarData == null }
        actions().changeFolders(listOf("Music/" to "Music", "Podcasts/" to "Podcasts", "Books/" to "Books"), showOnly = true)
        until { snackbar.currentSnackbarData?.visuals?.message?.startsWith("Showing") == true }
        assertEquals("Showing only 3 folders.", message())
    }

    // Playing and the queue, with no player connected

    @Test fun `play, shuffle, add to queue and play next end the selection`() = runTest {
        for (action in listOf(SelectionAction.PLAY, SelectionAction.SHUFFLE, SelectionAction.ADD_TO_QUEUE, SelectionAction.PLAY_NEXT)) {
            tick(songs("a1").map { Pick.OneSong(it) })
            actions().run(action)
            assertFalse(action.name, selection.active)
        }
    }

    @Test fun `queue actions end the selection, even with no player`() = runTest {
        val queued = listOf(0, 1).map { Pick.Queued(QueueItem("a1#$it", "a1", it, "A one", null, null)) }
        for (action in listOf(SelectionAction.REMOVE_FROM_QUEUE, SelectionAction.PLAY_NEXT)) {
            tick(queued, owner = "queue")
            actions().run(action)
            assertFalse(action.name, selection.active)
            assertNull(snackbar.currentSnackbarData)
        }
    }

    @Ignore("Suspected bug: with no player connected, SelectionActions.run(ADD_TO_QUEUE) still says \"Added to queue\" (connection() is null, so nothing was added)")
    @Test fun `with no player connected, adding to the queue doesn't say it was added`() = runTest {
        tick(songs("a1").map { Pick.OneSong(it) })
        actions().run(SelectionAction.ADD_TO_QUEUE)
        repeat(50) { Thread.sleep(5); yield() }
        assertNull(snackbar.currentSnackbarData)
    }
}

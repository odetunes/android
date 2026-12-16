package com.example.audioplay.ui.playlists

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.db.markRemoved
import com.example.audioplay.data.db.putSongs
import com.example.audioplay.data.db.song
import com.example.audioplay.data.db.testDatabase
import com.example.audioplay.ui.FileScreens
import com.example.audioplay.ui.TestApp
import com.example.audioplay.ui.TestFiles
import com.example.audioplay.ui.make
import com.example.audioplay.ui.navigation.PlaylistRoute
import com.example.audioplay.ui.navigation.Route
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import java.io.File

/** Export of a playlist to an M3U file and import of one, through Android's file screens. */
@RunWith(AndroidJUnit4::class)
class PlaylistFilesTest {

    @get:Rule val compose = createComposeRule()

    private val db = testDatabase().apply {
        putSongs(song("a", title = "Alpha"), song("b", title = "Beta"), song("c", title = "Gamma"))
    }
    private val app = TestApp(db)
    private val store = ViewModelStore()
    private val screens = FileScreens()
    private val told = mutableListOf<String>()
    private val opened = mutableListOf<Route>()
    private lateinit var vm: PlaylistsViewModel
    private lateinit var files: PlaylistFiles

    @Before fun setUp() {
        TestFiles.dir = File(app.context.cacheDir, "docs").apply { mkdirs() }
        Robolectric.setupContentProvider(TestFiles::class.java, TestFiles.AUTHORITY)
        vm = store.make { app.playlistsViewModel() }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides screens) {
                files = rememberPlaylistFiles(vm, onOpen = { opened += it }, tell = { told += it })
            }
        }
    }

    @After fun close() {
        store.clear()
        db.close()
    }

    private fun doc(name: String) = File(TestFiles.dir, name)

    private fun message(): String {
        compose.waitUntil(10_000) { told.isNotEmpty() }
        return told.single()
    }

    private fun path(key: String) = "/storage/emulated/0/Music/$key.mp3"

    private fun playlists() = runBlocking { app.playlists.playlists().first() }

    // Export

    @Test fun `export offers the playlist's name and writes its songs in order`() {
        val id = runBlocking { vm.createWithKeys("Road trip", listOf("c", "a")) }
        screens.answer = { TestFiles.uri("out.m3u8") }
        compose.runOnIdle { files.export(id, "Road trip") }
        assertEquals("Playlist exported.", message())
        assertEquals("Road trip.m3u8", screens.launched.single())
        val lines = doc("out.m3u8").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertEquals(listOf(path("c"), path("a")), lines)
    }

    @Test fun `export with nowhere chosen does nothing`() {
        val id = runBlocking { vm.create("P") }
        screens.answer = { null }
        compose.runOnIdle { files.export(id, "P") }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), told)
    }

    @Test fun `export to a file that can't be written says so`() {
        val id = runBlocking { vm.create("P") }
        screens.answer = { TestFiles.uri("no-such-folder/out.m3u8") }
        compose.runOnIdle { files.export(id, "P") }
        assertEquals("Couldn't save the playlist.", message())
    }

    @Test fun `an export overwrites what the file held`() {
        doc("out.m3u8").writeText("#EXTM3U\n" + "/old/song.mp3\n".repeat(50))
        val id = runBlocking { vm.createWithKeys("P", listOf("b")) }
        screens.answer = { TestFiles.uri("out.m3u8") }
        compose.runOnIdle { files.export(id, "P") }
        message()
        val lines = doc("out.m3u8").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertEquals(listOf(path("b")), lines)
    }

    // Import

    @Test fun `import makes a playlist named after the file, of its songs here, and opens it`() {
        doc("Road trip.m3u8").writeText("#EXTM3U\n${path("b")}\n${path("a")}\n")
        screens.answer = { TestFiles.uri("Road trip.m3u8") }
        compose.runOnIdle { files.import() }
        assertEquals("Imported all 2 songs.", message())
        val playlist = playlists().single().playlist
        assertEquals("Road trip", playlist.name)
        assertEquals(listOf<Route>(PlaylistRoute(playlist.id, "Road trip")), opened)
        assertEquals(listOf("b", "a"), runBlocking { vm.playlistSongs(playlist.id).first() }.map { it.song.key })
    }

    @Test fun `import says how many of its songs aren't here`() {
        doc("Mix.m3u").writeText("${path("a")}\n/storage/emulated/0/Music/gone.mp3\n${path("c")}\n")
        screens.answer = { TestFiles.uri("Mix.m3u") }
        compose.runOnIdle { files.import() }
        assertEquals("Imported 2 of 3 songs; the rest aren't on this phone.", message())
        assertEquals(1, opened.size)
    }

    @Test fun `a song whose file is gone isn't imported`() {
        db.markRemoved("a")
        doc("Mix.m3u").writeText("${path("a")}\n${path("b")}\n")
        screens.answer = { TestFiles.uri("Mix.m3u") }
        compose.runOnIdle { files.import() }
        assertEquals("Imported 1 of 2 songs; the rest aren't on this phone.", message())
    }

    @Test fun `import with none of its songs here makes no playlist`() {
        doc("Other.m3u").writeText("/somewhere/else.mp3\n")
        screens.answer = { TestFiles.uri("Other.m3u") }
        compose.runOnIdle { files.import() }
        assertEquals("None of this playlist's songs are on this phone.", message())
        assertEquals(emptyList<Any>(), playlists())
        assertEquals(emptyList<Route>(), opened)
    }

    @Test fun `a file that lists no songs isn't a playlist`() {
        doc("empty.m3u").writeText("#EXTM3U\n# nothing\n")
        screens.answer = { TestFiles.uri("empty.m3u") }
        compose.runOnIdle { files.import() }
        assertEquals("This file isn't a playlist.", message())
        assertEquals(emptyList<Any>(), playlists())
    }

    @Test fun `a file that can't be read says so`() {
        screens.answer = { TestFiles.uri("missing.m3u") }
        compose.runOnIdle { files.import() }
        assertEquals("Couldn't read this file.", message())
        assertEquals(emptyList<Any>(), playlists())
    }

    @Test fun `a file named only by its extension gets the imported name`() {
        doc(".m3u8").writeText("${path("c")}\n")
        screens.answer = { TestFiles.uri(".m3u8") }
        compose.runOnIdle { files.import() }
        message()
        assertEquals("Imported playlist", playlists().single().playlist.name)
    }

    @Test fun `an exported playlist imports back the same`() {
        val id = runBlocking { vm.createWithKeys("Loop", listOf("b", "c", "b")) }
        screens.answer = { TestFiles.uri("Loop.m3u8") }
        compose.runOnIdle { files.export(id, "Loop") }
        message()
        told.clear()
        compose.runOnIdle { files.import() }
        message()
        val copy = playlists().map { it.playlist }.single { it.id != id }
        assertEquals("Loop", copy.name)
        assertEquals(listOf("b", "c", "b"), runBlocking { vm.playlistSongs(copy.id).first() }.map { it.song.key })
    }

    @Test fun `import with nothing chosen does nothing`() {
        screens.answer = { null }
        compose.runOnIdle { files.import() }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), told)
        @Suppress("UNCHECKED_CAST")
        val types = (screens.launched.single() as Array<String>).toList()
        assertTrue(types.containsAll(listOf("audio/x-mpegurl", "text/plain", "application/octet-stream")))
    }
}

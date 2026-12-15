package com.example.audioplay.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.db.FolderRuleEntity
import com.example.audioplay.data.db.putSongs
import com.example.audioplay.data.db.song
import com.example.audioplay.data.db.testDatabase
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The library's database side: hiding, a song's file, and the list it shows (no audio permission here). */
@RunWith(AndroidJUnit4::class)
class SongRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val paths = StoragePaths("/storage/emulated/0")
    private val db = testDatabase()
    private val repo = SongRepository(context, db, paths, Folders(context, paths))

    @After fun close() = db.close()

    @Test fun `hidden songs are listed newest first, and leave the library`() = runTest {
        db.putSongs(song("a"), song("b"), song("c"))
        repo.hide(listOf("b"))
        Thread.sleep(2)
        repo.hide(listOf("a"))
        assertEquals(listOf("a", "b"), repo.hiddenSongs().first().map { it.key })
        assertEquals(listOf("c"), db.songs().observeVisible().first().map { it.key })
    }

    @Test fun `hiding again keeps the first time, unhiding brings songs back`() = runTest {
        db.putSongs(song("a"), song("b"))
        repo.hide(listOf("a"))
        Thread.sleep(2)
        repo.hide(listOf("b"))
        Thread.sleep(2)
        repo.hide(listOf("a", "b"))
        assertEquals(listOf("b", "a"), repo.hiddenSongs().first().map { it.key })
        repo.unhide(listOf("a", "b"))
        assertEquals(emptyList<Song>(), repo.hiddenSongs().first())
        assertEquals(listOf("a", "b"), db.songs().observeVisible().first().map { it.key })
    }

    @Test fun `hidden songs are shown as songs, with their folder`() = runTest {
        db.putSongs(song("a", title = "Ä", folder = null, path = "/storage/emulated/0/Old/a.mp3"))
        repo.hide(listOf("a"))
        val hidden = repo.hiddenSongs().first().single()
        assertEquals("Ä", hidden.title)
        assertEquals("/storage/emulated/0/Old/", hidden.folder)
    }

    @Test fun `a song's file is where people know it to be, with its part of an album file`() = runTest {
        db.putSongs(
            song("a"),
            song("b", path = "1a2b-3c4d/Music/b.flac", startMs = 60_000, cueTrack = 2),
            song("c", folder = null, path = "/storage/emulated/0/Old/c.mp3"),
        )
        assertEquals(SongFile("external_primary/Music/a.mp3", "Music/a.mp3", 1_000), repo.file("a"))
        assertEquals(SongFile("1a2b-3c4d/Music/b.flac", "1A2B-3C4D/Music/b.flac", 1_000, cueTrack = 2, startMs = 60_000), repo.file("b"))
        assertEquals("Old/c.mp3", repo.file("c")!!.location)
        assertNull(repo.file("nope"))
    }

    @Test fun `with no music found, the library is empty once scanned`() = runBlocking {
        assertEquals(emptyList<Song>(), withTimeout(10_000) { repo.library(emptyFlow()).first() })
    }

    @Test fun `the library lists the listed songs as they are now`() = runBlocking {
        // Songs from a picked folder that is no longer picked: shown until the scan finds them gone.
        db.putSongs(song("b", title = "beta", mediaStoreId = null, documentUri = "content://t/b"), song("a", title = "Alpha", mediaStoreId = null, documentUri = "content://t/a"), song("c", folder = "Podcasts/", mediaStoreId = null, documentUri = "content://t/c"))
        db.libraryFilters().upsert(FolderRuleEntity("Podcasts/", include = false, addedAtMs = 0))
        val first = withTimeout(10_000) { repo.library(emptyFlow()).first() }
        assertEquals(listOf("Alpha", "beta"), first.map { it.title })
    }

    @Test fun `without the audio permission, MediaStore's songs leave the library after the confirming scan`() = runBlocking {
        db.putSongs(song("a"), song("b"))
        val lists = withTimeout(15_000) { repo.library(emptyFlow()).take(2).toList() }
        assertEquals(listOf(listOf("a", "b"), emptyList()), lists.map { list -> list.map { it.key } })
        // Kept, marked gone: they come back with their playlists when the permission does.
        assertEquals(listOf("a", "b"), db.backup().keys().sorted())
    }
}

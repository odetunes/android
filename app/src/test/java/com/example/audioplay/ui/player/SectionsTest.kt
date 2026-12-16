package com.example.audioplay.ui.player

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.saveable.SaverScope
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.PartSaveResult
import com.example.audioplay.data.SongParts
import com.example.audioplay.data.db.SongSectionEntity
import com.example.audioplay.data.db.putSongs
import com.example.audioplay.data.db.song
import com.example.audioplay.data.db.testDatabase
import com.example.audioplay.data.toSong
import com.example.audioplay.ui.MainDispatcherRule
import com.example.audioplay.ui.make
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** A song's saved sections: kept, changed, deleted, and a part saved as a file. */
@RunWith(AndroidJUnit4::class)
class SectionsTest {

    @get:Rule val main = MainDispatcherRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = testDatabase().apply { putSongs(song("a"), song("b")) }
    private val store = ViewModelStore()
    private val vm by lazy { store.make { SectionsViewModel(db.sections(), SongParts(context, db.songs())) } }

    @After fun close() {
        store.clear()
        db.close()
    }

    @Test fun `a section added is kept for its song only`() = runTest {
        vm.add("a", "Chorus", 60_000, 75_500)
        val chorus = vm.sections("a").first { it.isNotEmpty() }.single()
        assertEquals(listOf("Chorus", 60_000L, 75_500L), listOf(chorus.name, chorus.startMs, chorus.endMs))
        assertEquals(emptyList<SongSectionEntity>(), vm.sections("b").first())
    }

    @Test fun `a song's sections come in song order, whatever order they were added in`() = runTest {
        vm.add("a", "Outro", 200_000, 220_000)
        vm.add("a", "Intro", 0, 15_000)
        vm.add("a", "Verse", 15_000, 45_000)
        assertEquals(listOf("Intro", "Verse", "Outro"), vm.sections("a").first { it.size == 3 }.map { it.name })
    }

    @Test fun `a section changed keeps its place in the list by its new start`() = runTest {
        vm.add("a", "One", 0, 10_000)
        vm.add("a", "Two", 20_000, 30_000)
        val one = vm.sections("a").first { it.size == 2 }.first()
        vm.update(one.id, "One later", 40_000, 50_000)
        assertEquals(listOf("Two", "One later"), vm.sections("a").first { it.last().name == "One later" }.map { it.name })
        assertEquals(one.id, vm.sections("a").first().last().id)
    }

    @Test fun `a section deleted is gone, others stay`() = runTest {
        vm.add("a", "One", 0, 10_000)
        vm.add("a", "Two", 20_000, 30_000)
        val (one, _) = vm.sections("a").first { it.size == 2 }
        vm.delete(one.id)
        assertEquals(listOf("Two"), vm.sections("a").first { it.size == 1 }.map { it.name })
    }

    @Test fun `saving a part of a song that isn't here fails, and says so once`() = runTest {
        val target = Uri.fromFile(File(context.cacheDir, "part.m4a"))
        vm.saveAsFile("gone", SongSectionEntity(songKey = "gone", name = "Solo", startMs = 0, endMs = 1_000, createdAtMs = 0), target)
        val saved = vm.saved.first()
        assertEquals("Solo", saved.name)
        assertEquals(PartSaveResult.FAILED, saved.result)
        // Nothing saving any more.
        assertNull(vm.saving.first { it == null })
    }

    @Test fun `a part's time reads to a tenth of a second`() {
        assertEquals("0:00.0", preciseTime(0))
        assertEquals("1:02.4", preciseTime(62_480))
        assertEquals("1:02.9", preciseTime(62_999))
        assertEquals("1:00:00.0", preciseTime(3_600_000))
        // Before the start reads as the start.
        assertEquals("0:00.0", preciseTime(-500))
    }

    @Test fun `the open sections sheet is kept through a rotation, with its song`() {
        val song = db.songs().let { kotlinx.coroutines.runBlocking { it.observeVisible().first() } }.first().toSong()
        for (request in listOf(SectionsRequest("a", "A"), SectionsRequest("a", "Ä title", song))) {
            val saved = with(SectionsRequest.Saver) { SaverScope { true }.save(request) }!!
            assertEquals(request, SectionsRequest.Saver.restore(saved))
        }
        assertNull(with(SectionsRequest.Saver) { SaverScope { true }.save(null) })
    }
}

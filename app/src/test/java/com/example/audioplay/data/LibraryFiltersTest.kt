package com.example.audioplay.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.db.FolderRuleEntity
import com.example.audioplay.data.db.putSongs
import com.example.audioplay.data.db.song
import com.example.audioplay.data.db.testDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryFiltersTest {

    private val db = testDatabase()
    private val filters = LibraryFilters(db)

    @After fun close() = db.close()

    private suspend fun rules() = filters.rules.first()

    @Test fun `no rules at first`() = runTest {
        assertEquals(emptyList<FolderRule>(), rules())
    }

    @Test fun `setting a rule adds or changes it, removing drops it`() = runTest {
        filters.setRule("Music/", include = true)
        filters.setRule("Podcasts/", include = false)
        assertEquals(listOf(FolderRule("Music/", true), FolderRule("Podcasts/", false)), rules())
        filters.setRule("Music/", include = false)
        assertEquals(listOf(FolderRule("Music/", false), FolderRule("Podcasts/", false)), rules())
        filters.removeRule("Music/")
        assertEquals(listOf(FolderRule("Podcasts/", false)), rules())
    }

    @Test fun `include-only makes those the only include rules, skipped folders stay skipped`() = runTest {
        filters.setRule("A/", include = true)
        filters.setRule("B/", include = false)
        filters.includeOnly(listOf("C/", "D/"))
        assertEquals(listOf(FolderRule("B/", false), FolderRule("C/", true), FolderRule("D/", true)), rules())
        filters.includeOnly(emptyList())
        assertEquals(listOf(FolderRule("B/", false)), rules())
    }

    @Test fun `exclude skips each folder, turning an include rule around`() = runTest {
        filters.setRule("A/", include = true)
        filters.exclude(listOf("A/", "B/"))
        assertEquals(listOf(FolderRule("A/", false), FolderRule("B/", false)), rules())
    }

    @Test fun `a snapshot restores the rules as they were, times included`() = runTest {
        filters.setRule("A/", include = true)
        filters.setRule("B/", include = false)
        val snapshot = filters.snapshot()
        filters.includeOnly(listOf("C/"))
        filters.exclude(listOf("A/"))
        filters.restore(snapshot)
        assertEquals(snapshot.sortedBy { it.folder }, db.libraryFilters().rules().sortedBy { it.folder })
        filters.restore(emptyList())
        assertEquals(emptyList<FolderRule>(), rules())
    }

    @Test fun `new rules carry the time they were made`() = runTest {
        val before = System.currentTimeMillis()
        filters.setRule("A/", include = true)
        val at = db.libraryFilters().rules().single().addedAtMs
        assertTrue(at >= before && at <= System.currentTimeMillis())
    }

    @Test fun `the length limit is none until set`() = runTest {
        assertEquals(LengthLimit(), filters.lengthLimit.first())
        filters.setLengthLimit(LengthLimit(30_000, 600_000))
        assertEquals(LengthLimit(30_000, 600_000), filters.lengthLimit.first())
        filters.setLengthLimit(LengthLimit())
        assertEquals(LengthLimit(0, 0), filters.lengthLimit.first())
    }

    @Test fun `the length limit emits only when it changes`() = runBlocking {
        val seen = Channel<LengthLimit>(Channel.UNLIMITED)
        val job = launch(Dispatchers.Default) { filters.lengthLimit.collect { seen.send(it) } }
        assertEquals(LengthLimit(), withTimeout(5_000) { seen.receive() })
        filters.setLengthLimit(LengthLimit()) // a row now, same values
        db.libraryFilters().upsert(FolderRuleEntity("X/", true, 0)) // another table
        filters.setLengthLimit(LengthLimit(1_000, 0))
        assertEquals(LengthLimit(1_000, 0), withTimeout(5_000) { seen.receive() })
        job.cancel()
    }

    @Test fun `the folder tree holds every present song's folder, rules or not`() = runTest {
        db.putSongs(
            song("a", folder = "Music/Live/"),
            song("b", folder = "Music/"),
            song("c", folder = null, path = "/storage/emulated/0/Old/c.mp3"),
            song("d", folder = "Gone/", removedAtMs = 1),
        )
        filters.setRule("Music/", include = false)
        val tree = filters.folderTree.first()
        assertEquals(2, tree["Music/"]?.songCount)
        assertEquals(1, tree["Music/Live/"]?.songCount)
        assertEquals(1, tree["/storage/emulated/0/Old/"]?.songCount)
        assertEquals(null, tree["Gone/"])
    }
}

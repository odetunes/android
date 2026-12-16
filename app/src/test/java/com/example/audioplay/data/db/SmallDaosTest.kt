package com.example.audioplay.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Equalizer presets, song sections, folder rules and the file caches. */
@RunWith(AndroidJUnit4::class)
class SmallDaosTest {

    private val db = testDatabase().apply { putSongs(song("a"), song("b")) }

    @After fun close() = db.close()

    // Equalizer presets

    private fun preset(name: String) = EqPresetEntity(name = name, preampDb = -2f, gainsDb = "1,2,3", createdAtMs = 0)

    @Test fun `presets are listed by name ignoring case`() = runTest {
        val dao = db.eqPresets()
        for (name in listOf("rock", "Bass", "Vocal", "acoustic")) dao.insert(preset(name))
        assertEquals(listOf("acoustic", "Bass", "rock", "Vocal"), dao.observeAll().first().map { it.name })
    }

    @Test fun `a preset is saved whole, renamed and deleted by its id`() = runTest {
        val dao = db.eqPresets()
        val id = dao.insert(preset("Mine"))
        val other = dao.insert(preset("Other"))
        assertEquals(listOf(EqPresetEntity(id, "Mine", -2f, "1,2,3", 0)), dao.observeAll().first().take(1))
        dao.rename(id, "Yours")
        assertEquals(listOf("Other", "Yours"), dao.observeAll().first().map { it.name })
        dao.delete(id)
        assertEquals(listOf(other), dao.observeAll().first().map { it.id })
        dao.delete(id) // already gone: nothing happens
        assertEquals(1, dao.observeAll().first().size)
    }

    @Test fun `two presets may share a name`() = runTest {
        val dao = db.eqPresets()
        dao.insert(preset("Same"))
        dao.insert(preset("Same"))
        assertEquals(2, dao.observeAll().first().size)
    }

    // Sections

    private fun section(key: String, start: Long, end: Long, name: String = "S", id: Long = 0) =
        SongSectionEntity(id = id, songKey = key, name = name, startMs = start, endMs = end, createdAtMs = 0)

    @Test fun `a song's sections come in song order, by start then end`() = runTest {
        val dao = db.sections()
        dao.insert(section("a", 5_000, 9_000, "late"))
        dao.insert(section("a", 1_000, 4_000, "long"))
        dao.insert(section("a", 1_000, 2_000, "short"))
        dao.insert(section("b", 0, 1_000, "other song"))
        assertEquals(listOf("short", "long", "late"), dao.observe("a").first().map { it.name })
        assertEquals(emptyList<SongSectionEntity>(), dao.observe("nope").first())
    }

    @Test fun `sections at the same place keep the order they were saved in`() = runTest {
        val dao = db.sections()
        dao.insert(section("a", 0, 1_000, "first"))
        dao.insert(section("a", 0, 1_000, "second"))
        assertEquals(listOf("first", "second"), dao.observe("a").first().map { it.name })
    }

    @Test fun `a section is changed, deleted, and put back with its id`() = runTest {
        val dao = db.sections()
        val id = dao.insert(section("a", 0, 1_000, "Intro"))
        dao.update(id, "Chorus", 2_000, 3_000)
        val changed = dao.observe("a").first().single()
        assertEquals(section("a", 2_000, 3_000, "Chorus", id), changed)
        dao.delete(id)
        assertEquals(emptyList<SongSectionEntity>(), dao.observe("a").first())
        assertEquals(id, dao.insert(changed))
        assertEquals(listOf(changed), dao.observe("a").first())
    }

    // Folder rules and options

    @Test fun `rules are listed by folder, one per folder`() = runTest {
        val dao = db.libraryFilters()
        dao.upsert(FolderRuleEntity("Podcasts/", include = false, addedAtMs = 1))
        dao.upsert(FolderRuleEntity("Music/", include = true, addedAtMs = 2))
        dao.upsert(FolderRuleEntity("Music/", include = false, addedAtMs = 3))
        assertEquals(
            listOf(FolderRuleEntity("Music/", false, 3), FolderRuleEntity("Podcasts/", false, 1)),
            dao.observeRules().first(),
        )
        dao.delete("Music/")
        dao.delete("Nowhere/")
        assertEquals(listOf("Podcasts/"), dao.rules().map { it.folder })
    }

    @Test fun `replacing all rules swaps the whole set`() = runTest {
        val dao = db.libraryFilters()
        dao.upsert(FolderRuleEntity("A/", include = true, addedAtMs = 1))
        dao.replaceAll(listOf(FolderRuleEntity("B/", false, 2), FolderRuleEntity("C/", true, 3)))
        assertEquals(listOf("B/", "C/"), dao.observeRules().first().map { it.folder })
        dao.replaceAll(emptyList())
        assertEquals(emptyList<FolderRuleEntity>(), dao.rules())
    }

    @Test fun `include-only drops the other include rules and keeps the exclude rules`() = runTest {
        val dao = db.libraryFilters()
        dao.upsertAll(listOf(FolderRuleEntity("A/", true, 1), FolderRuleEntity("B/", false, 1), FolderRuleEntity("C/", true, 1)))
        dao.includeOnly(listOf(FolderRuleEntity("C/", true, 5), FolderRuleEntity("D/", true, 5)))
        assertEquals(listOf("B/" to false, "C/" to true, "D/" to true), dao.observeRules().first().map { it.folder to it.include })
    }

    @Test fun `including an excluded folder turns its rule around`() = runTest {
        val dao = db.libraryFilters()
        dao.upsert(FolderRuleEntity("B/", false, 1))
        dao.includeOnly(listOf(FolderRuleEntity("B/", true, 2)))
        assertEquals(listOf(FolderRuleEntity("B/", true, 2)), dao.rules())
    }

    @Test fun `song folders are every present song's, listed or not`() = runTest {
        db.putSongs(song("c", folder = null, path = "/storage/emulated/0/Old/c.mp3"), song("d", folder = "Gone/", removedAtMs = 1))
        db.hidden().hide(listOf(HiddenSongEntity("a", 0)))
        db.libraryFilters().upsert(FolderRuleEntity("Music/", false, 0))
        assertEquals(
            listOf(SongFolderColumns(null, "/storage/emulated/0/Old/c.mp3"), SongFolderColumns("Music/", "external_primary/Music/a.mp3"), SongFolderColumns("Music/", "external_primary/Music/b.mp3")),
            db.libraryFilters().observeSongFolders().first().sortedBy { it.path },
        )
    }

    @Test fun `the length limit is null until set, then what was set`() = runTest {
        val dao = db.libraryFilters()
        assertNull(dao.observeLengthLimit().first())
        dao.setOptions(LibraryOptionsEntity(minDurationMs = 30_000, maxDurationMs = 600_000))
        assertEquals(com.example.audioplay.data.LengthLimit(30_000, 600_000), dao.observeLengthLimit().first())
        dao.setOptions(LibraryOptionsEntity(minDurationMs = 0))
        assertEquals(com.example.audioplay.data.LengthLimit(0, 0), dao.observeLengthLimit().first())
    }

    // File caches: kept by file name and size (and last change for tags and cues), not by path.

    @Test fun `file details are one row per name and size, replaced on writing again`() = runTest {
        val dao = db.fileDetails()
        dao.upsert(FileDetailsEntity("a.mp3", 100, 0, null))
        dao.upsert(listOf(FileDetailsEntity("a.mp3", 100, 5_000, 320_000), FileDetailsEntity("a.mp3", 200, 6_000, null), FileDetailsEntity("b.mp3", 100, 7_000, 128_000)))
        assertEquals(
            listOf(FileDetailsEntity("a.mp3", 100, 5_000, 320_000), FileDetailsEntity("a.mp3", 200, 6_000, null), FileDetailsEntity("b.mp3", 100, 7_000, 128_000)),
            dao.all().sortedBy { it.fileName + it.sizeBytes },
        )
        dao.delete(listOf(FileDetailsEntity("a.mp3", 200, 0, null), FileDetailsEntity("nope", 1, 0, null)))
        assertEquals(listOf("a.mp3" to 100L, "b.mp3" to 100L), dao.all().map { it.fileName to it.sizeBytes }.sortedBy { it.first })
    }

    @Test fun `file tags are kept per name, size and change time`() = runTest {
        val dao = db.fileTags()
        dao.upsert(FileTagsEntity("a.flac", 1, 10, "Old", null, null, null, null))
        dao.upsert(FileTagsEntity("a.flac", 1, 10, "New", "Ä", "Alb", 2001, 1003))
        dao.upsert(FileTagsEntity("a.flac", 1, 11, null, null, null, null, null)) // tagged anew: read again
        assertEquals(
            listOf(FileTagsEntity("a.flac", 1, 10, "New", "Ä", "Alb", 2001, 1003), FileTagsEntity("a.flac", 1, 11, null, null, null, null, null)),
            dao.all().sortedBy { it.modifiedSec },
        )
        dao.delete(listOf(FileTagsEntity("a.flac", 1, 10, null, null, null, null, null)))
        assertEquals(listOf(11L), dao.all().map { it.modifiedSec })
    }

    @Test fun `file cue sheets are kept per name, size and change time, none marked by null`() = runTest {
        val dao = db.fileCues()
        dao.upsert(FileCueEntity("a.flac", 1, 10, null))
        dao.upsert(FileCueEntity("a.flac", 1, 10, "FILE \"a.flac\" WAVE"))
        dao.upsert(FileCueEntity("b.flac", 1, 10, null))
        assertEquals(listOf("FILE \"a.flac\" WAVE", null), dao.all().sortedBy { it.fileName }.map { it.sheet })
        dao.delete(listOf(FileCueEntity("b.flac", 1, 10, "whatever")))
        assertEquals(listOf("a.flac"), dao.all().map { it.fileName })
    }
}

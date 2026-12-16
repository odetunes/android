package com.example.audioplay.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** What a backup reads, and how a restore writes. */
@RunWith(AndroidJUnit4::class)
class BackupDaoTest {

    private val db = testDatabase().apply { putSongs(song("a"), song("b"), song("c", removedAtMs = 1), song("d"), song("e"), song("f")) }
    private val dao = db.backup()

    @After fun close() = db.close()

    @Test fun `keys are every song the phone knows, files gone or not`() = runTest {
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), dao.keys().sorted())
    }

    @Test fun `referenced songs are the ones something the user made points at`() = runTest {
        assertEquals(emptyList<SongEntity>(), dao.referencedSongs())
        db.playlists().create(PlaylistEntity(name = "P", createdAtMs = 0), listOf("a", "a"))
        db.favorites().toggle("b", 0)
        db.hidden().hide(listOf(HiddenSongEntity("c", 0)))
        db.history().recordPlay("d", 0)
        db.sections().insert(SongSectionEntity(songKey = "e", name = "S", startMs = 0, endMs = 1, createdAtMs = 0))
        // f: nothing points at it. c's file is gone: still backed up.
        assertEquals(listOf("a", "b", "c", "d", "e"), dao.referencedSongs().map { it.key }.sorted())
    }

    @Test fun `every list is read in a fixed order`() = runTest {
        val p = db.playlists().create(PlaylistEntity(name = "Z", createdAtMs = 0), listOf("b", "a"))
        val q = db.playlists().create(PlaylistEntity(name = "A", createdAtMs = 0), listOf("c"))
        db.playlists().move(p, db.playlists().entryPositions(p)[1].id, null)
        assertEquals(listOf("Z", "A"), dao.playlists().map { it.name }) // by id, the order they were made
        assertEquals(listOf(p to "a", p to "b", q to "c"), dao.entries().map { it.playlistId to it.songKey })
        db.favorites().toggle("b", 20)
        db.favorites().toggle("a", 10)
        assertEquals(listOf("a", "b"), dao.favorites().map { it.songKey })
        db.hidden().hide(listOf(HiddenSongEntity("b", 2), HiddenSongEntity("a", 1)))
        assertEquals(listOf("a", "b"), dao.hidden().map { it.songKey })
        db.history().recordPlay("b", 9)
        db.history().recordPlay("a", 3)
        assertEquals(listOf("a", "b"), dao.plays().map { it.songKey })
        db.eqPresets().insert(EqPresetEntity(name = "Z", preampDb = 0f, gainsDb = "", createdAtMs = 0))
        db.eqPresets().insert(EqPresetEntity(name = "A", preampDb = 0f, gainsDb = "", createdAtMs = 0))
        assertEquals(listOf("Z", "A"), dao.eqPresets().map { it.name })
        db.sections().insert(SongSectionEntity(songKey = "a", name = "late", startMs = 9, endMs = 10, createdAtMs = 0))
        db.sections().insert(SongSectionEntity(songKey = "a", name = "early", startMs = 1, endMs = 2, createdAtMs = 0))
        assertEquals(listOf("late", "early"), dao.sections().map { it.name })
    }

    @Test fun `options are null until set`() = runTest {
        assertNull(dao.options())
        db.libraryFilters().setOptions(LibraryOptionsEntity(minDurationMs = 5, maxDurationMs = 6))
        assertEquals(LibraryOptionsEntity(0, 5, 6), dao.options())
    }

    @Test fun `restoring favourites and hidden songs keeps what the phone has`() = runTest {
        db.favorites().toggle("a", 1)
        db.hidden().hide(listOf(HiddenSongEntity("b", 2)))
        dao.insertFavorites(listOf(FavoriteEntity("a", 99), FavoriteEntity("d", 5)))
        dao.insertHidden(listOf(HiddenSongEntity("b", 99), HiddenSongEntity("e", 6)))
        assertEquals(listOf(FavoriteEntity("a", 1), FavoriteEntity("d", 5)), dao.favorites())
        assertEquals(listOf(HiddenSongEntity("b", 2), HiddenSongEntity("e", 6)), dao.hidden())
    }

    @Test fun `restoring folder rules takes the backup's`() = runTest {
        db.libraryFilters().upsert(FolderRuleEntity("A/", true, 1))
        dao.upsertFolderRules(listOf(FolderRuleEntity("A/", false, 5), FolderRuleEntity("B/", true, 6)))
        assertEquals(listOf(FolderRuleEntity("A/", false, 5), FolderRuleEntity("B/", true, 6)), db.libraryFilters().rules().sortedBy { it.folder })
    }

    @Test fun `restored presets and sections get new ids`() = runTest {
        db.eqPresets().insert(EqPresetEntity(name = "Mine", preampDb = 0f, gainsDb = "", createdAtMs = 0))
        dao.insertEqPresets(listOf(EqPresetEntity(name = "Restored", preampDb = 1f, gainsDb = "1", createdAtMs = 2)))
        assertEquals(listOf(1L to "Mine", 2L to "Restored"), dao.eqPresets().map { it.id to it.name })
        dao.insertSections(listOf(SongSectionEntity(songKey = "a", name = "S", startMs = 0, endMs = 1, createdAtMs = 0)))
        assertEquals(1, dao.sections().size)
    }
}

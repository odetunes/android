package com.example.audioplay.data.db

import android.content.Context
import android.database.Cursor
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every schema upgrade (AutoMigrations and the ones by hand in Migrations.kt),
 * run on databases built from the exported schemas: each result must match
 * the next version's schema exactly, and every row a user had must still be
 * there, with what the new columns give existing rows.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test
    fun playsAreCountedPerSongFromHistory() {
        helper.createDatabase(DB, 9).use { db ->
            for (key in listOf("a", "b", "c")) {
                db.execSQL(
                    "INSERT INTO songs (key, mediaStoreId, path, title, albumId, durationMs, sizeBytes, dateAddedSec) " +
                        "VALUES ('$key', 1, 'v/$key.mp3', '$key', 0, 0, 0, 0)",
                )
            }
            for ((key, at) in listOf("a" to 10L, "a" to 30L, "a" to 20L, "b" to 5L)) {
                db.execSQL("INSERT INTO play_history (songKey, playedAtMs) VALUES ('$key', $at)")
            }
        }

        // Also checks the result matches version 10's schema exactly.
        helper.runMigrationsAndValidate(DB, 10, true, *MIGRATIONS).use { db ->
            val rows = db.query("SELECT songKey, plays, lastPlayedAtMs FROM song_plays ORDER BY songKey").use { c ->
                buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getInt(1), c.getLong(2))) }
            }
            // c never played: no row.
            assertEquals(listOf(Triple("a", 3, 30L), Triple("b", 1, 5L)), rows)
            val oldTable = db.query("SELECT name FROM sqlite_master WHERE name = 'play_history'").use { it.count }
            assertEquals(0, oldTable)
        }
    }

    // One test per upgrade: rows written at the old version, all there after it.

    @Test fun `1 to 2 adds year and track, null for existing songs`() = step(1) { db ->
        assertEquals(listOf(listOf(null, null)), db.rows("SELECT year, track FROM songs WHERE key = 'a'"))
    }

    @Test fun `2 to 3 adds hidden songs, empty`() = step(2) { db ->
        assertEquals(0, db.count("hidden_songs"))
    }

    @Test fun `3 to 4 adds equalizer presets, empty`() = step(3) { db ->
        assertEquals(0, db.count("eq_presets"))
    }

    @Test fun `4 to 5 adds folder rules and library options, empty`() = step(4) { db ->
        assertEquals(0, db.count("folder_rules"))
        assertEquals(0, db.count("library_options"))
    }

    @Test fun `5 to 6 adds the list behind the queue, and no queue for the saved state`() = step(5) { db ->
        assertEquals(0, db.count("queue_list"))
        assertEquals(listOf(listOf(null)), db.rows("SELECT queueAnchor FROM playback_state"))
    }

    @Test fun `6 to 7 adds speed, normal for the saved state`() = step(6) { db ->
        assertEquals(listOf(listOf(1.0)), db.rows("SELECT speed FROM playback_state"))
    }

    @Test fun `7 to 8 adds a maximum length, off`() = step(7) { db ->
        assertEquals(listOf(listOf(0L)), db.rows("SELECT maxDurationMs FROM library_options"))
    }

    @Test fun `8 to 9 adds where the list was started from, unknown`() = step(8) { db ->
        assertEquals(listOf(listOf(null)), db.rows("SELECT source FROM playback_state"))
    }

    @Test fun `9 to 10 counts each song's plays from history, keeping everything else`() = step(9) { db ->
        assertEquals(listOf(listOf("a", 2L, 20L), listOf("b", 1L, 5L)), db.rows("SELECT songKey, plays, lastPlayedAtMs FROM song_plays"))
    }

    @Test fun `9 to 10 with no history makes no play counts`() {
        helper.createDatabase(DB, 9).use { seed(it, 9, history = false) }
        helper.runMigrationsAndValidate(DB, 10, true, *MIGRATIONS).use { db ->
            assertEquals(0, db.count("song_plays"))
        }
    }

    @Test fun `10 to 11 adds bitrate, null for existing songs`() = step(10) { db ->
        assertEquals(listOf(listOf(null)), db.rows("SELECT bitrate FROM songs WHERE key = 'a'"))
    }

    @Test fun `11 to 12 adds playlist covers, the automatic one for existing playlists`() = step(11) { db ->
        assertEquals(listOf(listOf(null)), db.rows("SELECT cover FROM playlists"))
    }

    @Test fun `12 to 13 adds pitch, as recorded for the saved state`() = step(12) { db ->
        assertEquals(listOf(listOf(1.0)), db.rows("SELECT pitch FROM playback_state"))
    }

    @Test fun `13 to 14 adds sections and an A-B repeat, none for the saved state`() = step(13) { db ->
        assertEquals(0, db.count("song_sections"))
        assertEquals(listOf(listOf(null, null)), db.rows("SELECT loopStartMs, loopEndMs FROM playback_state"))
    }

    @Test fun `14 to 15 adds file details, empty`() = step(14) { db ->
        assertEquals(0, db.count("file_details"))
    }

    @Test fun `15 to 16 rebuilds songs with an optional MediaStore id and a folder address`() = step(15) { db ->
        assertEquals(listOf(listOf(1L, null)), db.rows("SELECT mediaStoreId, documentUri FROM songs WHERE key = 'a'"))
        // A song from a picked folder now fits.
        db.execSQL(
            "INSERT INTO songs (key, mediaStoreId, path, title, albumId, durationMs, sizeBytes, dateAddedSec, documentUri) " +
                "VALUES ('z', NULL, 'v/z.ape', 'z', 0, 0, 0, 0, 'content://tree/z')",
        )
    }

    @Test fun `16 to 17 adds file tags, empty`() = step(16) { db ->
        assertEquals(0, db.count("file_tags"))
    }

    @Test fun `17 to 18 makes existing songs whole files, and adds file cue sheets, empty`() = step(17) { db ->
        assertEquals(listOf(listOf(null, 0L, null, null)), db.rows("SELECT cueTrack, startMs, endMs, cueUri FROM songs WHERE key = 'a'"))
        assertEquals(0, db.count("file_cues"))
    }

    @Test fun `18 to 19 empties file details only, so bitrates are read again`() = step(18, emptied = setOf("file_details")) { db ->
        assertEquals(0, db.count("file_details"))
        assertEquals(1, db.count("file_tags"))
        assertEquals(1, db.count("file_cues"))
    }

    @Test fun `19 to 20 empties file details only, so lengths and bitrates are read again exactly`() = step(19, emptied = setOf("file_details")) { db ->
        assertEquals(0, db.count("file_details"))
        assertEquals(1, db.count("file_tags"))
        assertEquals(1, db.count("file_cues"))
    }

    @Test fun `20 to 21 adds the file's exact length, unknown for existing songs`() = step(20) { db ->
        assertEquals(listOf(listOf(null)), db.rows("SELECT DISTINCT fileDurationMs FROM songs"))
    }

    @Test fun `21 to 22 adds genres, filled by the next scan, and empties file tags so they're read again`() = step(21, emptied = setOf("file_tags")) { db ->
        assertEquals(listOf(listOf(null)), db.rows("SELECT DISTINCT genre FROM songs"))
        assertEquals(0, db.count("file_tags"))
        assertEquals(1, db.count("file_cues"))
    }

    @Test fun `a version 1 database upgrades all the way, and the app opens and reads it`() = runTest {
        helper.createDatabase(DB, 1).use { seed(it, 1) }
        helper.runMigrationsAndValidate(DB, VERSION, true, *MIGRATIONS).use { db ->
            assertEquals(listOf(listOf("a", 2L, 20L), listOf("b", 1L, 5L)), db.rows("SELECT songKey, plays, lastPlayedAtMs FROM song_plays"))
            assertEquals(
                listOf(listOf(0L, 1L, 1234L, 1L, 2L, null, 1.0, 1.0, null, null, null)),
                db.rows("SELECT id, currentIndex, positionMs, shuffle, repeatMode, queueAnchor, speed, pitch, source, loopStartMs, loopEndMs FROM playback_state"),
            )
        }
        // Room checks the schema against the app's entities on opening.
        val app = Room.databaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java, DB)
            .addMigrations(*MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(listOf("a"), app.songs().observeVisible().first().map { it.key })
            // b's file is gone: left out of the list, its entry kept.
            assertEquals(listOf("a"), app.playlists().songs(1).map { it.song.key })
            assertEquals(2, app.playlists().entryPositions(1).size)
            assertEquals(listOf("a"), app.favorites().observeKeys().first())
            assertEquals(listOf("a"), app.history().observeTop(10).first().map { it.key })
            val saved = app.queue().loadSaved()!!
            assertEquals(listOf("a"), saved.queue.map { it.song.key })
            assertEquals(1234L, saved.state.positionMs)
        } finally {
            app.close()
        }
    }

    /**
     * Seeds a version [from] database, upgrades it to the next version
     * (checked against that version's schema), checks every row of every
     * table it had is still there with the same values (but [emptied]
     * tables), then runs [check].
     */
    private fun step(from: Int, emptied: Set<String> = emptySet(), check: (SupportSQLiteDatabase) -> Unit) {
        val before = helper.createDatabase(DB, from).use { db ->
            seed(db, from)
            db.tables().associateWith { table -> db.columns(table).let { it to db.rows("SELECT $it FROM `$table`") } }
        }
        helper.runMigrationsAndValidate(DB, from + 1, true, *MIGRATIONS).use { db ->
            val tables = db.tables()
            for ((table, old) in before) {
                if (table == "play_history" && from == 9) continue // turned into song_plays: checked in that test
                if (table in emptied) continue
                assertTrue("$table is gone", table in tables)
                val (columns, rows) = old
                assertTrue("$table had rows", rows.isNotEmpty())
                assertEquals("$table's rows", rows, db.rows("SELECT $columns FROM `$table`"))
            }
            check(db)
        }
    }

    /** Representative rows in every table a version [v] database has, written with that version's columns. */
    private fun seed(db: SupportSQLiteDatabase, v: Int, history: Boolean = true) {
        fun song(key: String, removedAtMs: Long?) {
            val cols = mutableMapOf<String, Any?>(
                "key" to key, "mediaStoreId" to 1L, "path" to "external_primary/Music/$key.mp3", "title" to "Song $key",
                "artist" to "Artist", "album" to "Album", "albumId" to 3L, "durationMs" to 200_000L, "sizeBytes" to 4_000_000L,
                "dateAddedSec" to 1_700_000_000L, "folder" to "Music/", "removedAtMs" to removedAtMs,
            )
            if (v >= 2) cols += mapOf("year" to 2001L, "track" to 1003L)
            if (v >= 11) cols["bitrate"] = 320_000L
            if (v >= 21) cols["fileDurationMs"] = 200_250L
            db.insert("songs", cols)
        }
        song("a", removedAtMs = null)
        song("b", removedAtMs = 99) // file gone: kept all the same
        db.insert("playlists", mapOf("id" to 1L, "name" to "Road", "createdAtMs" to 5L) + if (v >= 12) mapOf("cover" to "c.jpg") else emptyMap())
        db.insert("playlist_entries", mapOf("id" to 1L, "playlistId" to 1L, "songKey" to "a", "position" to "a0"))
        db.insert("playlist_entries", mapOf("id" to 2L, "playlistId" to 1L, "songKey" to "b", "position" to "a1"))
        db.insert("favorites", mapOf("songKey" to "a", "addedAtMs" to 7L))
        if (v <= 9) {
            if (history) {
                for ((key, at) in listOf("a" to 10L, "a" to 20L, "b" to 5L)) db.insert("play_history", mapOf("songKey" to key, "playedAtMs" to at))
            }
        } else {
            db.insert("song_plays", mapOf("songKey" to "a", "plays" to 2L, "lastPlayedAtMs" to 20L))
            db.insert("song_plays", mapOf("songKey" to "b", "plays" to 1L, "lastPlayedAtMs" to 5L))
        }
        db.insert("queue", mapOf("idx" to 0L, "songKey" to "a"))
        db.insert("queue", mapOf("idx" to 1L, "songKey" to "b"))
        val state = mutableMapOf<String, Any?>("id" to 0L, "currentIndex" to 1L, "positionMs" to 1234L, "shuffle" to 1L, "repeatMode" to 2L)
        if (v >= 6) state["queueAnchor"] = 0L
        if (v >= 7) state["speed"] = 1.5
        if (v >= 9) state["source"] = "tab:songs"
        if (v >= 13) state["pitch"] = 0.5
        if (v >= 14) state += mapOf("loopStartMs" to 100L, "loopEndMs" to 200L)
        db.insert("playback_state", state)
        if (v >= 3) db.insert("hidden_songs", mapOf("songKey" to "b", "hiddenAtMs" to 8L))
        if (v >= 4) db.insert("eq_presets", mapOf("id" to 1L, "name" to "Bass", "preampDb" to -1.5, "gainsDb" to "3,2,0", "createdAtMs" to 9L))
        if (v >= 5) {
            db.insert("folder_rules", mapOf("folder" to "Music/", "include" to 1L, "addedAtMs" to 11L))
            db.insert("folder_rules", mapOf("folder" to "Music/Ringtones/", "include" to 0L, "addedAtMs" to 12L))
            db.insert("library_options", mapOf("id" to 0L, "minDurationMs" to 30_000L) + if (v >= 8) mapOf("maxDurationMs" to 600_000L) else emptyMap())
        }
        if (v >= 6) db.insert("queue_list", mapOf("idx" to 0L, "songKey" to "b"))
        if (v >= 14) db.insert("song_sections", mapOf("id" to 1L, "songKey" to "a", "name" to "Solo", "startMs" to 1_000L, "endMs" to 2_000L, "createdAtMs" to 13L))
        if (v >= 15) db.insert("file_details", mapOf("fileName" to "a.mp3", "sizeBytes" to 4_000_000L, "durationMs" to 200_000L, "bitrate" to 160_000L))
        if (v >= 16) {
            // A song from a picked folder; from 18 one track of an album file.
            db.insert(
                "songs",
                mapOf(
                    "key" to "f", "mediaStoreId" to null, "path" to "external_primary/Music/f.ape", "title" to "f", "albumId" to 0L,
                    "durationMs" to 0L, "sizeBytes" to 1L, "dateAddedSec" to 0L, "documentUri" to "content://tree/f",
                ) + if (v >= 18) mapOf("cueTrack" to 2L, "startMs" to 60_000L, "endMs" to 120_000L, "cueUri" to "content://tree/f.cue") else emptyMap(),
            )
        }
        if (v >= 17) {
            db.insert(
                "file_tags",
                mapOf("fileName" to "f.ape", "sizeBytes" to 1L, "modifiedSec" to 3L, "title" to "T", "artist" to "Ä", "album" to null, "year" to 1999L, "track" to 1L),
            )
        }
        if (v >= 18) db.insert("file_cues", mapOf("fileName" to "f.ape", "sizeBytes" to 1L, "modifiedSec" to 3L, "sheet" to "FILE \"f.ape\" WAVE"))
    }

    private fun SupportSQLiteDatabase.insert(table: String, values: Map<String, Any?>) =
        execSQL(
            "INSERT INTO `$table` (${values.keys.joinToString { "`$it`" }}) VALUES (${values.keys.joinToString { "?" }})",
            values.values.toTypedArray(),
        )

    /** The app's tables (not SQLite's, Room's or Android's own). */
    private fun SupportSQLiteDatabase.tables(): Set<String> =
        rows("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'room_%' AND name != 'android_metadata'")
            .mapTo(HashSet()) { it[0] as String }

    /** [table]'s columns, as a SELECT list. */
    private fun SupportSQLiteDatabase.columns(table: String): String =
        query("PRAGMA table_info(`$table`)").use { c -> buildList { while (c.moveToNext()) add("`${c.getString(1)}`") } }.joinToString()

    private fun SupportSQLiteDatabase.count(table: String) = (rows("SELECT COUNT(*) FROM `$table`")[0][0] as Long).toInt()

    /** Every row of [sql] as its values, sorted: row order isn't part of a table. */
    private fun SupportSQLiteDatabase.rows(sql: String): List<List<Any?>> =
        query(sql).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        (0 until c.columnCount).map { i ->
                            when (c.getType(i)) {
                                Cursor.FIELD_TYPE_NULL -> null
                                Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                                Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                                else -> c.getString(i)
                            }
                        },
                    )
                }
            }.sortedBy { it.toString() }
        }

    private companion object {
        const val DB = "migration-test"
        const val VERSION = 22
    }
}

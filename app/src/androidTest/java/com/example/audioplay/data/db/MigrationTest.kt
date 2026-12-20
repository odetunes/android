package com.example.audioplay.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Migrations by hand (Migrations.kt), run on databases built from the exported schemas. */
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

    @Test
    fun genreColumnsAreAddedAndFolderTagsReadAgain() {
        helper.createDatabase(DB, 21).use { db ->
            db.execSQL(
                "INSERT INTO songs (key, mediaStoreId, path, title, albumId, durationMs, sizeBytes, dateAddedSec, startMs) " +
                    "VALUES ('a', 1, 'v/a.mp3', 'a', 0, 0, 0, 0, 0)",
            )
            db.execSQL("INSERT INTO file_tags (fileName, sizeBytes, modifiedSec, title) VALUES ('a.ape', 10, 5, 'A')")
        }

        // Also checks the result matches version 22's schema exactly.
        helper.runMigrationsAndValidate(DB, 22, true, *MIGRATIONS).use { db ->
            val genre = db.query("SELECT key, genre FROM songs").use { c -> c.moveToFirst(); c.getString(0) to c.getString(1) }
            // The song is kept; its genre comes with the next scan.
            assertEquals("a" to null, genre)
            assertEquals(0, db.query("SELECT * FROM file_tags").use { it.count })
        }
    }

    private companion object {
        const val DB = "migration-test"
    }
}

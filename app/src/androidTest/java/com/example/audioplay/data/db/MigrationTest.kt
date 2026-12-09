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

    private companion object {
        const val DB = "migration-test"
    }
}

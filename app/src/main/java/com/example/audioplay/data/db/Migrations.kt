package com.example.audioplay.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migrations Room can't derive from the schemas (see AppDatabase), each
 * tested against the exported schemas in MigrationTest.
 */
internal val MIGRATIONS: Array<Migration> = arrayOf(
    // play_history (a row per counted play) → song_plays (a row per song:
    // how many plays, and the last one's time), counted from the plays.
    // The SQL is what Room exports for SongPlaysEntity in schemas/…/10.json.
    object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `song_plays` (`songKey` TEXT NOT NULL, `plays` INTEGER NOT NULL, " +
                    "`lastPlayedAtMs` INTEGER NOT NULL, PRIMARY KEY(`songKey`), FOREIGN KEY(`songKey`) " +
                    "REFERENCES `songs`(`key`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_plays_lastPlayedAtMs` ON `song_plays` (`lastPlayedAtMs`)")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_song_plays_plays_lastPlayedAtMs` ON `song_plays` (`plays`, `lastPlayedAtMs`)",
            )
            db.execSQL(
                "INSERT INTO song_plays (songKey, plays, lastPlayedAtMs) " +
                    "SELECT songKey, COUNT(*), MAX(playedAtMs) FROM play_history GROUP BY songKey",
            )
            db.execSQL("DROP TABLE play_history")
        }
    },
    // A bitrate read before is the file's size over its length, its tags and
    // cover counted as audio: the files are read again (see FileDetails).
    object : Migration(18, 19) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("DELETE FROM file_details")
        }
    },
    // Lengths read before were estimates for an MP3 without a VBR header
    // (Android's) and a raw AC-3 file (from its first frame), and missing
    // for a raw AAC file in a picked folder; bitrates with them: the files
    // are read again, exactly (see FileDetails).
    object : Migration(19, 20) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("DELETE FROM file_details")
        }
    },
    // Genres: the songs' column is filled by the next scan; the tags of the
    // files from picked folders are read again, for theirs (see FileDetails).
    object : Migration(21, 22) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `songs` ADD COLUMN `genre` TEXT")
            db.execSQL("ALTER TABLE `file_tags` ADD COLUMN `genre` TEXT")
            db.execSQL("DELETE FROM file_tags")
        }
    },
)

package com.example.audioplay.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * The app's own SQLite database.
 *
 * Changing any entity means raising [version] and adding a Migration that
 * converts existing users' data (or an AutoMigration, when Room can derive
 * it). The schema of every version is exported to app/schemas/ (committed),
 * so migrations can be tested against it.
 */
@Database(
    entities = [
        SongEntity::class,
        PlaylistEntity::class,
        PlaylistEntryEntity::class,
        FavoriteEntity::class,
        PlayEntity::class,
        QueueItemEntity::class,
        PlaybackStateEntity::class,
        HiddenSongEntity::class,
        EqPresetEntity::class,
    ],
    version = 4,
    exportSchema = true,
    // Room compares the exported schemas of both versions and writes the
    // migration itself, when the change is unambiguous:
    // 1 → 2 adds nullable columns (existing rows get null; the next scan fills them),
    // 2 → 3 adds a new table (hidden_songs), 3 → 4 another (eq_presets).
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songs(): SongDao
    abstract fun playlists(): PlaylistDao
    abstract fun favorites(): FavoriteDao
    abstract fun history(): HistoryDao
    abstract fun queue(): QueueDao
    abstract fun hidden(): HiddenDao
    abstract fun eqPresets(): EqPresetDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "audioplay.db").build()
    }
}

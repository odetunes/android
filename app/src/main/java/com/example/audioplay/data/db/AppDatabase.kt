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
    ],
    version = 2,
    exportSchema = true,
    // Room compares the exported schemas of both versions and writes the
    // migration itself. Version 2 only adds nullable columns, which it can do
    // safely: existing rows get null, and the next library scan fills them in.
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songs(): SongDao
    abstract fun playlists(): PlaylistDao
    abstract fun favorites(): FavoriteDao
    abstract fun history(): HistoryDao
    abstract fun queue(): QueueDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "audioplay.db").build()
    }
}

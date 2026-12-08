package com.example.audioplay.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * The app's own SQLite database.
 *
 * Changing any entity means raising [version] and adding a Migration that
 * converts existing users' data. The schema of every version is exported to
 * app/schemas/ (committed), so migrations can be tested against it.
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
    version = 1,
    exportSchema = true,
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

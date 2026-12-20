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
        SongPlaysEntity::class,
        QueueItemEntity::class,
        QueueListItemEntity::class,
        PlaybackStateEntity::class,
        HiddenSongEntity::class,
        EqPresetEntity::class,
        FolderRuleEntity::class,
        LibraryOptionsEntity::class,
        SongSectionEntity::class,
        FileDetailsEntity::class,
        FileTagsEntity::class,
        FileCueEntity::class,
    ],
    version = 22,
    exportSchema = true,
    // Room compares the exported schemas of both versions and writes the
    // migration itself, when the change is unambiguous:
    // 1 → 2 adds nullable columns (existing rows get null; the next scan fills them),
    // 2 → 3 adds a new table (hidden_songs), 3 → 4 another (eq_presets),
    // 4 → 5 two more (folder_rules, library_options),
    // 5 → 6 one more (queue_list) and a nullable column (playback_state.queueAnchor),
    // 7 → 8 a column with a default (library_options.maxDurationMs, 0 = off),
    // 8 → 9 a nullable column (playback_state.source).
    // 9 → 10 turns play_history's row per play into song_plays' row per
    // song (counted from the plays), by hand: see Migrations.kt.
    // 10 → 11 a nullable column (songs.bitrate; the next scan fills it).
    // 11 → 12 a nullable column (playlists.cover; null = the automatic cover).
    // 12 → 13 a column with a default (playback_state.pitch, 1 = as recorded).
    // 13 → 14 a new table (song_sections) and two nullable columns
    // (playback_state.loopStartMs / loopEndMs; null = no A-B repeat).
    // 14 → 15 a new table (file_details).
    // 15 → 16 songs.mediaStoreId may be null and a nullable column
    // (songs.documentUri): songs found in picked folders (Room rebuilds the table).
    // 16 → 17 a new table (file_tags).
    // 18 → 19 empties file_details, so bitrates are read again without the
    // tags and cover, by hand: see Migrations.kt.
    // 19 → 20 empties it again, so lengths are read exactly: see Migrations.kt.
    // 20 → 21 a nullable column (songs.fileDurationMs; the next scan fills it).
    // 21 → 22 nullable columns songs.genre (the next scan fills it) and
    // file_tags.genre, emptying file_tags so the files are read again for
    // it, by hand: see Migrations.kt.
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 10, to = 11),
        AutoMigration(from = 11, to = 12),
        AutoMigration(from = 12, to = 13),
        AutoMigration(from = 13, to = 14),
        AutoMigration(from = 14, to = 15),
        AutoMigration(from = 15, to = 16),
        AutoMigration(from = 16, to = 17),
        AutoMigration(from = 17, to = 18),
        AutoMigration(from = 20, to = 21),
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
    abstract fun libraryFilters(): LibraryFilterDao
    abstract fun backup(): BackupDao
    abstract fun sections(): SectionDao
    abstract fun fileDetails(): FileDetailsDao
    abstract fun fileTags(): FileTagsDao
    abstract fun fileCues(): FileCueDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "audioplay.db")
                .addMigrations(*MIGRATIONS)
                .build()
    }
}

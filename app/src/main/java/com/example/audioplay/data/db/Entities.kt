package com.example.audioplay.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.audioplay.data.songUri

/**
 * One audio file we have seen, keyed by OUR stable [key] (not MediaStore's id,
 * which can change). Everything the user creates (playlists, favourites,
 * history, the queue) points at [key].
 *
 * Rows are never deleted: when a file disappears, [removedAtMs] is set. If it
 * comes back (an SD card re-inserted, a file restored), the matcher finds the
 * row again and the user's playlists and counts are intact.
 */
@Entity(
    tableName = "songs",
    indices = [Index("mediaStoreId"), Index("path")],
)
data class SongEntity(
    @PrimaryKey val key: String,
    /** MediaStore's id for the file; null for a file only found in a picked folder (Android doesn't list it). */
    val mediaStoreId: Long?,
    /** "<volume>/<relative path><file name>", e.g. "external_primary/Music/Live/a.mp3". */
    val path: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumId: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    /** Folder relative to the storage root, e.g. "Music/Live/". */
    val folder: String?,
    /** Release year from the tags; null if unknown. Added in schema version 2. */
    val year: Int?,
    /** Track number from the tags, as disc * 1000 + track; null if unknown. Added in version 2. */
    val track: Int?,
    /** Bits per second; null if unknown (MediaStore has it from Android 11). Added in version 11. */
    val bitrate: Int?,
    /** null = the file is on the device now. */
    val removedAtMs: Long?,
    /**
     * The file's address through the folder it was found in (see Folders),
     * for a file Android doesn't list; null for one MediaStore lists. Added
     * in schema version 16.
     */
    val documentUri: String? = null,
    /**
     * For one track of an album kept as one file (see CueTracks): its number
     * in the cue sheet; null for a whole file. Added in schema version 18,
     * as are the three below.
     */
    val cueTrack: Int? = null,
    /** Where the track starts in the file, in ms; 0 for a whole file. */
    @ColumnInfo(defaultValue = "0") val startMs: Long = 0,
    /** Where the track ends in the file, in ms; null = at the file's end. */
    val endMs: Long? = null,
    /** The .cue file's address (to delete it with the album); null when the audio file holds the cue sheet. */
    val cueUri: String? = null,
    /**
     * For one track of an album kept as one file: the whole file's length,
     * for the player (see SongSources); null for a whole file ([durationMs]
     * is its own) or if unknown. Added in schema version 21.
     */
    val fileDurationMs: Long? = null,
    /** The genre tag; null if untagged. Added in schema version 22 (the next scan fills it). */
    val genre: String? = null,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtMs: Long,
    /**
     * The picture the user chose for it: a file name in PlaylistCovers' folder,
     * new for every picture. null = the automatic cover, made from its songs'
     * artwork. Added in schema version 12.
     */
    val cover: String? = null,
)

/**
 * A song's place in a playlist. Has its own [id] because a playlist may hold
 * the same song twice. [position] is a fractional order key (see OrderKeys):
 * moving an entry rewrites only that entry's position.
 */
@Entity(
    tableName = "playlist_entries",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE, // deleting a playlist deletes its entries
        ),
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["key"],
            childColumns = ["songKey"],
        ),
    ],
    indices = [Index("playlistId", "position"), Index("songKey")],
)
data class PlaylistEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val songKey: String,
    val position: String,
)

@Entity(
    tableName = "favorites",
    foreignKeys = [ForeignKey(entity = SongEntity::class, parentColumns = ["key"], childColumns = ["songKey"])],
)
data class FavoriteEntity(
    @PrimaryKey val songKey: String,
    val addedAtMs: Long,
)

/**
 * A song the user hid. Hiding is this app's choice only: the file stays, and
 * the song's playlist places, favourite and play counts are kept, so unhiding
 * brings everything back. Added in schema version 3.
 */
@Entity(
    tableName = "hidden_songs",
    foreignKeys = [ForeignKey(entity = SongEntity::class, parentColumns = ["key"], childColumns = ["songKey"])],
)
data class HiddenSongEntity(
    @PrimaryKey val songKey: String,
    val hiddenAtMs: Long,
)

/**
 * A part of a song the user saved under a name, to repeat it again later
 * (A-B repeat, see Loop): from [startMs] to [endMs]. A song may have many.
 * Added in schema version 14.
 */
@Entity(
    tableName = "song_sections",
    foreignKeys = [ForeignKey(entity = SongEntity::class, parentColumns = ["key"], childColumns = ["songKey"])],
    indices = [Index("songKey")],
)
data class SongSectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songKey: String,
    val name: String,
    val startMs: Long,
    val endMs: Long,
    val createdAtMs: Long,
)

/**
 * An equalizer preset the user saved. The built-in presets are in code
 * (EqPresets), not here. [gainsDb] holds one value per band, in band order,
 * comma-separated. Added in schema version 4.
 */
@Entity(tableName = "eq_presets")
data class EqPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val preampDb: Float,
    val gainsDb: String,
    val createdAtMs: Long,
)

/**
 * How often a song was played (see PlayCounter for what counts) and when
 * last: one row per song ever played, so it stays small however long the
 * app is used. Feeds Recent and Top N.
 */
@Entity(
    tableName = "song_plays",
    foreignKeys = [ForeignKey(entity = SongEntity::class, parentColumns = ["key"], childColumns = ["songKey"])],
    indices = [Index("lastPlayedAtMs"), Index("plays", "lastPlayedAtMs")],
)
data class SongPlaysEntity(
    @PrimaryKey val songKey: String,
    val plays: Int,
    val lastPlayedAtMs: Long,
)

/** The saved player playlist (the current scope: a list, or the queue), in order. */
@Entity(tableName = "queue")
data class QueueItemEntity(
    @PrimaryKey @ColumnInfo(name = "idx") val index: Int,
    val songKey: String,
)

/**
 * The list behind an active queue, in list order (see playback/QueueScope).
 * Empty when no queue is active. Added in schema version 6.
 */
@Entity(tableName = "queue_list")
data class QueueListItemEntity(
    @PrimaryKey @ColumnInfo(name = "idx") val index: Int,
    val songKey: String,
)

/** Where playback was: a single row (id 0). */
@Entity(tableName = "playback_state")
data class PlaybackStateEntity(
    @PrimaryKey val id: Int = 0,
    /** Index into the saved queue. */
    val currentIndex: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    /** Player.REPEAT_MODE_OFF / ONE / ALL. */
    val repeatMode: Int,
    /**
     * null = no queue: the saved songs are a list. Otherwise the saved songs
     * are the queue, and this is the index in queue_list where it started
     * (-1: nothing was playing then). Added in schema version 6.
     */
    val queueAnchor: Int? = null,
    /**
     * Playback speed (1 = normal), kept like shuffle and repeat. Added in
     * schema version 7; existing rows get 1.
     */
    @ColumnInfo(defaultValue = "1")
    val speed: Float = 1f,
    /**
     * Playback pitch, as a factor (1 = as recorded; 2 = an octave higher).
     * Added in schema version 13; existing rows get 1.
     */
    @ColumnInfo(defaultValue = "1")
    val pitch: Float = 1f,
    /**
     * Where the saved list was started from (a list in the app), as the UI
     * wrote it; null = unknown. The service keeps it without reading it.
     * Added in schema version 9.
     */
    val source: String? = null,
    /**
     * The current song's A-B repeat (see Loop): where A is, and B (null:
     * only A was set). Both null = no loop. Added in schema version 14.
     */
    val loopStartMs: Long? = null,
    val loopEndMs: Long? = null,
)

/** A queue (or queue_list) row joined with its song. */
data class QueuedSong(
    val idx: Int,
    @Embedded val song: SongEntity,
)

/** A playlist with how many songs it holds. */
data class PlaylistSummary(
    @Embedded val playlist: PlaylistEntity,
    val songCount: Int,
)

/** A listed song of a playlist, in playlist order, for its automatic cover. */
data class PlaylistCoverSong(val playlistId: Long, val songKey: String, val mediaStoreId: Long?, val documentUri: String?) {
    val uri get() = songUri(mediaStoreId, documentUri)
}

/** Where a song's file is read from (see songUri). */
data class SongAddress(val mediaStoreId: Long?, val documentUri: String?) {
    val uri get() = songUri(mediaStoreId, documentUri)
}

/** A song, by key, and where its file is read from (see songUri). */
data class KeyedSongAddress(val key: String, val mediaStoreId: Long?, val documentUri: String?) {
    val uri get() = songUri(mediaStoreId, documentUri)
}

/** A song's file and where the song starts in it (past 0 only for one track of an album file). */
data class SongSource(val mediaStoreId: Long?, val documentUri: String?, val startMs: Long) {
    val uri get() = songUri(mediaStoreId, documentUri)
}

/** An entry's place in its playlist. */
data class EntryPosition(val id: Long, val position: String)

/** A playlist entry joined with its song. */
data class PlaylistSong(
    val entryId: Long,
    val position: String,
    @Embedded val song: SongEntity,
)

/**
 * A folder the user limits the library to (include) or leaves out of it
 * (exclude). Each covers the folder's subfolders too. With no include rules
 * the whole device is included. [folder] is in Song.folder's form
 * ("Music/Live/" on Android 10+, an absolute directory before that), so one
 * folder has at most one rule.
 */
@Entity(tableName = "folder_rules")
data class FolderRuleEntity(
    @PrimaryKey val folder: String,
    val include: Boolean,
    val addedAtMs: Long,
)

/**
 * Library-wide options that SQL queries need to read, so they live in the
 * database rather than in DataStore. One row (id 0); no row = defaults.
 */
@Entity(tableName = "library_options")
data class LibraryOptionsEntity(
    @PrimaryKey val id: Int = 0,
    /** Songs shorter than this are left out; 0 = off. */
    val minDurationMs: Long,
    /** Songs longer than this are left out; 0 = off. */
    @ColumnInfo(defaultValue = "0") val maxDurationMs: Long = 0,
)

/**
 * What we read ourselves of a file, so each is read once: its length, where
 * MediaStore gives none (Matroska, raw AC-3, files from picked folders), and
 * its bitrate (see FileDetails). Kept by file name and size, not path: a
 * moved file keeps its length, and with it its match to its song (see
 * LibraryMatcher). Not backed up: read again when needed. Added in version 15.
 */
@Entity(tableName = "file_details", primaryKeys = ["fileName", "sizeBytes"])
data class FileDetailsEntity(
    val fileName: String,
    val sizeBytes: Long,
    /** 0 = the file couldn't be read; it isn't tried again until it changes. */
    val durationMs: Long,
    /** The audio's bits per second, its tags left out; null with no length or if the file couldn't be read. */
    val bitrate: Int?,
)

/**
 * The tags read from a file Android doesn't list (one found in a picked
 * folder; see Folders and EndTags), so each is read once. Kept by file name,
 * size and the time it was last changed: a file tagged anew is read again,
 * even when its size stays the same, and a moved one keeps its tags. A row
 * with no tags marks a file read and found to have none. Not backed up: read
 * again when needed. Added in version 17.
 */
@Entity(tableName = "file_tags", primaryKeys = ["fileName", "sizeBytes", "modifiedSec"])
data class FileTagsEntity(
    val fileName: String,
    val sizeBytes: Long,
    val modifiedSec: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val year: Int?,
    /** As Android stores it: disc number × 1000 + track number. */
    val track: Int?,
    /** Added in schema version 22, when the files were read again for it. */
    val genre: String? = null,
)

/**
 * The cue sheet a FLAC, Monkey's Audio or WavPack file holds in its own tags
 * (see EmbeddedCues), read once per file. Kept like [FileTagsEntity]: by file
 * name, size and last change. [sheet] is the cue sheet's text; null marks a
 * file read and found to have none. Not backed up. Added in version 18.
 */
@Entity(tableName = "file_cues", primaryKeys = ["fileName", "sizeBytes", "modifiedSec"])
data class FileCueEntity(
    val fileName: String,
    val sizeBytes: Long,
    val modifiedSec: Long,
    val sheet: String?,
)

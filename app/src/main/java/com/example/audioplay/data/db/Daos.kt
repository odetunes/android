package com.example.audioplay.data.db

import com.example.audioplay.data.LengthLimit
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.example.audioplay.data.LibraryMatcher
import com.example.audioplay.data.OrderKeys
import com.example.audioplay.data.ScannedFile
import kotlinx.coroutines.flow.Flow

/**
 * Whether song `s` is listed: what every list the user browses shows (tabs,
 * playlists, Favorite, Recent, Top). One rule, written once, so no list can
 * forget a part of it. A song is listed when:
 * - its file is on the device;
 * - it isn't hidden (hidden_songs);
 * - it's inside an included folder, or no folder is included;
 * - it isn't inside an excluded folder;
 * - it isn't shorter than the minimum length (unknown lengths are kept).
 *
 * "Inside" compares the start of the song's folder with the rule's folder, so
 * a rule covers subfolders ("Music/" covers "Music/Live/"). Before Android 10
 * the folder column is null and the absolute path starts with the folder.
 * substr, not LIKE: LIKE treats _ and % in folder names as wildcards.
 *
 * Songs that aren't listed still count as present for playback (the queue
 * keeps them). Room reads every table named here, so a change to the rules
 * or options re-runs each live query that uses this.
 */
const val LISTED_SONG = """s.removedAtMs IS NULL
    AND s.key NOT IN (SELECT songKey FROM hidden_songs)
    AND (NOT EXISTS (SELECT 1 FROM folder_rules r WHERE r.include = 1)
        OR EXISTS (SELECT 1 FROM folder_rules r WHERE r.include = 1
            AND substr(COALESCE(s.folder, s.path), 1, length(r.folder)) = r.folder))
    AND NOT EXISTS (SELECT 1 FROM folder_rules r WHERE r.include = 0
        AND substr(COALESCE(s.folder, s.path), 1, length(r.folder)) = r.folder)
    AND (s.durationMs <= 0
        OR (s.durationMs >= COALESCE((SELECT minDurationMs FROM library_options WHERE id = 0), 0)
            AND (COALESCE((SELECT maxDurationMs FROM library_options WHERE id = 0), 0) <= 0
                OR s.durationMs <= (SELECT maxDurationMs FROM library_options WHERE id = 0))))"""

/*
 * Room turns each annotated function into real database code at build time
 * and checks every SQL string against the tables then: a wrong column name is
 * a build error, not a crash on someone's phone.
 *
 * - `suspend` functions run off the main thread.
 * - Functions returning Flow are live: they emit again whenever a table they
 *   read changes, so the UI updates itself after any write.
 */

@Dao
abstract class SongDao {

    /** Every song on the device, by its file, to match a playlist file's lines against. */
    @Query("SELECT key, path FROM songs WHERE removedAtMs IS NULL")
    abstract suspend fun presentPaths(): List<SongPathColumns>

    /** Where a song's file is and how big, for its Details. */
    @Query("SELECT path, sizeBytes FROM songs WHERE key = :key")
    abstract suspend fun file(key: String): SongFileColumns?


    /** The library: songs on the device, minus hidden ones. */
    @Query(
        """
        SELECT * FROM songs s
        WHERE $LISTED_SONG
        ORDER BY s.title COLLATE NOCASE
        """,
    )
    abstract fun observeVisible(): Flow<List<SongEntity>>

    /** Keys of every song whose file is on the device (hidden ones included). */
    @Query("SELECT key FROM songs WHERE removedAtMs IS NULL")
    abstract fun observePresentKeys(): Flow<List<String>>

    @Query("SELECT * FROM songs")
    protected abstract suspend fun all(): List<SongEntity>

    @Upsert
    protected abstract suspend fun upsert(rows: List<SongEntity>)

    /**
     * Brings the table in line with a fresh MediaStore scan. One transaction,
     * so the UI never sees a half-applied scan, and only changed rows are
     * written (a rescan of an unchanged library writes nothing).
     *
     * @return how many rows changed.
     */
    /** Whether [scanned] would mark some song removed (see LibraryMatcher.removes). */
    open suspend fun scanRemoves(scanned: List<ScannedFile>): Boolean = LibraryMatcher.removes(all(), scanned)

    @Transaction
    open suspend fun applyScan(scanned: List<ScannedFile>, nowMs: Long, newKey: () -> String): Int {
        val changes = LibraryMatcher.match(all(), scanned, nowMs, newKey)
        if (changes.isNotEmpty()) upsert(changes)
        return changes.size
    }
}

@Dao
abstract class PlaylistDao {

    @Query(
        """
        SELECT p.*, COUNT(s.key) AS songCount
        FROM playlists p
        LEFT JOIN playlist_entries e ON e.playlistId = p.id
        LEFT JOIN songs s ON s.key = e.songKey AND $LISTED_SONG
        GROUP BY p.id
        ORDER BY p.name COLLATE NOCASE
        """,
    )
    abstract fun observePlaylists(): Flow<List<PlaylistSummary>>

    /** Songs in playlist order. Entries whose file is gone are left out but kept. */
    @Query(
        """
        SELECT e.id AS entryId, e.position AS position, s.*
        FROM playlist_entries e
        JOIN songs s ON s.key = e.songKey
        WHERE e.playlistId = :playlistId AND $LISTED_SONG
        ORDER BY e.position, e.id
        """,
    )
    abstract fun observeSongs(playlistId: Long): Flow<List<PlaylistSong>>

    /** The same songs, once (to export). */
    @Query(
        """
        SELECT e.id AS entryId, e.position AS position, s.*
        FROM playlist_entries e
        JOIN songs s ON s.key = e.songKey
        WHERE e.playlistId = :playlistId AND $LISTED_SONG
        ORDER BY e.position, e.id
        """,
    )
    abstract suspend fun songs(playlistId: Long): List<PlaylistSong>

    @Insert
    abstract suspend fun insert(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    abstract suspend fun delete(id: Long)

    /** The last position in a playlist, or null if it's empty. */
    @Query("SELECT position FROM playlist_entries WHERE playlistId = :playlistId ORDER BY position DESC LIMIT 1")
    abstract suspend fun lastPosition(playlistId: Long): String?

    /** Every entry's id and position, in playlist order (incl. entries whose file is gone). */
    @Query("SELECT id, position FROM playlist_entries WHERE playlistId = :playlistId ORDER BY position, id")
    abstract suspend fun entryPositions(playlistId: Long): List<EntryPosition>

    @Insert
    abstract suspend fun insertEntries(entries: List<PlaylistEntryEntity>)

    @Query("UPDATE playlist_entries SET position = :position WHERE id = :entryId")
    abstract suspend fun setPosition(entryId: Long, position: String)

    @Query("SELECT * FROM playlist_entries WHERE id = :entryId")
    abstract suspend fun entry(entryId: Long): PlaylistEntryEntity?

    @Query("DELETE FROM playlist_entries WHERE id = :entryId")
    abstract suspend fun deleteEntry(entryId: Long)

    /** Appends songs at the end, in order. */
    @Transaction
    open suspend fun append(playlistId: Long, songKeys: List<String>) {
        var last = lastPosition(playlistId)
        val pending = mutableListOf<PlaylistEntryEntity>()
        for (key in songKeys) {
            var position = OrderKeys.between(last, null)
            if (position == null) {
                // Space exhausted (practically never): store what's pending so
                // the re-space includes it, then continue after the new last key.
                insertEntries(pending)
                pending.clear()
                position = OrderKeys.between(respace(entryPositions(playlistId).map { it.id }), null)!!
            }
            pending += PlaylistEntryEntity(playlistId = playlistId, songKey = key, position = position)
            last = position
        }
        insertEntries(pending)
    }

    /**
     * Moves an entry to just after [afterEntryId] (null = to the top). Only the
     * moved entry's row is written, unless its gap is exhausted (practically
     * never), in which case the whole playlist is re-spaced once.
     */
    @Transaction
    open suspend fun move(playlistId: Long, entryId: Long, afterEntryId: Long?) {
        val order = entryPositions(playlistId).filter { it.id != entryId }
        val at = if (afterEntryId == null) 0 else order.indexOfFirst { it.id == afterEntryId } + 1
        if (afterEntryId != null && at == 0) return // the anchor is gone: leave the order alone
        val key = OrderKeys.between(order.getOrNull(at - 1)?.position, order.getOrNull(at)?.position)
        if (key != null) {
            setPosition(entryId, key)
        } else {
            val ids = order.map { it.id }.toMutableList().apply { add(at, entryId) }
            respace(ids)
        }
    }

    /** Rewrites every position, evenly spaced, in the given order. @return the last key. */
    private suspend fun respace(entryIdsInOrder: List<Long>): String? {
        val keys = OrderKeys.spaced(entryIdsInOrder.size)
        entryIdsInOrder.zip(keys).forEach { (id, key) -> setPosition(id, key) }
        return keys.lastOrNull()
    }
}

@Dao
abstract class FavoriteDao {

    @Query("SELECT songKey FROM favorites")
    abstract fun observeKeys(): Flow<List<String>>

    @Query(
        """
        SELECT s.* FROM favorites f JOIN songs s ON s.key = f.songKey
        WHERE $LISTED_SONG
        ORDER BY f.addedAtMs DESC
        """,
    )
    abstract fun observeSongs(): Flow<List<SongEntity>>

    @Insert
    protected abstract suspend fun insert(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE songKey = :songKey")
    protected abstract suspend fun delete(songKey: String): Int

    /** Adds or removes. @return true if the song is now a favourite. */
    @Transaction
    open suspend fun toggle(songKey: String, nowMs: Long): Boolean {
        if (delete(songKey) > 0) return false
        insert(FavoriteEntity(songKey, nowMs))
        return true
    }
}

@Dao
abstract class HistoryDao {

    @Insert
    abstract suspend fun insert(play: PlayEntity)

    /** Most recently played first, each song once. */
    @Query(
        """
        SELECT s.* FROM songs s
        JOIN (SELECT songKey, MAX(playedAtMs) AS lastPlayed FROM play_history GROUP BY songKey) h
          ON h.songKey = s.key
        WHERE $LISTED_SONG
        ORDER BY h.lastPlayed DESC
        LIMIT :limit
        """,
    )
    abstract fun observeRecent(limit: Int): Flow<List<SongEntity>>

    /** Most played first; ties go to the more recently played. */
    @Query(
        """
        SELECT s.* FROM songs s
        JOIN (SELECT songKey, COUNT(*) AS plays, MAX(playedAtMs) AS lastPlayed
              FROM play_history GROUP BY songKey) h
          ON h.songKey = s.key
        WHERE $LISTED_SONG
        ORDER BY h.plays DESC, h.lastPlayed DESC
        LIMIT :limit
        """,
    )
    abstract fun observeTop(limit: Int): Flow<List<SongEntity>>
}

@Dao
abstract class QueueDao {

    @Query("DELETE FROM queue")
    protected abstract suspend fun clearQueue()

    @Insert
    protected abstract suspend fun insertQueue(items: List<QueueItemEntity>)

    @Query("DELETE FROM queue_list")
    protected abstract suspend fun clearList()

    @Insert
    protected abstract suspend fun insertList(items: List<QueueListItemEntity>)

    @Upsert
    abstract suspend fun saveState(state: PlaybackStateEntity)

    /**
     * Replaces the saved playlist, the list behind the queue (empty: no
     * queue) and the position, together.
     */
    @Transaction
    open suspend fun save(songKeys: List<String>, listKeys: List<String>, state: PlaybackStateEntity) {
        clearQueue()
        insertQueue(songKeys.mapIndexed { i, key -> QueueItemEntity(i, key) })
        clearList()
        insertList(listKeys.mapIndexed { i, key -> QueueListItemEntity(i, key) })
        saveState(state)
    }

    /** The saved queue, skipping songs whose file is gone. */
    @Query(
        """
        SELECT q.idx AS idx, s.* FROM queue q
        JOIN songs s ON s.key = q.songKey
        WHERE s.removedAtMs IS NULL
        ORDER BY q.idx
        """,
    )
    abstract suspend fun loadQueue(): List<QueuedSong>

    /** The saved list behind the queue, skipping songs whose file is gone. */
    @Query(
        """
        SELECT l.idx AS idx, s.* FROM queue_list l
        JOIN songs s ON s.key = l.songKey
        WHERE s.removedAtMs IS NULL
        ORDER BY l.idx
        """,
    )
    abstract suspend fun loadList(): List<QueuedSong>

    @Query("SELECT * FROM playback_state WHERE id = 0")
    abstract suspend fun loadState(): PlaybackStateEntity?
}

@Dao
abstract class HiddenDao {

    /** Hidden songs whose file is still on the device, most recently hidden first. */
    @Query(
        """
        SELECT s.* FROM hidden_songs h JOIN songs s ON s.key = h.songKey
        WHERE s.removedAtMs IS NULL
        ORDER BY h.hiddenAtMs DESC
        """,
    )
    abstract fun observeSongs(): Flow<List<SongEntity>>

    /** IGNORE: hiding an already hidden song keeps its original time. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun hide(song: HiddenSongEntity)

    @Query("DELETE FROM hidden_songs WHERE songKey = :songKey")
    abstract suspend fun unhide(songKey: String)
}

@Dao
abstract class EqPresetDao {

    @Query("SELECT * FROM eq_presets ORDER BY name COLLATE NOCASE")
    abstract fun observeAll(): Flow<List<EqPresetEntity>>

    @Insert
    abstract suspend fun insert(preset: EqPresetEntity): Long

    @Query("UPDATE eq_presets SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM eq_presets WHERE id = :id")
    abstract suspend fun delete(id: Long)
}

/** A song's folder columns, to build the folder tree (see FolderTree). */
/** A song and its [SongEntity.path]. */
data class SongPathColumns(val key: String, val path: String)

/** A song's file: [SongEntity.path] and size. */
data class SongFileColumns(val path: String, val sizeBytes: Long)

data class SongFolderColumns(val folder: String?, val path: String)

@Dao
abstract class LibraryFilterDao {

    @Query("SELECT * FROM folder_rules ORDER BY folder")
    abstract fun observeRules(): Flow<List<FolderRuleEntity>>

    @Query("SELECT * FROM folder_rules")
    abstract suspend fun rules(): List<FolderRuleEntity>

    @Upsert
    abstract suspend fun upsert(rule: FolderRuleEntity)

    @Query("DELETE FROM folder_rules WHERE folder = :folder")
    abstract suspend fun delete(folder: String)

    @Query("DELETE FROM folder_rules")
    protected abstract suspend fun deleteAll()

    @Insert
    protected abstract suspend fun insertAll(rules: List<FolderRuleEntity>)

    /** Swaps every rule for [rules] at once (Undo puts back an earlier set). */
    @Transaction
    open suspend fun replaceAll(rules: List<FolderRuleEntity>) {
        deleteAll()
        insertAll(rules)
    }

    /** Includes only [rule]'s folder: the other include rules go, exclude rules stay. */
    @Transaction
    open suspend fun includeOnly(rule: FolderRuleEntity) {
        deleteIncludes()
        upsert(rule)
    }

    @Query("DELETE FROM folder_rules WHERE include = 1")
    protected abstract suspend fun deleteIncludes()

    /** Every present song's folder, listed or not: the picker offers them all. */
    @Query("SELECT folder, path FROM songs WHERE removedAtMs IS NULL")
    abstract fun observeSongFolders(): Flow<List<SongFolderColumns>>

    @Query("SELECT minDurationMs, maxDurationMs FROM library_options WHERE id = 0")
    abstract fun observeLengthLimit(): Flow<LengthLimit?>

    @Upsert
    abstract suspend fun setOptions(options: LibraryOptionsEntity)
}

/**
 * Reads and writes for backup and restore (see BackupRepository): every
 * row the user made, as is. Inserts IGNORE what's already there, so a
 * restore only ever adds.
 */
@Dao
abstract class BackupDao {

    /** Every song id this phone has, file present or not. */
    @Query("SELECT key FROM songs")
    abstract suspend fun keys(): List<String>

    /** The songs anything below refers to. */
    @Query(
        """
        SELECT * FROM songs WHERE key IN (
            SELECT songKey FROM playlist_entries UNION SELECT songKey FROM favorites
            UNION SELECT songKey FROM hidden_songs UNION SELECT songKey FROM play_history)
        """,
    )
    abstract suspend fun referencedSongs(): List<SongEntity>

    @Query("SELECT * FROM playlists ORDER BY id")
    abstract suspend fun playlists(): List<PlaylistEntity>

    /** Every entry, files gone or not, in playlist order. */
    @Query("SELECT * FROM playlist_entries ORDER BY playlistId, position, id")
    abstract suspend fun entries(): List<PlaylistEntryEntity>

    @Query("SELECT * FROM favorites ORDER BY addedAtMs")
    abstract suspend fun favorites(): List<FavoriteEntity>

    @Query("SELECT * FROM hidden_songs ORDER BY hiddenAtMs")
    abstract suspend fun hidden(): List<HiddenSongEntity>

    @Query("SELECT * FROM play_history ORDER BY playedAtMs")
    abstract suspend fun history(): List<PlayEntity>

    @Query("SELECT * FROM eq_presets ORDER BY id")
    abstract suspend fun eqPresets(): List<EqPresetEntity>

    @Query("SELECT * FROM library_options WHERE id = 0")
    abstract suspend fun options(): LibraryOptionsEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertFavorites(rows: List<FavoriteEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertHidden(rows: List<HiddenSongEntity>)

    @Insert
    abstract suspend fun insertHistory(rows: List<PlayEntity>)

    @Insert
    abstract suspend fun insertEqPresets(rows: List<EqPresetEntity>)

    @Upsert
    abstract suspend fun upsertFolderRules(rows: List<FolderRuleEntity>)
}

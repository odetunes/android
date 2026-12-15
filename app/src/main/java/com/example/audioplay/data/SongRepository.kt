package com.example.audioplay.data

import android.app.PendingIntent
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.HiddenSongEntity
import java.io.FileNotFoundException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A song's file: its [path] as stored, where people know it to be ([location]),
 * and its size. For one track of an album kept as one file (see CueTracks),
 * the album's file, and where in it the track is ([startMs] to [endMs], null
 * = to its end); a whole file is [startMs] 0 to its end.
 */
data class SongFile(
    val path: String,
    val location: String,
    val sizeBytes: Long,
    val cueTrack: Int? = null,
    val startMs: Long = 0,
    val endMs: Long? = null,
)

/**
 * The music library. The UI reads it from our database (instant on launch);
 * MediaStore and the picked folders (see Folders) are scanned in the
 * background and only the differences are written back, which re-emits the
 * list.
 *
 * MediaStore is read only with the audio permission ([canReadMusicList]);
 * without it, the library is the picked folders' music alone.
 */
class SongRepository(context: Context, db: AppDatabase, private val paths: StoragePaths, private val folders: Folders) {

    private val context = context.applicationContext
    private val resolver = this.context.contentResolver
    private val dao = db.songs()
    private val hidden = db.hidden()
    private val details = FileDetails(context, db)
    private val cues = CueSheets(context, db)

    /**
     * The songs on the device, kept current. While collected, it also rescans
     * whenever MediaStore reports a change (with the audio permission), when
     * the picked folders change (see Folders), and on each of [rescans] while
     * there are picked folders: Android reports no change inside them.
     *
     * Collect it again when the audio permission changes.
     */
    fun library(rescans: Flow<Unit>): Flow<List<Song>> = channelFlow {
        val scannedOnce = MutableStateFlow(false)
        launch {
            // A media scan fires many notifications in a burst. While a sync is
            // running, conflate keeps only the latest signal: one more sync
            // afterwards, not one per notification.
            val changes = if (canReadMusicList(context)) mediaStoreChanges() else flowOf(Unit)
            merge(
                changes,
                folders.list.drop(1).map { },
                rescans.filter { folders.list.value.isNotEmpty() },
            ).conflate().collect {
                sync()
                scannedOnce.value = true
            }
        }
        dao.observeVisible()
            // On the very first launch the database is empty until the first
            // scan finishes; don't show "no music" before then.
            .combine(scannedOnce) { rows, scanned -> rows.takeIf { it.isNotEmpty() || scanned } }
            .filterNotNull()
            .collect { rows -> send(rows.map { it.toSong() }) }
    }.flowOn(Dispatchers.Default) // mapping thousands of rows stays off the main thread

    /** Emits once now, then on every MediaStore change to audio files. */
    private fun mediaStoreChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(AUDIO_COLLECTION, true, observer)
        send(Unit)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }

    /**
     * Re-reads MediaStore and the picked folders now (the Refresh menu item).
     * Normally unnecessary: [library] already follows MediaStore's change
     * notifications, and reads the folders again on each of its rescans.
     *
     * @return how many songs changed, or null if the scan was refused.
     */
    suspend fun refresh(): Int? = sync()

    // Hiding: this app's choice only; the file is not touched.

    /** Hidden songs, most recently hidden first. */
    fun hiddenSongs(): Flow<List<Song>> =
        hidden.observeSongs().map { rows -> rows.map { it.toSong() } }.flowOn(Dispatchers.Default)

    /** The song's file, for its Details; null if it isn't known. */
    suspend fun file(songKey: String): SongFile? =
        dao.file(songKey)?.let {
            SongFile(it.path, paths.location(it.path), it.sizeBytes, it.cueTrack, it.startMs, it.endMs)
        }

    suspend fun hide(songKeys: List<String>) {
        val now = System.currentTimeMillis()
        hidden.hide(songKeys.map { HiddenSongEntity(it, now) })
    }

    suspend fun unhide(songKeys: List<String>) = hidden.unhide(songKeys)

    // Deleting the file itself. Since Android 10 an app may only change files
    // it created; for anyone else's, the user must agree in a system dialog.

    /**
     * Android 11+: a request to move the files to the system trash. Launching
     * it shows the system's own confirmation; the files can be restored from
     * the trash for 30 days. The library updates itself once MediaStore
     * reports the change.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun trashRequest(songs: List<Song>): PendingIntent {
        require(songs.none { it.fromFolder }) { "Only MediaStore's files go to the trash" }
        return MediaStore.createTrashRequest(resolver, songs.map { it.uri }, true)
    }

    /**
     * Android 10 and earlier: deletes the file. On Android 10 this throws
     * RecoverableSecurityException for another app's file; its action asks
     * the user, after which this is called again. Android 9 and earlier need
     * the storage write permission first.
     *
     * @return true if the file was deleted.
     */
    suspend fun deleteFile(song: Song): Boolean = withContext(Dispatchers.IO) {
        if (!song.fromFolder) {
            val deleted = resolver.delete(song.uri, null, null) > 0
            if (deleted) deleteCueFile(song)
            return@withContext deleted
        }
        // A file from a picked folder: deleted through the folder's access
        // (no trash for those). MediaStore doesn't report it, so the
        // library is read again here.
        val deleted = try {
            DocumentsContract.deleteDocument(resolver, song.uri)
        } catch (e: FileNotFoundException) {
            Log.w(TAG, "Already gone: ${song.uri}", e)
            true
        } catch (e: IllegalArgumentException) {
            // Android's storage provider reports a missing file this way too.
            Log.w(TAG, "Already gone: ${song.uri}", e)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "No access to delete ${song.uri}", e)
            false
        }
        if (deleted) {
            deleteCueFile(song)
            sync()
        }
        deleted
    }

    /**
     * After the album file of a track (see Song.isCueTrack) is deleted or
     * trashed: deletes the .cue file that listed its tracks, which would
     * otherwise be left describing nothing. Android's trash takes only the
     * files it lists, so the .cue file is deleted outright.
     */
    suspend fun deleteCueFile(song: Song) = withContext(Dispatchers.IO) {
        val cue = song.cueUri?.toUri() ?: return@withContext
        try {
            DocumentsContract.deleteDocument(resolver, cue)
        } catch (e: FileNotFoundException) {
            Log.w(TAG, "Already gone: $cue", e)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Already gone: $cue", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "No access to delete $cue", e)
        }
    }

    /**
     * Scans MediaStore and applies the result to the database. A scan that
     * would call songs gone is checked by a second one [CONFIRM_MS] later
     * (see LibraryMatcher.confirmed): a file being rewritten is missing for a
     * split second, and taking it for deleted would drop it from the queue
     * and the lists. A real deletion shows that much later.
     *
     * The matching runs on [Dispatchers.Default], whoever calls.
     *
     * @return rows changed, or null if refused.
     */
    private suspend fun sync(): Int? = withContext(Dispatchers.Default) {
        val newKey = { UUID.randomUUID().toString() }
        val first = scanOrNull() ?: return@withContext null
        var scanned = first.files
        val cueFiles = first.cues
        // What was read of the files filled in, and albums kept as one file split into their tracks.
        suspend fun songs() = cues.split(details.fill(scanned), cueFiles)
        // Usually nothing is gone and this is the only match and write.
        var changed = dao.applyScan(songs(), System.currentTimeMillis(), allowRemovals = false, newKey)
            ?: run {
                delay(CONFIRM_MS)
                scanned = LibraryMatcher.confirmed(first.files, scanOrNull()?.files ?: return@withContext null)
                dao.applyScan(songs(), System.currentTimeMillis(), allowRemovals = true, newKey)
            } ?: return@withContext null
        // Files MediaStore gives no length, and cue sheets inside files, read
        // by us the first time they are seen; their songs show already, and
        // get their length or tracks when read. No removals here: a newer
        // sync may have run in the meantime.
        val lengthsOrTags = details.readNew(scanned) {
            changed += dao.applyScan(songs(), System.currentTimeMillis(), allowRemovals = false, newKey) ?: 0
        }
        val cueSheets = cues.readNew(scanned)
        if (lengthsOrTags || cueSheets) {
            changed += dao.applyScan(songs(), System.currentTimeMillis(), allowRemovals = false, newKey) ?: 0
        }
        // Last: the least of what's read, and the longest first run.
        if (details.readNewBitrates(scanned)) {
            changed += dao.applyScan(songs(), System.currentTimeMillis(), allowRemovals = false, newKey) ?: 0
        }
        Log.d(TAG, "Scanned ${first.files.size} files, $changed rows changed")
        changed
    }

    /**
     * One scan of MediaStore and the picked folders, off the main thread;
     * null if MediaStore couldn't be read (the audio permission revoked
     * during the scan, or MediaStore not answering). A failed scan changes
     * nothing: read as "no files", it would empty the library. Without the
     * permission, MediaStore isn't read: its songs are gone from the library
     * (and come back, with their playlists, when it's given again).
     */
    private suspend fun scanOrNull(): Scan? = try {
        withContext(Dispatchers.IO) {
            val listed = if (canReadMusicList(context)) scan() ?: return@withContext null else emptyList()
            // Music Android doesn't list, from the picked folders, and the
            // cue sheets there. If a phone lists such a file after all,
            // MediaStore's row is the one kept.
            val paths = listed.mapTo(HashSet(listed.size * 2)) { it.path }
            val inFolders = folders.files()
            Scan(listed + inFolders.music.filter { it.path !in paths }, inFolders.cues)
        }
    } catch (e: SecurityException) {
        Log.w(TAG, "Library scan refused: audio permission was revoked", e)
        null
    }

    /**
     * Each song's genre before Android 11, which keeps genres in a table of
     * their own: one query for the genres, then one for each one's songs. A
     * song in several gets the first.
     */
    private fun genresByAudioId(): Map<Long, String> {
        val byId = HashMap<Long, String>()
        val genres = resolver.query(
            MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
            null, null, null,
        ) ?: return byId
        genres.use { g ->
            while (g.moveToNext()) {
                val name = genreName(g.getString(1)) ?: continue
                resolver.query(
                    MediaStore.Audio.Genres.Members.getContentUri("external", g.getLong(0)),
                    arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID),
                    null, null, null,
                )?.use { m -> while (m.moveToNext()) byId.putIfAbsent(m.getLong(0), name) }
            }
        }
        return byId
    }

    private fun scan(): List<ScannedFile>? {
        val q = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val r = BITRATE_AVAILABLE
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.TRACK)
            if (r) {
                add(MediaStore.Audio.Media.BITRATE)
                add(MediaStore.Audio.Media.GENRE)
            }
            if (q) {
                add(MediaStore.Audio.Media.VOLUME_NAME)
                add(MediaStore.Audio.Media.RELATIVE_PATH)
                add(MediaStore.Audio.Media.DISPLAY_NAME)
            } else {
                @Suppress("DEPRECATION") add(MediaStore.Audio.Media.DATA) // absolute path before Android 10
            }
        }.toTypedArray()

        // IS_MUSIC excludes ringtones, alarms and notification sounds.
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"

        val files = mutableListOf<ScannedFile>()
        val cursor = resolver.query(AUDIO_COLLECTION, projection, selection, null, null) ?: return null
        cursor.use { c ->
            // Look up column positions once, not once per row.
            val id = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val title = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val album = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val duration = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val size = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dateAdded = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val dateModified = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val year = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val track = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val bitrate = if (r) c.getColumnIndex(MediaStore.Audio.Media.BITRATE) else -1
            val genre = if (r) c.getColumnIndex(MediaStore.Audio.Media.GENRE) else -1
            // Before Android 11 genres are a table of their own.
            val genreOf = if (r) emptyMap() else genresByAudioId()
            val volume = c.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME)
            val relativePath = c.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            val displayName = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            @Suppress("DEPRECATION") val data = c.getColumnIndex(MediaStore.Audio.Media.DATA)

            while (c.moveToNext()) {
                val folder = if (q) c.getString(relativePath) else null
                // The volume is part of the path: an SD card can have the
                // same folders as internal storage. A row without one (a file
                // MediaStore hasn't finished with) is left for a later scan.
                val path = if (q) {
                    val volumeName = c.getString(volume) ?: continue
                    val fileName = c.getString(displayName) ?: continue
                    "$volumeName/${folder.orEmpty()}$fileName"
                } else {
                    c.getString(data) ?: continue
                }
                files += ScannedFile(
                    mediaStoreId = c.getLong(id),
                    path = path,
                    title = c.getString(title) ?: "",
                    artist = c.getString(artist)?.takeUnless { it == MediaStore.UNKNOWN_STRING },
                    album = c.getString(album),
                    albumId = c.getLong(albumId),
                    durationMs = c.getLong(duration),
                    sizeBytes = c.getLong(size),
                    dateAddedSec = c.getLong(dateAdded),
                    folder = folder,
                    // MediaStore stores 0 for "unknown".
                    year = c.getInt(year).takeIf { it > 0 },
                    track = c.getInt(track).takeIf { it > 0 },
                    bitrate = if (bitrate >= 0) c.getInt(bitrate).takeIf { it > 0 } else null,
                    modifiedSec = c.getLong(dateModified),
                    genre = if (genre >= 0) genreName(c.getString(genre)) else genreOf[c.getLong(id)],
                )
            }
        }
        return files
    }

    /** A scan's audio files, and the .cue files in the picked folders. */
    private class Scan(val files: List<ScannedFile>, val cues: List<FolderFiles.Cue>)

    private companion object {
        const val TAG = "SongRepository"
        /** How long after a scan that misses songs the second, confirming scan runs. */
        const val CONFIRM_MS = 2_000L
    }
}

package com.example.audioplay.data

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Folders the user let the app read (Settings > Folders), picked with
 * Android's folder picker; each covers the folders inside it. They're for
 * files the music permission doesn't cover, or for the whole library
 * without it:
 * - the music in them ([files]): all of it when the app may not read
 *   Android's music list, else what Android doesn't list (MediaStore calls
 *   some file types "unknown", and hides them from an app that may read only
 *   music);
 * - .lrc lyrics files beside the songs (see LyricsRepository);
 * - cue sheets (.cue), the track lists of albums kept as one file (see
 *   CueTracks), which Android hides the same way.
 *
 * The list is Android's own: the folder access the app keeps.
 */
class Folders(context: Context, private val paths: StoragePaths) {

    private val resolver = context.contentResolver

    private val _list = MutableStateFlow(granted())
    val list: StateFlow<List<Uri>> = _list.asStateFlow()

    /**
     * Keeps access to [tree]: to read, and to change files (so a song found
     * there can be deleted). false when Android won't keep it: a folder from
     * an app that doesn't offer lasting access, or too many kept already.
     */
    fun add(tree: Uri): Boolean {
        val kept = keep(tree, READ or WRITE) || keep(tree, READ)
        _list.value = granted()
        return kept
    }

    fun remove(tree: Uri) {
        for (mode in listOf(WRITE, READ)) {
            try {
                resolver.releasePersistableUriPermission(tree, mode)
            } catch (_: SecurityException) {
                // Not held (write is refused for some folders), or already
                // gone (revoked in system settings): nothing to release.
            }
        }
        _list.value = granted()
    }

    private fun keep(tree: Uri, mode: Int) = try {
        resolver.takePersistableUriPermission(tree, mode)
        true
    } catch (_: SecurityException) {
        false
    }

    private fun granted(): List<Uri> =
        resolver.persistedUriPermissions
            .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .map { it.uri }

    /**
     * The music in the folders ([list]): every file of a type the app plays
     * ([MUSIC_TYPES]), with what the file system tells: the file name as the
     * title and the folder's name as the album, as Android does for a file
     * without tags; its tags and length are read later, once (see
     * FileDetails). Where Android lists a file too, its entry is the one kept
     * (see SongRepository). Its path is stored in MediaStore's form, so it's shown,
     * filtered and matched like any song's. And the cue sheets (.cue) in the
     * folders, with their paths in the same form (see CueSheets).
     *
     * A folder that can't be read (an SD card taken out) gives nothing, as
     * MediaStore does for that card's files. A file in two picked folders
     * (one inside the other) is found once. Slow (one query per folder):
     * off the main thread.
     */
    fun files(): FolderFiles {
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val found = LinkedHashMap<String, ScannedFile>()
        val cues = LinkedHashMap<String, FolderFiles.Cue>()
        for (tree in _list.value) {
            try {
                walk(tree) { id, name, size, modifiedMs ->
                    val path = paths.fromDocumentId(id, modern)
                    if (path in found || path in cues) return@walk
                    val document = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()
                    if (name.extension() == CUE_TYPE) {
                        cues[path] = FolderFiles.Cue(path, document, size, modifiedMs / 1000)
                        return@walk
                    }
                    val relative = id.substringAfter(':', "")
                    val folder = relative.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                    val album = folder.trimEnd('/').substringAfterLast('/').takeIf { it.isNotEmpty() }
                    found[path] = ScannedFile(
                        mediaStoreId = null,
                        path = path,
                        title = name.substringBeforeLast('.', name),
                        artist = null,
                        album = album,
                        albumId = folderAlbumId(path.substringBeforeLast('/'), album),
                        durationMs = 0, // read later (see FileDetails)
                        sizeBytes = size,
                        dateAddedSec = modifiedMs / 1000,
                        folder = if (modern) folder else null,
                        year = null,
                        track = null,
                        bitrate = null,
                        documentUri = document,
                        modifiedSec = modifiedMs / 1000,
                    )
                }
            } catch (e: Exception) {
                // SecurityException (access gone), IllegalArgumentException
                // or IllegalStateException (the card isn't there), and the like.
                Log.w(TAG, "Couldn't read the folder $tree", e)
            }
        }
        return FolderFiles(found.values.toList(), cues.values.toList())
    }

    /** Calls [onFile] for each music file and cue sheet in [tree], folders inside it included. */
    private fun walk(tree: Uri, onFile: (id: String, name: String, size: Long, modifiedMs: Long) -> Unit) {
        val folders = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree)))
        while (folders.isNotEmpty()) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folders.removeFirst())
            resolver.query(children, COLUMNS, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    when {
                        c.getString(2) == Document.MIME_TYPE_DIR -> folders.addLast(id)
                        name.extension().let { it in MUSIC_TYPES || it == CUE_TYPE } ->
                            onFile(id, name, c.longOr0(3), c.longOr0(4))
                    }
                }
            }
        }
    }

    private fun Cursor.longOr0(column: Int) = if (isNull(column)) 0L else getLong(column)

    private fun String.extension() = substringAfterLast('.', "").lowercase()

    companion object {
        private const val TAG = "Folders"
        private const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION
        private const val WRITE = Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        /**
         * File types the app plays, by extension. Android doesn't list raw
         * E-AC-3 (Media3 reads it with its AC-3 reader), Monkey's Audio and
         * WavPack (the app's own readers, [ApeExtractor] and
         * [WavPackExtractor]), and WebM (Android files it as video; an
         * audio-only one is music), so they come only from picked folders.
         */
        val MUSIC_TYPES = setOf(
            "mp3", "m4a", "m4b", "aac", "flac", "ogg", "oga", "opus", "wav", "mka", "ac3", "amr", "awb",
            "eac3", "ec3", "ape", "wv", "webm", "weba",
        )

        private const val CUE_TYPE = "cue"

        private val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )

        /**
         * An album id for the songs of one [album] in one folder, as Android
         * groups albums: a folder with two albums holds two. Below zero, so it
         * never meets one of MediaStore's (which count up from 1), and the same
         * on every scan.
         */
        internal fun folderAlbumId(folderPath: String, album: String?): Long =
            -1L - ("$folderPath/${album.orEmpty()}".hashCode().toLong() and 0x7fffffffL)
    }
}

/** What [Folders.files] found: the music Android doesn't list, and the cue sheets. */
data class FolderFiles(val music: List<ScannedFile>, val cues: List<Cue>) {
    /** A .cue file: its path in the songs' form (see SongEntity.path), address, size and last change. */
    data class Cue(val path: String, val documentUri: String, val sizeBytes: Long, val modifiedSec: Long)
}

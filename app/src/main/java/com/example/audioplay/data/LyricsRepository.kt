package com.example.audioplay.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.inspector.MetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Finds a song's lyrics on the phone: in a .lrc file beside it (same name),
 * or in the song file's own tags. Synced lyrics win over plain ones; between
 * two of a kind, the .lrc file (it's what the user added).
 *
 * From Android 10 the music permission doesn't cover .lrc files, so the user
 * picks the folders they're in ([folders]), through Android's folder picker.
 * Before that, the storage permission covers them.
 */
class LyricsRepository(private val context: Context, private val songs: SongRepository) {

    private val resolver = context.contentResolver

    /** Folders the user let us read .lrc files from (Android 10+). */
    private val _folders = MutableStateFlow(grantedFolders())
    val folders: StateFlow<List<Uri>> = _folders.asStateFlow()

    /** Whether .lrc files need folders picked (Android 10+). */
    val needsFolders: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /**
     * Keeps read access to [tree]. false when Android won't keep it: a folder
     * from an app that doesn't offer lasting access, or too many kept already.
     */
    fun addFolder(tree: Uri): Boolean {
        val kept = try {
            resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (_: SecurityException) {
            false
        }
        _folders.value = grantedFolders()
        return kept
    }

    fun removeFolder(tree: Uri) {
        try {
            resolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Already gone (revoked in system settings): nothing to release.
        }
        _folders.value = grantedFolders()
    }

    private fun grantedFolders(): List<Uri> =
        resolver.persistedUriPermissions
            .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .map { it.uri }

    /** The song's lyrics, or null if it has none. */
    suspend fun lyrics(songKey: String, uri: Uri): Lyrics? = withContext(Dispatchers.IO) {
        val sidecar = songs.file(songKey)?.path?.let(::sidecar)?.let(Lyrics::parse)
        if (sidecar is Lyrics.Synced) return@withContext sidecar
        val embedded = embedded(uri)?.let(Lyrics::parse)
        if (embedded is Lyrics.Synced) embedded else sidecar ?: embedded
    }

    private fun readLyricsFile(input: InputStream) = TextFiles.read(input, Lyrics.MAX_FILE_BYTES)

    /** The .lrc file next to the song at [path] (as SongRepository stores it), as text. */
    private fun sidecar(path: String): String? {
        val base = path.substringBeforeLast('.', path)
        val names = listOf("$base.lrc", "$base.LRC")
        if (!needsFolders) {
            // Before Android 10 the path is the file's real one.
            val file = names.map(::File).firstOrNull { it.isFile } ?: return null
            return try {
                file.inputStream().use(::readLyricsFile)
            } catch (_: IOException) {
                null
            }
        }
        for (name in names) {
            val docId = StoragePaths.documentId(name)
            for (tree in _folders.value) {
                if (tree.authority != EXTERNAL_STORAGE) continue
                val treeId = DocumentsContract.getTreeDocumentId(tree)
                if (!docId.startsWith(if (treeId.endsWith(":")) treeId else "$treeId/")) continue
                val doc = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
                val text = try {
                    resolver.openInputStream(doc)?.use(::readLyricsFile)
                } catch (_: IOException) {
                    null // no such file in this folder (FileNotFoundException), or unreadable
                } catch (_: SecurityException) {
                    null // the folder's access was revoked
                }
                if (text != null) return text
            }
        }
        return null
    }

    /**
     * Lyrics in the song's tags: ID3 USLT (MP3), ©lyr (MP4, which Media3
     * reports as USLT too), a LYRICS text frame, or a Vorbis LYRICS comment
     * (FLAC, Ogg, Opus).
     */
    @OptIn(UnstableApi::class)
    private suspend fun embedded(uri: Uri): String? {
        val groups = try {
            MetadataRetriever.Builder(context, MediaItem.fromUri(uri)).build().use {
                it.retrieveTrackGroups().await()
            }
        } catch (_: IOException) {
            // Media3 reports an unreadable or malformed file as an IOException.
            return null
        }
        for (g in 0 until groups.length) {
            val group = groups[g]
            for (t in 0 until group.length) {
                val metadata = group.getFormat(t).metadata ?: continue
                for (e in 0 until metadata.length()) {
                    val text = when (val entry = metadata[e]) {
                        is BinaryFrame -> if (entry.id == "USLT") Lyrics.usltText(entry.data) else null
                        is TextInformationFrame -> when {
                            entry.id == "USLT" -> entry.values.firstOrNull()
                            entry.id == "TXXX" && entry.description?.uppercase() in LYRICS_KEYS -> entry.values.firstOrNull()
                            else -> null
                        }
                        is VorbisComment -> if (entry.key.uppercase() in LYRICS_KEYS) entry.value else null
                        else -> null
                    }
                    if (!text.isNullOrBlank()) return text
                }
            }
        }
        return null
    }

    private companion object {
        const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"
        val LYRICS_KEYS = setOf("LYRICS", "UNSYNCEDLYRICS")
    }
}

package com.example.audioplay.data

import android.content.Context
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
 * From Android 10 the music permission doesn't cover .lrc files: they're
 * read from the folders the user picked (see [Folders]). Before that, the
 * storage permission covers them, if given; else the folders do too.
 */
class LyricsRepository(
    private val context: Context,
    private val songs: SongRepository,
    private val folders: Folders,
    private val paths: StoragePaths,
) {

    private val resolver = context.contentResolver

    /** Whether a stored path is the file's real one, readable with the storage permission (before Android 10). */
    private val realPaths: Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    /**
     * The song's lyrics, or null if it has none. For one track of an album
     * kept as one file (see CueTracks), the album file's lyrics are the whole
     * album's: its synced lines during the track, timed from the track's
     * start; plain words can't be told apart by track, so none.
     */
    suspend fun lyrics(songKey: String, uri: Uri): Lyrics? = withContext(Dispatchers.IO) {
        val file = songs.file(songKey)
        val found = run {
            val sidecar = file?.path?.let(::sidecar)?.let(Lyrics::parse)
            if (sidecar is Lyrics.Synced) return@run sidecar
            val embedded = embedded(uri)?.let(Lyrics::parse)
            if (embedded is Lyrics.Synced) embedded else sidecar ?: embedded
        }
        if (file?.cueTrack == null) found else (found as? Lyrics.Synced)?.part(file.startMs, file.endMs)
    }

    private fun readLyricsFile(input: InputStream) = TextFiles.read(input, Lyrics.MAX_FILE_BYTES)

    /** The .lrc file next to the song at [path] (as SongRepository stores it), as text. */
    private fun sidecar(path: String): String? {
        val base = path.substringBeforeLast('.', path)
        val names = listOf("$base.lrc", "$base.LRC")
        if (realPaths) {
            // Without the storage permission the file can't be seen this way:
            // then the picked folders are tried.
            val file = names.map(::File).firstOrNull { it.isFile }
            val text = try {
                file?.inputStream()?.use(::readLyricsFile)
            } catch (_: IOException) {
                null
            }
            if (text != null) return text
        }
        for (name in names) {
            val docId = paths.documentId(name)
            for (tree in folders.list.value) {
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
                } catch (_: IllegalArgumentException) {
                    null // Android's storage provider reports a missing file this way too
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

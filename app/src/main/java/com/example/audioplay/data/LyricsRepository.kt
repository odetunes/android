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
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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
        runCatching { resolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        _folders.value = grantedFolders()
    }

    private fun grantedFolders(): List<Uri> =
        resolver.persistedUriPermissions
            .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .map { it.uri }

    /** The song's lyrics, or null if it has none. */
    suspend fun lyrics(songKey: String, uri: Uri): Lyrics? = withContext(Dispatchers.IO) {
        val sidecar = songs.file(songKey)?.path?.let { runCatching { sidecar(it) }.getOrNull() }?.let(Lyrics::parse)
        if (sidecar is Lyrics.Synced) return@withContext sidecar
        val embedded = runCatching { embedded(uri) }.getOrNull()?.let(Lyrics::parse)
        if (embedded is Lyrics.Synced) embedded else sidecar ?: embedded
    }

    private fun readLyricsFile(input: InputStream) = TextFiles.read(input, Lyrics.MAX_FILE_BYTES)

    /** The .lrc file next to the song at [path] (as SongRepository stores it), as text. */
    private fun sidecar(path: String): String? {
        val base = path.substringBeforeLast('.', path)
        val names = listOf("$base.lrc", "$base.LRC")
        if (!needsFolders) {
            // Before Android 10 the path is the file's real one.
            return names.map(::File).firstOrNull { it.isFile }?.let { file -> runCatching { file.inputStream().use(::readLyricsFile) }.getOrNull() }
        }
        // "external_primary/Music/a.lrc" → Android's file screens' id "primary:Music/a.lrc".
        val volume = path.substringBefore('/')
        val root = if (volume == "external_primary") "primary" else volume.uppercase()
        for (name in names) {
            val docId = "$root:${name.substringAfter('/')}"
            for (tree in _folders.value) {
                if (tree.authority != EXTERNAL_STORAGE) continue
                val treeId = DocumentsContract.getTreeDocumentId(tree)
                if (!docId.startsWith(if (treeId.endsWith(":")) treeId else "$treeId/")) continue
                val doc = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
                val text = runCatching { resolver.openInputStream(doc)?.use(::readLyricsFile) }.getOrNull()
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
        val groups = MetadataRetriever.Builder(context, MediaItem.fromUri(uri)).build().use {
            it.retrieveTrackGroups().await()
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

/** Waits for the future without blocking the thread; cancelling cancels it. */
private suspend fun <T> ListenableFuture<T>.await(): T = suspendCancellableCoroutine { cont ->
    addListener({
        try {
            cont.resume(get())
        } catch (e: java.util.concurrent.ExecutionException) {
            cont.resumeWithException(e.cause ?: e)
        } catch (e: java.util.concurrent.CancellationException) {
            cont.cancel(e)
        }
    }, MoreExecutors.directExecutor())
    cont.invokeOnCancellation { cancel(true) }
}

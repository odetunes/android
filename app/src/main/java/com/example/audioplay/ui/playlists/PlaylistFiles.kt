package com.example.audioplay.ui.playlists

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.WorkerThread
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.example.audioplay.R
import com.example.audioplay.data.M3u
import com.example.audioplay.data.TextFiles
import com.example.audioplay.ui.common.count
import com.example.audioplay.ui.common.formatCount
import com.example.audioplay.ui.navigation.PlaylistRoute
import com.example.audioplay.ui.navigation.Route
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Exporting a playlist to an M3U file, and importing one, through Android's file screens. */
@Stable
class PlaylistFiles internal constructor(val export: (playlistId: Long, name: String) -> Unit, val import: () -> Unit)

/**
 * Export and import of M3U playlists. Android's own screens pick where to
 * save and what to open, so no storage permission is needed. Export writes
 * the songs shown in the playlist; import makes a new playlist, named after
 * the file, of the songs it lists that are on this phone, then opens it.
 * [tell] reports how it went.
 */
@Composable
fun rememberPlaylistFiles(viewModel: PlaylistsViewModel, onOpen: (Route) -> Unit, tell: (String) -> Unit): PlaylistFiles {
    val context = LocalContext.current
    // Texts from the composition's resources: they follow a change of the app's language.
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    val currentTell by rememberUpdatedState(tell)
    val currentOnOpen by rememberUpdatedState(onOpen)
    // The playlist being exported while the save screen is up (kept if the app is recreated meanwhile).
    var exporting by rememberSaveable { mutableStateOf<Long?>(null) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(M3U_TYPE)) { uri ->
        val id = exporting ?: return@rememberLauncherForActivityResult
        exporting = null
        if (uri == null) return@rememberLauncherForActivityResult // cancelled
        scope.launch {
            val saved = try {
                val text = viewModel.exportM3u(id)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            currentTell(res.getString(if (saved) R.string.playlist_exported else R.string.playlist_export_failed))
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult // cancelled
        scope.launch {
            // Each way it can fail says what went wrong: the file couldn't be
            // read, isn't a playlist, or saving the playlist failed.
            val (name, text) = try {
                // Both read from the file's provider, off the main thread.
                withContext(Dispatchers.IO) {
                    (playlistName(context, uri) ?: res.getString(R.string.playlist_imported_name)) to
                        context.contentResolver.openInputStream(uri)?.use { TextFiles.read(it, M3u.MAX_FILE_BYTES) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                currentTell(res.getString(R.string.backup_read_failed))
                return@launch
            }
            val result = try {
                text?.let { viewModel.importM3u(name, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                currentTell(res.getString(R.string.playlist_import_failed))
                return@launch
            }
            when {
                result == null -> currentTell(res.getString(R.string.playlist_file_not_playlist))
                result.playlistId == null -> currentTell(res.getString(R.string.playlist_import_none_found))
                else -> {
                    currentOnOpen(PlaylistRoute(result.playlistId, result.name))
                    currentTell(
                        if (result.found == result.listed) {
                            res.count(R.plurals.playlist_imported_all, result.listed)
                        } else {
                            res.getQuantityString(
                                R.plurals.playlist_imported_some,
                                result.listed,
                                formatCount(result.found),
                                formatCount(result.listed),
                            )
                        },
                    )
                }
            }
        }
    }

    return remember(save, open) {
        PlaylistFiles(
            export = { id, name ->
                exporting = id
                save.launch("$name.m3u8")
            },
            import = { open.launch(OPEN_TYPES) },
        )
    }
}

/**
 * The file's name without its extension ("Road trip.m3u8" → "Road trip"), or
 * null when it has none. Queries the file's provider: not on the main thread.
 */
@WorkerThread
private fun playlistName(context: Context, uri: Uri): String? {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
    return name?.substringBeforeLast('.')?.ifBlank { null }
}

private const val M3U_TYPE = "audio/x-mpegurl"

/**
 * What the open screen offers: M3U under its usual types, and plain text and
 * unknown files, which is how many file managers label .m3u files.
 */
private val OPEN_TYPES = arrayOf(
    M3U_TYPE, "audio/mpegurl", "application/x-mpegurl", "application/vnd.apple.mpegurl",
    "text/plain", "application/octet-stream",
)

package com.example.audioplay.ui.songs

import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.ui.common.ConfirmDialog
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.library.LibraryViewModel
import kotlinx.coroutines.launch

/** How a delete ended. */
enum class DeleteResult { TRASHED, DELETED, CANCELLED, FAILED }

/**
 * Deletes [songs]' files, asking the user the way their Android version
 * requires. Show it while a delete is wanted; it calls [onFinished] once,
 * with how it ended and, for FAILED, how many songs couldn't be deleted.
 *
 * Since Android 10, apps can't change other apps' media files on their own;
 * the system asks the user. So:
 * - **Android 11+**: the system's trash request, for all the songs at once.
 *   Its dialog is the confirmation, and the files can be restored from the
 *   trash for 30 days.
 * - **Android 10**: our confirmation, then the deletes; for another app's
 *   file the system throws RecoverableSecurityException, whose action asks
 *   the user for access, after which we delete it again and go on.
 * - **Android 9 and earlier**: our confirmation, then the storage write
 *   permission if not yet granted, then the deletes.
 * - **A song from a picked folder** (one Android doesn't list; see Folders),
 *   on any version: our confirmation, then the delete, through the folder's
 *   access. Android's trash only takes files it lists; with others, the
 *   trash request comes after our confirmation, then these deletes.
 * - **A track of an album kept as one file** (see Song.isCueTrack): the
 *   whole album file goes, with its .cue file. Our confirmation says so
 *   first, on every version; then the steps above, once per file.
 *
 * Either way the library rescans, and the playback service drops the songs
 * from the queue.
 */
@Composable
fun DeleteSongFlow(
    songs: List<Song>,
    library: LibraryViewModel,
    onFinished: (result: DeleteResult, failed: Int) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val flowKey = songs.joinToString { it.key }
    val canTrash = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    // Android's trash takes what it lists; the rest are ours to delete, one
    // file at a time (an album file's tracks together).
    val toTrash = remember(flowKey) { if (canTrash) songs.filterNot { it.fromFolder } else emptyList() }
    val files = remember(flowKey) { songs.filterNot { it in toTrash }.groupBy { it.uri }.values.toList() }
    // The system's trash dialog names only files: an album file's other
    // tracks, and deletes it can't undo, are ours to warn of first.
    val needsConfirm = toTrash.isEmpty() || files.isNotEmpty() || songs.any { it.isCueTrack }

    // Saveable: survive rotation while a system dialog is open.
    var confirmed by rememberSaveable(flowKey) { mutableStateOf(false) }
    var trashed by rememberSaveable(flowKey) { mutableStateOf(false) }
    // The next file to delete, and how the songs before it went.
    var next by rememberSaveable(flowKey) { mutableIntStateOf(0) }
    var deleted by rememberSaveable(flowKey) { mutableIntStateOf(0) }
    var failed by rememberSaveable(flowKey) { mutableIntStateOf(0) }

    fun finish(cancelled: Boolean = false) = onFinished(
        when {
            failed > 0 -> DeleteResult.FAILED
            deleted > 0 -> DeleteResult.DELETED // can't be undone, even with some in the trash
            trashed -> DeleteResult.TRASHED
            cancelled -> DeleteResult.CANCELLED
            else -> DeleteResult.FAILED
        },
        failed,
    )

    /**
     * Deletes [files] from [next] on. On Android 10, a file of another app's
     * stops here to ask the user (the system dialog's answer goes on from it).
     */
    lateinit var deleteRest: () -> Unit
    // A system dialog launched from an IntentSender; RESULT_OK = the user agreed.
    val systemDialog = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val agreed = result.resultCode == Activity.RESULT_OK
        when {
            !agreed -> finish(cancelled = true)
            canTrash -> scope.launch { // the system trashed them; their .cue files are ours
                toTrash.filter { it.cueUri != null }.distinctBy { it.cueUri }.forEach { library.deleteCueFile(it) }
                trashed = true
                deleteRest()
            }
            else -> deleteRest() // Android 10: access granted, now delete it and go on
        }
    }
    deleteRest = {
        scope.launch {
            while (next < files.size) {
                val file = files[next]
                try {
                    if (library.deleteFile(file.first())) deleted += file.size else failed += file.size
                } catch (e: SecurityException) {
                    val ask = if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) askUserFor(e) else null
                    if (ask != null) {
                        systemDialog.launch(IntentSenderRequest.Builder(ask).build())
                        return@launch
                    }
                    Log.w(TAG, "Delete refused", e)
                    failed += file.size
                }
                next++
            }
            finish()
        }
    }
    val writePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) deleteRest() else onFinished(DeleteResult.CANCELLED, 0)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && toTrash.isNotEmpty() && (confirmed || !needsConfirm)) {
        // Once: after a rotation the system dialog is still open, and its
        // result comes back to this flow's launcher.
        var launched by rememberSaveable(flowKey) { mutableStateOf(false) }
        LaunchedEffect(flowKey) {
            if (launched) return@LaunchedEffect
            launched = true
            val request = library.trashRequest(toTrash.distinctBy { it.uri })
            systemDialog.launch(IntentSenderRequest.Builder(request.intentSender).build())
        }
        return
    }

    if (!confirmed) {
        val one = songs.singleOrNull()
        val count = LocalResources.current.songCount(songs.size)
        ConfirmDialog(
            title = when {
                one == null -> stringResource(R.string.selection_delete_songs_title, count)
                one.isCueTrack -> stringResource(R.string.song_delete_album_title)
                else -> stringResource(R.string.song_delete_title)
            },
            text = when {
                one == null && songs.any { it.isCueTrack } -> stringResource(R.string.selection_delete_albums_text)
                one == null -> stringResource(R.string.selection_delete_songs_text)
                one.isCueTrack -> stringResource(R.string.song_delete_album_text, one.title, one.album ?: stringResource(R.string.unknown_album))
                else -> stringResource(R.string.song_delete_text, one.title)
            },
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                confirmed = true
                when {
                    toTrash.isNotEmpty() -> Unit // the trash request above, now confirmed; then the rest
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q || hasWritePermission(context) -> deleteRest()
                    songs.all { it.fromFolder } -> deleteRest() // the folder's access is enough
                    else -> writePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            },
            onDismiss = { onFinished(DeleteResult.CANCELLED, 0) },
        )
    }
}

/** Android 10: the system dialog that asks the user for access to another app's file, if [e] offers one. */
@RequiresApi(Build.VERSION_CODES.Q)
private fun askUserFor(e: SecurityException): IntentSender? =
    (e as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender

private fun hasWritePermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

private const val TAG = "DeleteSongFlow"

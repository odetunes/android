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
 *
 * Either way MediaStore reports the change, the library rescans, and the
 * playback service drops the songs from the queue.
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
    // Saveable: survive rotation while a system dialog is open.
    var confirmed by rememberSaveable(flowKey) { mutableStateOf(false) }
    // The next song to delete, and how the ones before it went.
    var next by rememberSaveable(flowKey) { mutableIntStateOf(0) }
    var deleted by rememberSaveable(flowKey) { mutableIntStateOf(0) }
    var failed by rememberSaveable(flowKey) { mutableIntStateOf(0) }

    fun finish(cancelled: Boolean = false) = onFinished(
        when {
            failed > 0 -> DeleteResult.FAILED
            deleted > 0 -> DeleteResult.DELETED
            cancelled -> DeleteResult.CANCELLED
            else -> DeleteResult.FAILED
        },
        failed,
    )

    // A system dialog launched from an IntentSender; RESULT_OK = the user agreed.
    lateinit var deleteRest: () -> Unit
    val systemDialog = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val agreed = result.resultCode == Activity.RESULT_OK
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> onFinished(if (agreed) DeleteResult.TRASHED else DeleteResult.CANCELLED, 0) // the system did it
            !agreed -> finish(cancelled = true)
            else -> deleteRest() // Android 10: access granted, now delete it and go on
        }
    }

    /**
     * Deletes from [next] on. On Android 10, a file of another app's stops
     * here to ask the user (the system dialog's answer goes on from it).
     */
    deleteRest = {
        scope.launch {
            while (next < songs.size) {
                try {
                    if (library.deleteFile(songs[next])) deleted++ else failed++
                } catch (e: SecurityException) {
                    val ask = if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) askUserFor(e) else null
                    if (ask != null) {
                        systemDialog.launch(IntentSenderRequest.Builder(ask).build())
                        return@launch
                    }
                    Log.w(TAG, "Delete refused", e)
                    failed++
                }
                next++
            }
            finish()
        }
    }
    val writePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) deleteRest() else onFinished(DeleteResult.CANCELLED, 0)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        // Once: after a rotation the system dialog is still open, and its
        // result comes back to this flow's launcher.
        var launched by rememberSaveable(flowKey) { mutableStateOf(false) }
        LaunchedEffect(flowKey) {
            if (launched) return@LaunchedEffect
            launched = true
            val request = library.trashRequest(songs)
            systemDialog.launch(IntentSenderRequest.Builder(request.intentSender).build())
        }
        return
    }

    if (!confirmed) {
        val one = songs.singleOrNull()
        val count = LocalResources.current.songCount(songs.size)
        ConfirmDialog(
            title = if (one != null) stringResource(R.string.song_delete_title) else stringResource(R.string.selection_delete_songs_title, count),
            text = if (one != null) stringResource(R.string.song_delete_text, one.title) else stringResource(R.string.selection_delete_songs_text),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                confirmed = true
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q || hasWritePermission(context)) {
                    deleteRest()
                } else {
                    writePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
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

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.ui.common.ConfirmDialog
import com.example.audioplay.ui.library.LibraryViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** How a delete ended. */
enum class DeleteResult { TRASHED, DELETED, CANCELLED, FAILED }

/**
 * Deletes [song]'s file, asking the user the way their Android version
 * requires. Show it while a delete is wanted; it calls [onFinished] once.
 *
 * Since Android 10, apps can't change other apps' media files on their own;
 * the system asks the user. So:
 * - **Android 11+**: the system's trash request. Its dialog is the
 *   confirmation, and the file can be restored from the trash for 30 days.
 * - **Android 10**: our confirmation, then the delete; for another app's file
 *   the system throws RecoverableSecurityException, whose action asks the
 *   user for access, after which we delete again.
 * - **Android 9 and earlier**: our confirmation, then the storage write
 *   permission if not yet granted, then the delete.
 *
 * Either way MediaStore reports the change, the library rescans, and the
 * playback service drops the song from the queue.
 */
@Composable
fun DeleteSongFlow(
    song: Song,
    library: LibraryViewModel,
    onFinished: (DeleteResult) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Saveable: survives rotation while a system dialog is open.
    var confirmed by rememberSaveable(song.key) { mutableStateOf(false) }

    fun delete() {
        scope.launch {
            val result = try {
                if (library.deleteFile(song)) DeleteResult.DELETED else DeleteResult.FAILED
            } catch (e: SecurityException) {
                Log.w(TAG, "Delete refused", e)
                DeleteResult.FAILED
            }
            onFinished(result)
        }
    }

    // A system dialog launched from an IntentSender; RESULT_OK = the user agreed.
    val systemDialog = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val agreed = result.resultCode == Activity.RESULT_OK
        when {
            !agreed -> onFinished(DeleteResult.CANCELLED)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> onFinished(DeleteResult.TRASHED) // the system did it
            else -> delete() // Android 10: access granted, now delete
        }
    }
    val writePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) delete() else onFinished(DeleteResult.CANCELLED)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        // Once: after a rotation the system dialog is still open, and its
        // result comes back to this flow's launcher.
        var launched by rememberSaveable(song.key) { mutableStateOf(false) }
        LaunchedEffect(song.key) {
            if (launched) return@LaunchedEffect
            launched = true
            val request = library.trashRequest(song)
            systemDialog.launch(IntentSenderRequest.Builder(request.intentSender).build())
        }
        return
    }

    if (!confirmed) {
        ConfirmDialog(
            title = stringResource(R.string.song_delete_title),
            text = stringResource(R.string.song_delete_text, song.title),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                confirmed = true
                when {
                    Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> deleteOnAndroid10(song, library, scope, onFinished) { sender ->
                        systemDialog.launch(IntentSenderRequest.Builder(sender).build())
                    }
                    hasWritePermission(context) -> delete()
                    else -> writePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            },
            onDismiss = { onFinished(DeleteResult.CANCELLED) },
        )
    }
}

private fun hasWritePermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

/** Tries the delete; if the system wants the user's OK first, hands its dialog to [askUser]. */
@RequiresApi(Build.VERSION_CODES.Q)
private fun deleteOnAndroid10(
    song: Song,
    library: LibraryViewModel,
    scope: CoroutineScope,
    onFinished: (DeleteResult) -> Unit,
    askUser: (IntentSender) -> Unit,
) {
    scope.launch {
        try {
            onFinished(if (library.deleteFile(song)) DeleteResult.DELETED else DeleteResult.FAILED)
        } catch (e: SecurityException) {
            val recoverable = e as? RecoverableSecurityException
            if (recoverable != null) {
                askUser(recoverable.userAction.actionIntent.intentSender)
            } else {
                Log.w(TAG, "Delete refused", e)
                onFinished(DeleteResult.FAILED)
            }
        }
    }
}

private const val TAG = "DeleteSongFlow"

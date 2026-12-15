package com.example.audioplay.ui.library

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.audioplay.R
import com.example.audioplay.data.AUDIO_PERMISSION
import com.example.audioplay.data.canReadMusicList

/**
 * Reports whether the app may read the music library, on every resume: the
 * user may have granted or revoked access in system Settings meanwhile.
 */
@Composable
fun AudioPermissionEffect(onChecked: (Boolean) -> Unit) {
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        onChecked(canReadMusicList(context))
        onPauseOrDispose { }
    }
}

/**
 * Asking Android for the music permission ([ask]). After a refusal, Android
 * stops showing its dialog once shouldShowRequestPermissionRationale turns
 * false ("don't ask again", or a second refusal): [blocked], and from then on
 * only Android's settings can grant it ([openSettings]). Whether it was
 * granted is seen on the next resume (see AudioPermissionEffect).
 */
class MusicAccessRequest(val blocked: Boolean, val ask: () -> Unit, val openSettings: () -> Unit)

@Composable
fun rememberMusicAccessRequest(onResult: (Boolean) -> Unit = {}): MusicAccessRequest {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var blocked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onResult(granted)
        if (!granted && activity != null) {
            blocked = !ActivityCompat.shouldShowRequestPermissionRationale(activity, AUDIO_PERMISSION)
        }
    }
    return MusicAccessRequest(
        blocked = blocked,
        ask = { launcher.launch(AUDIO_PERMISSION) },
        openSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        },
    )
}

/**
 * Asks for the music permission, or for folders instead: with folders picked
 * and no permission, the library is their music alone (see Folders).
 * [onPickFolder] returns false when Android won't keep access to the folder
 * picked; the screen then says so.
 */
@Composable
fun PermissionPrompt(onResult: (Boolean) -> Unit, onPickFolder: (Uri) -> Boolean, modifier: Modifier = Modifier) {
    val access = rememberMusicAccessRequest(onResult)
    var folderRefused by rememberSaveable { mutableStateOf(false) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) folderRefused = !onPickFolder(tree) // null: cancelled
    }

    Box(
        modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.permission_message, stringResource(R.string.app_name)), textAlign = TextAlign.Center)
            // A fact the user can check (the app has no internet permission),
            // not a bare promise. Keep it true: if the app ever goes online,
            // this text must change in the same release.
            Text(
                stringResource(R.string.permission_privacy, stringResource(R.string.app_name)),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (access.blocked) {
                Text(
                    stringResource(R.string.permission_blocked),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(onClick = access.openSettings) { Text(stringResource(R.string.permission_open_settings)) }
            } else {
                Button(onClick = access.ask) { Text(stringResource(R.string.permission_allow)) }
            }
            TextButton(onClick = { pickFolder.launch(null) }) { Text(stringResource(R.string.permission_choose_folders)) }
            if (folderRefused) {
                Text(
                    stringResource(R.string.folders_refused),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

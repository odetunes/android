package com.example.audioplay.ui.library

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.audioplay.R

/** Android 13 split storage access per media type; older versions use one permission. */
private val AUDIO_PERMISSION =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

/**
 * Reports whether the app may read the music library, on every resume: the
 * user may have granted or revoked access in system Settings meanwhile.
 */
@Composable
fun AudioPermissionEffect(onChecked: (Boolean) -> Unit) {
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        onChecked(ContextCompat.checkSelfPermission(context, AUDIO_PERMISSION) == PackageManager.PERMISSION_GRANTED)
        onPauseOrDispose { }
    }
}

@Composable
fun PermissionPrompt(onResult: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    // After a refusal, Android stops showing the dialog once
    // shouldShowRequestPermissionRationale turns false ("don't ask again", or a
    // second refusal). From then on only system Settings can grant access.
    var blocked by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onResult(granted)
        if (!granted && activity != null) {
            blocked = !ActivityCompat.shouldShowRequestPermissionRationale(activity, AUDIO_PERMISSION)
        }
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
            if (blocked) {
                Text(
                    stringResource(R.string.permission_blocked),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                }) { Text(stringResource(R.string.permission_open_settings)) }
            } else {
                Button(onClick = { launcher.launch(AUDIO_PERMISSION) }) { Text(stringResource(R.string.permission_allow)) }
            }
        }
    }
}

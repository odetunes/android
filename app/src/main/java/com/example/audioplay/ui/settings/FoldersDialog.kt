package com.example.audioplay.ui.settings

import android.content.res.Resources
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.audioplay.R
import com.example.audioplay.data.canReadMusicList
import com.example.audioplay.ui.common.AppDialog
import com.example.audioplay.ui.library.rememberMusicAccessRequest

/**
 * The folders the app may read (see Folders): for music, .lrc lyrics files
 * and cue sheets; without the music permission, their music is the whole
 * library. A folder covers the folders inside it. [onAdd]
 * returns false when Android won't keep access to the folder picked; the
 * dialog then says so.
 */
@Composable
fun FoldersDialog(
    folders: List<Uri>,
    onAdd: (Uri) -> Boolean,
    onRemove: (Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    var refused by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) refused = !onAdd(tree) // null: cancelled
    }
    val res = LocalResources.current
    val context = LocalContext.current
    // Checked again on return from Android's settings or its permission
    // dialog, where it's turned off or on.
    var musicListAllowed by remember { mutableStateOf(canReadMusicList(context)) }
    LifecycleResumeEffect(Unit) {
        musicListAllowed = canReadMusicList(context)
        onPauseOrDispose { }
    }
    val access = rememberMusicAccessRequest()
    AppDialog(
        title = stringResource(R.string.settings_folders_title),
        onDismissRequest = onDismiss,
        text = {
            Text(
                stringResource(R.string.folders_message),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (refused) {
                Text(
                    stringResource(R.string.folders_refused),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            if (folders.isEmpty()) {
                Text(stringResource(R.string.folders_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
            }
            folders.forEach { folder ->
                val name = folderLabel(folder, res)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Icon(painterResource(R.drawable.ic_folder), contentDescription = null)
                    Text(name, modifier = Modifier.weight(1f).padding(start = 16.dp))
                    IconButton(onClick = { onRemove(folder) }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.folders_remove, name))
                    }
                }
            }
            // The way to the other kind of library, either way round.
            if (musicListAllowed && folders.isNotEmpty()) {
                // Only Android can take the permission back: its settings, one tap away.
                Text(
                    stringResource(R.string.folders_only_hint, stringResource(R.string.app_name)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
                TextButton(onClick = access.openSettings) { Text(stringResource(R.string.permission_open_settings)) }
            } else if (!musicListAllowed) {
                // Asked as on the first screen; once Android won't ask again, its settings.
                Text(
                    stringResource(if (access.blocked) R.string.permission_blocked else R.string.folders_all_music_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
                if (access.blocked) {
                    TextButton(onClick = access.openSettings) { Text(stringResource(R.string.permission_open_settings)) }
                } else {
                    TextButton(onClick = access.ask) { Text(stringResource(R.string.permission_allow)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) } },
        dismissButton = { TextButton(onClick = { pick.launch(null) }) { Text(stringResource(R.string.action_add_folder)) } },
    )
}

/** "primary:Music/Live" → "Music/Live"; a whole card → "SD card (1234-ABCD)". */
fun folderLabel(tree: Uri, res: Resources): String {
    val id = try {
        DocumentsContract.getTreeDocumentId(tree)
    } catch (_: IllegalArgumentException) {
        return tree.toString() // not a folder address
    }
    val volume = id.substringBefore(':')
    val path = id.substringAfter(':', "")
    val card = if (volume == "primary") null else res.getString(R.string.folders_sd_card, volume)
    return when {
        path.isEmpty() -> card ?: res.getString(R.string.folders_internal_storage)
        card != null -> "$card/$path"
        else -> path
    }
}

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.ui.common.AppDialog

/**
 * The folders .lrc files are read from. Android 10+ lets an app read files
 * other than music only in folders the user picks; a folder covers the
 * folders inside it. [onAdd] returns false when Android won't keep access
 * to the folder picked; the dialog then says so.
 */
@Composable
fun LyricsFoldersDialog(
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
    AppDialog(
        title = stringResource(R.string.settings_lyrics_folders_title),
        onDismissRequest = onDismiss,
        text = {
            Text(
                stringResource(R.string.lyrics_folders_message),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (refused) {
                Text(
                    stringResource(R.string.lyrics_folders_refused),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            if (folders.isEmpty()) {
                Text(stringResource(R.string.lyrics_folders_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
            }
            folders.forEach { folder ->
                val name = folderLabel(folder, res)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Icon(painterResource(R.drawable.ic_folder), contentDescription = null)
                    Text(name, modifier = Modifier.weight(1f).padding(start = 16.dp))
                    IconButton(onClick = { onRemove(folder) }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.lyrics_folders_remove, name))
                    }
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
    val card = if (volume == "primary") null else res.getString(R.string.lyrics_folders_sd_card, volume)
    return when {
        path.isEmpty() -> card ?: res.getString(R.string.lyrics_folders_internal_storage)
        card != null -> "$card/$path"
        else -> path
    }
}

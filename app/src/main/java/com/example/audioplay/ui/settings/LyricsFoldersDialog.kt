package com.example.audioplay.ui.settings

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.ui.common.BlurBehind

/**
 * The folders .lrc files are read from. Android 10+ lets an app read files
 * other than music only in folders the user picks; a folder covers the
 * folders inside it.
 */
@Composable
fun LyricsFoldersDialog(
    folders: List<Uri>,
    onAdd: (Uri) -> Unit,
    onRemove: (Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        tree?.let(onAdd) // null: cancelled
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { BlurBehind(); Text("Lyrics folders") },
        text = {
            Column {
                Text(
                    "Lyrics in a .lrc file with the same name as the song, in one of these folders " +
                        "(or a folder inside them), show in the player.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (folders.isEmpty()) {
                    Text("No folders yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
                }
                folders.forEach { folder ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Icon(painterResource(R.drawable.ic_folder), contentDescription = null)
                        Text(folderLabel(folder), modifier = Modifier.weight(1f).padding(start = 16.dp))
                        IconButton(onClick = { onRemove(folder) }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = "Remove ${folderLabel(folder)}")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = { TextButton(onClick = { pick.launch(null) }) { Text("Add folder") } },
    )
}

/** "primary:Music/Live" → "Music/Live"; a whole card → "SD card (1234-ABCD)". */
fun folderLabel(tree: Uri): String {
    val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return tree.toString()
    val volume = id.substringBefore(':')
    val path = id.substringAfter(':', "")
    val card = if (volume == "primary") null else "SD card ($volume)"
    return when {
        path.isEmpty() -> card ?: "Internal storage"
        card != null -> "$card/$path"
        else -> path
    }
}

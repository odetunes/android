package com.example.audioplay.ui.songs

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.data.db.PlaylistSummary
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.songCount

/** Picks the playlist to add a song to, or starts a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    playlists: List<PlaylistSummary>,
    onPick: (PlaylistSummary) -> Unit,
    onNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            "Add to playlist",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics { heading() },
        )
        LazyColumn(Modifier.navigationBarsPadding()) {
            item(key = "new") {
                ListItem(
                    onClick = onNew,
                    leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    colors = transparent,
                ) { Text("New playlist") }
            }
            items(playlists, key = { it.playlist.id }) { summary ->
                ListItem(
                    onClick = { onPick(summary) },
                    leadingContent = { Icon(painterResource(R.drawable.ic_queue_music), contentDescription = null) },
                    supportingContent = { Text(songCount(summary.songCount)) },
                    colors = transparent,
                ) { OneLine(summary.playlist.name) }
            }
        }
    }
}

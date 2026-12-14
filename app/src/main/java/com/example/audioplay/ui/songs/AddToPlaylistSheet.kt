package com.example.audioplay.ui.songs

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import com.example.audioplay.ui.common.AppBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.audioplay.R
import com.example.audioplay.data.db.PlaylistSummary
import com.example.audioplay.ui.common.CenteredListItem
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.SheetTitle
import com.example.audioplay.ui.common.SheetTitleDefaults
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
    AppBottomSheet(onDismissRequest = onDismiss) {
        SheetTitle(stringResource(R.string.song_add_to_playlist), Modifier.padding(SheetTitleDefaults.Padding))
        LazyColumn(Modifier.navigationBarsPadding()) {
            item(key = "new") {
                CenteredListItem(
                    onClick = onNew,
                    leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    colors = transparent,
                ) { Text(stringResource(R.string.playlist_new)) }
            }
            items(playlists, key = { it.playlist.id }) { summary ->
                CenteredListItem(
                    onClick = { onPick(summary) },
                    leadingContent = { Icon(painterResource(R.drawable.ic_queue_music), contentDescription = null) },
                    supportingContent = { Text(LocalResources.current.songCount(summary.songCount)) },
                    colors = transparent,
                ) { OneLine(summary.playlist.name) }
            }
        }
    }
}

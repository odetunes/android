package com.example.audioplay.ui.playlists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audioplay.R
import com.example.audioplay.data.PlaylistItem
import com.example.audioplay.data.Song
import com.example.audioplay.ui.common.CenteredMessage
import com.example.audioplay.ui.common.ConfirmDialog
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.LibraryRefresh
import com.example.audioplay.ui.common.NameDialog
import com.example.audioplay.ui.common.RefreshBox
import com.example.audioplay.ui.common.SongRow
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.songs.SongOptionsRequest
import com.example.audioplay.ui.songs.SongPlace
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * One playlist: tap to play from a song, ⋯ or long-press for its options, drag the
 * handle to reorder. The ⋯ menu renames or deletes the playlist.
 */
@Composable
fun PlaylistScreen(
    playlistId: Long,
    initialName: String,
    viewModel: PlaylistsViewModel,
    onBack: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onOptions: (SongOptionsRequest) -> Unit,
    refresh: LibraryRefresh,
) {
    val saved by remember(playlistId) { viewModel.playlistSongs(playlistId) }.collectAsStateWithLifecycle(null)
    val all by viewModel.playlists.collectAsStateWithLifecycle()
    // The name from the database, so a rename shows straight away.
    val name = all.firstOrNull { it.playlist.id == playlistId }?.playlist?.name ?: initialName

    // A local copy that follows the finger during a drag; the database is
    // written once, on drop. A new list from the database replaces it.
    var items by remember(saved) { mutableStateOf(saved.orEmpty()) }
    // The drop handler reads the list as it is at the drop, not as it was
    // when this row was last drawn.
    val latestItems by rememberUpdatedState(items)
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        items = items.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }

    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            DetailTopBar(name, songCount(items.size), onBack) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Playlist options")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                            onClick = { menuOpen = false; renaming = true },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete playlist") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
                            onClick = { menuOpen = false; confirmDelete = true },
                        )
                    }
                }
            }
        },
    ) { padding ->
        RefreshBox(refresh, Modifier.padding(padding)) {
            when {
                saved == null -> Unit // first read still running: nothing, rather than a flash of "empty"
                // In a list so the pull-to-refresh still gets the pull.
                items.isEmpty() -> LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        CenteredMessage(
                            "This playlist is empty. Tap ⋯ on any song and choose Add to playlist.",
                            Modifier.fillParentMaxSize(),
                        )
                    }
                }
                else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(items, key = { _, item -> item.entryId }) { index, item ->
                        ReorderableItem(reorderState, key = item.entryId) {
                            SongRow(
                                song = item.song,
                                onClick = { onPlay(items.map { it.song }, index) },
                                onOptions = {
                                    onOptions(SongOptionsRequest(item.song, SongPlace.Playlist(playlistId, name, item.entryId)))
                                },
                                trailing = {
                                    IconButton(
                                        onClick = {},
                                        modifier = Modifier.draggableHandle(
                                            onDragStopped = { commitMove(viewModel, playlistId, saved.orEmpty(), latestItems, item) },
                                        ),
                                    ) {
                                        Icon(painterResource(R.drawable.ic_drag_handle), contentDescription = "Drag to reorder")
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (renaming) {
        NameDialog(
            title = "Rename playlist",
            confirmLabel = "Rename",
            initial = name,
            onConfirm = { newName ->
                renaming = false
                viewModel.rename(playlistId, newName)
            },
            onDismiss = { renaming = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete “$name”?",
            text = "The playlist is deleted. The songs stay on your device and in your library.",
            confirmLabel = "Delete",
            onConfirm = {
                confirmDelete = false
                viewModel.delete(playlistId)
                onBack()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

/**
 * Saves a drop: the entry now sits after whatever is above it in [items]
 * (nothing = the top). A drop back where it started writes nothing.
 */
private fun commitMove(
    viewModel: PlaylistsViewModel,
    playlistId: Long,
    saved: List<PlaylistItem>,
    items: List<PlaylistItem>,
    moved: PlaylistItem,
) {
    fun above(list: List<PlaylistItem>) = list.indexOfFirst { it.entryId == moved.entryId }
        .takeIf { it >= 0 }?.let { list.getOrNull(it - 1)?.entryId ?: TOP }
    val now = above(items) ?: return
    if (now == above(saved)) return
    viewModel.move(playlistId, moved.entryId, afterEntryId = now.takeIf { it != TOP })
}

/** Stands for "nothing above": entry ids start at 1. */
private const val TOP = -1L

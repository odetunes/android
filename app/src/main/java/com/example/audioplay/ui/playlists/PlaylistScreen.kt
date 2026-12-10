package com.example.audioplay.ui.playlists

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audioplay.R
import com.example.audioplay.data.PlaylistItem
import com.example.audioplay.data.Song
import com.example.audioplay.ui.common.CenteredMessage
import com.example.audioplay.ui.common.ConfirmDialog
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.LibraryRefresh
import com.example.audioplay.ui.common.NameDialog
import com.example.audioplay.ui.common.PlayAllActions
import com.example.audioplay.ui.common.PlayAllButtons
import com.example.audioplay.ui.common.RefreshBox
import com.example.audioplay.ui.common.ReorderHandle
import com.example.audioplay.ui.common.SongRow
import com.example.audioplay.ui.common.pageCoverPadding
import com.example.audioplay.ui.common.rememberButtonsScrolledAway
import com.example.audioplay.ui.common.rememberSongReveal
import com.example.audioplay.ui.common.reorderActions
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.common.songFlash
import com.example.audioplay.ui.navigation.PlaySource
import com.example.audioplay.ui.songs.SongOptionsRequest
import com.example.audioplay.ui.songs.SongPlace
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * One playlist: tap to play from a song, ⋯ or long-press for its options, drag the
 * handle to reorder. The ⋯ menu renames, sets or removes its cover picture, exports (as an M3U file) or
 * deletes the playlist. Play all /
 * Shuffle head the list, and move to the top bar once scrolled away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistScreen(
    playlistId: Long,
    initialName: String,
    viewModel: PlaylistsViewModel,
    onBack: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onPlayAll: (List<Song>, shuffle: Boolean) -> Unit,
    onOptions: (SongOptionsRequest) -> Unit,
    /** With the playlist's current name, for the file. */
    onExport: (name: String) -> Unit,
    refresh: LibraryRefresh,
    /** Shows a short message (e.g. that a picture couldn't be read). */
    onMessage: (String) -> Unit,
) {
    val saved by remember(playlistId) { viewModel.playlistSongs(playlistId) }.collectAsStateWithLifecycle(null)
    val all by viewModel.playlists.collectAsStateWithLifecycle()
    // The name from the database, so a rename shows straight away.
    val playlist = all?.firstOrNull { it.playlist.id == playlistId }?.playlist
    val name = playlist?.name ?: initialName
    val scope = rememberCoroutineScope()
    val coverFailed = stringResource(R.string.playlist_cover_failed)
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picture ->
        if (picture == null) return@rememberLauncherForActivityResult // cancelled
        scope.launch {
            if (!viewModel.setCover(playlistId, picture)) onMessage(coverFailed)
        }
    }

    // A local copy that follows the finger during a drag; the database is
    // written once, on drop. A new list from the database replaces it.
    var items by remember(saved) { mutableStateOf(saved.orEmpty()) }
    // The drop handler reads the list as it is at the drop, not as it was
    // when this row was last drawn.
    val latestItems by rememberUpdatedState(items)
    val listState = rememberLazyListState()
    // By key, not list position: the list's first item is the Play all /
    // Shuffle buttons, so positions are one off from [items] (and the
    // buttons are never a place to drop on).
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val fromIndex = items.indexOfFirst { it.entryId == from.key }
        val toIndex = items.indexOfFirst { it.entryId == to.key }
        if (fromIndex >= 0 && toIndex >= 0) {
            items = items.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        }
    }
    val buttonsAway by rememberButtonsScrolledAway(listState)
    // Where the player leads back to this playlist (see Reveal). Item 0 is the Play all / Shuffle buttons.
    val flash = rememberSongReveal(
        PlaySource.Playlist(playlistId, name),
        listState,
        keys = remember(saved) { saved?.map { it.song.key } },
        firstSongIndex = 1,
    )
    // Tints the top bar while the list is scrolled under it.
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val playAll = { shuffle: Boolean -> onPlayAll(items.map { it.song }, shuffle) }

    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            DetailTopBar(name, LocalResources.current.songCount(items.size), onBack, scrollBehavior) {
                PlayAllActions(visible = buttonsAway && items.isNotEmpty(), onPlayAll = playAll)
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.playlist_options))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_rename)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                            onClick = { menuOpen = false; renaming = true },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.playlist_change_cover)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_image), contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                pickCover.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        )
                        // Only while a chosen picture replaces the automatic cover.
                        if (playlist?.cover != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.playlist_remove_cover)) },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_image_remove), contentDescription = null) },
                                onClick = { menuOpen = false; viewModel.removeCover(playlistId) },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.playlist_export)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_file_upload), contentDescription = null) },
                            onClick = { menuOpen = false; onExport(name) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.playlist_delete)) },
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
                            stringResource(R.string.playlist_empty),
                            Modifier.fillParentMaxSize(),
                        )
                    }
                }
                else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = pageCoverPadding()) {
                    item(key = "header") { PlayAllButtons(playAll) }
                    itemsIndexed(items, key = { _, item -> item.entryId }) { index, item ->
                        ReorderableItem(reorderState, key = item.entryId) {
                            SongRow(
                                song = item.song,
                                onClick = { onPlay(items.map { it.song }, index) },
                                onOptions = {
                                    onOptions(SongOptionsRequest(item.song, SongPlace.Playlist(playlistId, name, item.entryId)))
                                },
                                modifier = Modifier
                                    .songFlash(flash, item.song.key)
                                    .reorderActions(index, items.size) { from, to ->
                                        val moved = items.toMutableList().apply { add(to, removeAt(from)) }
                                        items = moved
                                        commitMove(viewModel, playlistId, saved.orEmpty(), moved, item)
                                    },
                                trailing = {
                                    ReorderHandle(
                                        onDragStopped = { commitMove(viewModel, playlistId, saved.orEmpty(), latestItems, item) },
                                    )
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
            title = stringResource(R.string.playlist_rename_title),
            confirmLabel = stringResource(R.string.action_rename),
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
            title = stringResource(R.string.playlist_delete_title, name),
            text = stringResource(R.string.playlist_delete_text),
            confirmLabel = stringResource(R.string.action_delete),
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

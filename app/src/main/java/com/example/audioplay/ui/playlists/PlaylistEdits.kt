package com.example.audioplay.ui.playlists

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.example.audioplay.R
import com.example.audioplay.data.db.PlaylistEntity
import com.example.audioplay.ui.common.ConfirmDialog
import com.example.audioplay.ui.common.NameDialog
import com.example.audioplay.ui.common.RowMenuItem
import kotlinx.coroutines.launch

/**
 * A playlist's own changes: rename, set or remove its cover picture, export
 * (as an M3U file), delete. Shared by the ⋮ menu on its page and the one on
 * its row in the Playlists tab: [MenuItems] in a menu, [Dialogs] once on the
 * screen. Which playlist a dialog is for is kept through a rotation.
 */
@Stable
class PlaylistEdits internal constructor(
    private val viewModel: PlaylistsViewModel,
    private val pickCover: (playlistId: Long) -> Unit,
    renaming: MutableState<Long?>,
    deleting: MutableState<Long?>,
) {
    private var renaming by renaming
    private var deleting by deleting

    /** The playlist's items, for a menu ([close] closes it). [onExport]: save it as a file. */
    @Composable
    fun MenuItems(playlist: PlaylistEntity, close: () -> Unit, onExport: () -> Unit) {
        RowMenuItem(stringResource(R.string.action_rename), R.drawable.ic_edit, close) { renaming = playlist.id }
        RowMenuItem(stringResource(R.string.playlist_change_cover), R.drawable.ic_image, close) { pickCover(playlist.id) }
        // Only while a chosen picture replaces the automatic cover.
        if (playlist.cover != null) {
            RowMenuItem(stringResource(R.string.playlist_remove_cover), R.drawable.ic_image_remove, close) { viewModel.removeCover(playlist.id) }
        }
        RowMenuItem(stringResource(R.string.playlist_export), R.drawable.ic_file_upload, close, onExport)
        RowMenuItem(stringResource(R.string.playlist_delete), R.drawable.ic_delete, close) { deleting = playlist.id }
    }

    /** Rename and delete's dialogs, for [playlists] (the ones they can be for). [onDeleted]: after a delete. */
    @Composable
    fun Dialogs(playlists: List<PlaylistEntity>, onDeleted: (playlistId: Long) -> Unit = {}) {
        renaming?.let { id ->
            val playlist = playlists.firstOrNull { it.id == id } ?: return@let
            NameDialog(
                title = stringResource(R.string.playlist_rename_title),
                confirmLabel = stringResource(R.string.action_rename),
                initial = playlist.name,
                onConfirm = { newName ->
                    renaming = null
                    viewModel.rename(id, newName)
                },
                onDismiss = { renaming = null },
            )
        }
        deleting?.let { id ->
            val playlist = playlists.firstOrNull { it.id == id } ?: return@let
            ConfirmDialog(
                title = stringResource(R.string.playlist_delete_title, playlist.name),
                text = stringResource(R.string.playlist_delete_text),
                confirmLabel = stringResource(R.string.action_delete),
                onConfirm = {
                    deleting = null
                    viewModel.delete(id)
                    onDeleted(id)
                },
                onDismiss = { deleting = null },
            )
        }
    }
}

/** [onMessage]: shows a short message (a picture that couldn't be read). */
@Composable
fun rememberPlaylistEdits(viewModel: PlaylistsViewModel, onMessage: (String) -> Unit): PlaylistEdits {
    val scope = rememberCoroutineScope()
    val coverFailed = stringResource(R.string.playlist_cover_failed)
    val message by rememberUpdatedState(onMessage)
    val renaming = rememberSaveable { mutableStateOf<Long?>(null) }
    val deleting = rememberSaveable { mutableStateOf<Long?>(null) }
    // The playlist the picture picker is open for (the picker's answer doesn't say).
    var coverFor by rememberSaveable { mutableStateOf<Long?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picture ->
        val id = coverFor ?: return@rememberLauncherForActivityResult
        coverFor = null
        if (picture == null) return@rememberLauncherForActivityResult // cancelled
        scope.launch {
            if (!viewModel.setCover(id, picture)) message(coverFailed)
        }
    }
    return remember(viewModel, picker) {
        PlaylistEdits(
            viewModel,
            pickCover = { id ->
                coverFor = id
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            renaming = renaming,
            deleting = deleting,
        )
    }
}

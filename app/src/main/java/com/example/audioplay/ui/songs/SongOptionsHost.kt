package com.example.audioplay.ui.songs

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.playback.PlaybackConnection
import com.example.audioplay.playback.playNow
import com.example.audioplay.ui.common.NameDialog
import com.example.audioplay.ui.common.shareSongs
import com.example.audioplay.ui.library.LibraryViewModel
import com.example.audioplay.ui.navigation.AlbumRoute
import com.example.audioplay.ui.navigation.ArtistRoute
import com.example.audioplay.ui.navigation.Route
import com.example.audioplay.ui.playlists.PlaylistsViewModel
import com.example.audioplay.ui.selection.Selection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private enum class Stage { OPTIONS, PICK_PLAYLIST, NEW_PLAYLIST, DETAILS, DELETE }

/**
 * Song options, start to finish: the sheet, then whatever an option needs
 * next (pick a playlist, name a new one, confirm a delete), then a short
 * message, with Undo where the change can be undone.
 *
 * Lives once in the app frame; any screen opens it by setting [request].
 * Sections closes it and hands the song to [onSections] (a sheet of its own);
 * Go to album and Go to artist close it and open that page with [onOpen].
 */
@Composable
fun SongOptionsHost(
    request: SongOptionsRequest?,
    onDismiss: () -> Unit,
    connection: PlaybackConnection?,
    library: LibraryViewModel,
    playlists: PlaylistsViewModel,
    snackbar: SnackbarHostState,
    selection: Selection,
    onSections: (Song) -> Unit,
    onOpen: (Route) -> Unit,
) {
    // The app frame's scope: changes and their messages outlive the sheet.
    val scope = rememberCoroutineScope()
    // Undo goes through the connection there is then (it's made anew after a drop).
    val currentConnection by rememberUpdatedState(connection)
    if (request == null) return
    val song = request.song
    var stage by rememberSaveable(request) { mutableStateOf(Stage.OPTIONS) }
    val favorites by playlists.favoriteKeys.collectAsStateWithLifecycle()
    // Messages are shown from callbacks: their texts are looked up there.
    val res = LocalResources.current
    val context = LocalContext.current

    fun tell(text: String, undo: (suspend () -> Unit)? = null) =
        scope.tell(snackbar, text, res.getString(R.string.action_undo), undo)

    when (stage) {
        Stage.OPTIONS -> SongOptionsSheet(
            request = request,
            isFavorite = song.key in favorites,
            onDismiss = onDismiss,
            onAction = { action ->
                when (action) {
                    SongAction.SELECT -> {
                        request.selectIn?.let { selection.start(it.owner, it.key) }
                        onDismiss()
                    }
                    SongAction.PLAY -> {
                        connection?.controller?.playNow(listOf(song))
                        onDismiss()
                    }
                    SongAction.PLAY_NEXT -> {
                        // No player yet: nothing was added, so nothing is said.
                        connection?.let { c ->
                            val added = c.playNext(listOf(song))
                            tell(res.getString(R.string.song_playing_next), added?.let { { currentConnection?.undoAdd(it) } })
                        }
                        onDismiss()
                    }
                    SongAction.ADD_TO_QUEUE -> {
                        connection?.let { c ->
                            val added = c.addToQueue(listOf(song))
                            tell(res.getString(R.string.song_added_to_queue), added?.let { { currentConnection?.undoAdd(it) } })
                        }
                        onDismiss()
                    }
                    SongAction.FAVORITE -> {
                        scope.launch {
                            val added = playlists.toggleFavorite(song)
                            tell(res.getString(if (added) R.string.song_added_favorite else R.string.song_removed_favorite)) { playlists.toggleFavorite(song) }
                        }
                        onDismiss()
                    }
                    SongAction.ADD_TO_PLAYLIST -> stage = Stage.PICK_PLAYLIST
                    SongAction.REMOVE_FROM_PLAYLIST -> {
                        val place = request.place as SongPlace.Playlist
                        scope.launch {
                            val removed = playlists.remove(place.entryId) ?: return@launch
                            tell(res.getString(R.string.song_removed_from, place.name)) { playlists.restore(removed) }
                        }
                        onDismiss()
                    }
                    SongAction.HIDE -> {
                        scope.launch {
                            library.hide(listOf(song))
                            tell(res.getString(R.string.song_excluded)) { library.unhide(listOf(song)) }
                        }
                        onDismiss()
                    }
                    SongAction.UNHIDE -> {
                        scope.launch {
                            library.unhide(listOf(song))
                            tell(res.getString(R.string.song_unexcluded)) { library.hide(listOf(song)) }
                        }
                        onDismiss()
                    }
                    SongAction.SECTIONS -> {
                        onDismiss()
                        onSections(song)
                    }
                    SongAction.GO_TO_ALBUM -> {
                        onDismiss()
                        onOpen(AlbumRoute(song.albumId, song.album))
                    }
                    SongAction.GO_TO_ARTIST -> {
                        onDismiss()
                        onOpen(ArtistRoute(song.artist))
                    }
                    SongAction.SHARE -> {
                        onDismiss()
                        shareSongs(context, listOf(song))
                    }
                    SongAction.DETAILS -> stage = Stage.DETAILS
                    SongAction.DELETE -> stage = Stage.DELETE
                }
            },
        )

        Stage.PICK_PLAYLIST -> {
            val all by playlists.playlists.collectAsStateWithLifecycle()
            AddToPlaylistSheet(
                playlists = all.orEmpty(),
                onPick = { summary ->
                    scope.launch {
                        playlists.add(summary.playlist.id, listOf(song))
                        tell(res.getString(R.string.song_added_to, summary.playlist.name))
                    }
                    onDismiss()
                },
                onNew = { stage = Stage.NEW_PLAYLIST },
                onDismiss = onDismiss,
            )
        }

        Stage.NEW_PLAYLIST -> NameDialog(
            title = stringResource(R.string.playlist_new),
            confirmLabel = stringResource(R.string.action_create),
            onConfirm = { name ->
                scope.launch {
                    playlists.create(name, listOf(song))
                    tell(res.getString(R.string.song_added_to, name))
                }
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        Stage.DETAILS -> SongDetailsDialog(song, library, onDismiss = onDismiss, onCopied = { tell(res.getString(R.string.song_location_copied)) })

        Stage.DELETE -> DeleteSongFlow(listOf(song), library) { result, _ ->
            when (result) {
                DeleteResult.TRASHED -> tell(res.getString(R.string.song_trashed))
                DeleteResult.DELETED -> tell(res.getString(R.string.song_deleted))
                DeleteResult.FAILED -> tell(res.getString(R.string.song_delete_failed))
                DeleteResult.CANCELLED -> Unit
            }
            onDismiss()
        }
    }
}

/**
 * Shows [text], replacing any message on screen; runs [undo] if the user taps
 * Undo ([undoLabel]: that button's text, needed with [undo]).
 */
fun CoroutineScope.tell(
    snackbar: SnackbarHostState,
    text: String,
    undoLabel: String? = null,
    undo: (suspend () -> Unit)? = null,
) {
    launch {
        snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar(
            message = text,
            actionLabel = if (undo != null) undoLabel else null,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) undo?.invoke()
    }
}

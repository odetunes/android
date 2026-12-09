package com.example.audioplay.ui.songs

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audioplay.playback.PlaybackConnection
import com.example.audioplay.playback.playNow
import com.example.audioplay.ui.common.NameDialog
import com.example.audioplay.ui.library.LibraryViewModel
import com.example.audioplay.ui.playlists.PlaylistsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private enum class Stage { OPTIONS, PICK_PLAYLIST, NEW_PLAYLIST, DETAILS, DELETE }

/**
 * Song options, start to finish: the sheet, then whatever an option needs
 * next (pick a playlist, name a new one, confirm a delete), then a short
 * message, with Undo where the change can be undone.
 *
 * Lives once in the app frame; any screen opens it by setting [request].
 */
@Composable
fun SongOptionsHost(
    request: SongOptionsRequest?,
    onDismiss: () -> Unit,
    connection: PlaybackConnection?,
    library: LibraryViewModel,
    playlists: PlaylistsViewModel,
    snackbar: SnackbarHostState,
) {
    // The app frame's scope: changes and their messages outlive the sheet.
    val scope = rememberCoroutineScope()
    if (request == null) return
    val song = request.song
    var stage by rememberSaveable(request) { mutableStateOf(Stage.OPTIONS) }
    val favorites by playlists.favoriteKeys.collectAsStateWithLifecycle()

    fun tell(text: String, undo: (suspend () -> Unit)? = null) = scope.tell(snackbar, text, undo)

    when (stage) {
        Stage.OPTIONS -> SongOptionsSheet(
            request = request,
            isFavorite = song.key in favorites,
            onDismiss = onDismiss,
            onAction = { action ->
                when (action) {
                    SongAction.PLAY -> {
                        connection?.controller?.playNow(listOf(song))
                        onDismiss()
                    }
                    SongAction.PLAY_NEXT -> {
                        connection?.playNext(listOf(song))
                        tell("Playing next")
                        onDismiss()
                    }
                    SongAction.ADD_TO_QUEUE -> {
                        connection?.addToQueue(listOf(song))
                        tell("Added to queue")
                        onDismiss()
                    }
                    SongAction.FAVORITE -> {
                        scope.launch {
                            val added = playlists.toggleFavorite(song)
                            tell(if (added) "Added to Favorite" else "Removed from Favorite") { playlists.toggleFavorite(song) }
                        }
                        onDismiss()
                    }
                    SongAction.ADD_TO_PLAYLIST -> stage = Stage.PICK_PLAYLIST
                    SongAction.REMOVE_FROM_PLAYLIST -> {
                        val place = request.place as SongPlace.Playlist
                        scope.launch {
                            val removed = playlists.remove(place.entryId) ?: return@launch
                            tell("Removed from ${place.name}") { playlists.restore(removed) }
                        }
                        onDismiss()
                    }
                    SongAction.HIDE -> {
                        scope.launch {
                            library.hide(song)
                            tell("Excluded. Find it in Settings → Include & exclude.") { library.unhide(song) }
                        }
                        onDismiss()
                    }
                    SongAction.UNHIDE -> {
                        scope.launch {
                            library.unhide(song)
                            tell("Back in your library") { library.hide(song) }
                        }
                        onDismiss()
                    }
                    SongAction.DETAILS -> stage = Stage.DETAILS
                    SongAction.DELETE -> stage = Stage.DELETE
                }
            },
        )

        Stage.PICK_PLAYLIST -> {
            val all by playlists.playlists.collectAsStateWithLifecycle()
            AddToPlaylistSheet(
                playlists = all,
                onPick = { summary ->
                    scope.launch {
                        playlists.add(summary.playlist.id, listOf(song))
                        tell("Added to ${summary.playlist.name}")
                    }
                    onDismiss()
                },
                onNew = { stage = Stage.NEW_PLAYLIST },
                onDismiss = onDismiss,
            )
        }

        Stage.NEW_PLAYLIST -> NameDialog(
            title = "New playlist",
            confirmLabel = "Create",
            onConfirm = { name ->
                scope.launch {
                    val id = playlists.create(name)
                    playlists.add(id, listOf(song))
                    tell("Added to $name")
                }
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        Stage.DETAILS -> SongDetailsDialog(song, library, onDismiss = onDismiss, onCopied = { tell("Location copied") })

        Stage.DELETE -> DeleteSongFlow(song, library) { result ->
            when (result) {
                DeleteResult.TRASHED -> tell("Moved to trash")
                DeleteResult.DELETED -> tell("Deleted")
                DeleteResult.FAILED -> tell("Couldn't delete this song.")
                DeleteResult.CANCELLED -> Unit
            }
            onDismiss()
        }
    }
}

/** Shows [text], replacing any message on screen; runs [undo] if the user taps Undo. */
fun CoroutineScope.tell(snackbar: SnackbarHostState, text: String, undo: (suspend () -> Unit)? = null) {
    launch {
        snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar(
            message = text,
            actionLabel = if (undo != null) "Undo" else null,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) undo?.invoke()
    }
}

package com.example.audioplay.ui.selection

import android.content.Context
import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.playback.PlaybackConnection
import com.example.audioplay.playback.playAll
import com.example.audioplay.ui.common.ConfirmDialog
import com.example.audioplay.ui.common.MAX_SHARED
import com.example.audioplay.ui.common.NameDialog
import com.example.audioplay.ui.common.count
import com.example.audioplay.ui.common.fadeEdges
import com.example.audioplay.ui.common.planShare
import com.example.audioplay.ui.common.rememberBarBlurStyle
import com.example.audioplay.ui.common.shareSongs
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.library.LibraryViewModel
import com.example.audioplay.ui.player.ISLAND_CORNER
import com.example.audioplay.ui.player.ISLAND_GAP
import com.example.audioplay.ui.player.ISLAND_HEIGHT
import com.example.audioplay.ui.player.ISLAND_MARGIN
import com.example.audioplay.ui.playlists.PlaylistsViewModel
import com.example.audioplay.ui.songs.AddToPlaylistSheet
import com.example.audioplay.ui.songs.DeleteResult
import com.example.audioplay.ui.songs.DeleteSongFlow
import com.example.audioplay.ui.songs.tell
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** What the selection's bar and its ⋯ menu offer. */
enum class SelectionAction {
    PLAY, SHUFFLE, ADD_TO_QUEUE, ADD_TO_PLAYLIST, PLAY_NEXT,
    ADD_FAVORITE, REMOVE_FAVORITE, EXCLUDE, INCLUDE_AGAIN, DELETE,
    REMOVE_FROM_PLAYLIST, SHOW_ONLY_FOLDERS, EXCLUDE_FOLDERS, DELETE_PLAYLISTS,
    REMOVE_FROM_QUEUE, SHARE,
}

/** A step an action waits on, over the list (kept through a rotation). */
internal enum class Stage { NONE, PICK_PLAYLIST, NEW_PLAYLIST, DELETE_SONGS, DELETE_PLAYLISTS }

/**
 * What can be done with the selection, start to finish: the bar's actions,
 * then whatever one needs next (pick a playlist, name a new one, confirm a
 * delete), then a short message, with Undo where the change can be undone.
 * The selection ends once an action is done; cancelled half way, it stays.
 *
 * Lives once in the app frame, as the song options do (SongOptionsHost):
 * [Bar] in the mini player's place, [Steps] over everything.
 */
@Stable
class SelectionActions internal constructor(
    private val selection: Selection,
    private val scope: CoroutineScope,
    private val snackbar: SnackbarHostState,
    private val res: Resources,
    private val context: Context,
    private val library: LibraryViewModel,
    private val playlists: PlaylistsViewModel,
    private val connection: () -> PlaybackConnection?,
    stage: androidx.compose.runtime.MutableState<Stage>,
    deleting: androidx.compose.runtime.MutableState<List<Song>?>,
) {
    private var stage by stage

    /** The songs being deleted: held, as the selection may change under a system dialog. */
    private var deleting by deleting

    private fun tell(text: String, undo: (suspend () -> Unit)? = null) =
        scope.tell(snackbar, text, res.getString(R.string.action_undo), undo)

    /** The ticked rows' songs, in list order, each once (a song in two ticked albums plays once). */
    suspend fun songs(picks: List<Pick> = selection.picks): List<Song> = picks.flatMap { pick ->
        when (pick) {
            is Pick.OneSong -> listOf(pick.song)
            is Pick.Entry -> listOf(pick.song)
            is Pick.Album -> library.albumSongs(pick.albumId).first()
            is Pick.Artist -> library.artistSongs(pick.name).first()
            is Pick.Folder -> library.folderSongs(pick.path).first()
            is Pick.Genre -> library.genreSongs(pick.name).first()
            is Pick.Playlist -> playlists.playlistSongs(pick.id).first().map { it.song }
            is Pick.Queued -> emptyList()
        }
    }.distinctBy { it.key }

    /** The songs' keys; for queue rows, their songs'. */
    private suspend fun songKeys(picks: List<Pick>): List<String> {
        val queued = picks.filterIsInstance<Pick.Queued>()
        return if (queued.isNotEmpty()) queued.map { it.item.songKey }.distinct() else songs(picks).map { it.key }
    }

    fun run(action: SelectionAction) {
        val picks = selection.picks
        if (picks.isEmpty()) return
        when (action) {
            SelectionAction.ADD_TO_PLAYLIST -> stage = Stage.PICK_PLAYLIST
            SelectionAction.DELETE_PLAYLISTS -> stage = Stage.DELETE_PLAYLISTS
            SelectionAction.DELETE -> scope.launch {
                deleting = songs(picks)
                stage = Stage.DELETE_SONGS
            }
            SelectionAction.REMOVE_FROM_QUEUE -> {
                removeFromQueue(picks.filterIsInstance<Pick.Queued>())
                selection.clear()
            }
            SelectionAction.PLAY_NEXT -> {
                if (picks.all { it is Pick.Queued }) {
                    queueNext(picks.filterIsInstance<Pick.Queued>())
                    selection.clear()
                } else {
                    withSongs(picks) { songs ->
                        // No player yet: nothing was added, so nothing is said.
                        val added = (connection() ?: return@withSongs).playNext(songs)
                        tell(res.getString(R.string.song_playing_next), added?.let { { connection()?.undoAdd(it) } })
                    }
                }
            }
            SelectionAction.SHARE -> withSongs(picks) { songs ->
                val plan = planShare(songs)
                if (plan.tooMany) {
                    tell(res.getQuantityString(R.plurals.share_too_many, MAX_SHARED, MAX_SHARED))
                    return@withSongs
                }
                shareSongs(context, plan.files)
                if (plan.skipped > 0) tell(res.getQuantityString(R.plurals.share_skipped_tracks, plan.skipped, plan.skipped))
            }
            SelectionAction.PLAY -> withSongs(picks) { connection()?.controller?.playAll(it, shuffle = false) }
            SelectionAction.SHUFFLE -> withSongs(picks) { connection()?.controller?.playAll(it, shuffle = true) }
            SelectionAction.ADD_TO_QUEUE -> withSongs(picks) { songs ->
                val added = (connection() ?: return@withSongs).addToQueue(songs)
                tell(res.getString(R.string.song_added_to_queue), added?.let { { connection()?.undoAdd(it) } })
            }
            SelectionAction.ADD_FAVORITE, SelectionAction.REMOVE_FAVORITE -> withSongs(picks) { songs ->
                val on = action == SelectionAction.ADD_FAVORITE
                val favorites = playlists.favoriteKeys.value
                // Only those that change, so Undo leaves the others as they were.
                val changing = songs.map { it.key }.filter { (it in favorites) != on }
                playlists.setFavorite(changing, on)
                tell(res.getString(if (on) R.string.song_added_favorite else R.string.song_removed_favorite)) {
                    playlists.setFavorite(changing, !on)
                }
            }
            SelectionAction.EXCLUDE -> withSongs(picks) { songs ->
                library.hide(songs)
                tell(res.getString(R.string.song_excluded)) { library.unhide(songs) }
            }
            SelectionAction.INCLUDE_AGAIN -> withSongs(picks) { songs ->
                library.unhide(songs)
                tell(res.getString(R.string.song_unexcluded)) { library.hide(songs) }
            }
            SelectionAction.REMOVE_FROM_PLAYLIST -> {
                val entries = picks.filterIsInstance<Pick.Entry>()
                selection.clear()
                scope.launch {
                    val removed = entries.mapNotNull { playlists.remove(it.entryId) }
                    if (removed.isEmpty()) return@launch
                    tell(res.getString(R.string.song_removed_from, entries.first().playlistName)) {
                        removed.forEach { playlists.restore(it) }
                    }
                }
            }
            SelectionAction.SHOW_ONLY_FOLDERS, SelectionAction.EXCLUDE_FOLDERS -> {
                val folders = picks.filterIsInstance<Pick.Folder>()
                selection.clear()
                changeFolders(folders.map { it.path to it.name }, showOnly = action == SelectionAction.SHOW_ONLY_FOLDERS)
            }
        }
    }

    /**
     * Shows only, or excludes, [folders] (path to name): from the selection,
     * and from one folder's ⋮ menu.
     */
    fun changeFolders(folders: List<Pair<String, String>>, showOnly: Boolean) {
        scope.launch {
            val paths = folders.map { it.first }
            val before = if (showOnly) library.showOnlyFolders(paths) else library.excludeFolders(paths)
            val one = folders.singleOrNull()?.second
            val text = when {
                one != null && showOnly -> res.getString(R.string.folder_showing_only, one)
                one != null -> res.getString(R.string.folder_excluded, one)
                showOnly -> res.getString(R.string.selection_showing_only, res.count(R.plurals.count_folders, folders.size))
                else -> res.getString(R.string.selection_folders_excluded, res.count(R.plurals.count_folders, folders.size))
            }
            tell(text) { library.restoreFolderRules(before) }
        }
    }

    /** Ends the selection and does [act] with its songs. */
    private fun withSongs(picks: List<Pick>, act: suspend (List<Song>) -> Unit) {
        selection.clear()
        scope.launch {
            val songs = songs(picks)
            if (songs.isNotEmpty()) act(songs)
        }
    }

    /**
     * Takes [picks] out of the queue; Undo puts each back where it was (the
     * one playing, playing again from where it was).
     */
    private fun removeFromQueue(picks: List<Pick.Queued>) {
        val player = connection()?.controller ?: return
        val indices = picks.map { it.item.index }.filter { it < player.mediaItemCount }.distinct().sorted()
        if (indices.isEmpty()) return
        val removed = indices.map { it to player.getMediaItemAt(it) }
        val current = player.currentMediaItemIndex
        val playingFrom = player.currentPosition.takeIf { current in indices }
        // From the end, so the indices before each one still hold.
        indices.asReversed().forEach { player.removeMediaItem(it) }
        tell(res.getString(R.string.song_removed_from, res.getString(R.string.tab_queue))) {
            val now: Player = connection()?.controller ?: return@tell
            // In order, so each goes back to its own place.
            removed.forEach { (at, item) -> now.addMediaItem(at.coerceAtMost(now.mediaItemCount), item) }
            if (playingFrom != null) now.seekTo(current, playingFrom)
        }
    }

    /**
     * Moves [picks] to play right after the song playing (not that song
     * itself), in the order shown. Taken out and put back in, not moved: a
     * moved song keeps its place in a shuffled order, an inserted one goes
     * next (see QueueShuffleOrder).
     */
    private fun queueNext(picks: List<Pick.Queued>) {
        val player = connection()?.controller ?: return
        val current = player.currentMediaItemIndex
        val moving = picks.map { it.item.index }.filter { it != current && it < player.mediaItemCount }.distinct()
        if (moving.isEmpty()) return
        val items = moving.map { player.getMediaItemAt(it) }
        moving.sortedDescending().forEach { player.removeMediaItem(it) }
        player.addMediaItems(player.currentMediaItemIndex + 1, items)
        tell(res.getString(R.string.song_playing_next))
    }

    /**
     * The actions for what's ticked, in an island like the mini player's
     * (which it stands in for): blurring the page behind it through [haze]
     * like the bars, else solid. Icons only (TalkBack reads each name, a long
     * press shows it); sideways scrolling when they don't all fit, faded at
     * whichever end has more.
     */
    @Composable
    fun Bar(bottomInsets: Boolean, haze: HazeState?, modifier: Modifier = Modifier) {
        // While it slides away after the selection ends, it keeps the last
        // selection's actions (pressing one then does nothing: see run).
        var picks by remember { mutableStateOf(selection.picks) }
        if (selection.picks.isNotEmpty()) picks = selection.picks
        if (picks.isEmpty()) return
        val favorites by playlists.favoriteKeys.collectAsStateWithLifecycle()
        val queue = picks.all { it is Pick.Queued }
        // Remove from Favorite only when every ticked song is one already.
        val allFavorite by produceState(false, picks, favorites) {
            value = !queue && songs(picks).let { songs -> songs.isNotEmpty() && songs.all { it.key in favorites } }
        }
        val actions = if (queue) {
            listOf(SelectionAction.REMOVE_FROM_QUEUE, SelectionAction.PLAY_NEXT, SelectionAction.ADD_TO_PLAYLIST)
        } else {
            buildList {
                add(SelectionAction.PLAY)
                add(SelectionAction.SHUFFLE)
                add(SelectionAction.ADD_TO_QUEUE)
                add(SelectionAction.ADD_TO_PLAYLIST)
                add(SelectionAction.PLAY_NEXT)
                add(SelectionAction.SHARE)
                when {
                    picks.all { it is Pick.Folder } -> {
                        add(SelectionAction.SHOW_ONLY_FOLDERS)
                        add(SelectionAction.EXCLUDE_FOLDERS)
                    }
                    picks.all { it is Pick.Playlist } -> add(SelectionAction.DELETE_PLAYLISTS)
                    else -> {
                        add(if (allFavorite) SelectionAction.REMOVE_FAVORITE else SelectionAction.ADD_FAVORITE)
                        if (picks.all { it is Pick.Entry }) add(SelectionAction.REMOVE_FROM_PLAYLIST)
                        add(if (selection.list?.hiddenSongs == true) SelectionAction.INCLUDE_AGAIN else SelectionAction.EXCLUDE)
                        add(SelectionAction.DELETE)
                    }
                }
            }
        }
        val labels = ActionLabels(picks)
        val islandColor = MaterialTheme.colorScheme.secondaryContainer
        val blur = rememberBarBlurStyle(islandColor)
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxWidth()
                .then(if (bottomInsets) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier)
                .padding(horizontal = ISLAND_MARGIN, vertical = ISLAND_GAP),
        ) {
            // All in view, the island is just as wide as they need, in the middle;
            // else it spans the page and they scroll.
            val fits = maxWidth - ISLAND_PADDING * 2 >= BAR_CELL * actions.size
            val scroll = rememberScrollState()
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .then(if (fits) Modifier else Modifier.fillMaxWidth())
                    .heightIn(min = ISLAND_HEIGHT)
                    .clip(RoundedCornerShape(ISLAND_CORNER))
                    .then(if (haze != null) Modifier.hazeBlur(HazeInput.Sources(haze), blur) else Modifier.background(islandColor))
                    .padding(horizontal = ISLAND_PADDING),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (fits) {
                        Modifier
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .fadeEdges(start = { scroll.canScrollBackward }, end = { scroll.canScrollForward })
                            .horizontalScroll(scroll)
                    },
                ) {
                    actions.forEach { action ->
                        val destructive = action == SelectionAction.DELETE || action == SelectionAction.DELETE_PLAYLISTS
                        BarButton(
                            labels.label(action),
                            labels.icon(action),
                            destructive,
                            Modifier.width(BAR_CELL),
                        ) { run(action) }
                    }
                }
            }
        }
    }

    /** What each action is called, and its icon, for [picks]. */
    private inner class ActionLabels(private val picks: List<Pick>) {
        private val one = picks.size == 1

        @Composable
        fun label(action: SelectionAction): String = when (action) {
            SelectionAction.PLAY -> stringResource(R.string.action_play)
            SelectionAction.SHUFFLE -> stringResource(R.string.action_shuffle)
            SelectionAction.ADD_TO_QUEUE -> stringResource(R.string.song_add_to_queue)
            SelectionAction.ADD_TO_PLAYLIST -> stringResource(R.string.song_add_to_playlist)
            SelectionAction.PLAY_NEXT -> stringResource(R.string.song_play_next)
            SelectionAction.ADD_FAVORITE -> stringResource(R.string.song_add_favorite)
            SelectionAction.REMOVE_FAVORITE -> stringResource(R.string.song_remove_favorite)
            SelectionAction.EXCLUDE -> stringResource(R.string.song_exclude)
            SelectionAction.INCLUDE_AGAIN -> stringResource(R.string.song_include_again)
            SelectionAction.DELETE -> stringResource(R.string.song_delete_from_device)
            SelectionAction.REMOVE_FROM_PLAYLIST ->
                stringResource(R.string.song_remove_from_playlist, (picks.first() as Pick.Entry).playlistName)
            SelectionAction.SHOW_ONLY_FOLDERS ->
                stringResource(if (one) R.string.folder_show_only else R.string.selection_show_only_folders)
            SelectionAction.EXCLUDE_FOLDERS ->
                stringResource(if (one) R.string.folder_exclude else R.string.selection_exclude_folders)
            SelectionAction.DELETE_PLAYLISTS ->
                stringResource(if (one) R.string.playlist_delete else R.string.selection_delete_playlists)
            SelectionAction.REMOVE_FROM_QUEUE -> stringResource(R.string.action_remove)
            SelectionAction.SHARE -> stringResource(R.string.action_share)
        }

        fun icon(action: SelectionAction): Int = when (action) {
            SelectionAction.PLAY -> R.drawable.ic_play
            SelectionAction.SHUFFLE -> R.drawable.ic_shuffle
            SelectionAction.ADD_TO_QUEUE -> R.drawable.ic_add_to_queue
            SelectionAction.ADD_TO_PLAYLIST -> R.drawable.ic_playlist_add
            SelectionAction.PLAY_NEXT -> R.drawable.ic_queue_play_next
            SelectionAction.ADD_FAVORITE -> R.drawable.ic_favorite_border
            SelectionAction.REMOVE_FAVORITE -> R.drawable.ic_favorite
            SelectionAction.EXCLUDE, SelectionAction.EXCLUDE_FOLDERS -> R.drawable.ic_visibility_off
            SelectionAction.INCLUDE_AGAIN, SelectionAction.SHOW_ONLY_FOLDERS -> R.drawable.ic_visibility
            SelectionAction.DELETE, SelectionAction.DELETE_PLAYLISTS -> R.drawable.ic_delete
            SelectionAction.REMOVE_FROM_PLAYLIST, SelectionAction.REMOVE_FROM_QUEUE -> R.drawable.ic_playlist_remove
            SelectionAction.SHARE -> R.drawable.ic_share
        }
    }

    /** Whatever an action waits on: the playlist to add to, a new one's name, a delete's confirmation. */
    @Composable
    fun Steps() {
        val done = { stage = Stage.NONE }
        // A selection ended another way (Back, another page) takes its waiting step with it.
        // Not a delete under way: it holds its own songs, and the system may still be asking.
        LaunchedEffect(selection.active) {
            if (!selection.active && stage != Stage.DELETE_SONGS) stage = Stage.NONE
        }
        when (stage) {
            Stage.NONE -> Unit
            Stage.PICK_PLAYLIST -> {
                val all by playlists.playlists.collectAsStateWithLifecycle()
                AddToPlaylistSheet(
                    playlists = all.orEmpty(),
                    onPick = { summary ->
                        val picks = selection.picks
                        done()
                        selection.clear()
                        scope.launch {
                            playlists.addKeys(summary.playlist.id, songKeys(picks))
                            tell(res.getString(R.string.song_added_to, summary.playlist.name))
                        }
                    },
                    onNew = { stage = Stage.NEW_PLAYLIST },
                    onDismiss = done,
                )
            }
            Stage.NEW_PLAYLIST -> NameDialog(
                title = stringResource(R.string.playlist_new),
                confirmLabel = stringResource(R.string.action_create),
                onConfirm = { name ->
                    val picks = selection.picks
                    done()
                    selection.clear()
                    scope.launch {
                        playlists.createWithKeys(name, songKeys(picks))
                        tell(res.getString(R.string.song_added_to, name))
                    }
                },
                onDismiss = done,
            )
            Stage.DELETE_PLAYLISTS -> {
                val picked = selection.picks.filterIsInstance<Pick.Playlist>()
                val one = picked.singleOrNull()
                // Just after a rotation, until the list has said what it shows.
                if (picked.isEmpty()) return
                ConfirmDialog(
                    title = if (one != null) {
                        stringResource(R.string.playlist_delete_title, one.name)
                    } else {
                        stringResource(R.string.selection_delete_playlists_title, LocalResources.current.count(R.plurals.count_playlists, picked.size))
                    },
                    text = stringResource(if (one != null) R.string.playlist_delete_text else R.string.selection_delete_playlists_text),
                    confirmLabel = stringResource(R.string.action_delete),
                    onConfirm = {
                        done()
                        selection.clear()
                        picked.forEach { playlists.delete(it.id) }
                    },
                    onDismiss = done,
                )
            }
            Stage.DELETE_SONGS -> {
                val songs = deleting ?: return
                DeleteSongFlow(songs, library) { result, failed ->
                    deleting = null
                    done()
                    if (result != DeleteResult.CANCELLED) selection.clear()
                    when (result) {
                        DeleteResult.TRASHED -> tell(res.getString(R.string.song_trashed))
                        DeleteResult.DELETED -> tell(res.getString(R.string.song_deleted))
                        DeleteResult.FAILED -> tell(
                            if (songs.size == 1) res.getString(R.string.song_delete_failed)
                            else res.getString(R.string.selection_delete_failed, res.songCount(failed)),
                        )
                        DeleteResult.CANCELLED -> Unit
                    }
                }
            }
        }
    }
}

/** One of the bar's actions: its icon, named for TalkBack and in a tooltip on a long press. Delete is in red. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BarButton(label: String, icon: Int, destructive: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // The box holds the cell's size (a weight in the bar's row), which TooltipBox doesn't pass on.
    Box(modifier, contentAlignment = Alignment.Center) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(label) } },
            state = rememberTooltipState(),
        ) {
            IconButton(onClick = onClick) {
                Icon(
                    painterResource(icon),
                    contentDescription = label,
                    tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

/** Each button's room in the island: a touch target and the space around it. */
private val BAR_CELL = 56.dp

/** Inside the island, before the first button and after the last. */
private val ISLAND_PADDING = 8.dp

/** The selection's actions (see [SelectionActions]), made once in the app frame. */
@Composable
fun rememberSelectionActions(
    selection: Selection,
    snackbar: SnackbarHostState,
    library: LibraryViewModel,
    playlists: PlaylistsViewModel,
    connection: PlaybackConnection?,
): SelectionActions {
    // The app frame's scope: changes and their messages outlive the selection.
    val scope = rememberCoroutineScope()
    val res = LocalResources.current
    val context = LocalContext.current
    // The connection there is when an action runs (it's made anew after a drop).
    val currentConnection by rememberUpdatedState(connection)
    val stage = rememberSaveable { mutableStateOf(Stage.NONE) }
    val deleting = rememberSaveable(
        stateSaver = androidx.compose.runtime.saveable.Saver<List<Song>?, String>(
            save = { songs -> songs?.let { Json.encodeToString(it) } },
            restore = { Json.decodeFromString<List<Song>>(it) },
        ),
    ) { mutableStateOf(null) }
    return remember(selection, scope, snackbar, res, context, library, playlists) {
        SelectionActions(selection, scope, snackbar, res, context, library, playlists, { currentConnection }, stage, deleting)
    }
}

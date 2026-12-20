package com.example.audioplay.ui.songs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import com.example.audioplay.ui.common.AppBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongArt
import com.example.audioplay.ui.common.Artwork
import com.example.audioplay.ui.common.CenteredListItem
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.navigation.PlaySource
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where a song's options were opened from; some options only make sense there. */
@Serializable
sealed interface SongPlace {
    /** Any library list: a tab, an artist, album or folder, search, Favorite, Recent, Top. */
    @Serializable
    data object Library : SongPlace

    /** An excluded song (Settings → Include & exclude): offers Include again instead of Exclude. */
    @Serializable
    data object Hidden : SongPlace

    /** One entry of a playlist: also offers Remove from playlist. */
    @Serializable
    data class Playlist(val playlistId: Long, val name: String, val entryId: Long) : SongPlace
}

/**
 * [selectIn]: the list the song's row is in and the row's key there (see
 * Pick), for Select; null where its row can't be ticked. [from]: the page's
 * own list where the row is on one (an album, an artist...), else null.
 */
@Serializable
data class SongOptionsRequest(
    val song: Song,
    val place: SongPlace = SongPlace.Library,
    val selectIn: SelectIn? = null,
    val from: PlaySource? = null,
) {
    companion object {
        /** Keeps an open song's options open through a rotation (null: none open). */
        val Saver = Saver<SongOptionsRequest?, String>(
            save = { request -> request?.let { Json.encodeToString(it) } },
            restore = { Json.decodeFromString(it) },
        )
    }
}

/** A row to start a selection with: its list ([owner]) and its key there. */
@Serializable
data class SelectIn(val owner: String, val key: String)

enum class SongAction {
    SELECT, PLAY, PLAY_NEXT, ADD_TO_QUEUE, FAVORITE, ADD_TO_PLAYLIST, REMOVE_FROM_PLAYLIST, SECTIONS, HIDE, UNHIDE,
    GO_TO_ALBUM, GO_TO_ARTIST, SHARE, DETAILS, DELETE,
}

/**
 * Go to album and Go to artist: offered when the song has one, except on
 * that album's or artist's own page ([from]), which is already open.
 */
fun goToOptions(song: Song, from: PlaySource?): List<SongAction> = buildList {
    if (song.album != null && !(from is PlaySource.Album && from.albumId == song.albumId)) add(SongAction.GO_TO_ALBUM)
    if (song.artist != null && !(from is PlaySource.Artist && from.name == song.artist)) add(SongAction.GO_TO_ARTIST)
}

/** The options for one song, as a bottom sheet. Only shows them: [onAction] does the work. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongOptionsSheet(
    request: SongOptionsRequest,
    isFavorite: Boolean,
    onAction: (SongAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val song = request.song
    val place = request.place
    // Hidden or fully open, never half-open: the list is short, and a
    // half-open sheet would hide Delete below the fold.
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    AppBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
        ) {
            // Which song this is about.
            CenteredListItem(
                leadingContent = { Artwork(SongArt(song)) },
                supportingContent = { OneLine(listOfNotNull(song.artist, song.album).joinToString(" · ").ifEmpty { stringResource(R.string.unknown_artist) }) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            ) { OneLine(song.title) }
            HorizontalDivider()

            // First: it changes what the whole list does, not something done to this song.
            if (request.selectIn != null) {
                Option(stringResource(R.string.action_select), R.drawable.ic_check) { onAction(SongAction.SELECT) }
            }
            Option(stringResource(R.string.action_play), R.drawable.ic_play) { onAction(SongAction.PLAY) }
            Option(stringResource(R.string.song_play_next), R.drawable.ic_queue_play_next) { onAction(SongAction.PLAY_NEXT) }
            Option(stringResource(R.string.song_add_to_queue), R.drawable.ic_add_to_queue) { onAction(SongAction.ADD_TO_QUEUE) }
            Option(
                stringResource(if (isFavorite) R.string.song_remove_favorite else R.string.song_add_favorite),
                if (isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
            ) { onAction(SongAction.FAVORITE) }
            Option(stringResource(R.string.song_add_to_playlist), R.drawable.ic_playlist_add) { onAction(SongAction.ADD_TO_PLAYLIST) }
            if (place is SongPlace.Playlist) {
                Option(stringResource(R.string.song_remove_from_playlist, place.name), R.drawable.ic_playlist_remove) { onAction(SongAction.REMOVE_FROM_PLAYLIST) }
            }
            Option(stringResource(R.string.sections_title), R.drawable.ic_bookmark) { onAction(SongAction.SECTIONS) }
            if (place == SongPlace.Hidden) {
                Option(stringResource(R.string.song_include_again), R.drawable.ic_visibility) { onAction(SongAction.UNHIDE) }
            } else {
                Option(stringResource(R.string.song_exclude), R.drawable.ic_visibility_off) { onAction(SongAction.HIDE) }
            }
            val goTo = goToOptions(song, request.from)
            if (SongAction.GO_TO_ALBUM in goTo) {
                Option(stringResource(R.string.song_go_to_album), R.drawable.ic_album) { onAction(SongAction.GO_TO_ALBUM) }
            }
            if (SongAction.GO_TO_ARTIST in goTo) {
                Option(stringResource(R.string.song_go_to_artist), R.drawable.ic_person) { onAction(SongAction.GO_TO_ARTIST) }
            }
            // A track of an album kept as one file isn't a file of its own (see planShare).
            if (!song.isCueTrack) {
                Option(stringResource(R.string.action_share), R.drawable.ic_share) { onAction(SongAction.SHARE) }
            }
            Option(stringResource(R.string.song_details), R.drawable.ic_info) { onAction(SongAction.DETAILS) }
            Option(stringResource(R.string.song_delete_from_device), R.drawable.ic_delete, destructive = true) { onAction(SongAction.DELETE) }
        }
    }
}

@Composable
private fun Option(label: String, icon: Int, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    CenteredListItem(
        onClick = onClick,
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = color,
            leadingContentColor = color,
        ),
    ) { OneLine(label) }
}

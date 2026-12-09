package com.example.audioplay.ui.songs

import androidx.compose.foundation.layout.navigationBarsPadding
import com.example.audioplay.ui.common.BlurBehind
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongArt
import com.example.audioplay.ui.common.Artwork
import com.example.audioplay.ui.common.OneLine

/** Where a song's options were opened from; some options only make sense there. */
sealed interface SongPlace {
    /** Any library list: a tab, an artist, album or folder, search, Favorite, Recent, Top. */
    data object Library : SongPlace

    /** An excluded song (Settings → Include & exclude): offers Include again instead of Exclude. */
    data object Hidden : SongPlace

    /** One entry of a playlist: also offers Remove from playlist. */
    data class Playlist(val playlistId: Long, val name: String, val entryId: Long) : SongPlace
}

data class SongOptionsRequest(val song: Song, val place: SongPlace = SongPlace.Library)

enum class SongAction {
    PLAY, PLAY_NEXT, ADD_TO_QUEUE, FAVORITE, ADD_TO_PLAYLIST, REMOVE_FROM_PLAYLIST, HIDE, UNHIDE, DETAILS, DELETE,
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
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        BlurBehind()
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
        ) {
            // Which song this is about.
            ListItem(
                leadingContent = { Artwork(SongArt(song)) },
                supportingContent = { OneLine(listOfNotNull(song.artist, song.album).joinToString(" · ").ifEmpty { "Unknown artist" }) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            ) { OneLine(song.title) }
            HorizontalDivider()

            Option("Play", R.drawable.ic_play) { onAction(SongAction.PLAY) }
            Option("Play next", R.drawable.ic_queue_play_next) { onAction(SongAction.PLAY_NEXT) }
            Option("Add to queue", R.drawable.ic_add_to_queue) { onAction(SongAction.ADD_TO_QUEUE) }
            Option(
                if (isFavorite) "Remove from Favorite" else "Add to Favorite",
                if (isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
            ) { onAction(SongAction.FAVORITE) }
            Option("Add to playlist", R.drawable.ic_playlist_add) { onAction(SongAction.ADD_TO_PLAYLIST) }
            if (place is SongPlace.Playlist) {
                Option("Remove from ${place.name}", R.drawable.ic_playlist_remove) { onAction(SongAction.REMOVE_FROM_PLAYLIST) }
            }
            if (place == SongPlace.Hidden) {
                Option("Include again", R.drawable.ic_visibility) { onAction(SongAction.UNHIDE) }
            } else {
                Option("Exclude", R.drawable.ic_visibility_off) { onAction(SongAction.HIDE) }
            }
            Option("Details", R.drawable.ic_info) { onAction(SongAction.DETAILS) }
            Option("Delete from device", R.drawable.ic_delete, destructive = true) { onAction(SongAction.DELETE) }
        }
    }
}

@Composable
private fun Option(label: String, icon: Int, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    ListItem(
        onClick = onClick,
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = color,
            leadingContentColor = color,
        ),
    ) { OneLine(label) }
}

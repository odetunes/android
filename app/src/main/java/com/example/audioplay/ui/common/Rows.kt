package com.example.audioplay.ui.common

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.audioplay.R
import com.example.audioplay.data.Art
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongArt
import com.example.audioplay.ui.navigation.PlaySource
import com.example.audioplay.ui.selection.Pick
import com.example.audioplay.ui.selection.RowSelect
import com.example.audioplay.ui.selection.SelectionTick
import com.example.audioplay.ui.selection.rememberSelectable
import com.example.audioplay.ui.songs.SelectIn
import java.text.NumberFormat

/**
 * A list of songs; tapping one plays the whole list from that song, a long
 * press opens its options. [header] is the list's first item (e.g. Play all
 * / Shuffle); left out while there are no songs. [songs] null = not read
 * yet: shows nothing, rather than the [empty] message for a moment.
 * Long lists get a fast scroller; [sectionLabel] (see SortOrder.sectionLabel)
 * gives its bubble, e.g. the letter of an A–Z list. [source]: the list this
 * is, for the player to lead back to (see Reveal).
 */
@Composable
fun SongList(
    songs: List<Song>?,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    /** With where Select in the options starts a selection (see SongOptionsRequest). */
    onOptions: (Song, SelectIn) -> Unit,
    /** Names this list in a selection (see rememberSelectable). */
    owner: String,
    modifier: Modifier = Modifier,
    empty: String = stringResource(R.string.common_no_songs),
    state: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null,
    sectionLabel: ((Song) -> String)? = null,
    source: PlaySource? = null,
) {
    // Where the player leads back to this list (see Reveal): the song shown and flashed.
    val keys = remember(songs) { songs?.map { it.key } }
    val flash = rememberSongReveal(source, state, keys, firstSongIndex = if (header != null) 1 else 0)
    val picks = remember(songs) { songs?.map { Pick.OneSong(it) } }
    val selectable = rememberSelectable(owner, picks)
    if (songs.isNullOrEmpty()) {
        // In a list, not on its own: so a pull-to-refresh around it still
        // gets the pull (nothing to pull in a plain message).
        LazyColumn(modifier.fillMaxSize(), contentPadding = pageCoverPadding()) {
            if (songs != null) item { CenteredMessage(empty, Modifier.fillParentMaxSize()) }
        }
        return
    }
    Box(modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = pageCoverPadding()) {
            if (header != null) item(key = "header") { header() }
            // key: keeps each row attached to its song when the list changes
            // (like React keys), so rows aren't rebuilt or mixed up on re-sort.
            itemsIndexed(songs, key = { _, song -> song.key }) { index, song ->
                val pick = picks?.getOrNull(index) ?: Pick.OneSong(song)
                SongRow(
                    song,
                    onClick = { onPlay(songs, index) },
                    onOptions = { onOptions(song, SelectIn(owner, pick.key)) },
                    modifier = Modifier.songFlash(flash, song.key),
                    select = selectable.row(pick),
                )
            }
        }
        val headerCount = if (header != null) 1 else 0
        FastScroller(rememberFastScrollTarget(state)) { index ->
            songs.getOrNull((index - headerCount).coerceAtLeast(0))?.let { sectionLabel?.invoke(it) }
        }
    }
}

/**
 * The key of the song loaded in the player (playing or paused), or null:
 * provided once at the app's top (AppShell) so every song row can mark it
 * without each screen passing it down.
 */
val LocalPlayingSongKey = compositionLocalOf<String?> { null }

/** Whether song rows show the bitrate (Settings). Provided with LocalPlayingSongKey. */
val LocalShowBitrate = compositionLocalOf { true }

/** Whether that song is sounding now (not paused): its mark's bars move. Provided with LocalPlayingSongKey. */
val LocalIsPlaying = compositionLocalOf { false }

/**
 * One song: its title with its length at the line's end, over its artist and
 * album with its bitrate at the end (when known, Android has it from 11 on,
 * and shown: see LocalShowBitrate).
 * Long names are cut off; the numbers never are, and line up down the list.
 * Marked when it's the one in the player (see LocalPlayingSongKey): an
 * accent-coloured title and sound bars on its artwork. Its options open from
 * the ⋯ button or a long press (the same sheet). [trailing] goes before the
 * ⋯ button, e.g. a playlist's drag handle.
 */
@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    /** Its part in its list's selection; null: the list has none (a long press opens the options). */
    select: RowSelect? = null,
) {
    val playing = LocalPlayingSongKey.current == song.key
    val nowPlaying = stringResource(R.string.common_now_playing)
    ListRow(
        onClick = onClick,
        // Without a selection, a shortcut for the ⋯ button. The label names
        // it for TalkBack ("double-tap and hold to Song options").
        onLongClick = onOptions,
        onLongClickLabel = stringResource(R.string.common_song_options),
        select = select,
        modifier = modifier.semantics { if (playing) stateDescription = nowPlaying },
        supporting = {
            OneLine(listOfNotNull(song.artist, song.album).joinToString(" · ").ifEmpty { stringResource(R.string.unknown_artist) })
        },
        headlineEnd = { Text(formatDuration(song.durationMs)) },
        supportingEnd = song.bitrate?.takeIf { LocalShowBitrate.current }?.let { bitrate -> { Text(LocalResources.current.bitrateLabel(bitrate)) } },
        leading = { Artwork(SongArt(song), playing = playing, moving = playing && LocalIsPlaying.current) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // While selecting, no single song's options, and no dragging.
                if (select?.ticked != null) {
                    SelectionTick(select.ticked == true)
                } else {
                    trailing?.invoke()
                    IconButton(onClick = onOptions) {
                        Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.common_options_for, song.title))
                    }
                }
            }
        },
    ) {
        Text(
            song.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (playing) MaterialTheme.colorScheme.primary else Color.Unspecified,
        )
    }
}

/**
 * A row for an artist, album, folder or playlist. Its picture is [art] over
 * [icon], which shows while the picture loads and when there is none; with
 * no [icon], [art] over a music note (see [Artwork]). [trailing] is an icon
 * button (e.g. a folder's ⋯): the row then has little padding on the right,
 * as the button's own space pads that side.
 */
@Composable
fun GroupRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    art: Art? = null,
    icon: Int? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    /** Its part in its list's selection (see SongRow). */
    select: RowSelect? = null,
) {
    ListRow(
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = if (onLongClick != null) stringResource(R.string.common_options) else null,
        select = select,
        // While selecting, no single row's menu: the row's tick in its place.
        trailing = trailing?.let { menu -> { if (select?.ticked != null) SelectionTick(select.ticked == true) else menu() } },
        supporting = subtitle?.let { { OneLine(it) } },
        leading = {
            when {
                icon != null -> Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(icon), contentDescription = null)
                    // Covers the icon once loaded; nothing shows if there's no picture.
                    if (art != null) {
                        AsyncImage(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                else -> Artwork(art)
            }
        },
    ) { OneLine(title) }
}

/**
 * The row SongRow and GroupRow are built on: [leading] (the 48dp artwork or
 * icon), a title over a [supporting] line, each with an optional small number
 * at its end ([headlineEnd], [supportingEnd]: a song's length and bitrate),
 * and [trailing] (e.g. ⋯). Material's list row in its look (text styles, colours, a solid
 * background so a dragged row covers the ones under it), but 64dp tall where
 * Material's is fixed at 72dp: 8dp above and below the artwork.
 *
 * One TalkBack item (clickable merges what's inside); a trailing icon button
 * stays its own. [trailing] ends close to the edge: an icon button's own space
 * pads that side.
 */
@Composable
private fun ListRow(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onLongClickLabel: String?,
    leading: @Composable () -> Unit,
    supporting: (@Composable () -> Unit)?,
    trailing: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    headlineEnd: (@Composable () -> Unit)? = null,
    supportingEnd: (@Composable () -> Unit)? = null,
    select: RowSelect? = null,
    headline: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    // In a list that can select: a long press starts it; while selecting,
    // a tap or a long press ticks or unticks.
    val ticked = select?.ticked
    val selectLabel = stringResource(R.string.action_select)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(if (ticked == true) colors.secondaryContainer else colors.surface)
            .combinedClickable(
                onClick = if (select != null && ticked != null) select.toggle else onClick,
                onLongClick = when {
                    select == null -> onLongClick
                    ticked != null -> select.toggle
                    else -> select.start
                },
                onLongClickLabel = when {
                    select == null -> onLongClickLabel
                    ticked != null -> null
                    else -> selectLabel
                },
            )
            .semantics { if (ticked != null) selected = ticked }
            .padding(start = 16.dp, end = if (trailing != null) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) { leading() }
        Column(Modifier.weight(1f).padding(start = TEXT_GAP, end = if (trailing != null) TRAILING_GAP else 0.dp)) {
            TextLine(headlineEnd) {
                CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
                    ProvideTextStyle(type.bodyLarge, headline)
                }
            }
            if (supporting != null) {
                TextLine(supportingEnd) {
                    CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                        ProvideTextStyle(type.bodyMedium, supporting)
                    }
                }
            }
        }
        if (trailing != null) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                ProvideTextStyle(type.labelSmall, trailing)
            }
        }
    }
}

/**
 * One of a row's text lines: [text] in the room [end] (a small number, as the
 * row's trailing text looks) leaves it, on the same baseline. [end] is
 * measured first, so it's never cut off; the text is.
 */
@Composable
private fun TextLine(end: (@Composable () -> Unit)?, text: @Composable () -> Unit) {
    if (end == null) return text()
    Row {
        Box(Modifier.weight(1f).alignByBaseline()) { text() }
        Box(Modifier.padding(start = TEXT_GAP).alignByBaseline()) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                ProvideTextStyle(MaterialTheme.typography.labelSmall, end)
            }
        }
    }
}

/** Between a row's artwork, its text, and the numbers at the text's end. */
private val TEXT_GAP = 12.dp

/** Between the text and [ListRow]'s trailing button, whose own space around its icon adds to it. */
private val TRAILING_GAP = 4.dp

/**
 * Cover art; the plain [background] (with a note in [noteColor]) shows when
 * there is none. [noteSpaceBelow]: room kept clear under the note (it moves
 * up by half), e.g. where text lies over the artwork's bottom. [playing]:
 * sound bars on it, in place of the music note (over the cover, dimmed so
 * they show on any picture). [moving]: the bars move (the song is sounding, see SoundBars).
 */
@Composable
fun Artwork(
    art: Art?,
    modifier: Modifier = Modifier,
    size: Dp? = 48.dp,
    corner: Dp = 6.dp,
    playing: Boolean = false,
    moving: Boolean = false,
    background: Color = MaterialTheme.colorScheme.surfaceVariant,
    // Muted: a stand-in for a picture, not something to read.
    noteColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = NOTE_ALPHA),
    noteSpaceBelow: Dp = 0.dp,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            // null size: the caller's modifier decides (e.g. a full-width album cover).
            .then(if (size != null) Modifier.size(size) else Modifier)
            .clip(RoundedCornerShape(corner))
            .background(background),
    ) {
        // A music note under the cover: what shows while the cover loads, and
        // for a song that has none. A loaded cover covers it.
        if (!playing) {
            Icon(
                // A plain note: the Library tab's icon (a stack of them) means the library.
                painterResource(R.drawable.ic_music_note),
                contentDescription = null,
                tint = noteColor,
                modifier = Modifier.padding(bottom = noteSpaceBelow).fillMaxSize(NOTE_SIZE),
            )
        }
        AsyncImage(
            model = art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (playing) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)))
            SoundBars(moving, MaterialTheme.colorScheme.primary, Modifier.fillMaxSize(0.5f))
        }
    }
}

/** Top bar for a screen opened from a tab: back, title, and a subtitle (e.g. a count). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailTopBar(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    /** As [BarScaffold] hands it: see-through, with no fill even when the page scrolls under it. */
    look: TopBarLook = TopBarLook.Solid,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        modifier = look.modifier,
        colors = if (look.seeThrough) {
            TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent)
        } else {
            TopAppBarDefaults.topAppBarColors()
        },
        actions = actions,
        scrollBehavior = scrollBehavior,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
            }
        },
        title = {
            Column {
                OneLine(title)
                subtitle?.let {
                    OneLine(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
    )
}

@Composable
fun CenteredMessage(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * A row's trailing ›: tapping the row opens another screen of the app (not
 * a dialog, an action, or a page in the browser). Silent for screen readers:
 * the row already reads as a button.
 */
@Composable
fun OpensPageIcon() {
    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
}

/** Text on one line, cut with "…" when it doesn't fit (a name, a path, a count in a bar). */
@Composable
fun OneLine(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
) {
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style, color = color, modifier = modifier)
}

/**
 * [n] of something, by its plurals [id] (R.plurals.count_albums...): "1 album",
 * "1,248 albums", in the app's language, the number as the phone writes it.
 * On Resources, so it works outside the screens too (the media library tree).
 */
fun Resources.count(@PluralsRes id: Int, n: Int): String = getQuantityString(id, n, formatCount(n))

fun Resources.songCount(n: Int) = count(R.plurals.count_songs, n)

fun Resources.secondCount(n: Int) = count(R.plurals.count_seconds, n)

/**
 * [n] as the phone writes whole numbers ("1,248", "1.248", "12,480"; its
 * digits and Regional preferences too). The default locale is the system's:
 * a language change restarts the activity, so every count is formatted again.
 */
fun formatCount(n: Int): String = NumberFormat.getIntegerInstance().format(n)

/** 320000 bits per second → "320 kbps" (to the nearest one), in the app's language. */
fun Resources.bitrateLabel(bitsPerSecond: Int): String = getString(R.string.common_bitrate, formatCount((bitsPerSecond + 500) / 1000))

/** 3:07, or 1:02:05 for an hour or more. */
fun formatDuration(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * The music note standing in for a missing cover: how faint it is, and how
 * big against the cover's space. Shared with the lock screen's stand-in
 * (PlaceholderArtLoader), so both look the same.
 */
internal const val NOTE_ALPHA = 0.5f
internal const val NOTE_SIZE = 0.45f

/**
 * A row's ⋮ button and the menu it opens ([items], each handed close).
 * [contentDescription]: "Options for <the row>".
 */
@Composable
fun RowMenu(contentDescription: String, items: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = contentDescription)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { items { open = false } }
    }
}

/** One item of a [RowMenu]: closes the menu, then does [onClick]. */
@Composable
fun RowMenuItem(label: String, icon: Int, close: () -> Unit, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = {
            close()
            onClick()
        },
    )
}

/**
 * The ⋮ menu's start for a group of songs (an album, artist, folder,
 * playlist): Select, then Play all and Shuffle.
 */
@Composable
fun GroupMenuItems(close: () -> Unit, onSelect: () -> Unit, onPlayAll: (shuffle: Boolean) -> Unit) {
    RowMenuItem(stringResource(R.string.action_select), R.drawable.ic_check, close, onSelect)
    RowMenuItem(stringResource(R.string.action_play_all), R.drawable.ic_play, close) { onPlayAll(false) }
    RowMenuItem(stringResource(R.string.action_shuffle), R.drawable.ic_shuffle, close) { onPlayAll(true) }
}

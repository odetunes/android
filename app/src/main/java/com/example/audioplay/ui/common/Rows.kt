package com.example.audioplay.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongArt

/**
 * A list of songs; tapping one plays the whole list from that song, a long
 * press opens its options. [header] is the list's first item (e.g. Play all
 * / Shuffle); left out while there are no songs.
 */
@Composable
fun SongList(
    songs: List<Song>,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOptions: (Song) -> Unit,
    modifier: Modifier = Modifier,
    empty: String = "No songs here.",
    state: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null,
) {
    if (songs.isEmpty()) {
        // In a list, not on its own: so a pull-to-refresh around it still
        // gets the pull (nothing to pull in a plain message).
        LazyColumn(modifier.fillMaxSize()) {
            item { CenteredMessage(empty, Modifier.fillParentMaxSize()) }
        }
        return
    }
    LazyColumn(modifier.fillMaxSize(), state = state) {
        if (header != null) item(key = "header") { header() }
        // key: keeps each row attached to its song when the list changes
        // (like React keys), so rows aren't rebuilt or mixed up on re-sort.
        itemsIndexed(songs, key = { _, song -> song.key }) { index, song ->
            SongRow(song, onClick = { onPlay(songs, index) }, onOptions = { onOptions(song) })
        }
    }
}

/**
 * One song. Its options open from the ⋯ button or a long press (the same
 * sheet). [trailing] replaces the duration, e.g. a playlist's drag handle;
 * the ⋯ button always stays.
 */
@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    ListItem(
        onClick = onClick,
        // A shortcut for the ⋯ button. The label names it for TalkBack
        // ("double-tap and hold to Song options").
        onLongClick = onOptions,
        onLongClickLabel = "Song options",
        modifier = modifier,
        supportingContent = {
            OneLine(listOfNotNull(song.artist, song.album).joinToString(" · ").ifEmpty { "Unknown artist" })
        },
        leadingContent = { Artwork(SongArt(song)) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (trailing != null) trailing() else Text(formatDuration(song.durationMs))
                IconButton(onClick = onOptions) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Options for ${song.title}")
                }
            }
        },
    ) { OneLine(song.title) }
}

/** A row for an artist, album, folder or playlist. */
@Composable
fun GroupRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    art: SongArt? = null,
    icon: Int? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    ListItem(
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = if (onLongClick != null) "Options" else null,
        trailingContent = trailing,
        supportingContent = subtitle?.let { { OneLine(it) } },
        leadingContent = {
            when {
                icon != null -> Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(icon), contentDescription = null) }
                else -> Artwork(art)
            }
        },
    ) { OneLine(title) }
}

/** Cover art; the plain background shows when a song has none. */
@Composable
fun Artwork(art: SongArt?, modifier: Modifier = Modifier, size: Dp? = 48.dp, corner: Dp = 6.dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            // null size: the caller's modifier decides (e.g. a full-width album cover).
            .then(if (size != null) Modifier.size(size) else Modifier)
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        // A music note under the cover: what shows while the cover loads, and
        // for a song that has none. A loaded cover covers it.
        Icon(
            painterResource(R.drawable.ic_library_music),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxSize(0.45f),
        )
        AsyncImage(
            model = art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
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
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        actions = actions,
        scrollBehavior = scrollBehavior,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
        },
        title = {
            Column {
                OneLine(title)
                subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
fun OneLine(text: String, modifier: Modifier = Modifier) {
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

fun songCount(n: Int) = if (n == 1) "1 song" else "$n songs"

/** 3:07, or 1:02:05 for an hour or more. */
fun formatDuration(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

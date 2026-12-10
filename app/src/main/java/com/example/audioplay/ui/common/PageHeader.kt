package com.example.audioplay.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongArt

/**
 * The top of an album's or artist's page: a big cover (round for an artist,
 * as music apps show people), the name, and what's in it. [link] is a line
 * that opens something, e.g. an album's artist. Everything comes from the
 * page's songs, already loaded.
 */
@Composable
fun PageHeader(
    art: SongArt?,
    title: String,
    details: String,
    round: Boolean = false,
    link: String? = null,
    onLink: (() -> Unit)? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        val size = if (round) 160.dp else 200.dp
        Artwork(art, modifier = Modifier.size(size), size = size, corner = if (round) size / 2 else 12.dp)
        Spacer(Modifier.height(12.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
        if (link != null) {
            Text(
                link,
                style = MaterialTheme.typography.titleMedium,
                color = if (onLink != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (onLink != null) {
                    Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.common_open_artist), onClick = onLink)
                } else Modifier,
            )
        }
        Text(
            details,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** An album's header from its songs: its artist (or "Various artists"), year, count and length. */
@Composable
fun AlbumHeader(title: String, songs: List<Song>, onArtist: (name: String?) -> Unit) {
    val artists = songs.map { it.artist }.distinct()
    val artist = artists.singleOrNull()
    PageHeader(
        art = songs.firstOrNull()?.let(::SongArt),
        title = title,
        link = when {
            artists.size > 1 -> stringResource(R.string.various_artists)
            else -> artist ?: stringResource(R.string.unknown_artist)
        },
        // Only one artist can be opened; "Unknown artist" (null) is a page too.
        onLink = if (artists.size == 1) ({ onArtist(artist) }) else null,
        details = listOfNotNull(
            songs.mapNotNull { it.year }.maxOrNull()?.toString(),
            LocalResources.current.songCount(songs.size),
            totalLength(songs),
        ).joinToString(" · "),
    )
}

/** An artist's header from their songs: how many albums and songs, and how long. */
@Composable
fun ArtistHeader(name: String, songs: List<Song>) {
    val albums = songs.map { it.albumId }.distinct().size
    PageHeader(
        art = songs.firstOrNull()?.let(::SongArt),
        title = name,
        round = true,
        details = listOf(
            LocalResources.current.count(R.plurals.count_albums, albums),
            LocalResources.current.songCount(songs.size),
            totalLength(songs),
        ).joinToString(" · "),
    )
}

/** "48 min", "1 h 12 min", or "under a minute". */
@Composable
fun totalLength(songs: List<Song>): String {
    val minutes = songs.sumOf { it.durationMs } / 60_000
    return when {
        minutes == 0L -> stringResource(R.string.common_length_under_minute)
        minutes < 60 -> stringResource(R.string.common_length_minutes, minutes)
        else -> stringResource(R.string.common_length_hours_minutes, minutes / 60, minutes % 60)
    }
}

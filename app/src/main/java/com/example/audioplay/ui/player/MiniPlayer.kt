package com.example.audioplay.ui.player

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import coil3.compose.AsyncImage
import com.example.audioplay.R
import com.example.audioplay.playback.rememberNowPlaying

/**
 * The bar above the bottom tabs showing the current song. Shows nothing until
 * something is loaded in the player.
 *
 * Uses Media3's Compose button state, which Media3 marks unstable (its API may
 * change in a future Media3 release; we pin the version, so it can't change
 * under us).
 */
@OptIn(UnstableApi::class)
@Composable
fun MiniPlayer(player: Player, modifier: Modifier = Modifier) {
    val nowPlaying = rememberNowPlaying(player) ?: return
    // Media3's state holder: decides play vs pause icon from the player's real
    // state (e.g. "ended" shows play), and does the right thing on click.
    val playPause = rememberPlayPauseButtonState(player)

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                // Until the bottom tabs exist, this bar sits on the system
                // navigation bar and must keep its content clear of it.
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            AsyncImage(
                model = nowPlaying.art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    nowPlaying.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                nowPlaying.artist?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = playPause::onClick, enabled = playPause.isEnabled) {
                Icon(
                    painterResource(if (playPause.showPlay) R.drawable.ic_play else R.drawable.ic_pause),
                    contentDescription = if (playPause.showPlay) "Play" else "Pause",
                )
            }
        }
    }
}

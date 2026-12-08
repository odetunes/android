package com.example.audioplay.ui.player

import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.media3.ui.compose.state.rememberProgressStateWithTickCount
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.annotation.OptIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.rememberNextButtonState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberPreviousButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import com.example.audioplay.R
import com.example.audioplay.playback.rememberNowPlaying
import com.example.audioplay.ui.common.Artwork
import com.example.audioplay.ui.common.formatDuration

/**
 * The bar above the bottom tabs showing the current song: the collapsed
 * PlayerSheet. Shows nothing until something is loaded in the player.
 * Its ✕ ([onClose]) does the same as swiping it down. Always shown, so the
 * buttons never jump when playback pauses or resumes.
 *
 * Uses Media3's Compose button state, which Media3 marks unstable (its API may
 * change in a future Media3 release; we pin the version, so it can't change
 * under us).
 */
@OptIn(UnstableApi::class)
@Composable
fun MiniPlayer(player: Player, onOpen: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val nowPlaying = rememberNowPlaying(player) ?: return
    // Media3's state holder: decides play vs pause icon from the player's real
    // state (e.g. "ended" shows play), and does the right thing on click.
    val playPause = rememberPlayPauseButtonState(player)
    val previous = rememberPreviousButtonState(player)
    val next = rememberNextButtonState(player)

    // Tapping anywhere but the buttons opens the full player. No colour of
    // its own: PlayerSheet draws the island under it (so the island can grow
    // into the full player). The shape rounds the press ripple to the island.
    Surface(
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(ISLAND_CORNER),
        modifier = modifier
            .fillMaxWidth()
            .height(ISLAND_HEIGHT)
            // The label tells TalkBack what a tap does ("double-tap to Open player").
            .clickable(onClickLabel = "Open player", onClick = onOpen),
    ) {
        Box(Modifier.fillMaxSize()) {
        // Less on the right: the ✕ button's own space already pads that side.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize().padding(start = 10.dp, end = 2.dp),
        ) {
            Artwork(nowPlaying.art, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    nowPlaying.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Subtitle(player, nowPlaying.artist)
            }
            // Own row so the buttons sit close together, not 10 dp apart; and
            // 40 dp each, not 48: closer still. Taps still land in 48 dp around
            // each (Compose widens small touch targets).
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides BUTTON_SIZE) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = previous::onClick, enabled = previous.isEnabled) {
                    Icon(painterResource(R.drawable.ic_skip_previous), contentDescription = "Previous")
                }
                IconButton(onClick = playPause::onClick, enabled = playPause.isEnabled) {
                    Icon(
                        painterResource(if (playPause.showPlay) R.drawable.ic_play else R.drawable.ic_pause),
                        contentDescription = if (playPause.showPlay) "Play" else "Pause",
                    )
                }
                IconButton(onClick = next::onClick, enabled = next.isEnabled) {
                    Icon(painterResource(R.drawable.ic_skip_next), contentDescription = "Next")
                }
                IconButton(onClick = onClose) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Close player")
                }
            }
            }
        }
        ProgressLine(player, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/**
 * How far into the song: a thin line along the bottom of the mini player,
 * inset from its rounded corners. Media3's progress state, updated about once
 * per pixel of the line's width (so it moves smoothly, never more often than
 * it can show). Only a picture: the time is in the subtitle for TalkBack.
 */
@OptIn(UnstableApi::class)
@Composable
private fun ProgressLine(player: Player, modifier: Modifier = Modifier) {
    var widthPx by remember { mutableIntStateOf(0) }
    val progress = rememberProgressStateWithTickCount(player, totalTickCount = widthPx.coerceAtLeast(1))
    val track = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.15f)
    val fill = MaterialTheme.colorScheme.primary
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = ISLAND_CORNER)
            .height(PROGRESS_HEIGHT)
            .onSizeChanged { widthPx = it.width }
            .drawBehind {
                val y = size.height / 2
                drawLine(track, Offset(0f, y), Offset(size.width, y), size.height, StrokeCap.Round)
                val end = size.width * progress.currentPositionProgress.coerceIn(0f, 1f)
                if (end > 0f) drawLine(fill, Offset(0f, y), Offset(end, y), size.height, StrokeCap.Round)
            },
    )
}

private val PROGRESS_HEIGHT = 2.dp
private val BUTTON_SIZE = 40.dp

/**
 * "0:42 | 3:15 · Artist". The time comes first so a long artist name is what
 * gets cut off, never the time. Its own composable so the once-a-second tick
 * redraws only this line, not the whole bar.
 */
@OptIn(UnstableApi::class)
@Composable
private fun Subtitle(player: Player, artist: String?) {
    val progress = rememberProgressStateWithTickInterval(player, tickIntervalMs = 1_000)
    val duration = progress.durationMs.takeIf { it != C.TIME_UNSET && it > 0 }
    val time = duration?.let { "${formatDuration(progress.currentPositionMs)} | ${formatDuration(it)}" }
    val text = listOfNotNull(time, artist).joinToString(" · ")
    if (text.isNotEmpty()) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

package com.example.audioplay.ui.player

import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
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
fun MiniPlayer(player: Player, queueActive: Boolean, onOpen: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val nowPlaying = rememberNowPlaying(player) ?: return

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
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxSize()) {
            // The cover fills the left cap, cut by its curve (the note shows when there's none).
            // With no cover, the accent colour, not a dark gap.
            Artwork(
                nowPlaying.art,
                size = null,
                corner = 0.dp,
                background = noArtBackground(),
                noteColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.cap(CapSide.START),
            )
            Column(Modifier.weight(1f).padding(start = TEXT_GAP, end = 4.dp)) {
                Text(
                    nowPlaying.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Subtitle(player, nowPlaying.artist, queueActive)
            }
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides BUTTON_SIZE) {
            PlaybackButtons(player)
            // A little air before the cap: its different shade is a visible edge.
            Spacer(Modifier.width(CAP_GAP))
            // The ✕ in the right cap: the bar tinted with its text colour, so lighter in dark
            // mode and darker in light mode (white would vanish on a light bar).
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .cap(CapSide.END)
                    .background(LocalContentColor.current.copy(alpha = CAP_SHADE_ALPHA)),
            ) {
                // Nudged towards the straight edge: the curve cuts the cap's box, so
                // its middle looks off towards the curve.
                IconButton(onClick = onClose, modifier = Modifier.offset(x = CLOSE_NUDGE)) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Close player")
                }
            }
            }
        }
        // Between the caps, lined up with the text.
        ProgressLine(player, Modifier.align(Alignment.BottomCenter).padding(horizontal = CAP_WIDTH + TEXT_GAP))
        }
    }
}

/**
 * The mini player as a card in a corner (dragged between them): the artwork (its
 * corners rounded, a tile in the card) with the ✕ in a curved corner of it
 * and the song's name and the bar's time · artist line over its bottom; then
 * the buttons and the progress line. Like the bar, a tap
 * anywhere but the buttons opens the full player, and PlayerSheet draws the
 * card's background.
 */
@OptIn(UnstableApi::class)
@Composable
fun MiniPlayerCard(player: Player, queueActive: Boolean, onOpen: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val nowPlaying = rememberNowPlaying(player) ?: return
    // The card's colour (PlayerSheet draws it), for the fade under the name.
    val scrim = MaterialTheme.colorScheme.secondaryContainer
    Surface(
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(CARD_CORNER),
        modifier = modifier
            .size(CARD_WIDTH, CARD_HEIGHT)
            .clickable(onClickLabel = "Open player", onClick = onOpen),
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides BUTTON_SIZE) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                    Artwork(
                        nowPlaying.art,
                        size = null,
                        corner = CARD_CORNER,
                        background = noArtBackground(),
                        noteColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        noteSpaceBelow = CARD_TEXT_HEIGHT, // clear of the name below
                        modifier = Modifier.fillMaxSize(),
                    )
                    // The ✕ towards the corner, where the quarter circle's visual
                    // centre is, not its square's middle (which looks off towards the curve).
                    Box(
                        contentAlignment = Alignment.TopEnd,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(CARD_CLOSE_SIZE)
                            .clip(RoundedCornerShape(topEnd = CARD_CORNER))
                            .clip(CornerCapShape)
                            .background(LocalContentColor.current.copy(alpha = CAP_SHADE_ALPHA)),
                    ) {
                        IconButton(onClick = onClose, modifier = Modifier.offset(x = closeInset, y = -closeInset)) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = "Close player")
                        }
                    }
                    // The name and the bar's "0:42 | 3:15 · Artist" line, over the
                    // artwork's bottom. The artwork fades into the card's own colour
                    // there and the text keeps the card's text colour, so they
                    // contrast in any theme (light fade + dark text, or the reverse).
                    Column(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, scrim.copy(alpha = SCRIM_ALPHA))))
                            .padding(start = CARD_PADDING, end = CARD_PADDING, top = 20.dp, bottom = 8.dp),
                    ) {
                        Text(
                            nowPlaying.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Subtitle(player, nowPlaying.artist, queueActive)
                    }
                }
                Box(Modifier.padding(vertical = 4.dp)) { PlaybackButtons(player) }
                ProgressLine(player, Modifier.padding(start = CARD_PADDING, end = CARD_PADDING, top = 6.dp))
            }
        }
    }
}

/**
 * Previous, Play/Pause (filled: the button pressed most) and Next, close
 * together. Media3's state holders decide each one's look (e.g. "ended"
 * shows Play) and do the right thing on a tap.
 */
@OptIn(UnstableApi::class)
@Composable
private fun PlaybackButtons(player: Player) {
    val playPause = rememberPlayPauseButtonState(player)
    val previous = rememberPreviousButtonState(player)
    val next = rememberNextButtonState(player)
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = previous::onClick, enabled = previous.isEnabled) {
            Icon(painterResource(R.drawable.ic_skip_previous), contentDescription = "Previous")
        }
        FilledIconButton(onClick = playPause::onClick, enabled = playPause.isEnabled) {
            Icon(
                painterResource(if (playPause.showPlay) R.drawable.ic_play else R.drawable.ic_pause),
                contentDescription = if (playPause.showPlay) "Play" else "Pause",
            )
        }
        IconButton(onClick = next::onClick, enabled = next.isEnabled) {
            Icon(painterResource(R.drawable.ic_skip_next), contentDescription = "Next")
        }
    }
}

/**
 * The card's ✕ corner: a quarter circle centred on the artwork's top-end
 * corner. Mirrored in right-to-left layouts, where the corner is on the left.
 */
private val CornerCapShape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = size.width
        val path = Path().apply {
            moveTo(r, 0f)
            lineTo(0f, 0f)
            // From the top edge round to the end edge, centred on the corner (r, 0).
            arcTo(Rect(0f, -r, 2 * r, r), 180f, -90f, forceMoveTo = false)
            close()
        }
        if (layoutDirection == LayoutDirection.Rtl) path.transform(Matrix().apply { scale(-1f, 1f); translate(-r, 0f) })
        return Outline.Generic(path)
    }
}

/**
 * Behind the note when a song has no cover: the accent colour, toned down
 * by letting the bar's colour show through, so it doesn't outshine the bar.
 */
@Composable
private fun noArtBackground() = MaterialTheme.colorScheme.primaryContainer.copy(alpha = NO_ART_ALPHA)

private const val NO_ART_ALPHA = 0.75f
private val CARD_CLOSE_SIZE = 48.dp
private const val SCRIM_ALPHA = 0.9f

/** About how tall the name and time line are over the card's artwork. */
private val CARD_TEXT_HEIGHT = 48.dp

/** The card's ✕: its centre this far in from the corner (down and in). */
private val CARD_CLOSE_CENTRE = 19.dp

/** How far the ✕ button's box moves out past the corner square to put its centre there. */
private val closeInset get() = BUTTON_SIZE / 2 - CARD_CLOSE_CENTRE

/** The bar's ✕: moved this far towards the bar's end, off its cap's middle. */
private val CLOSE_NUDGE = 3.dp
private val CARD_PADDING = 12.dp

/**
 * How far into the song: a thin line along the bottom of the mini player. Media3's progress state, updated about once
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

private val PROGRESS_HEIGHT = 3.dp
private val BUTTON_SIZE = 40.dp
private val TEXT_GAP = 10.dp
private const val SUBTITLE_ALPHA = 0.7f
private val CAP_GAP = 6.dp

/**
 * The two ends of the bar: from its straight outer edge to a half-oval curve.
 * The curve meets the top and bottom [CAP_CURVE_START] of the bar's height in,
 * and reaches furthest, [CAP_WIDTH], at the middle. The cap's box is the
 * rectangle up to that furthest point, so what's in it (the note, the ✕) is
 * centred on the visible part.
 */
private enum class CapSide { START, END }

private const val CAP_CURVE_START = 0.4f
private val CAP_WIDTH = ISLAND_HEIGHT * 0.75f
private const val CAP_SHADE_ALPHA = 0.12f

private fun Modifier.cap(side: CapSide) = this
    .fillMaxHeight()
    .width(CAP_WIDTH)
    // The bar's own rounded outer corners, then the curve.
    .clip(
        if (side == CapSide.START) RoundedCornerShape(topStart = ISLAND_CORNER, bottomStart = ISLAND_CORNER)
        else RoundedCornerShape(topEnd = ISLAND_CORNER, bottomEnd = ISLAND_CORNER),
    )
    .clip(CapShape(side))

/** The half-oval cap as a shape; built once per size, as all Compose shapes are. */
private class CapShape(private val side: CapSide) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val curveStart = size.height * CAP_CURVE_START
        val bulge = size.width - curveStart // how far the curve reaches past where it starts
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(curveStart, 0f)
            // The right half of an oval centred on the curve's start line.
            arcTo(Rect(curveStart - bulge, 0f, curveStart + bulge, size.height), -90f, 180f, forceMoveTo = false)
            lineTo(0f, size.height)
            close()
        }
        // START reads left to right (in a right-to-left language, the caps swap with the layout).
        val start = (side == CapSide.START) == (layoutDirection == LayoutDirection.Ltr)
        if (!start) path.transform(Matrix().apply { scale(-1f, 1f); translate(-size.width, 0f) })
        return Outline.Generic(path)
    }
}

/**
 * "0:42 | 3:15 · Artist", led by "≡ Queue ·" while a queue is active: so
 * it's clear why Next plays a song that isn't the next one in the list on
 * screen. Clearing it is in the full player. The time comes first so a long artist name is what
 * gets cut off, never the time. Its own composable so the once-a-second tick
 * redraws only this line, not the whole bar.
 */
@OptIn(UnstableApi::class)
@Composable
private fun Subtitle(player: Player, artist: String?, queueActive: Boolean) {
    val progress = rememberProgressStateWithTickInterval(player, tickIntervalMs = 1_000)
    val duration = progress.durationMs.takeIf { it != C.TIME_UNSET && it > 0 }
    val time = duration?.let { "${formatDuration(progress.currentPositionMs)} | ${formatDuration(it)}" }
    val text = listOfNotNull(if (queueActive) "Queue" else null, time, artist).joinToString(" · ")
    if (text.isNotEmpty()) {
        // Dimmer than the title: read second.
        val color = LocalContentColor.current.copy(alpha = SUBTITLE_ALPHA)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (queueActive) {
                Icon(
                    painterResource(R.drawable.ic_queue_music),
                    contentDescription = null, // the word "Queue" says it
                    tint = color,
                    modifier = Modifier.padding(end = 4.dp).size(QUEUE_ICON_SIZE),
                )
            }
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val QUEUE_ICON_SIZE = 14.dp

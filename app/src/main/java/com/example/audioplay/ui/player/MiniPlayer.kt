package com.example.audioplay.ui.player

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.rememberNextButtonState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberPreviousButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickCount
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import com.example.audioplay.R
import com.example.audioplay.playback.NowPlaying
import com.example.audioplay.ui.common.Artwork
import com.example.audioplay.ui.common.formatDuration

/**
 * How the mini player lays out, so a song's time (up to 59:59 | 59:59) is
 * never cut; a long artist name may be, in either style.
 *
 * The bar: in one row (cover, song, Previous, Play, Next, ✕), or in two
 * ([barTwoRows]) when the song's lines are taller than the one-row bar or
 * the time wouldn't fit beside the buttons (large text, a narrow screen):
 * cover, song and ✕ on top, with the whole width for the song, and the
 * playback buttons under them.
 *
 * The card: [CARD_WIDTH] wide, or wider when the time wouldn't fit across
 * it (large text). Its artwork stays square, so it grows taller as much.
 *
 * Worked out once, from the text size and the page's width (the window's,
 * less the navigation rail beside it, if any), so the mini
 * player, the player sheet's island and the room lists leave for it all
 * agree, and it never changes shape from one song to the next.
 */
@Immutable
class MiniPlayerLayout(val barTwoRows: Boolean, val barTopRowHeight: Dp, val cardWidth: Dp) {
    /** The whole bar's height. */
    val barHeight: Dp get() = if (barTwoRows) barTopRowHeight + CONTROLS_ROW_HEIGHT else barTopRowHeight

    /** The card's height: its square artwork, and the controls under it. */
    val cardHeight: Dp get() = cardWidth + CARD_CONTROLS_HEIGHT
}

@Composable
fun rememberMiniPlayerLayout(startInset: Dp): MiniPlayerLayout {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val title = titleStyle()
    val subtitle = MaterialTheme.typography.bodySmall
    return remember(measurer, density, windowWidth, startInset, title, subtitle) {
        with(density) {
            fun line(text: String, style: TextStyle) = measurer.measure(text, style, maxLines = 1).size
            val timeLine = line(SAMPLE_TIME, subtitle)
            val textHeight = (line(SAMPLE_TIME, title).height + timeLine.height).toDp()
            val topRow = maxOf(ISLAND_HEIGHT, textHeight + TEXT_VERTICAL_PADDING * 2)
            val oneRowText = windowWidth.toDp() - startInset - ISLAND_MARGIN * 2 - CAP_WIDTH * 2 -
                TEXT_GAP - TEXT_END_GAP - BUTTON_SIZE * 3 - CAP_GAP
            MiniPlayerLayout(
                barTwoRows = topRow > ISLAND_HEIGHT || timeLine.width.toDp() > oneRowText,
                barTopRowHeight = topRow,
                cardWidth = maxOf(CARD_WIDTH, timeLine.width.toDp() + CARD_PADDING * 2),
            )
        }
    }
}

/**
 * The bar above the bottom tabs showing the current song: the collapsed
 * PlayerSheet, laid out as [layout] says. Shows nothing until something is
 * loaded in the player. Its ✕ ([onClose]) does the same as swiping it down.
 * Always shown, so the buttons never jump when playback pauses or resumes.
 *
 * Uses Media3's Compose button state, which Media3 marks unstable (its API may
 * change in a future Media3 release; we pin the version, so it can't change
 * under us).
 */
@OptIn(UnstableApi::class)
@Composable
fun MiniPlayer(
    player: Player,
    nowPlaying: NowPlaying,
    queueActive: Boolean,
    layout: MiniPlayerLayout,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {

    // Tapping anywhere but the buttons opens the full player. No colour of
    // its own: PlayerSheet draws the island under it (so the island can grow
    // into the full player). The shape rounds the press ripple to the island.
    Surface(
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(ISLAND_CORNER),
        modifier = modifier
            .fillMaxWidth()
            .height(layout.barHeight)
            // The label tells TalkBack what a tap does ("double-tap to Open player").
            .clickable(onClickLabel = "Open player", onClick = onOpen),
    ) {
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides BUTTON_SIZE) {
                if (layout.barTwoRows) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().height(layout.barTopRowHeight),
                        ) {
                            ArtCap(nowPlaying)
                            SongLines(player, nowPlaying, queueActive, Modifier.weight(1f))
                            CloseCap(onClose)
                        }
                        PlaybackButtons(player)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxSize()) {
                        ArtCap(nowPlaying)
                        SongLines(player, nowPlaying, queueActive, Modifier.weight(1f))
                        PlaybackButtons(player)
                        // A little air between Next and the ✕.
                        Spacer(Modifier.width(CAP_GAP))
                        CloseCap(onClose)
                    }
                }
            }
            // Along the bottom, between the caps, lined up with the text.
            ProgressLine(player, Modifier.align(Alignment.BottomCenter).padding(horizontal = CAP_WIDTH + TEXT_GAP))
        }
    }
}

/**
 * The bar's start cap: the cover in a circle (the note shows when there's
 * none; with no cover, the accent colour, not a dark gap).
 */
@Composable
private fun ArtCap(nowPlaying: NowPlaying) {
    Artwork(
        nowPlaying.art,
        size = null,
        corner = 0.dp,
        background = noArtBackground(),
        noteColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.cap(inset = ART_INSET).softEdge(),
    )
}

/** The song's name over its time · artist line. */
@Composable
private fun SongLines(player: Player, nowPlaying: NowPlaying, queueActive: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.padding(start = TEXT_GAP, end = TEXT_END_GAP)) {
        Text(nowPlaying.title, style = titleStyle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Subtitle(player, nowPlaying.artist, queueActive)
    }
}

/** The bar's end cap: the ✕, straight on the bar; its press ripple fades out like the cover. */
@Composable
private fun CloseCap(onClose: () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.cap().softEdge()) {
        IconButton(onClick = onClose) {
            // Dimmed like the subtitle: closing is used less than the playback buttons.
            Icon(
                painterResource(R.drawable.ic_close),
                contentDescription = "Close player",
                tint = LocalContentColor.current.copy(alpha = SUBTITLE_ALPHA),
            )
        }
    }
}

/** The song's name in the bar. */
@Composable
private fun titleStyle() = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)

/** The widest time a song usually has: what the bar keeps room for in one row. */
private val SAMPLE_TIME = "${formatDuration(59 * 60_000L + 59_000L)} | ${formatDuration(59 * 60_000L + 59_000L)}"

/** At least this much space above and below the song's lines. */
private val TEXT_VERTICAL_PADDING = 6.dp

/** The second row of the two-row bar: the playback buttons, and the progress line under them. */
private val CONTROLS_ROW_HEIGHT = 52.dp

/** Under the card's artwork: the playback buttons and the progress line. */
private val CARD_CONTROLS_HEIGHT = 70.dp

private val TEXT_END_GAP = 4.dp

/**
 * The mini player as a card in a corner (dragged between them): the artwork (its
 * corners rounded, a tile in the card) with the ✕ in a curved corner of it
 * and the song's name and the bar's time · artist line over its bottom; then
 * the buttons and the progress line, sized as [layout] says. Like the bar,
 * a tap anywhere but the buttons opens the full player, and PlayerSheet
 * draws the card's background.
 */
@OptIn(UnstableApi::class)
@Composable
fun MiniPlayerCard(
    player: Player,
    nowPlaying: NowPlaying,
    queueActive: Boolean,
    layout: MiniPlayerLayout,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The card's colour (PlayerSheet draws it), for the fade under the name.
    val scrim = MaterialTheme.colorScheme.secondaryContainer
    Surface(
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(CARD_CORNER),
        modifier = modifier
            .size(layout.cardWidth, layout.cardHeight)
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
 * The two ends of the bar: each a circle in its round end (the bar is a pill),
 * fading into the bar ([softEdge]). The ✕ fills its end; the cover sits
 * [ART_INSET] in, so the picture stays clear of the bar's edge. Always a
 * circle the one-row bar's height, centred in a taller top row.
 */
private val CAP_WIDTH = ISLAND_HEIGHT
private val ART_INSET = 4.dp
private const val CAP_SHADE_ALPHA = 0.12f

private fun Modifier.cap(inset: Dp = 0.dp) = this
    .size(CAP_WIDTH)
    .padding(inset)
    .clip(CircleShape)

/**
 * Fades the content out towards its round edge, from [SOFT_EDGE_START] of the
 * radius, so it blends into the bar instead of ending in a hard ring. One
 * small offscreen layer (the fade cuts the drawn content's alpha), no blur.
 */
private fun Modifier.softEdge() = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.radialGradient(
                SOFT_EDGE_START to Color.Black,
                1f to Color.Transparent,
                radius = size.minDimension / 2,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

private const val SOFT_EDGE_START = 0.55f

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
    val text = subtitleText(queueActive, time, artist)
    if (text.isNotEmpty()) {
        // Dimmer than the title: read second.
        val color = LocalContentColor.current.copy(alpha = SUBTITLE_ALPHA)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (queueActive) {
                Icon(
                    painterResource(R.drawable.ic_queue_music),
                    contentDescription = null, // the word "Queue" says it
                    tint = color,
                    modifier = Modifier.padding(end = QUEUE_ICON_GAP).size(QUEUE_ICON_SIZE),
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

/** "Queue · 0:42 | 3:15 · Artist", leaving out what there isn't. */
private fun subtitleText(queueActive: Boolean, time: String?, artist: String?) =
    listOfNotNull(if (queueActive) "Queue" else null, time, artist).joinToString(" · ")

private val QUEUE_ICON_SIZE = 14.dp
private val QUEUE_ICON_GAP = 4.dp

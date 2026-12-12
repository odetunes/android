package com.example.audioplay.ui.player

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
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
import com.example.audioplay.ui.common.MediaControlsLayout
import com.example.audioplay.ui.common.formatDuration

/**
 * The bar above the bottom tabs showing the current song: the collapsed
 * PlayerSheet. Shows nothing until something is loaded in the player. Its
 * ✕ ([onClose]) does the same as swiping it down. Always shown, so the
 * buttons never jump when playback pauses or resumes.
 *
 * Laid out as Material lays out a list item: the cover, the playback
 * buttons and the ✕ take the size they are, and the song's lines get the
 * width left, cut with "…" when longer. In one row while that leaves the
 * lines room for at least the shortest time (0:00 | 0:00), as tall as the
 * cover or the lines, whichever is taller; otherwise (large text on a
 * narrow screen) in two: cover, song and ✕ on top, with the whole width for
 * the song, and the buttons under them. The ✕ sits centred in the bar's
 * round end, as the cover does in the other. PlayerSheet sizes the island
 * from what this measures.
 *
 * Uses Media3's Compose button state, which Media3 marks unstable (its API may
 * change in a future Media3 release; we pin the version, so it can't change
 * under us).
 */
@OptIn(UnstableApi::class)
@Composable
fun MiniPlayer(
    player: Player?,
    nowPlaying: NowPlaying,
    queueActive: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val subtitleStyle = MaterialTheme.typography.bodySmall
    // The least room the song's lines take in one row: the shortest time.
    val linesMinWidth = remember(measurer, subtitleStyle) {
        measurer.measure(SHORTEST_TIME, subtitleStyle, maxLines = 1).size.width
    }
    // Next's touch area ends this far before the ✕: as far as Play's circle
    // sits inside its own, so the ✕ is as far from Next as Play is.
    val closeGap = (LocalMinimumInteractiveComponentSize.current - IconButtonDefaults.smallContainerSize().width) / 2
    // Tapping anywhere but the buttons opens the full player. No colour of
    // its own: PlayerSheet draws the island under it (so the island can grow
    // into the full player). The shape rounds the press ripple to the island.
    Surface(
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(ISLAND_CORNER),
        modifier = modifier
            .fillMaxWidth()
            // The label tells TalkBack what a tap does ("double-tap to Open player").
            .clickable(onClickLabel = stringResource(R.string.mini_player_open), onClick = onOpen),
    ) {
        Layout(
            content = {
                ArtCap(nowPlaying, Modifier.layoutId(BarPart.Art))
                SongLines(player, nowPlaying, queueActive, Modifier.layoutId(BarPart.Lines))
                PlaybackButtons(player, Modifier.layoutId(BarPart.Buttons))
                CloseCap(onClose, Modifier.layoutId(BarPart.Close))
                ProgressLine(player, nowPlaying.key, Modifier.layoutId(BarPart.Progress))
            },
        ) { measurables, constraints ->
            fun part(id: BarPart) = measurables.first { it.layoutId == id }
            val width = constraints.maxWidth
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val art = part(BarPart.Art).measure(loose)
            val buttons = part(BarPart.Buttons).measure(loose)
            val close = part(BarPart.Close).measure(loose)
            // The ✕ centred in the round end: as far in as the end's radius.
            val closeStart = width - ISLAND_CORNER.roundToPx() - close.width / 2
            val buttonsEnd = closeStart - closeGap.roundToPx()
            // The cover sits [ART_INSET] in from the bar's edge; the lines as far from it.
            val linesStart = art.width
            val linesEndGap = TEXT_END_GAP.roundToPx()
            val oneRowLines = buttonsEnd - buttons.width - linesEndGap - linesStart
            val oneRow = oneRowLines >= linesMinWidth
            val linesWidth = (if (oneRow) oneRowLines else closeStart - linesEndGap - linesStart).coerceAtLeast(0)
            val lines = part(BarPart.Lines).measure(loose.copy(minWidth = linesWidth, maxWidth = linesWidth))
            val topRow = maxOf(art.height, lines.height + TEXT_VERTICAL_PADDING.roundToPx() * 2)
            // Along the bottom, from the lines' start to where the buttons end.
            val progressWidth = (buttonsEnd - linesStart).coerceAtLeast(0)
            val progress = part(BarPart.Progress).measure(loose.copy(minWidth = progressWidth, maxWidth = progressWidth))
            val height = if (oneRow) topRow else topRow + buttons.height + PROGRESS_SPACE.roundToPx()
            layout(width, height) {
                art.placeRelative(0, (topRow - art.height) / 2)
                lines.placeRelative(linesStart, (topRow - lines.height) / 2)
                close.placeRelative(closeStart, (topRow - close.height) / 2)
                if (oneRow) {
                    buttons.placeRelative(buttonsEnd - buttons.width, (topRow - buttons.height) / 2)
                } else {
                    buttons.placeRelative((width - buttons.width) / 2, topRow)
                }
                progress.placeRelative(linesStart, height - progress.height)
            }
        }
    }
}

/** The mini player bar's parts, as its layout finds them. */
private enum class BarPart { Art, Lines, Buttons, Close, Progress }

/**
 * The bar's start cap: the cover in a circle (the note shows when there's
 * none; with no cover, the accent colour, not a dark gap).
 */
@Composable
private fun ArtCap(nowPlaying: NowPlaying, modifier: Modifier = Modifier) {
    Artwork(
        nowPlaying.art,
        size = null,
        corner = 0.dp,
        background = noArtBackground(),
        noteColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.cap(inset = ART_INSET).softEdge(),
    )
}

/** The song's name over its time · artist line. */
@Composable
private fun SongLines(player: Player?, nowPlaying: NowPlaying, queueActive: Boolean, modifier: Modifier = Modifier) {
    Column(modifier) {
        SongTitle(nowPlaying, titleStyle())
        Subtitle(player, nowPlaying, queueActive)
    }
}

/**
 * The bar's end: the ✕, straight on the bar with no background, so in the
 * layout it's just its icon (no empty box beside Next); a press still shows
 * Material's round state layer, and Compose widens its touch area to the
 * minimum touch target, as it does for any small target.
 */
@Composable
private fun CloseCap(onClose: () -> Unit, modifier: Modifier = Modifier) {
    val interactions = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(IconButtonDefaults.smallIconSize)
            .clickable(
                interactionSource = interactions,
                indication = ripple(bounded = false, radius = IconButtonDefaults.smallContainerSize().width / 2),
                role = Role.Button,
                onClickLabel = null,
                onClick = onClose,
            ),
    ) {
        // Dimmed like the subtitle: closing is used less than the playback buttons.
        Icon(
            painterResource(R.drawable.ic_close),
            contentDescription = stringResource(R.string.player_close),
            tint = LocalContentColor.current.copy(alpha = SUBTITLE_ALPHA),
        )
    }
}

/** The song's name in the bar. */
@Composable
private fun titleStyle() = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)

/** The shortest time a song has: the least the bar's lines need in one row. */
private val SHORTEST_TIME = "${formatDuration(0)} | ${formatDuration(0)}"

/** At least this much space above and below the song's lines. */
private val TEXT_VERTICAL_PADDING = 6.dp

/** Under the two-row bar's buttons: room for the progress line. */
private val PROGRESS_SPACE = 8.dp

private val TEXT_END_GAP = 4.dp

/**
 * The mini player as a card in a corner (dragged between them): the artwork (its
 * corners rounded, a tile in the card) with the ✕ in a curved corner of it
 * and the song's name and the bar's time · artist line over its bottom; then
 * the buttons and the progress line, [CARD_WIDTH] wide. Like the bar,
 * a tap anywhere but the buttons opens the full player, and PlayerSheet
 * draws the card's background.
 */
@OptIn(UnstableApi::class)
@Composable
fun MiniPlayerCard(
    player: Player?,
    nowPlaying: NowPlaying,
    queueActive: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The card's colour (PlayerSheet draws it), for the shade under the name.
    val scrim = MaterialTheme.colorScheme.secondaryContainer
    // The name's height, measured: the shade covers it (see softBottomEdge).
    var nameHeight by remember { mutableIntStateOf(0) }
    Surface(
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(CARD_CORNER),
        modifier = modifier
            .width(CARD_WIDTH)
            .clickable(onClickLabel = stringResource(R.string.mini_player_open), onClick = onOpen),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                Artwork(
                    nowPlaying.art,
                    size = null,
                    corner = CARD_CORNER,
                    background = noArtBackground(),
                    noteColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    noteSpaceBelow = CARD_TEXT_HEIGHT, // clear of the name below
                    modifier = Modifier.fillMaxSize().softBottomEdge(scrim, shadeHeight = { nameHeight }),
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
                    // Moves the button's box out past the corner square to put its centre there.
                    val closeInset = LocalMinimumInteractiveComponentSize.current / 2 - CARD_CLOSE_CENTRE
                    IconButton(onClick = onClose, modifier = Modifier.offset(x = closeInset, y = -closeInset)) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.player_close))
                    }
                }
                // The name and the bar's "0:42 | 3:15 · Artist" line, over the
                // artwork's bottom. The artwork is shaded with the card's own
                // colour there and the text keeps the card's text colour, so they
                // contrast in any theme (light shade + dark text, or the reverse).
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .onSizeChanged { nameHeight = it.height }
                        .padding(start = CARD_PADDING, end = CARD_PADDING, top = 20.dp, bottom = 8.dp),
                ) {
                    SongTitle(nowPlaying, MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                    Subtitle(player, nowPlaying, queueActive)
                }
            }
            PlaybackButtons(player)
            ProgressLine(player, nowPlaying.key, Modifier.padding(start = CARD_PADDING, end = CARD_PADDING, top = 6.dp))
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
private fun PlaybackButtons(player: Player?, modifier: Modifier = Modifier) {
    val playPause = rememberPlayPauseButtonState(player)
    val previous = rememberPreviousButtonState(player)
    val next = rememberNextButtonState(player)
    MediaControlsLayout {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
            IconButton(onClick = previous::onClick, enabled = previous.isEnabled) {
                Icon(painterResource(R.drawable.ic_skip_previous), contentDescription = stringResource(R.string.action_previous))
            }
            FilledIconButton(onClick = playPause::onClick, enabled = playPause.isEnabled) {
                Icon(
                    painterResource(if (playPause.showPlay) R.drawable.ic_play else R.drawable.ic_pause),
                    contentDescription = stringResource(if (playPause.showPlay) R.string.action_play else R.string.action_pause),
                )
            }
            IconButton(onClick = next::onClick, enabled = next.isEnabled) {
                Icon(painterResource(R.drawable.ic_skip_next), contentDescription = stringResource(R.string.action_next))
            }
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

private val CARD_PADDING = 12.dp

/**
 * How far into the song: a thin line along the bottom of the mini player. Media3's progress state, updated about once
 * per pixel of the line's width (so it moves smoothly, never more often than
 * it can show). Only a picture: the time is in the subtitle for TalkBack.
 * Until the player knows the song's length, it stays where it last was for
 * this song ([songKey]; see [lastKnown]).
 */
@OptIn(UnstableApi::class)
@Composable
private fun ProgressLine(player: Player?, songKey: String, modifier: Modifier = Modifier) {
    var widthPx by remember { mutableIntStateOf(0) }
    val progress = rememberProgressStateWithTickCount(player, totalTickCount = widthPx.coerceAtLeast(1))
    val fraction = lastKnown(songKey, progress.currentPositionProgress.takeIf { isKnownDuration(progress.durationMs) })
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
                val end = size.width * (fraction ?: 0f).coerceIn(0f, 1f)
                if (end > 0f) drawLine(fill, Offset(0f, y), Offset(end, y), size.height, StrokeCap.Round)
            },
    )
}

private val PROGRESS_HEIGHT = 3.dp
private const val SUBTITLE_ALPHA = 0.7f

/**
 * The bar's start: the cover in a circle in its round end (the bar is a
 * pill), fading into the bar ([softEdge]), [ART_INSET] in, so the picture
 * stays clear of the bar's edge. Always a circle the one-row bar's height,
 * centred in a taller top row.
 */
private val CAP_WIDTH = ISLAND_HEIGHT
private val ART_INSET = 4.dp
private const val CAP_SHADE_ALPHA = 0.12f

private fun Modifier.cap(inset: Dp) = this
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
 * The card's [softEdge]: the content fades out towards its bottom only, from
 * [SOFT_EDGE_START] of its height, into the card under it (the buttons' part).
 * Over its bottom [shadeHeight] px (the name), a shade of [scrim] rising into
 * it, faded with it: the card shows through below, as it is (blurred or not),
 * so no band of the shade's colour shows where the artwork ends.
 */
private fun Modifier.softBottomEdge(scrim: Color, shadeHeight: () -> Int) = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val shadeTop = size.height - shadeHeight()
        if (shadeTop < size.height) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, scrim.copy(alpha = SCRIM_ALPHA)), startY = shadeTop, endY = size.height),
                topLeft = Offset(0f, shadeTop),
            )
        }
        drawRect(
            Brush.verticalGradient(SOFT_EDGE_START to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }

/**
 * The song's name, one line. A name too long for its room scrolls through
 * once when the song comes on (so it can be read), then rests at its start,
 * its far end faded out ("…" can't end text that moves). Short names stand
 * still, unfaded. Nothing moves after that one pass, so the bar, always on
 * screen, never keeps catching the eye or redrawing.
 */
@Composable
private fun SongTitle(nowPlaying: NowPlaying, style: TextStyle) {
    var roomPx by remember { mutableIntStateOf(0) }
    var textPx by remember { mutableIntStateOf(0) }
    val overflows = roomPx in 1..<textPx
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // A new song: a new pass.
    key(nowPlaying.key) {
        Text(
            nowPlaying.title,
            style = style,
            maxLines = 1,
            softWrap = false,
            // Laid out at full length inside the marquee: its width says whether it fits.
            onTextLayout = { textPx = it.size.width },
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { roomPx = it.width }
                .then(if (overflows) Modifier.fadeEnd(rtl) else Modifier)
                .basicMarquee(iterations = 1, initialDelayMillis = TITLE_SCROLL_DELAY_MS),
        )
    }
}

/** Fades the content out over its last [TITLE_FADE_WIDTH] (on the left in a right-to-left language). */
private fun Modifier.fadeEnd(rtl: Boolean) = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val fade = TITLE_FADE_WIDTH.toPx().coerceAtMost(size.width)
        val solid = if (rtl) fade else size.width - fade
        val edge = if (rtl) 0f else size.width
        drawRect(
            Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = solid, endX = edge),
            blendMode = BlendMode.DstIn,
        )
    }

/** How long a long name waits before its one pass (Compose's own default). */
private const val TITLE_SCROLL_DELAY_MS = 1_200
private val TITLE_FADE_WIDTH = 24.dp

/**
 * "0:42 | 3:15 · Artist", led by "≡ Queue ·" while a queue is active: so
 * it's clear why Next plays a song that isn't the next one in the list on
 * screen. Clearing it is in the full player. The time comes first so a long artist name is what
 * gets cut off, never the time. Its own composable so the once-a-second tick
 * redraws only this line, not the whole bar.
 *
 * Until the player knows the song's length, the time stays as it last was
 * for this song (see [lastKnown]). Always a line tall, even with nothing to
 * show, so the song's name above it never moves.
 */
@OptIn(UnstableApi::class)
@Composable
private fun Subtitle(player: Player?, nowPlaying: NowPlaying, queueActive: Boolean) {
    val progress = rememberProgressStateWithTickInterval(player, tickIntervalMs = 1_000)
    val time = lastKnown(
        nowPlaying.key,
        progress.durationMs.takeIf(::isKnownDuration)?.let { "${formatDuration(progress.currentPositionMs)} | ${formatDuration(it)}" },
    )
    val text = subtitleText(if (queueActive) stringResource(R.string.player_queue) else null, time, nowPlaying.artist)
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

/** Whether the player knows the song's length (it doesn't while it connects or reads the file). */
private fun isKnownDuration(durationMs: Long) = durationMs != C.TIME_UNSET && durationMs > 0

/**
 * [value] while it's known, otherwise the last known one for [key] (the
 * song). Coming back to the app, the player connects, and may load the
 * saved song again, a moment after the bar shows; meanwhile the song's time
 * and progress show as they were left instead of blanking for a moment.
 * The last value is kept in a plain holder, not state: keeping it must not
 * recompose on every tick.
 */
@Composable
private fun <T : Any> lastKnown(key: String, value: T?): T? {
    val last = remember(key) { LastKnown<T>() }
    SideEffect { if (value != null) last.value = value }
    return value ?: last.value
}

private class LastKnown<T : Any> {
    var value: T? = null
}

/** "Queue · 0:42 | 3:15 · Artist", leaving out what there isn't. */
private fun subtitleText(queue: String?, time: String?, artist: String?) =
    listOfNotNull(queue, time, artist).joinToString(" · ")

private val QUEUE_ICON_SIZE = 14.dp
private val QUEUE_ICON_GAP = 4.dp

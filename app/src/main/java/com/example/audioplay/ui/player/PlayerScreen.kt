package com.example.audioplay.ui.player

import androidx.annotation.OptIn
import androidx.annotation.PluralsRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick as onClickAction
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.rememberNextButtonState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberPreviousButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import androidx.media3.ui.compose.state.rememberRepeatButtonState
import androidx.media3.ui.compose.state.rememberSeekBackButtonState
import androidx.media3.ui.compose.state.rememberSeekForwardButtonState
import androidx.media3.ui.compose.state.rememberShuffleButtonState
import androidx.window.core.layout.WindowSizeClass
import com.example.audioplay.R
import com.example.audioplay.playback.Loop
import com.example.audioplay.playback.NowPlaying
import com.example.audioplay.playback.PlayPosition
import com.example.audioplay.playback.rememberPlayPosition
import com.example.audioplay.ui.common.AppSnackbarHost
import com.example.audioplay.ui.common.Artwork
import com.example.audioplay.ui.common.MediaControlsLayout
import com.example.audioplay.ui.common.ScrollOnceText
import com.example.audioplay.ui.common.ValueSlider
import com.example.audioplay.ui.common.formatCount
import com.example.audioplay.ui.common.formatDuration
import com.example.audioplay.ui.common.resolve
import com.example.audioplay.ui.common.scrollOnce
import com.example.audioplay.ui.common.windowSizeClass
import com.example.audioplay.ui.navigation.PlayingFrom
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The full player: artwork, title and artist (led by where the song is in
 * the list or queue, see SongName), shuffle, repeat and the rest of
 * ExtraControls, a seek bar, and the controls (previous, back, play/pause,
 * forward, next); in one column, or in a short window (a phone in landscape)
 * the artwork beside the rest. The ⋯ menu opens the queue (and clears it,
 * while there is one), the song's saved sections, the equalizer and the
 * sleep timer. [loop] is the song's A-B repeat (null: none), shown by the
 * A-B button ([onLoopButton]) and on the seek bar; the first time anyone
 * marks an A ([loopTipSeen] false) a message says how to mark the end, and
 * [onLoopTipShown] remembers it was shown. The header says where the
 * list is from ([playingFrom]); tapping it goes there ([onPlayingFrom]).
 *
 * Every control uses Media3's Compose state holders: each knows from the
 * player whether it applies right now (e.g. Previous with nothing before) and
 * does the standard thing when pressed.
 *
 * [nowPlaying] is the song shown; [player] null while not connected (coming
 * back to the app): the song stays, and the controls wait for the player.
 */
@OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    nowPlaying: NowPlaying,
    player: Player?,
    isFavorite: (String) -> Boolean,
    onToggleFavorite: (String) -> Unit,
    queueActive: Boolean,
    onClearQueue: () -> Unit,
    onClose: () -> Unit,
    onQueue: () -> Unit,
    onEqualizer: () -> Unit,
    onSleep: () -> Unit,
    playingFrom: PlayingFrom?,
    onPlayingFrom: () -> Unit,
    lyricsViewModel: LyricsViewModel,
    pitchFollowsSpeed: Boolean,
    onPitchFollowsSpeedChange: (Boolean) -> Unit,
    loop: Loop?,
    onLoopButton: () -> Unit,
    loopTipSeen: Boolean,
    onLoopTipShown: () -> Unit,
    onSections: () -> Unit,
    /** null: the song can't be shared (a track of an album kept as one file, or not in the library). */
    onShare: (() -> Unit)?,
) {
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val messages = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val loopTip = stringResource(R.string.loop_tip)
    val pressLoop = {
        // Marking A (none yet): the first time ever, say what comes next.
        if (loop == null && !loopTipSeen) {
            onLoopTipShown()
            scope.launch { messages.showSnackbar(loopTip, withDismissAction = true, duration = SnackbarDuration.Long) }
        }
        onLoopButton()
    }
    // Here, above the two layouts: kept through a rotation (see SpeedButton).
    var speedSheetOpen by rememberSaveable { mutableStateOf(false) }
    // Messages (the A-B tip) at the top, under the header: at the bottom
    // they'd cover play, which the tip says to press.
    Box {
        Scaffold(
            // See-through: PlayerSheet paints the background (it grows from the island).
            containerColor = Color.Transparent,
            // The text colour for that background (the page colour it grows into).
            // A see-through Scaffold can't work it out itself: it falls back to
            // the colour from above, and the sheet sits outside any Surface, so
            // that was black (the title and times were black on dark).
            contentColor = MaterialTheme.colorScheme.onSurface,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = stringResource(R.string.player_close))
                        }
                    },
                    title = { PlayingFromTitle(playingFrom, onPlayingFrom) },
                    actions = {
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.action_more_options))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                MenuItem(stringResource(R.string.tab_queue), R.drawable.ic_queue_music) { menuOpen = false; onQueue() }
                                // Always here while a queue is active; beside shuffle and repeat only when there's room.
                                if (queueActive) MenuItem(stringResource(R.string.player_clear_queue), R.drawable.ic_playlist_remove) { menuOpen = false; onClearQueue() }
                                MenuItem(stringResource(R.string.sections_title), R.drawable.ic_bookmark) { menuOpen = false; onSections() }
                                if (onShare != null) MenuItem(stringResource(R.string.action_share), R.drawable.ic_share) { menuOpen = false; onShare() }
                                MenuItem(stringResource(R.string.eq_title), R.drawable.ic_equalizer) { menuOpen = false; onEqualizer() }
                                MenuItem(stringResource(R.string.sleep_title), R.drawable.ic_bedtime) { menuOpen = false; onSleep() }
                            }
                        }
                    },
                )
            },
        ) { padding ->
            val position = rememberPlayPosition(player)
            val loaded = rememberLyrics(lyricsViewModel, nowPlaying)
            val lyricsOn by lyricsViewModel.on.collectAsStateWithLifecycle()
            // The previous song's while the new one's are read (see rememberLyrics).
            val hasLyrics = loaded?.lyrics != null
            val showLyrics = lyricsOn && hasLyrics

            // The parts, the same in either layout below.
            val cover = @Composable { modifier: Modifier ->
                SwipeableArtwork(player, nowPlaying.key, modifier) {
                    if (showLyrics) {
                        LyricsCard(loaded?.lyrics.takeIf { loaded?.songKey == nowPlaying.key }, player, Modifier.fillMaxSize())
                    } else {
                        Artwork(nowPlaying.art, size = null, corner = 16.dp, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            val name = @Composable {
                SongName(
                    nowPlaying.key,
                    nowPlaying.title,
                    nowPlaying.artist,
                    queueActive,
                    position,
                    // Where Next and Previous move through: the queue, else the header's list.
                    onClick = when {
                        queueActive -> onQueue
                        playingFrom != null -> onPlayingFrom
                        else -> null
                    },
                    clickLabel = when {
                        queueActive -> stringResource(R.string.player_go_to_queue)
                        playingFrom != null -> stringResource(R.string.player_go_to_list)
                        else -> null
                    },
                )
            }
            val controls = @Composable {
                ExtraControls(
                    player,
                    favorite = isFavorite(nowPlaying.key),
                    onToggleFavorite = { onToggleFavorite(nowPlaying.key) },
                    queueActive = queueActive,
                    onClearQueue = onClearQueue,
                    lyricsOn = lyricsOn.takeIf { hasLyrics },
                    onToggleLyrics = { lyricsViewModel.setOn(!lyricsOn) },
                    pitchFollowsSpeed = pitchFollowsSpeed,
                    onPitchFollowsSpeedChange = onPitchFollowsSpeedChange,
                    loop = loop,
                    onLoopButton = pressLoop,
                    speedSheetOpen = speedSheetOpen,
                    onSpeedSheetOpenChange = { speedSheetOpen = it },
                )
                Spacer(Modifier.height(8.dp))
                SeekBar(player, loop)
                Spacer(Modifier.height(8.dp))
                Controls(player)
            }

            // A short window (a phone in landscape) has no room for the cover
            // above the rest: two panes, the cover (or lyrics) on the left as
            // tall as there's room for, and the rest on the right.
            val twoPanes = !windowSizeClass().isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
            if (twoPanes) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(PANE_GAP),
                    modifier = Modifier
                        .padding(padding)
                        .fillMaxSize()
                        .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 16.dp),
                ) {
                    cover(Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true))
                    FillOrScroll(Modifier.weight(1f)) {
                        name()
                        Spacer(Modifier.height(16.dp))
                        Spacer(Modifier.weight(1f))
                        controls()
                    }
                }
                return@Scaffold
            }

            BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
                // Lyrics take the spare space too (more lines in view). Only on a
                // screen tall enough to have some; on a short one it stays square
                // and the page scrolls, as with the artwork.
                val fill = showLyrics && maxHeight >= FILL_MIN_HEIGHT
                FillOrScroll(
                    Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    cover(
                        Modifier
                            .widthIn(max = 420.dp)
                            .fillMaxWidth()
                            .then(if (fill) Modifier.weight(1f) else Modifier.aspectRatio(1f)),
                    )
                    Spacer(Modifier.height(24.dp))
                    name()
                    Spacer(Modifier.height(16.dp))
                    if (!fill) Spacer(Modifier.weight(1f))
                    controls()
                }
            }
        }
        AppSnackbarHost(
            messages,
            Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = TopAppBarDefaults.TopAppBarExpandedHeight),
        )
    }
}

/**
 * A column at least as tall as its space, so its weighted parts take the
 * spare height (the controls sit at the bottom); it scrolls only when its
 * content is taller than that (a short screen, large text).
 */
@Composable
private fun FillOrScroll(
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier) {
        Column(
            horizontalAlignment = horizontalAlignment,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight),
            content = content,
        )
    }
}

/**
 * The song's name over a line with where it is and its artist: "3 / 123 ·
 * Artist", led by "≡ Queue ·" while a queue is active (as in the mini
 * player), so it's clear what Next and Previous move through. Long lines
 * scroll sideways instead of being cut off. Tapping the line goes to what
 * it counts through ([onClick], read out as [clickLabel]): the queue, or
 * the list the header names; null, it isn't a button.
 */
@Composable
private fun SongName(
    songKey: String,
    title: String,
    artist: String?,
    queueActive: Boolean,
    position: PlayPosition?,
    onClick: (() -> Unit)?,
    clickLabel: String?,
) {
    val style = MaterialTheme.typography.bodyLarge
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val shownArtist = artist ?: stringResource(R.string.unknown_artist)
    val queue = if (queueActive) stringResource(R.string.player_queue) else null
    val spokenPosition = position?.let { stringResource(R.string.player_position_spoken, formatCount(it.number), formatCount(it.count)) }
    val shownPosition = position?.let { stringResource(R.string.player_position, formatCount(it.number), formatCount(it.count)) }
    Column(Modifier.fillMaxWidth()) {
        ScrollOnceText(title, MaterialTheme.typography.titleLarge, passKey = songKey)
        // A new song: a new pass.
        key(songKey) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    // Tap area as the header's (see PlayingFromTitle): padded, and pulled back so the text stays put.
                    .then(
                        if (onClick == null) Modifier
                        else Modifier
                            .offset(x = -TITLE_TAP_PADDING)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onClick)
                            .padding(horizontal = TITLE_TAP_PADDING, vertical = 2.dp),
                    )
                    .scrollOnce()
                    // Read as words: "Queue, song 2 of 5, Artist", not "2 slash 5".
                    .clearAndSetSemantics {
                        contentDescription = listOfNotNull(
                            queue,
                            spokenPosition,
                            shownArtist,
                        ).joinToString(", ")
                        if (onClick != null) {
                            role = Role.Button
                            onClickAction(clickLabel) { onClick(); true }
                        }
                    },
            ) {
                if (queueActive) {
                    Icon(
                        painterResource(R.drawable.ic_queue_music),
                        contentDescription = null,
                        tint = color,
                        // As tall as the letters, at any text size.
                        modifier = Modifier.padding(end = QUEUE_ICON_GAP).size(with(LocalDensity.current) { style.fontSize.toDp() }),
                    )
                }
                Text(
                    listOfNotNull(
                        queue,
                        shownPosition,
                        shownArtist,
                    ).joinToString(" · "),
                    style = style,
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

private val QUEUE_ICON_GAP = 4.dp

/** Between the two panes in landscape. */
private val PANE_GAP = 32.dp

/**
 * The row above the seek bar: shuffle, repeat and A-B repeat on the left,
 * then Clear queue while a queue is active, in the room the rest leaves: with its name
 * if that fits, else as its icon, else not at all (it's in the ⋯ menu too).
 * On the right the lyrics toggle (when the song has lyrics: [lyricsOn] not
 * null), playback speed (and pitch) and the favourite toggle.
 */
@OptIn(UnstableApi::class)
@Composable
private fun ExtraControls(
    player: Player?,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    queueActive: Boolean,
    onClearQueue: () -> Unit,
    lyricsOn: Boolean?,
    onToggleLyrics: () -> Unit,
    pitchFollowsSpeed: Boolean,
    onPitchFollowsSpeedChange: (Boolean) -> Unit,
    loop: Loop?,
    onLoopButton: () -> Unit,
    speedSheetOpen: Boolean,
    onSpeedSheetOpenChange: (Boolean) -> Unit,
) {
    val shuffle = rememberShuffleButtonState(player)
    val repeat = rememberRepeatButtonState(player)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        ToggleButton(
            icon = R.drawable.ic_shuffle,
            label = stringResource(R.string.action_shuffle),
            on = shuffle.shuffleOn,
            enabled = shuffle.isEnabled,
            onClick = shuffle::onClick,
        )
        // Off → one → all → off (Media3's order).
        val repeatMode = repeat.repeatModeState
        ToggleButton(
            icon = if (repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
            label = stringResource(
                when (repeatMode) {
                    Player.REPEAT_MODE_ONE -> R.string.player_repeat_one
                    Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
                    else -> R.string.player_repeat
                },
            ),
            on = repeatMode != Player.REPEAT_MODE_OFF,
            enabled = repeat.isEnabled,
            onClick = repeat::onClick,
        )
        LoopButton(loop, enabled = player != null, onClick = onLoopButton)
        // In the room between: the buttons on either side are measured first,
        // so large text never pushes them off.
        FirstThatFits(
            Modifier.weight(1f),
            {
                if (queueActive) {
                    TextButton(onClick = onClearQueue) {
                        Icon(painterResource(R.drawable.ic_playlist_remove), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.player_clear_queue), maxLines = 1, softWrap = false)
                    }
                }
            },
            { if (queueActive) ClearQueueIconButton(onClearQueue) },
        )
        // Lyrics, speed and favourite together on the right.
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (lyricsOn != null) {
                ToggleButton(R.drawable.ic_lyrics, stringResource(R.string.lyrics_title), on = lyricsOn, enabled = true, onClick = onToggleLyrics)
            }
            SpeedButton(player, pitchFollowsSpeed, onPitchFollowsSpeedChange, speedSheetOpen, onSpeedSheetOpenChange)
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    painterResource(if (favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border),
                    contentDescription = stringResource(if (favorite) R.string.song_remove_favorite else R.string.song_add_favorite),
                    tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * A-B repeat: the first press marks A where the song is, the second marks
 * B and the part between repeats, the third ends it. "A-B" for its icon:
 * dim when off, A lit once marked, both lit while it repeats. Drawn at an
 * icon's fixed size, like the icons beside it, so the row never outgrows
 * the screen with large text; TalkBack reads its name and what it's at.
 */
@Composable
private fun LoopButton(loop: Loop?, enabled: Boolean, onClick: () -> Unit) {
    val lit = if (enabled) MaterialTheme.colorScheme.primary else IconButtonDefaults.iconButtonColors().disabledContentColor
    val dim = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) OFF_ALPHA else OFF_ALPHA / 2)
    val label = stringResource(R.string.loop_ab_repeat)
    val end = loop?.endMs
    val state = when {
        loop == null -> stringResource(R.string.loop_state_off)
        end == null -> stringResource(R.string.loop_state_start, formatDuration(loop.startMs))
        else -> stringResource(R.string.loop_state_on, formatDuration(loop.startMs), formatDuration(end))
    }
    val glyph = with(LocalDensity.current) { LOOP_GLYPH_SIZE.toSp() }
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics {
            contentDescription = label
            stateDescription = state
        },
    ) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = if (loop != null) lit else dim)) { append("A") }
                withStyle(SpanStyle(color = if (end != null) lit else dim)) { append("-B") }
            },
            style = MaterialTheme.typography.titleMedium.copy(fontSize = glyph, lineHeight = glyph),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** The A-B button's letters: an icon's size, fixed (see LoopButton). */
private val LOOP_GLYPH_SIZE = 15.dp

/** Clear queue without its name, where that doesn't fit: the tooltip (touch and hold) and TalkBack give it. */
// Kotlin's own OptIn: Material's markers are Kotlin ones (the file's OptIn, androidx's, is for Media3's).
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClearQueueIconButton(onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(stringResource(R.string.player_clear_queue)) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick) {
            Icon(painterResource(R.drawable.ic_playlist_remove), contentDescription = stringResource(R.string.player_clear_queue), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/**
 * The cover, swiped sideways to skip: left for the next song, right for the
 * previous one, the same as the Next / Previous buttons (so the queue's and
 * repeat's rules apply). It follows the finger; let go past [SKIP_FRACTION]
 * of its width and it slides out, then the new song's cover slides in from
 * the other side. Less than that, or no song that way (the drag resists), and
 * it springs back. The buttons do the same for TalkBack users.
 */
@Composable
private fun SwipeableArtwork(
    player: Player?,
    songKey: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var widthPx by remember { mutableIntStateOf(0) }
    val currentKey by rememberUpdatedState(songKey)

    fun canGo(towardsNext: Boolean) = player?.isCommandAvailable(
        if (towardsNext) Player.COMMAND_SEEK_TO_NEXT else Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
    ) == true

    // Out one side, then (once the player has moved on) in from the other.
    suspend fun skip(towardsNext: Boolean) {
        val w = widthPx.toFloat()
        val from = currentKey
        offset.animateTo(if (towardsNext) -w else w)
        player?.run { if (towardsNext) seekToNext() else seekToPreviousMediaItem() }
        withTimeoutOrNull(SKIP_WAIT_MS) { snapshotFlow { currentKey }.first { it != from } }
        offset.snapTo(if (towardsNext) w else -w)
        offset.animateTo(0f)
    }

    Box(
        modifier
            .onSizeChanged { widthPx = it.width }
            .graphicsLayer {
                translationX = offset.value
                alpha = 1f - 0.5f * (abs(offset.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
            }
            .pointerInput(player) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            val moved = offset.value / widthPx.coerceAtLeast(1)
                            val towardsNext = moved < 0
                            if (abs(moved) > SKIP_FRACTION && canGo(towardsNext)) skip(towardsNext)
                            else offset.animateTo(0f)
                        }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f) } },
                ) { change, dx ->
                    change.consume()
                    val next = offset.value + dx
                    // No song that way: it moves a little, then springs back.
                    val resist = next != 0f && !canGo(towardsNext = next < 0)
                    scope.launch { offset.snapTo(offset.value + if (resist) dx * RESISTANCE else dx) }
                }
            },
    ) { content() }
}

/** The player's height from which the lyrics card fills the spare space. */
private val FILL_MIN_HEIGHT = 560.dp

private const val SKIP_FRACTION = 0.3f
private const val RESISTANCE = 0.25f
/** How long the cover waits off-screen for the player to change songs. */
private const val SKIP_WAIT_MS = 600L

/**
 * Position slider with elapsed and total time. While the finger is down the
 * slider shows where it is; the player only seeks on release (seeking on every
 * pixel would stutter the audio). An A-B repeat ([loop]) is marked on it
 * (see drawLoop).
 */
@OptIn(UnstableApi::class)
@Composable
private fun SeekBar(player: Player?, loop: Loop?) {
    // Ticks once a second: enough for a seconds display, and cheap.
    val progress = rememberProgressStateWithTickInterval(player, tickIntervalMs = PROGRESS_TICK_MS)
    val duration = progress.durationMs.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: if (duration > 0) progress.currentPositionMs.toFloat() / duration else 0f
    val shownMs = (fraction * duration).toLong()
    val seekLabel = stringResource(R.string.player_seek)
    val seekState = stringResource(R.string.player_seek_state, formatDuration(shownMs), formatDuration(duration))

    val markColor = MaterialTheme.colorScheme.tertiary
    val marks: (DrawScope.() -> Unit)? = loop?.takeIf { duration > 0 }?.let { { drawLoop(it, duration, fraction, markColor) } }

    MediaControlsLayout {
        ValueSlider(
            value = fraction.coerceIn(0f, 1f),
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { player?.seekTo((it * duration).toLong()) }
                dragging = null
            },
            enabled = duration > 0,
            trackOverlay = marks,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = seekLabel
                    stateDescription = seekState
                },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(shownMs), style = MaterialTheme.typography.labelMedium)
            Text(formatDuration(duration), style = MaterialTheme.typography.labelMedium)
        }
    }
}

/**
 * [loop]'s marks on the seek bar's track ([durationMs] long): A as "[" and
 * B as "]", the part between filled in. While only A is marked, the part
 * runs to the handle ([handle], where it is on the track, 0 to 1), so it
 * grows as the song plays or the handle is dragged: the end to mark. The
 * brackets' arms reach past the handle, so A shows even right under it.
 */
private fun DrawScope.drawLoop(loop: Loop, durationMs: Long, handle: Float, color: Color) {
    val reach = LOOP_MARK_REACH.toPx()
    val arm = LOOP_MARK_ARM.toPx()
    val clear = HANDLE_CLEARANCE.toPx()
    fun x(ms: Long) = (ms.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
    val handleX = handle.coerceIn(0f, 1f) * size.width
    val a = x(loop.startMs)
    // The handle moves once a tick, so just after A is marked it can sit up
    // to a tick before A: that's still on A (no part yet, "[" facing right).
    val onA = maxOf(clear, PROGRESS_TICK_MS.toFloat() / durationMs * size.width)
    val b = loop.endMs?.let(::x) ?: handleX.let { if (it < a && it >= a - onA) a else it }
    val start = minOf(a, b)
    val end = maxOf(a, b)
    // The part, kept off the gap around the handle as the track itself is.
    fun fill(from: Float, to: Float) {
        if (to > from) drawRect(color, Offset(from, 0f), Size(to - from, size.height))
    }
    fill(start, minOf(end, handleX - clear))
    fill(maxOf(start, handleX + clear), end)
    val stroke = Stroke(LOOP_MARK_WIDTH.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    // A bracket at [at], its arms toward the part ([toward] 1: right, -1: left).
    fun bracket(at: Float, toward: Int) {
        val tip = at + toward * arm
        val path = Path().apply {
            moveTo(tip, -reach)
            lineTo(at, -reach)
            lineTo(at, size.height + reach)
            lineTo(tip, size.height + reach)
        }
        drawPath(path, color, style = stroke)
    }
    // Only A marked: its bracket alone, facing the handle.
    val aOpensRight = a <= b
    bracket(a, if (aOpensRight) 1 else -1)
    if (loop.endMs != null) bracket(b, if (aOpensRight) -1 else 1)
}

private val LOOP_MARK_WIDTH = 3.dp
/** How often the seek bar's handle moves while playing. */
private const val PROGRESS_TICK_MS = 1_000L
/** How long the brackets' arms are: longer than the handle is wide, so they show beside it. */
private val LOOP_MARK_ARM = 8.dp
/** The gap the track leaves either side of the handle's centre (Material's handle and its gap). */
private val HANDLE_CLEARANCE = 8.dp
/** How far the loop's brackets reach past the track, above and below. */
private val LOOP_MARK_REACH = 6.dp

@OptIn(UnstableApi::class)
@Composable
private fun Controls(player: Player?) {
    val previous = rememberPreviousButtonState(player)
    val back = rememberSeekBackButtonState(player)
    val playPause = rememberPlayPauseButtonState(player)
    val forward = rememberSeekForwardButtonState(player)
    val next = rememberNextButtonState(player)

    MediaControlsLayout {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth(),
        ) {
            IconButton(onClick = previous::onClick, enabled = previous.isEnabled, modifier = Modifier.size(SIDE_BUTTON_SIZE)) {
                Icon(painterResource(R.drawable.ic_skip_previous), contentDescription = stringResource(R.string.action_previous), modifier = Modifier.size(SIDE_ICON_SIZE))
            }
            SeekButton(R.drawable.ic_seek_back, R.plurals.player_seek_back, back.seekBackAmountMs, back.isEnabled, numberFirst = true, back::onClick, Modifier.weight(1f, fill = false))
            FilledIconButton(onClick = playPause::onClick, enabled = playPause.isEnabled, modifier = Modifier.size(72.dp)) {
                Icon(
                    painterResource(if (playPause.showPlay) R.drawable.ic_play else R.drawable.ic_pause),
                    contentDescription = stringResource(if (playPause.showPlay) R.string.action_play else R.string.action_pause),
                    modifier = Modifier.size(40.dp),
                )
            }
            SeekButton(R.drawable.ic_seek_forward, R.plurals.player_seek_forward, forward.seekForwardAmountMs, forward.isEnabled, numberFirst = false, forward::onClick, Modifier.weight(1f, fill = false))
            IconButton(onClick = next::onClick, enabled = next.isEnabled, modifier = Modifier.size(SIDE_BUTTON_SIZE)) {
                Icon(painterResource(R.drawable.ic_skip_next), contentDescription = stringResource(R.string.action_next), modifier = Modifier.size(SIDE_ICON_SIZE))
            }
        }
    }
}

/**
 * Back or forward by the seek step (Settings), as the player reports it: the
 * arrow, with the step's seconds on the side it goes towards ([numberFirst]:
 * before it, for back). The seconds are text, at the user's text size; where
 * the row is short of room (a narrow phone, large text) only they shrink, so
 * every button stays (it's given at most its share of the row: see Controls).
 */
@Composable
private fun SeekButton(
    icon: Int,
    /** What TalkBack names the button, with the step's seconds: "Back 10 seconds". */
    @PluralsRes description: Int,
    stepMs: Long,
    enabled: Boolean,
    numberFirst: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val seconds = (stepMs / 1000).toString()
    val stepSeconds = (stepMs / 1000).toInt()
    val spoken = pluralStringResource(description, stepSeconds, formatCount(stepSeconds))
    val colors = IconButtonDefaults.iconButtonColors()
    val color = if (enabled) colors.contentColor else colors.disabledContentColor
    // The number quieter than the arrow, which stays the button's shape (as a song row's length); dimmed alike when off.
    val numberColor = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else colors.disabledContentColor
    val touch = LocalMinimumInteractiveComponentSize.current
    val style = MaterialTheme.typography.titleMedium
    // Down to Material's smallest text as it is at normal text size: with large
    // text on a narrow phone, smaller than the user's size rather than cut off.
    val smallest = with(LocalDensity.current) { MaterialTheme.typography.labelSmall.fontSize.value.dp.toSp() }
    val number = @Composable { m: Modifier ->
        Text(
            seconds,
            color = numberColor,
            style = style,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = smallest, maxFontSize = style.fontSize),
            modifier = m.clearAndSetSemantics {},
        )
    }
    // The arrow as far in from its edge as an icon button's icon is; the
    // number one gap from the arrow and one gap in from the other edge.
    val iconSide = (touch - SIDE_ICON_SIZE) / 2
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NUMBER_GAP),
        modifier = modifier
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            // Named as one thing to TalkBack: "Back 10 seconds" (the number itself isn't read).
            .semantics { contentDescription = spoken }
            .heightIn(min = touch)
            .padding(start = if (numberFirst) NUMBER_GAP else iconSide, end = if (numberFirst) iconSide else NUMBER_GAP),
    ) {
        // The number is measured last (weight), so the arrow always keeps its size.
        if (numberFirst) number(Modifier.weight(1f, fill = false))
        Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(SIDE_ICON_SIZE))
        if (!numberFirst) number(Modifier.weight(1f, fill = false))
    }
}

/**
 * The buttons either side of play/pause (previous, back, forward, next), and
 * their icons: all alike. Material's touch size, so the five buttons and the
 * seek step's numbers fit a narrow phone.
 */
private val SIDE_BUTTON_SIZE = 48.dp
private val SIDE_ICON_SIZE = 32.dp
/** Between a seek button's number and its arrow, and the number and the button's edge. */
private val NUMBER_GAP = 4.dp

/**
 * Lays out the first of [options] that fits the width it's given, at its
 * start; none if none fits. Each option is measured for the width it needs
 * (its intrinsic width), so the choice follows the text size and the room
 * around it; the others are never placed, so they're neither seen nor read out.
 */
@Composable
private fun FirstThatFits(modifier: Modifier, vararg options: @Composable () -> Unit) {
    Layout(contents = options.toList(), modifier = modifier) { measurables, constraints ->
        val chosen = measurables.firstOrNull { option ->
            val part = option.firstOrNull()
            part != null && part.maxIntrinsicWidth(constraints.maxHeight) <= constraints.maxWidth
        }?.firstOrNull()
        val placeable = chosen?.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val height = (placeable?.height ?: 0).coerceAtLeast(constraints.minHeight)
        layout(constraints.minWidth, height) {
            placeable?.placeRelative(0, (height - placeable.height) / 2)
        }
    }
}

/**
 * A control that is on or off: bright when on, dimmed when off, so the two
 * are easy to tell apart. Announced as a switch, on or off.
 */
@Composable
private fun ToggleButton(icon: Int, label: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    IconToggleButton(
        checked = on,
        onCheckedChange = { onClick() },
        enabled = enabled,
        colors = IconButtonDefaults.iconToggleButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = OFF_ALPHA),
            checkedContentColor = MaterialTheme.colorScheme.primary,
        ),
    ) {
        Icon(painterResource(icon), contentDescription = label)
    }
}

/** How faint a control that is off is. */
private const val OFF_ALPHA = 0.45f

@Composable
private fun MenuItem(label: String, icon: Int, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = onClick,
    )
}


/**
 * "Now playing", or where the list is from: its kind ("Playing from album")
 * over its name, with a › to say it leads there. The tap area is padded,
 * and pulled back by as much so the text lines up where "Now playing" was.
 */
@Composable
private fun PlayingFromTitle(playingFrom: PlayingFrom?, onClick: () -> Unit) {
    if (playingFrom == null) {
        Text(stringResource(R.string.common_now_playing), style = MaterialTheme.typography.titleMedium)
        return
    }
    Column(
        Modifier
            .offset(x = -TITLE_TAP_PADDING)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = stringResource(R.string.player_go_to_list), onClick = onClick)
            .padding(horizontal = TITLE_TAP_PADDING, vertical = 2.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(
            stringResource(playingFrom.kind).uppercase(LocalConfiguration.current.locales[0]),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                playingFrom.name.resolve(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private val TITLE_TAP_PADDING = 8.dp

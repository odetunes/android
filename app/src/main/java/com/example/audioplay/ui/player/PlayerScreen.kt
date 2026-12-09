package com.example.audioplay.ui.player

import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.window.core.layout.WindowSizeClass
import androidx.media3.ui.compose.state.rememberNextButtonState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberPlaybackSpeedState
import androidx.media3.ui.compose.state.rememberPreviousButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import androidx.media3.ui.compose.state.rememberRepeatButtonState
import androidx.media3.ui.compose.state.rememberShuffleButtonState
import com.example.audioplay.R
import com.example.audioplay.data.UNKNOWN_ARTIST
import com.example.audioplay.playback.rememberNowPlaying
import com.example.audioplay.ui.common.Artwork
import com.example.audioplay.ui.common.CenteredMessage
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.ValueSlider
import com.example.audioplay.ui.common.formatDuration
import com.example.audioplay.ui.common.windowSizeClass
import com.example.audioplay.ui.navigation.PlayingFrom
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * The full player: artwork, title and artist, favourite, a seek bar, and the
 * controls (shuffle, previous, play/pause, next, repeat); in one column, or
 * in a short window (a phone in landscape) the artwork beside the rest. The ⋯ menu opens
 * the queue, the equalizer and the sleep timer. The header says where the
 * list is from ([playingFrom]); tapping it goes there ([onPlayingFrom]).
 *
 * Every control uses Media3's Compose state holders: each knows from the
 * player whether it applies right now (e.g. Previous with nothing before) and
 * does the standard thing when pressed.
 */
@OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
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
) {
    var menuOpen by rememberSaveable { mutableStateOf(false) }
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
                        Icon(painterResource(R.drawable.ic_expand_more), contentDescription = "Close player")
                    }
                },
                title = { PlayingFromTitle(playingFrom, onPlayingFrom) },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "More options")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            MenuItem("Queue", R.drawable.ic_queue_music) { menuOpen = false; onQueue() }
                            MenuItem("Equalizer", R.drawable.ic_equalizer) { menuOpen = false; onEqualizer() }
                            MenuItem("Sleep timer", R.drawable.ic_bedtime) { menuOpen = false; onSleep() }
                        }
                    }
                },
            )
        },
    ) { padding ->
        val nowPlaying = player?.let { rememberNowPlaying(it) }
        if (player == null || nowPlaying == null) {
            CenteredMessage("Nothing is playing. Pick a song from your library.", Modifier.padding(padding))
            return@Scaffold
        }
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
        val name = @Composable { SongName(nowPlaying.title, nowPlaying.artist) }
        val controls = @Composable {
            ExtraControls(
                player,
                favorite = isFavorite(nowPlaying.key),
                onToggleFavorite = { onToggleFavorite(nowPlaying.key) },
                queueActive = queueActive,
                onClearQueue = onClearQueue,
                lyricsOn = lyricsOn.takeIf { hasLyrics },
                onToggleLyrics = { lyricsViewModel.setOn(!lyricsOn) },
            )
            Spacer(Modifier.height(8.dp))
            SeekBar(player)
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

/** The song's name over its artist; long ones scroll sideways instead of being cut off. */
@Composable
private fun SongName(title: String, artist: String?) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.basicMarquee())
        Text(
            artist ?: UNKNOWN_ARTIST,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.basicMarquee(),
        )
    }
}

/** Between the two panes in landscape. */
private val PANE_GAP = 32.dp

/**
 * The row above the seek bar: playback speed on the left, Clear queue in the
 * middle (only while a queue is active, so it also shows that one is), the
 * favourite toggle on the right. The lyrics toggle joins them when the song
 * has lyrics ([lyricsOn] not null).
 */
@OptIn(UnstableApi::class)
@Composable
private fun ExtraControls(
    player: Player,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    queueActive: Boolean,
    onClearQueue: () -> Unit,
    lyricsOn: Boolean?,
    onToggleLyrics: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        // Clear queue on the left, in the room the buttons on the right leave
        // (they're measured first, so large text never pushes them off).
        Box(Modifier.weight(1f)) {
            if (queueActive) {
                TextButton(onClick = onClearQueue) {
                    Icon(painterResource(R.drawable.ic_playlist_remove), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    OneLine("Clear queue")
                }
            }
        }
        // Lyrics, speed and favourite together on the right.
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (lyricsOn != null) {
                ToggleButton(R.drawable.ic_lyrics, "Lyrics", on = lyricsOn, enabled = true, onClick = onToggleLyrics)
            }
            SpeedButton(player)
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    painterResource(if (favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border),
                    contentDescription = if (favorite) "Remove from Favorite" else "Add to Favorite",
                    tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * The current speed ("1×"); tapped, a menu of speeds. Media3's speed state:
 * follows the player's speed, from here or anywhere else. ExoPlayer keeps the
 * pitch at any speed (voices don't go squeaky or deep).
 */
@OptIn(UnstableApi::class)
@Composable
private fun SpeedButton(player: Player, modifier: Modifier = Modifier) {
    val speed = rememberPlaybackSpeedState(player)
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        // No background; the icons' colour and a slightly larger label, so
        // "1×" sits with the heart beside it.
        TextButton(
            onClick = { open = true },
            enabled = speed.isEnabled,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier.semantics { contentDescription = "Playback speed ${speedLabel(speed.playbackSpeed)}" },
        ) { Text(speedLabel(speed.playbackSpeed), style = MaterialTheme.typography.titleMedium) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SPEEDS.forEach { s ->
                val current = s == speed.playbackSpeed
                DropdownMenuItem(
                    // The menu names normal speed; the button stays short ("1×").
                    text = {
                        Text(
                            if (s == 1f) "${speedLabel(s)} (Normal)" else speedLabel(s),
                            color = if (current) MaterialTheme.colorScheme.primary else Color.Unspecified,
                        )
                    },
                    trailingIcon = if (current) {
                        { Icon(painterResource(R.drawable.ic_check), contentDescription = "Current") }
                    } else null,
                    onClick = {
                        speed.updatePlaybackSpeed(s)
                        open = false
                    },
                )
            }
        }
    }
}

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** 1 → "1×", 1.25 → "1.25×", 0.5 → "0.5×". */
private fun speedLabel(speed: Float): String =
    "%.2f".format(java.util.Locale.ROOT, speed).trimEnd('0').trimEnd('.') + "×"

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
    player: Player,
    songKey: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var widthPx by remember { mutableIntStateOf(0) }
    val currentKey by rememberUpdatedState(songKey)

    fun canGo(towardsNext: Boolean) = player.isCommandAvailable(
        if (towardsNext) Player.COMMAND_SEEK_TO_NEXT else Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
    )

    // Out one side, then (once the player has moved on) in from the other.
    suspend fun skip(towardsNext: Boolean) {
        val w = widthPx.toFloat()
        val from = currentKey
        offset.animateTo(if (towardsNext) -w else w)
        if (towardsNext) player.seekToNext() else player.seekToPreviousMediaItem()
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
 * pixel would stutter the audio).
 */
@OptIn(UnstableApi::class)
@Composable
private fun SeekBar(player: Player) {
    // Ticks once a second: enough for a seconds display, and cheap.
    val progress = rememberProgressStateWithTickInterval(player, tickIntervalMs = 1_000)
    val duration = progress.durationMs.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: if (duration > 0) progress.currentPositionMs.toFloat() / duration else 0f
    val shownMs = (fraction * duration).toLong()

    ValueSlider(
        value = fraction.coerceIn(0f, 1f),
        onValueChange = { dragging = it },
        onValueChangeFinished = {
            dragging?.let { player.seekTo((it * duration).toLong()) }
            dragging = null
        },
        enabled = duration > 0,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "Seek"
                stateDescription = "${formatDuration(shownMs)} of ${formatDuration(duration)}"
            },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatDuration(shownMs), style = MaterialTheme.typography.labelMedium)
        Text(formatDuration(duration), style = MaterialTheme.typography.labelMedium)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Controls(player: Player) {
    val shuffle = rememberShuffleButtonState(player)
    val previous = rememberPreviousButtonState(player)
    val playPause = rememberPlayPauseButtonState(player)
    val next = rememberNextButtonState(player)
    val repeat = rememberRepeatButtonState(player)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxWidth(),
    ) {
        ToggleButton(
            icon = R.drawable.ic_shuffle,
            label = "Shuffle",
            on = shuffle.shuffleOn,
            enabled = shuffle.isEnabled,
            onClick = shuffle::onClick,
        )
        IconButton(onClick = previous::onClick, enabled = previous.isEnabled, modifier = Modifier.size(56.dp)) {
            Icon(painterResource(R.drawable.ic_skip_previous), contentDescription = "Previous", modifier = Modifier.size(36.dp))
        }
        FilledIconButton(onClick = playPause::onClick, enabled = playPause.isEnabled, modifier = Modifier.size(72.dp)) {
            Icon(
                painterResource(if (playPause.showPlay) R.drawable.ic_play else R.drawable.ic_pause),
                contentDescription = if (playPause.showPlay) "Play" else "Pause",
                modifier = Modifier.size(40.dp),
            )
        }
        IconButton(onClick = next::onClick, enabled = next.isEnabled, modifier = Modifier.size(56.dp)) {
            Icon(painterResource(R.drawable.ic_skip_next), contentDescription = "Next", modifier = Modifier.size(36.dp))
        }
        // Off → one → all → off (Media3's order).
        val repeatMode = repeat.repeatModeState
        ToggleButton(
            icon = if (repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
            label = when (repeatMode) {
                Player.REPEAT_MODE_ONE -> "Repeat one"
                Player.REPEAT_MODE_ALL -> "Repeat all"
                else -> "Repeat"
            },
            on = repeatMode != Player.REPEAT_MODE_OFF,
            enabled = repeat.isEnabled,
            onClick = repeat::onClick,
        )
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
        Text("Now playing", style = MaterialTheme.typography.titleMedium)
        return
    }
    Column(
        Modifier
            .offset(x = -TITLE_TAP_PADDING)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Go to the list", onClick = onClick)
            .padding(horizontal = TITLE_TAP_PADDING, vertical = 2.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(
            playingFrom.kind.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                playingFrom.name,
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

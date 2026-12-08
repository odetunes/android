package com.example.audioplay.ui.player

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.rememberNextButtonState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberPreviousButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import androidx.media3.ui.compose.state.rememberRepeatButtonState
import androidx.media3.ui.compose.state.rememberShuffleButtonState
import coil3.compose.AsyncImage
import com.example.audioplay.R
import com.example.audioplay.playback.rememberNowPlaying
import com.example.audioplay.ui.common.CenteredMessage
import com.example.audioplay.ui.common.ValueSlider
import com.example.audioplay.ui.common.formatDuration

/**
 * The full player: artwork, title and artist, favourite, a seek bar, and the
 * controls (shuffle, previous, play/pause, next, repeat). The ⋯ menu opens
 * the queue, the equalizer and the sleep timer.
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
    onClose: () -> Unit,
    onQueue: () -> Unit,
    onEqualizer: () -> Unit,
    onSleep: () -> Unit,
) {
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_expand_more), contentDescription = "Close player")
                    }
                },
                title = { Text("Now playing", style = MaterialTheme.typography.titleMedium) },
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
        // Scrolls only when the screen is too short (landscape, large text).
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
        ) {
            AsyncImage(
                model = nowPlaying.art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.height(24.dp))

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    // Long titles scroll sideways instead of being cut off.
                    Text(
                        nowPlaying.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(),
                    )
                    Text(
                        nowPlaying.artist ?: "Unknown artist",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(),
                    )
                }
                val favorite = isFavorite(nowPlaying.key)
                IconButton(onClick = { onToggleFavorite(nowPlaying.key) }) {
                    Icon(
                        painterResource(if (favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border),
                        contentDescription = if (favorite) "Remove from Favorite" else "Add to Favorite",
                        tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))

            SeekBar(player)
            Spacer(Modifier.height(8.dp))
            Controls(player)
        }
    }
}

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
        // Off → all → one → off.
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

/** A control that is on or off: coloured when on, and announced as on/off. */
@Composable
private fun ToggleButton(icon: Int, label: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { stateDescription = if (on) "On" else "Off" },
    ) {
        Icon(
            painterResource(icon),
            contentDescription = label,
            tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MenuItem(label: String, icon: Int, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = onClick,
    )
}

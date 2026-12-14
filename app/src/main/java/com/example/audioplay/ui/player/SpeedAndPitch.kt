package com.example.audioplay.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.example.audioplay.ui.common.AppBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import com.example.audioplay.R
import com.example.audioplay.ui.common.SheetTitle
import com.example.audioplay.ui.common.SheetTitleDefaults
import com.example.audioplay.ui.settings.SwitchRow
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pitch as the player takes it (a factor: 1 = as recorded, 2 = an octave
 * up) from what the Speed & pitch sheet shows: semitones (a piano key's
 * step; 12 = an octave), on top of the speed when pitch follows it.
 */
internal object PitchSteps {
    const val MAX = 12

    fun pitch(speed: Float, semitones: Int, followsSpeed: Boolean): Float =
        base(speed, followsSpeed) * 2f.pow(semitones / 12f)

    /** The semitones [pitch] is at, rounded to the nearest step. */
    fun semitones(speed: Float, pitch: Float, followsSpeed: Boolean): Int =
        (12 * log2(pitch / base(speed, followsSpeed))).roundToInt().coerceIn(-MAX, MAX)

    private fun base(speed: Float, followsSpeed: Boolean) = if (followsSpeed) speed else 1f
}

/** The player's speed and pitch, and whether they can be changed now; follows the player. */
private class SpeedAndPitch(val parameters: PlaybackParameters, val enabled: Boolean)

@Composable
private fun rememberSpeedAndPitch(player: Player?): SpeedAndPitch {
    fun read() = SpeedAndPitch(
        player?.playbackParameters ?: PlaybackParameters.DEFAULT,
        player?.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH) == true,
    )
    var state by remember(player) { mutableStateOf(read()) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_AVAILABLE_COMMANDS_CHANGED)) state = read()
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    return state
}

/**
 * The current speed ("1×"), with a dot while the pitch isn't as recorded;
 * tapped, the Speed & pitch sheet. Follows the player's speed and pitch,
 * changed from here or anywhere else. Whether the sheet is open
 * ([sheetOpen]) is the caller's: the player builds its controls in another
 * place in each layout, so state kept here would be lost on a rotation.
 */
@Composable
internal fun SpeedButton(
    player: Player?,
    pitchFollowsSpeed: Boolean,
    onPitchFollowsSpeedChange: (Boolean) -> Unit,
    sheetOpen: Boolean,
    onSheetOpenChange: (Boolean) -> Unit,
) {
    val state = rememberSpeedAndPitch(player)
    val speed = state.parameters.speed
    val pitchChanged = state.parameters.pitch != 1f
    val speedDescription = stringResource(R.string.player_speed, speedLabel(speed))
    val description = if (pitchChanged) stringResource(R.string.player_speed_pitch_changed, speedDescription) else speedDescription
    // No background; the icons' colour and a slightly larger label, so
    // "1×" sits with the heart beside it.
    TextButton(
        onClick = { onSheetOpenChange(true) },
        enabled = state.enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        contentPadding = PaddingValues(horizontal = 8.dp),
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        BadgedBox(badge = { if (pitchChanged) Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
            Text(speedLabel(speed), style = MaterialTheme.typography.titleMedium)
        }
    }
    if (sheetOpen) {
        SpeedPitchSheet(
            parameters = state.parameters,
            followsSpeed = pitchFollowsSpeed,
            onChange = { player?.playbackParameters = it },
            onFollowsSpeedChange = onPitchFollowsSpeedChange,
            onDismiss = { onSheetOpenChange(false) },
        )
    }
}

/**
 * Speed (a choice of steps), pitch in semitones, and whether pitch follows
 * the speed. Applies each change at once, as the Sort sheet does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedPitchSheet(
    parameters: PlaybackParameters,
    followsSpeed: Boolean,
    onChange: (PlaybackParameters) -> Unit,
    onFollowsSpeedChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val speed = parameters.speed
    val semitones = PitchSteps.semitones(speed, parameters.pitch, followsSpeed)
    fun set(speed: Float, semitones: Int, followsSpeed: Boolean) =
        onChange(PlaybackParameters(speed, PitchSteps.pitch(speed, semitones, followsSpeed)))

    // Hidden or fully open, never half-open (as the song options): with a
    // half-open height, Back didn't always close it.
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    AppBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        // Scrolls when taller than the room (landscape, large text).
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            SheetTitle(stringResource(R.string.player_speed_pitch_title), Modifier.padding(SheetTitleDefaults.Padding))
            SectionLabel(stringResource(R.string.player_speed_title))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                SPEEDS.forEach { s ->
                    FilterChip(
                        selected = s == speed,
                        onClick = { set(s, semitones, followsSpeed) },
                        label = { Text(speedLabel(s)) },
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp),
            ) {
                Box(Modifier.weight(1f)) { SectionLabel(stringResource(R.string.player_pitch_title)) }
                // The count picks the plural form; it's the size of the step, so without its sign.
                val stepsDescription = pluralStringResource(R.plurals.player_pitch_semitones, abs(semitones), semitoneLabel(semitones))
                IconButton(onClick = { set(speed, semitones - 1, followsSpeed) }, enabled = semitones > -PitchSteps.MAX) {
                    Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.player_pitch_lower))
                }
                Text(
                    semitoneLabel(semitones),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 40.dp).semantics { stateDescription = stepsDescription },
                )
                IconButton(onClick = { set(speed, semitones + 1, followsSpeed) }, enabled = semitones < PitchSteps.MAX) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.player_pitch_raise))
                }
                TextButton(onClick = { set(speed, 0, followsSpeed) }, enabled = semitones != 0) {
                    Text(stringResource(R.string.player_pitch_reset))
                }
            }
            SwitchRow(
                title = stringResource(R.string.player_pitch_follows_speed),
                summary = stringResource(R.string.player_pitch_follows_speed_summary),
                icon = null,
                checked = followsSpeed,
                onCheckedChange = { on ->
                    onFollowsSpeedChange(on)
                    set(speed, semitones, on)
                },
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** 1 → "1×", 1.25 → "1.25×", 0.5 → "0.5×". */
private fun speedLabel(speed: Float): String =
    "%.2f".format(java.util.Locale.ROOT, speed).trimEnd('0').trimEnd('.') + "×"

/** 0 → "0", 2 → "+2", -3 → "−3" (a true minus sign, the width of the plus). */
private fun semitoneLabel(semitones: Int): String = when {
    semitones > 0 -> "+$semitones"
    semitones < 0 -> "−${-semitones}"
    else -> "0"
}

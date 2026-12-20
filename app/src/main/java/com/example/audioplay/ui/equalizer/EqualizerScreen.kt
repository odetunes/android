package com.example.audioplay.ui.equalizer

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import com.example.audioplay.ui.common.AppBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.audioplay.R
import com.example.audioplay.playback.eq.EqPreset
import com.example.audioplay.playback.eq.EqPresets
import com.example.audioplay.playback.eq.EqSettings
import com.example.audioplay.ui.common.BarScaffold
import com.example.audioplay.ui.common.CenteredListItem
import com.example.audioplay.ui.common.ConfirmDialog
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.NameDialog
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.ScrollingContent
import com.example.audioplay.ui.common.SheetTitle
import com.example.audioplay.ui.common.SheetTitleDefaults
import com.example.audioplay.ui.common.SmallSwitch
import com.example.audioplay.ui.common.ValueSlider
import com.example.audioplay.ui.common.resolve
import kotlin.math.roundToInt

/**
 * The equalizer: on/off, which output it's tuning, presets, the bass boost,
 * the preamp and the 10 bands as horizontal sliders (label, slider, value). Horizontal rows
 * fit a phone, are easy to drag precisely, and work well with TalkBack.
 */
@Composable
fun EqualizerScreen(onBack: () -> Unit, viewModel: EqualizerViewModel = viewModel(factory = EqualizerViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings = state.settings
    var presetsOpen by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.eq_title)

    BarScaffold(
        topBar = { look ->
            DetailTopBar(title, null, onBack, look = look) {
                SmallSwitch(
                    checked = settings.enabled && !state.hiResOutput,
                    onCheckedChange = viewModel::setEnabled,
                    enabled = !state.hiResOutput,
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .semantics { contentDescription = title },
                )
            }
        },
    ) {
        ScrollingContent(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (state.hiResOutput) HiResBanner(onTurnOff = viewModel::turnOffHiResOutput)
            Text(
                stringResource(R.string.eq_tuning_for, state.output.name.resolve()),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                if (state.ownSettings) {
                    stringResource(R.string.eq_own_settings)
                } else {
                    stringResource(R.string.eq_speaker_settings)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 12.dp),
            ) {
                // The chevron says it opens a list, not that it acts at once.
                OutlinedButton(onClick = { presetsOpen = true }, modifier = Modifier.weight(1f)) {
                    OneLine(
                        stringResource(R.string.eq_preset_button, state.active?.name?.resolve() ?: stringResource(R.string.eq_preset_custom)),
                        Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                }
                TextButton(
                    onClick = viewModel::reset,
                    enabled = !EqPresets.isReset(settings),
                ) { Text(stringResource(R.string.eq_reset)) }
            }

            // With hi-res output on, the player plays songs unprocessed: nothing here applies.
            val enabled = settings.enabled && !state.hiResOutput
            BassBoost(settings.bassDb, enabled, viewModel::setBass)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            val res = LocalResources.current
            val preamp = stringResource(R.string.eq_preamp)
            val columns = gainColumns(listOf(preamp) + settings.bands.map { frequencyLabel(res, it.frequencyHz) })
            GainRow(preamp, settings.preampDb, enabled, columns) { viewModel.setPreamp(it) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            settings.bands.forEachIndexed { i, band ->
                GainRow(frequencyLabel(res, band.frequencyHz), band.gainDb, enabled, columns) { viewModel.setBand(i, it) }
            }
            // Off by its own switch (hi-res output says so in its banner at the top).
            if (!settings.enabled && !state.hiResOutput) {
                Text(
                    stringResource(R.string.eq_turn_on_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )
            }
        }
    }

    if (presetsOpen) {
        PresetsSheet(state, viewModel, onDismiss = { presetsOpen = false })
    }
}

/** The gain rows' name and value column widths, the same in every row so the sliders line up. */
private data class GainColumns(val label: Dp, val value: Dp)

/**
 * Each column as wide as its widest text at the user's text size (never
 * below the usual width), so large text doesn't break "Preamp" or "31 Hz"
 * over two lines.
 */
@Composable
private fun gainColumns(labels: List<String>): GainColumns {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelLarge
    val valueStyle = MaterialTheme.typography.labelMedium
    val max = EqSettings.MAX_GAIN_DB
    val res = LocalResources.current
    // The widest value a slider can show.
    val values = listOf(formatDb(res, -max), formatDb(res, max), formatDb(res, 0.5f - max))
    return remember(labels, labelStyle, valueStyle, density) {
        fun widest(texts: List<String>, style: TextStyle) = with(density) {
            texts.maxOf { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width }.toDp()
        }
        // Each with a gap on its slider's side.
        GainColumns(
            label = (widest(labels, labelStyle) + GAIN_COLUMN_GAP).coerceAtLeast(GAIN_COLUMN_MIN),
            value = (widest(values, valueStyle) + GAIN_COLUMN_GAP).coerceAtLeast(GAIN_COLUMN_MIN),
        )
    }
}

private val GAIN_COLUMN_MIN = 64.dp
private val GAIN_COLUMN_GAP = 8.dp

/** One slider row: name, −12…+12 dB in half-dB steps, the value. */
@Composable
private fun GainRow(label: String, db: Float, enabled: Boolean, columns: GainColumns, onChange: (Float) -> Unit) {
    val max = EqSettings.MAX_GAIN_DB
    val value = formatDb(LocalResources.current, db)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, modifier = Modifier.width(columns.label))
        ValueSlider(
            value = db,
            // Half-dB steps: fine enough to hear, and keeps values tidy (so a
            // slider moved back lands exactly on the preset's value again).
            onValueChange = { onChange((it * 2).roundToInt() / 2f) },
            valueRange = -max..max,
            // As stops too, so a key press moves half a dB (rounding a smaller
            // move would leave the value where it was).
            steps = halfDbStops(-max..max),
            showTicks = false,
            enabled = enabled,
            modifier = Modifier
                .weight(1f)
                .semantics {
                    contentDescription = label
                    stateDescription = value
                },
        )
        Text(
            value,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(columns.value),
        )
    }
}

/**
 * A slider's stops between its ends for [range] in half-dB steps (the ends
 * themselves aren't counted): 47 for −12…+12 dB.
 */
internal fun halfDbStops(range: ClosedFloatingPointRange<Float>): Int =
    ((range.endInclusive - range.start) * 2).roundToInt() - 1

/**
 * The bass boost: its name and value above a full-width slider (its name is
 * longer than a band's in most languages, so it doesn't share their columns),
 * 0…+12 dB in half-dB steps like the bands, and why the song gets quieter.
 */
@Composable
private fun BassBoost(db: Float, enabled: Boolean, onChange: (Float) -> Unit) {
    val label = stringResource(R.string.eq_bass_boost)
    val value = formatDb(LocalResources.current, db)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
    }
    ValueSlider(
        value = db,
        onValueChange = { onChange((it * 2).roundToInt() / 2f) },
        valueRange = 0f..EqSettings.MAX_GAIN_DB,
        steps = halfDbStops(0f..EqSettings.MAX_GAIN_DB),
        showTicks = false,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = label
                stateDescription = value
            },
    )
    Text(
        stringResource(R.string.eq_bass_boost_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Presets: built-in, then yours (rename/delete), then "Save current as preset". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetsSheet(state: EqualizerState, viewModel: EqualizerViewModel, onDismiss: () -> Unit) {
    var saving by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)

    AppBottomSheet(onDismissRequest = onDismiss) {
        SheetTitle(stringResource(R.string.eq_presets_title), Modifier.padding(SheetTitleDefaults.Padding))
        LazyColumn(Modifier.navigationBarsPadding()) {
            item(key = "save") {
                CenteredListItem(
                    onClick = { saving = true },
                    leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    colors = transparent,
                ) { Text(stringResource(R.string.eq_save_current)) }
                HorizontalDivider()
            }
            items(state.presets, key = { it.key }) { preset ->
                val active = preset.key == state.active?.key
                CenteredListItem(
                    onClick = {
                        viewModel.apply(preset)
                        onDismiss()
                    },
                    supportingContent = if (active) ({ Text(stringResource(R.string.eq_preset_current)) }) else null,
                    trailingContent = if (preset.builtIn) null else ({
                        PresetMenu(onRename = { renaming = preset.key }, onDelete = { deleting = preset.key })
                    }),
                    colors = transparent,
                ) { OneLine(preset.name.resolve()) }
            }
        }
    }

    if (saving) {
        NameDialog(
            title = stringResource(R.string.eq_save_preset_title),
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { name -> saving = false; viewModel.saveAs(name) },
            onDismiss = { saving = false },
        )
    }
    state.presets.firstOrNull { it.key == renaming }?.let { preset ->
        NameDialog(
            title = stringResource(R.string.eq_rename_preset_title),
            confirmLabel = stringResource(R.string.action_rename),
            initial = preset.name.resolve(),
            onConfirm = { name -> renaming = null; viewModel.rename(preset, name) },
            onDismiss = { renaming = null },
        )
    }
    state.presets.firstOrNull { it.key == deleting }?.let { preset: EqPreset ->
        ConfirmDialog(
            title = stringResource(R.string.eq_delete_preset_title, preset.name.resolve()),
            text = stringResource(R.string.eq_delete_preset_text),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = { deleting = null; viewModel.delete(preset) },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun PresetMenu(onRename: () -> Unit, onDelete: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.eq_preset_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_rename)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                onClick = { open = false; onRename() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}

/** 31 Hz, 1 kHz, 16 kHz. */
private fun frequencyLabel(res: Resources, hz: Int) =
    if (hz >= 1_000) res.getString(R.string.eq_frequency_khz, hz / 1_000) else res.getString(R.string.eq_frequency_hz, hz)

/** +3.5 dB, 0 dB, −2 dB. */
private fun formatDb(res: Resources, db: Float): String {
    val text = if (db == db.toInt().toFloat()) db.toInt().toString() else "%.1f".format(db)
    val signed = when {
        db > 0 -> "+$text"
        db < 0 -> "−${text.removePrefix("-")}"
        else -> "0"
    }
    return res.getString(R.string.eq_gain_db, signed)
}

/**
 * Why nothing here can be changed while hi-res output is on, first on the
 * screen, with the way out: the top switch and the sliders are disabled then.
 */
@Composable
private fun HiResBanner(onTurnOff: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp)) {
            Icon(painterResource(R.drawable.ic_audio_waveform), contentDescription = null)
            Text(
                stringResource(R.string.eq_off_for_hi_res),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            TextButton(onClick = onTurnOff) { Text(stringResource(R.string.eq_turn_off_hi_res)) }
        }
    }
}

package com.example.audioplay.ui.equalizer

import com.example.audioplay.ui.common.miniPlayerSpace
import androidx.compose.foundation.layout.Arrangement
import com.example.audioplay.ui.common.BlurBehind
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.audioplay.R
import com.example.audioplay.playback.eq.EqPreset
import com.example.audioplay.playback.eq.EqPresets
import com.example.audioplay.playback.eq.EqSettings
import com.example.audioplay.ui.common.ConfirmDialog
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.NameDialog
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.ValueSlider
import kotlin.math.roundToInt

/**
 * The equalizer: on/off, which output it's tuning, presets, the preamp and
 * the 10 bands as horizontal sliders (label, slider, value). Horizontal rows
 * fit a phone, are easy to drag precisely, and work well with TalkBack.
 */
@Composable
fun EqualizerScreen(onBack: () -> Unit, viewModel: EqualizerViewModel = viewModel(factory = EqualizerViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings = state.settings
    var presetsOpen by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            DetailTopBar("Equalizer", null, onBack) {
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = viewModel::setEnabled,
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .semantics { contentDescription = "Equalizer" },
                )
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = miniPlayerSpace)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text("Tuning for ${state.output.name}", style = MaterialTheme.typography.titleMedium)
            Text(
                if (state.ownSettings) {
                    "Each output keeps its own settings and switches automatically."
                } else {
                    "Using the phone speaker's settings until you change something here."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 12.dp),
            ) {
                OutlinedButton(onClick = { presetsOpen = true }, modifier = Modifier.weight(1f)) {
                    OneLine("Preset: ${state.active?.name ?: "Custom"}")
                }
                TextButton(
                    onClick = { EqPresets.BUILT_IN.first().let(viewModel::apply) },
                    enabled = state.active?.key != EqPresets.BUILT_IN.first().key,
                ) { Text("Reset") }
            }

            val enabled = settings.enabled
            GainRow("Preamp", settings.preampDb, enabled) { viewModel.setPreamp(it) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            settings.bands.forEachIndexed { i, band ->
                GainRow(frequencyLabel(band.frequencyHz), band.gainDb, enabled) { viewModel.setBand(i, it) }
            }
            if (!enabled) {
                Text(
                    "Turn the equalizer on to change the sound.",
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

/** One slider row: name, −12…+12 dB in half-dB steps, the value. */
@Composable
private fun GainRow(label: String, db: Float, enabled: Boolean, onChange: (Float) -> Unit) {
    val max = EqSettings.MAX_GAIN_DB
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(64.dp))
        ValueSlider(
            value = db,
            // Half-dB steps: fine enough to hear, and keeps values tidy (so a
            // slider moved back lands exactly on the preset's value again).
            onValueChange = { onChange((it * 2).roundToInt() / 2f) },
            valueRange = -max..max,
            enabled = enabled,
            modifier = Modifier
                .weight(1f)
                .semantics {
                    contentDescription = label
                    stateDescription = formatDb(db)
                },
        )
        Text(
            formatDb(db),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.width(64.dp),
        )
    }
}

/** Presets: built-in, then yours (rename/delete), then "Save current as preset". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetsSheet(state: EqualizerState, viewModel: EqualizerViewModel, onDismiss: () -> Unit) {
    var saving by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        BlurBehind()
        LazyColumn(Modifier.navigationBarsPadding()) {
            item(key = "save") {
                ListItem(
                    onClick = { saving = true },
                    leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    colors = transparent,
                ) { Text("Save current as preset") }
                HorizontalDivider()
            }
            items(state.presets, key = { it.key }) { preset ->
                val active = preset.key == state.active?.key
                ListItem(
                    onClick = {
                        viewModel.apply(preset)
                        onDismiss()
                    },
                    supportingContent = if (active) ({ Text("Current") }) else null,
                    trailingContent = if (preset.builtIn) null else ({
                        PresetMenu(onRename = { renaming = preset.key }, onDelete = { deleting = preset.key })
                    }),
                    colors = transparent,
                ) { OneLine(preset.name) }
            }
        }
    }

    if (saving) {
        NameDialog(
            title = "Save preset",
            confirmLabel = "Save",
            onConfirm = { name -> saving = false; viewModel.saveAs(name) },
            onDismiss = { saving = false },
        )
    }
    state.presets.firstOrNull { it.key == renaming }?.let { preset ->
        NameDialog(
            title = "Rename preset",
            confirmLabel = "Rename",
            initial = preset.name,
            onConfirm = { name -> renaming = null; viewModel.rename(preset, name) },
            onDismiss = { renaming = null },
        )
    }
    state.presets.firstOrNull { it.key == deleting }?.let { preset: EqPreset ->
        ConfirmDialog(
            title = "Delete “${preset.name}”?",
            text = "The preset is deleted. Your current equalizer settings don't change.",
            confirmLabel = "Delete",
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
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Preset options")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Rename") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                onClick = { open = false; onRename() },
            )
            DropdownMenuItem(
                text = { Text("Delete") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}

/** 31 Hz, 1 kHz, 16 kHz. */
private fun frequencyLabel(hz: Int) = if (hz >= 1_000) "${hz / 1_000} kHz" else "$hz Hz"

/** +3.5 dB, 0 dB, −2 dB. */
private fun formatDb(db: Float): String {
    val text = if (db == db.toInt().toFloat()) db.toInt().toString() else "%.1f".format(db)
    return when {
        db > 0 -> "+$text dB"
        db < 0 -> "−${text.removePrefix("-")} dB"
        else -> "0 dB"
    }
}

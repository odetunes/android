package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.playback.SleepState

private val PRESETS = listOf(15, 30, 45, 60)
private const val MAX_MINUTES = 24 * 60

/** Choose when playback stops: after N minutes, or at the end of the current song. */
@Composable
fun SleepDialog(
    current: SleepState,
    onMinutes: (Int) -> Unit,
    onEndOfSong: () -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit,
) {
    var custom by rememberSaveable { mutableStateOf("") }
    val customMinutes = custom.toIntOrNull()?.takeIf { it in 1..MAX_MINUTES }

    AppDialog(
        title = stringResource(R.string.sleep_title),
        onDismissRequest = onDismiss,
        text = {
            sleepLabel(current, ticking = true)?.let { Text(stringResource(R.string.sleep_now, it)) }
            PRESETS.forEach { minutes ->
                TextButton(onClick = { onMinutes(minutes) }, Modifier.fillMaxWidth()) {
                    Text(pluralStringResource(R.plurals.sleep_minutes, minutes, formatCount(minutes)), Modifier.fillMaxWidth())
                }
            }
            TextButton(onClick = onEndOfSong, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.sleep_end_of_current_song), Modifier.fillMaxWidth())
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = custom,
                    onValueChange = { text -> custom = text.filter(Char::isDigit).take(4) },
                    label = { Text(stringResource(R.string.sleep_minutes_field)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { customMinutes?.let(onMinutes) }, enabled = customMinutes != null) {
                    Text(stringResource(R.string.sleep_start))
                }
            }
        },
        confirmButton = {
            if (current != SleepState.Off) TextButton(onClick = onCancelTimer) { Text(stringResource(R.string.sleep_turn_off)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

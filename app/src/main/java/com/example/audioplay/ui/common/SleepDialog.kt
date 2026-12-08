package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { BlurBehind(); Text("Sleep timer") },
        text = {
            Column {
                sleepLabel(current, ticking = true)?.let { Text("Now: $it") }
                PRESETS.forEach { minutes ->
                    TextButton(onClick = { onMinutes(minutes) }, Modifier.fillMaxWidth()) {
                        Text("$minutes minutes", Modifier.fillMaxWidth())
                    }
                }
                TextButton(onClick = onEndOfSong, Modifier.fillMaxWidth()) {
                    Text("End of current song", Modifier.fillMaxWidth())
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = custom,
                        onValueChange = { text -> custom = text.filter(Char::isDigit).take(4) },
                        label = { Text("Minutes") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { customMinutes?.let(onMinutes) }, enabled = customMinutes != null) {
                        Text("Start")
                    }
                }
            }
        },
        confirmButton = {
            if (current != SleepState.Off) TextButton(onClick = onCancelTimer) { Text("Turn off timer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

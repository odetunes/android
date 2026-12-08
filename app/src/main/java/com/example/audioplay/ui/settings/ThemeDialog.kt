package com.example.audioplay.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.audioplay.ui.theme.ThemeMode
import com.example.audioplay.ui.theme.ThemePreference

/** How each choice reads in the app. */
val ThemeMode.label: String
    get() = when (this) {
        ThemeMode.SYSTEM -> "System default"
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> "Dark"
    }

/**
 * Picks System / Light / Dark. Choosing applies it at once: the screen is
 * redrawn in the new theme (Android recreates it), so the dialog closes.
 */
@Composable
fun ThemeDialog(onDismiss: () -> Unit) {
    val activity = LocalActivity.current ?: return
    val current = ThemePreference.get(activity)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Theme") },
        text = {
            // selectableGroup + Role.RadioButton: TalkBack reads "1 of 3, selected".
            Column(Modifier.selectableGroup()) {
                ThemeMode.entries.forEach { mode ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = mode == current,
                                role = Role.RadioButton,
                                onClick = {
                                    onDismiss()
                                    ThemePreference.set(activity, mode)
                                },
                            )
                            .padding(vertical = 12.dp),
                    ) {
                        RadioButton(selected = mode == current, onClick = null)
                        Text(mode.label, modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

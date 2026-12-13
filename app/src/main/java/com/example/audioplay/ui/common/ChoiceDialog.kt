package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.audioplay.R

/**
 * Pick one of [options] from a radio list. Choosing one applies it and
 * closes the dialog; Cancel closes it unchanged. [note]: a line above the
 * options, for what they all need saying (null: none).
 */
@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    note: String? = null,
) {
    AppDialog(
        title = title,
        onDismissRequest = onDismiss,
        text = {
            // selectableGroup + Role.RadioButton: TalkBack reads "1 of 3, selected".
            // AppDialog scrolls it when the options outgrow the dialog (many languages, large text).
            Column(Modifier.selectableGroup()) {
                note?.let { Text(it, modifier = Modifier.padding(bottom = 8.dp)) }
                options.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = option == selected,
                                role = Role.RadioButton,
                                onClick = {
                                    onDismiss()
                                    onSelect(option)
                                },
                            )
                            .padding(vertical = 12.dp),
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(label(option), modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.audioplay.data.SortField
import com.example.audioplay.data.SortOrder

/**
 * The Sort sheet: one radio choice of field, and Asc / Desc. Applies as soon
 * as something is picked (no Apply button), so the list re-sorts behind it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortSheet(
    current: SortOrder,
    fields: List<SortField>,
    onChange: (SortOrder) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        // Scrolls when taller than the room (landscape, large text).
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Sort", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                SingleChoiceSegmentedButtonRow {
                    listOf(true to "Asc", false to "Desc").forEachIndexed { i, (ascending, label) ->
                        SegmentedButton(
                            selected = current.ascending == ascending,
                            onClick = { onChange(current.copy(ascending = ascending)) },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                        ) { Text(label) }
                    }
                }
            }
            // selectableGroup + Role.RadioButton: screen readers announce these
            // as one group of radio options ("1 of 4, selected").
            Column(Modifier.selectableGroup()) {
                fields.forEach { field ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = field == current.field,
                                onClick = { onChange(current.copy(field = field)) },
                                role = Role.RadioButton,
                            )
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = field == current.field, onClick = null)
                        Text(field.label, Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

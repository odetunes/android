package com.example.audioplay.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role

/**
 * A setting that's on or off. The switch is the row: a tap anywhere on it
 * flips it, and TalkBack reads it as one switch. [icon] null: no icon, for a
 * page whose rows have none.
 */
@Composable
internal fun SwitchRow(
    title: String,
    summary: String,
    @DrawableRes icon: Int?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    ListItem(
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        leadingContent = icon?.let { { Icon(painterResource(it), contentDescription = null) } },
        supportingContent = { Text(summary) },
        trailingContent = {
            // Material's switch comes in one size; smaller here, to sit
            // lightly in the row (the whole row is the touch target).
            Switch(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.scale(SWITCH_SCALE))
        },
    ) { Text(title) }
}

private const val SWITCH_SCALE = 0.7f

package com.example.audioplay.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import com.example.audioplay.ui.common.CenteredListItem
import com.example.audioplay.ui.common.SmallSwitch

/**
 * A setting that's on or off. The switch is the row: a tap anywhere on it
 * flips it, and TalkBack reads it as one switch. [icon] null: no icon, for a
 * page whose rows have none. See-through, so it sits on whatever holds it
 * (a page, a sheet) in that one's colour.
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
    CenteredListItem(
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        // Greys the title, summary and icon too, as a disabled clickable row does.
        enabled = enabled,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = icon?.let { { Icon(painterResource(it), contentDescription = null) } },
        supportingContent = { Text(summary) },
        // The whole row is the touch target.
        trailingContent = { SmallSwitch(checked = checked, onCheckedChange = null, enabled = enabled) },
    ) { Text(title) }
}

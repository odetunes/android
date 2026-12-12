package com.example.audioplay.ui.common

import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Material's [ListItem], with its icon, chevron or switch always centred in
 * the row's height. Material pins them to the top once a row is taller than
 * about three lines (a long description, a long translation), so in a list of
 * mixed rows some icons sat beside the title and others beside the middle.
 * Every list row in the app uses this one.
 *
 * With [onClick], the row is a button; without, it's plain (its own
 * [modifier] may make it toggleable, as SwitchRow does).
 */
@Composable
fun CenteredListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = ListItemDefaults.colors(),
    content: @Composable () -> Unit,
) {
    if (onClick != null) {
        ListItem(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            verticalAlignment = Alignment.CenterVertically,
            colors = colors,
            content = content,
        )
    } else {
        ListItem(
            modifier = modifier,
            enabled = enabled,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            verticalAlignment = Alignment.CenterVertically,
            colors = colors,
            content = content,
        )
    }
}

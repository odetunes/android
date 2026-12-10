package com.example.audioplay.ui.common

import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale

/**
 * Material's switch drawn smaller, to sit lightly beside text (Material has
 * one size). Only the drawing shrinks: it keeps its full size in the layout,
 * so its touch target stays full too. [onCheckedChange] null: the switch is
 * part of a row that toggles it (see SwitchRow).
 */
@Composable
fun SmallSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled, modifier = modifier.scale(SMALL_SWITCH_SCALE))
}

private const val SMALL_SWITCH_SCALE = 0.7f

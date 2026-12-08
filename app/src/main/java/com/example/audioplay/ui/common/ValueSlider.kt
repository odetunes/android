package com.example.audioplay.ui.common

import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * A slider whose value lives outside it (the player's position, an EQ band).
 *
 * Material3's Slider now keeps its value in a SliderState; this hands it
 * [value] after every recomposition, and reports drags through
 * [onValueChange], so the caller stays the single owner of the value.
 */
@Composable
fun ValueSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val state = remember(valueRange) { SliderState(value.coerceIn(valueRange), trackRange = valueRange) }
    SideEffect { state.value = value.coerceIn(valueRange) }
    Slider(
        state = state,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
    )
}

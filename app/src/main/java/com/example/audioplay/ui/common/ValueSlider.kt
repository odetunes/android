package com.example.audioplay.ui.common

import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * A slider whose value lives outside it (the player's position, an EQ band).
 *
 * Material3's Slider now keeps its value in a SliderState; this hands it
 * [value] after every recomposition, and reports drags through
 * [onValueChange], so the caller stays the single owner of the value.
 * [steps]: stops between the ends it snaps to (0: none, any value). A key
 * press (arrow keys, TalkBack's swipe up or down) moves one stop; with none,
 * 1% of the range. [showTicks]: a dot on the track at each stop (off where
 * they'd be too close together to read).
 * [trackOverlay] draws over the track (marks on it) in the track's own
 * space: the start of the range at x = 0, its end at x = width, which is
 * where the thumb's centre is at each.
 */
@Composable
fun ValueSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    showTicks: Boolean = true,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    trackOverlay: (DrawScope.() -> Unit)? = null,
) {
    val state = remember(valueRange, steps) { SliderState(value.coerceIn(valueRange), steps = steps, trackRange = valueRange) }
    SideEffect { state.value = value.coerceIn(valueRange) }
    Slider(
        state = state,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        // Material's own track (as Slider's default), with the overlay on top.
        track = {
            val overlay = if (trackOverlay == null) Modifier else Modifier.drawWithContent {
                drawContent()
                trackOverlay()
            }
            if (showTicks) {
                SliderDefaults.Track(sliderState = it, enabled = enabled, modifier = overlay)
            } else {
                SliderDefaults.Track(sliderState = it, enabled = enabled, modifier = overlay, drawTick = { _, _ -> })
            }
        },
    )
}

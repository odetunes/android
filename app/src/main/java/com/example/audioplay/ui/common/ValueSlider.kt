package com.example.audioplay.ui.common

import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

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
    val interactionSource = remember { MutableInteractionSource() }
    Slider(
        state = state,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interactionSource,
        thumb = { SliderHandle(interactionSource, enabled) },
        // The app's track, with the overlay on top.
        track = {
            SliderTrack(
                state = it,
                enabled = enabled,
                showTicks = showTicks,
                modifier = if (trackOverlay == null) Modifier else Modifier.drawWithContent {
                    drawContent()
                    trackOverlay()
                },
            )
        },
    )
}

/**
 * [ValueSlider] with two handles: a from–to range whose value lives outside
 * it (a section's start and end), handed to it the same way.
 */
@Composable
fun ValueRangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
) {
    val start = value.start.coerceIn(valueRange)
    val end = value.endInclusive.coerceIn(start, valueRange.endInclusive)
    val state = remember(valueRange) { RangeSliderState(start, end, trackRange = valueRange) }
    SideEffect {
        // In the order that never puts the start past the end, each being held to the other.
        if (start > state.endValue) {
            state.endValue = end
            state.startValue = start
        } else {
            state.startValue = start
            state.endValue = end
        }
    }
    val startInteraction = remember { MutableInteractionSource() }
    val endInteraction = remember { MutableInteractionSource() }
    // By position: RangeSlider(state, onValueChange, modifier, enabled,
    // onValueChangeFinished, colors, start and end interaction sources,
    // startThumb, endThumb, track).
    RangeSlider(
        state,
        onValueChange,
        modifier,
        enabled,
        null,
        SliderDefaults.colors(),
        startInteraction,
        endInteraction,
        { SliderHandle(startInteraction, enabled) },
        { SliderHandle(endInteraction, enabled) },
        { SliderTrack(it, enabled) },
    )
}

/**
 * The app's slider look, the same on every slider ([ValueSlider] and
 * [ValueRangeSlider]): a thin track and a small diamond handle, the
 * track stopping short of the handle's points so it sits in a gap.
 */
object SliderLook {
    val TrackHeight = 4.dp
    /** The handle, from point to point. */
    val HandleSize = 24.dp
    /** The track's gap either side of the handle's points. */
    val TrackGap = 4.dp
    /** From the handle's centre to where the track starts again, either side. */
    val HandleClearance = HandleSize / 2 + TrackGap
}

/**
 * The handle: a square with softened corners turned 45°, in Material's
 * handle colour (grey while disabled). Pressed, dragged or focused (keyboard)
 * it shows Material's round halo, the press feedback of Material's round
 * handle. Drawn directly (no layer of its own): only its colour can change.
 */
@Composable
fun SliderHandle(interactionSource: MutableInteractionSource, enabled: Boolean, colors: SliderColors = SliderDefaults.colors()) {
    val color = if (enabled) colors.thumbColor else colors.disabledThumbColor
    Box(
        Modifier
            .size(SliderLook.HandleSize)
            .indication(interactionSource, ripple(bounded = false, radius = HALO_RADIUS))
            .drawBehind {
                val side = DIAMOND_SIDE.toPx()
                rotate(45f) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(center.x - side / 2, center.y - side / 2),
                        size = Size(side, side),
                        cornerRadius = CornerRadius(DIAMOND_CORNER.toPx()),
                    )
                }
            },
    )
}

/**
 * The track under [SliderHandle]: Material's, thin, with no stop dot at the
 * end. [showTicks]: a dot at each of the slider's stops, if it has any.
 */
@Composable
fun SliderTrack(
    state: SliderState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    showTicks: Boolean = true,
    colors: SliderColors = SliderDefaults.colors(),
) {
    if (showTicks) {
        SliderDefaults.Track(
            sliderState = state,
            modifier = modifier.height(SliderLook.TrackHeight),
            enabled = enabled,
            colors = colors,
            drawStopIndicator = null,
            thumbTrackGapSize = SliderLook.TrackGap,
        )
    } else {
        SliderDefaults.Track(
            sliderState = state,
            modifier = modifier.height(SliderLook.TrackHeight),
            enabled = enabled,
            colors = colors,
            drawStopIndicator = null,
            drawTick = { _, _ -> },
            thumbTrackGapSize = SliderLook.TrackGap,
        )
    }
}

/** [SliderTrack] for a range slider (two handles). */
@Composable
fun SliderTrack(state: RangeSliderState, enabled: Boolean, modifier: Modifier = Modifier, colors: SliderColors = SliderDefaults.colors()) {
    SliderDefaults.Track(
        rangeSliderState = state,
        modifier = modifier.height(SliderLook.TrackHeight),
        enabled = enabled,
        colors = colors,
        drawStopIndicator = null,
        thumbTrackGapSize = SliderLook.TrackGap,
    )
}

/** The square's side: its diagonal is [SliderLook.HandleSize] (24 / √2). */
private val DIAMOND_SIDE = 17.dp
private val DIAMOND_CORNER = 3.dp
/** Material's halo size for its round handle. */
private val HALO_RADIUS = 20.dp

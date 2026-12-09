package com.example.audioplay.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * The "this song" mark: three sound bars, the equalizer icon's shape. While
 * [moving] (the song is playing) each bar rises and falls on its own; paused,
 * they settle back into the icon's shape. With the phone's animations
 * turned off they stay still.
 *
 * Cheap by design: the heights are read only while drawing, so the moving
 * bars redraw this small square and nothing else (no recomposition, no
 * layout); and nothing runs while the app isn't on screen.
 */
@Composable
fun SoundBars(moving: Boolean, color: Color, modifier: Modifier = Modifier) {
    val bars = remember { REST.map { Animatable(it) } }
    LaunchedEffect(moving) {
        val animationsOff = coroutineContext[MotionDurationScale]?.scaleFactor == 0f
        coroutineScope {
            bars.forEachIndexed { i, bar ->
                launch {
                    if (!moving || animationsOff) {
                        bar.animateTo(REST[i], tween(SETTLE_MS))
                        return@launch
                    }
                    while (isActive) {
                        bar.animateTo(
                            Random.nextFloat() * (1f - LOWEST) + LOWEST,
                            tween(Random.nextInt(STEP_MIN_MS, STEP_MAX_MS), easing = FastOutSlowInEasing),
                        )
                    }
                }
            }
        }
    }
    Canvas(modifier) {
        // The icon's 24-unit grid: bars 4 wide at x = 4, 10 and 16, standing on y = 20, up to 16 tall.
        val unit = size.minDimension / GRID
        val radius = CornerRadius(unit)
        bars.forEachIndexed { i, bar ->
            val height = MAX_HEIGHT * unit * bar.value
            drawRoundRect(
                color,
                topLeft = Offset((4f + 6f * i) * unit, BASE * unit - height),
                size = Size(4f * unit, height),
                cornerRadius = radius,
            )
        }
    }
}

/** Each bar's height at rest, as a share of the tallest: the equalizer icon's 8, 16 and 11. */
private val REST = listOf(0.5f, 1f, 0.6875f)
private const val LOWEST = 0.25f
private const val GRID = 24f
private const val BASE = 20f
private const val MAX_HEIGHT = 16f
private const val STEP_MIN_MS = 220
private const val STEP_MAX_MS = 420
private const val SETTLE_MS = 300

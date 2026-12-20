package com.example.audioplay.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect

/**
 * The blur behind a see-through bar (the mini player, the top and bottom
 * bars): the page softened, under a tint of the bar's own [color], so the
 * page only shows through softly and what's on the bar stays readable.
 * Remembered: Haze compares styles by identity.
 */
@Composable
fun rememberBarBlurStyle(color: Color): HazeBlurStyle = remember(color) {
    HazeBlurStyle {
        blurRadius(BLUR_RADIUS)
        colorEffects(listOf(HazeColorEffect.tint(color.copy(alpha = TINT_ALPHA))))
    }
}

private val BLUR_RADIUS = 24.dp
private const val TINT_ALPHA = 0.55f

package com.example.audioplay.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * Lays [content] out left to right in every language. Media controls
 * (previous, play, next, the seek bar and its times) follow the direction
 * of time on a tape, not of reading, so Material keeps them as they are in
 * right-to-left languages, where the rest of the screen is mirrored. Text
 * inside still reads in its own direction.
 */
@Composable
fun MediaControlsLayout(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}

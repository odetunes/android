package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How much of the screen's bottom the floating mini player covers (0 when it
 * isn't shown). Pages run under it, so a scrolling list adds this much empty
 * space at its end: its last rows can then scroll up clear of the player.
 */
val LocalMiniPlayerSpace = compositionLocalOf { 0.dp }

/** A list's content padding: [this], plus room at the end for the mini player. */
@Composable
fun PaddingValues.plusMiniPlayer(): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(direction),
        top = calculateTopPadding(),
        end = calculateEndPadding(direction),
        bottom = calculateBottomPadding() + LocalMiniPlayerSpace.current,
    )
}

/** Room at a list's end for the mini player, for a list with no padding of its own. */
@Composable
fun miniPlayerPadding(): PaddingValues = PaddingValues(bottom = LocalMiniPlayerSpace.current)

/** The same room, as a size (e.g. for the end of a scrolling column). */
val miniPlayerSpace: Dp @Composable get() = LocalMiniPlayerSpace.current

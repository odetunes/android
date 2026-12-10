package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How much of the page's top and bottom something floating over it covers:
 * the mini player, and the top and bottom bars when they're see-through
 * (Blur behind bars). Pages run under them, so a scrolling list adds this
 * much empty space at its start and end: its first and last rows can then
 * scroll clear of them, while the rest scrolls on underneath.
 */
@Immutable
data class PageCover(val top: Dp = 0.dp, val bottom: Dp = 0.dp)

val LocalPageCover = compositionLocalOf { PageCover() }

/** A list's content padding: [this], plus the page cover at its start and end. */
@Composable
fun PaddingValues.plusPageCover(): PaddingValues {
    val direction = LocalLayoutDirection.current
    val cover = LocalPageCover.current
    return PaddingValues(
        start = calculateStartPadding(direction),
        top = calculateTopPadding() + cover.top,
        end = calculateEndPadding(direction),
        bottom = calculateBottomPadding() + cover.bottom,
    )
}

/** The page cover as a list's content padding, for a list with no padding of its own. */
@Composable
fun pageCoverPadding(): PaddingValues = LocalPageCover.current.let { PaddingValues(top = it.top, bottom = it.bottom) }

/**
 * [content] placed below the covered top, with none of it left for what's
 * inside: for a page whose top is fixed (a heading, a search field), not a
 * list that can scroll under the bar.
 */
@Composable
fun BelowTopCover(content: @Composable () -> Unit) {
    val cover = LocalPageCover.current
    Box(Modifier.padding(top = cover.top)) {
        CompositionLocalProvider(LocalPageCover provides cover.copy(top = 0.dp), content = content)
    }
}

package com.example.audioplay.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.example.audioplay.ui.selection.LocalSelection
import com.example.audioplay.ui.selection.SelectionTopBar
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/** Blur behind bars is on, and Android allows it: top bars are see-through (see [BarScaffold]). */
val LocalSeeThroughBars = staticCompositionLocalOf { false }

/**
 * How a top bar draws: see-through (no fill of its own, over a blur of the
 * page, which [modifier] draws), or solid.
 */
@Immutable
class TopBarLook(val seeThrough: Boolean, val modifier: Modifier) {
    companion object {
        val Solid = TopBarLook(seeThrough = false, modifier = Modifier)
    }
}

/**
 * A screen with a top bar ([MainTopBar] or [DetailTopBar], drawn as
 * [topBar] is handed). With Blur behind bars ([LocalSeeThroughBars]) the bar
 * is see-through: the page runs up under it and shows through, blurred, and
 * the bar's height joins the page cover, so lists start below it and scroll
 * on under it (see PageCover). Otherwise the page starts below a solid bar.
 *
 * [content] fills the page: it needs no padding of its own for the bar,
 * only the page cover (pageCoverPadding, plusPageCover, ScrollingContent).
 */
@Composable
fun BarScaffold(
    topBar: @Composable (TopBarLook) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val seeThrough = LocalSeeThroughBars.current
    val haze = rememberHazeState()
    val blur = rememberBarBlurStyle(MaterialTheme.colorScheme.surface)
    val look = if (seeThrough) TopBarLook(seeThrough = true, modifier = Modifier.hazeBlur(HazeInput.Sources(haze), blur)) else TopBarLook.Solid
    val selection = LocalSelection.current
    // While a list on the page is selecting, its count and ✕ replace the bar.
    Scaffold(modifier = modifier, topBar = { if (selection.active) SelectionTopBar(selection, look) else topBar(look) }) { padding ->
        // Under a see-through bar, its height moves from the frame into the page cover.
        val underBar = if (seeThrough) padding.calculateTopPadding() else 0.dp
        val direction = LocalLayoutDirection.current
        val frame = PaddingValues(
            start = padding.calculateStartPadding(direction),
            top = padding.calculateTopPadding() - underBar,
            end = padding.calculateEndPadding(direction),
            bottom = padding.calculateBottomPadding(),
        )
        val cover = LocalPageCover.current
        CompositionLocalProvider(LocalPageCover provides cover.copy(top = cover.top + underBar)) {
            Box(
                Modifier
                    .padding(frame)
                    .fillMaxSize()
                    // With the page's own fill inside what the bar blurs, the blur is
                    // solid: the page behind the bar shows only blurred, never sharp.
                    .then(if (seeThrough) Modifier.hazeSource(haze).background(MaterialTheme.colorScheme.background) else Modifier),
            ) { content() }
        }
    }
}

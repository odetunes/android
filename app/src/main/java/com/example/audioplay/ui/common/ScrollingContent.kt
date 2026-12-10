package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * A screen's content that isn't a list (Settings, About, Equalizer...): it
 * scrolls once it's taller than the screen (a small phone, landscape, large
 * text), and starts and ends with the page cover, so its first and last rows
 * scroll clear of what floats over the page. The column counterpart of
 * [pageCoverPadding] for lists.
 *
 * [padding]: the Scaffold's. [modifier] applies inside the scrolling area
 * (e.g. the content's own margins).
 */
@Composable
fun ScrollingContent(
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cover = LocalPageCover.current
    Column(
        Modifier
            .padding(padding)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = cover.top, bottom = cover.bottom)
            .then(modifier),
        content = content,
    )
}

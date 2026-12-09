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
 * text), and ends with room for the mini player, so its last row scrolls
 * clear of it. The column counterpart of [miniPlayerPadding] for lists.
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
    Column(
        Modifier
            .padding(padding)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = miniPlayerSpace)
            .then(modifier),
        content = content,
    )
}

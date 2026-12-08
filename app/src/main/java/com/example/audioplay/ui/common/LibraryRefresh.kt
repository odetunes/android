package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Rescanning the device: whether one is running, and how to start one. */
data class LibraryRefresh(val refreshing: Boolean, val onRefresh: () -> Unit)

/**
 * Pull down at the top of [content]'s list to rescan the device. The list
 * must scroll (LazyColumn etc.): the pull is the scroll past its top, passed
 * up through nested scrolling.
 */
@Composable
fun RefreshBox(refresh: LibraryRefresh, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    PullToRefreshBox(
        isRefreshing = refresh.refreshing,
        onRefresh = refresh.onRefresh,
        modifier = modifier,
        content = content,
    )
}

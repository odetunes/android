package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** Rescanning the device: whether one is running, and how to start one. */
data class LibraryRefresh(val refreshing: Boolean, val onRefresh: () -> Unit)

/**
 * Pull down at the top of [content]'s list to rescan the device. The list
 * must scroll (LazyColumn etc.): the pull is the scroll past its top, passed
 * up through nested scrolling. The spinner comes down from below whatever
 * covers the page's top (see PageCover), not from under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshBox(refresh: LibraryRefresh, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val state = rememberPullToRefreshState()
    val coverTop = LocalPageCover.current.top
    PullToRefreshBox(
        isRefreshing = refresh.refreshing,
        onRefresh = refresh.onRefresh,
        modifier = modifier,
        state = state,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = refresh.refreshing,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = coverTop),
            )
        },
        content = content,
    )
}

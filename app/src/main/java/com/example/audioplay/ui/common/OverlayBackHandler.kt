package com.example.audioplay.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner

/**
 * Back for something over the page (a selection, the full player, the
 * sidebar): while [enabled], Back ends it, ahead of any page's own Back.
 *
 * A plain BackHandler can't promise that: the page's Back (leave the page)
 * is added anew with each page opened, and the newest handler wins, so on an
 * opened page Back would leave it with the selection still on. Overlay
 * handlers ([NavigationEventDispatcher.PRIORITY_OVERLAY]) always come before
 * the pages' ones.
 */
@Composable
fun OverlayBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val dispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current) {
        "OverlayBackHandler needs a NavigationEventDispatcherOwner (the activity provides one)"
    }.navigationEventDispatcher
    val currentOnBack by rememberUpdatedState(onBack)
    val handler = remember {
        object : NavigationEventHandler<NavigationEventInfo.None>(NavigationEventInfo.None, false) {
            override fun onBackCompleted() = currentOnBack()
        }
    }
    SideEffect { handler.isBackEnabled = enabled }
    DisposableEffect(dispatcher, handler) {
        dispatcher.addHandler(handler, NavigationEventDispatcher.PRIORITY_OVERLAY)
        onDispose { handler.remove() }
    }
}

package com.example.audioplay.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass

/**
 * The window's size class, by Material's breakpoints: what layouts check to
 * fit the window (a rail when it's wide, two panes when it's short), rather
 * than its exact size.
 */
@Composable
fun windowSizeClass(): WindowSizeClass {
    val size = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current.density
    return WindowSizeClass.BREAKPOINTS_V1.computeWindowSizeClass(size.width / density, size.height / density)
}

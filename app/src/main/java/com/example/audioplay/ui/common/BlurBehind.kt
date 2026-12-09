package com.example.audioplay.ui.common

import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Blurs the app behind the dialog this is called in: Android's own blur
 * behind a window, done by the system (Android 12+, on phones that allow it;
 * off in battery saver). Elsewhere the usual dim stays.
 *
 * Call it anywhere inside the dialog's content (AppDialog calls it in its
 * title): a dialog is its own window, and its content's view hands that
 * window out.
 *
 * Not for bottom sheets: the system draws this blur only as strongly as the
 * window's dim, and Material's sheets don't dim (they draw their own scrim),
 * so on a sheet it never shows.
 */
@Composable
fun BlurBehind(radius: Dp = 16.dp) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val view = LocalView.current
    val window = ((view as? DialogWindowProvider) ?: (view.parent as? DialogWindowProvider))?.window ?: return
    val px = with(LocalDensity.current) { radius.roundToPx() }
    DisposableEffect(window, px) {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes = window.attributes.apply { blurBehindRadius = px }
        onDispose { }
    }
}

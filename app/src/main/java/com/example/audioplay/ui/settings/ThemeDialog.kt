package com.example.audioplay.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import com.example.audioplay.ui.common.ChoiceDialog
import com.example.audioplay.ui.theme.ThemeMode
import com.example.audioplay.ui.theme.ThemePreference

/** How each choice reads in the app. */
val ThemeMode.label: String
    get() = when (this) {
        ThemeMode.SYSTEM -> "System default"
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> "Dark"
    }

/**
 * Picks System / Light / Dark. Choosing applies it at once: the screen is
 * redrawn in the new theme (Android recreates it), so the dialog closes.
 */
@Composable
fun ThemeDialog(onDismiss: () -> Unit) {
    val activity = LocalActivity.current ?: return
    ChoiceDialog(
        title = "Theme",
        options = ThemeMode.entries,
        selected = ThemePreference.get(activity),
        label = { it.label },
        onSelect = { ThemePreference.set(activity, it) },
        onDismiss = onDismiss,
    )
}

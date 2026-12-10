package com.example.audioplay.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import com.example.audioplay.ui.common.ChoiceDialog
import com.example.audioplay.ui.theme.ThemeMode
import com.example.audioplay.ui.theme.ThemePreference
import androidx.compose.ui.res.stringResource
import com.example.audioplay.R

/** How each choice reads in the app. */
val ThemeMode.label: String
    @Composable get() = stringResource(
        when (this) {
            ThemeMode.SYSTEM -> R.string.theme_system
            ThemeMode.LIGHT -> R.string.theme_light
            ThemeMode.DARK -> R.string.theme_dark
        },
    )

/**
 * Picks System / Light / Dark. Choosing applies it at once: the screen is
 * redrawn in the new theme (Android recreates it), so the dialog closes.
 */
@Composable
fun ThemeDialog(onDismiss: () -> Unit) {
    val activity = LocalActivity.current ?: return
    ChoiceDialog(
        title = stringResource(R.string.settings_theme_title),
        options = ThemeMode.entries,
        selected = ThemePreference.get(activity),
        label = { it.label },
        onSelect = { ThemePreference.set(activity, it) },
        onDismiss = onDismiss,
    )
}

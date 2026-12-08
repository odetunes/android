package com.example.audioplay.ui.theme

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.core.content.edit

/** Light or dark: follow the phone, or always one of them. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * The app's light/dark choice, applied the way Android itself supports, so
 * every part of the app follows it (Compose screens, dialogs, the status bar
 * icons, and the window shown while the app starts):
 *
 * - **Android 12+**: UiModeManager.setApplicationNightMode, Android's own
 *   per-app dark mode. The system remembers it and recreates the screen.
 * - **Earlier**: the activity starts with its configuration's night bit set
 *   to the choice ([wrap]), and is recreated when it changes.
 *
 * Kept in SharedPreferences rather than DataStore because it must be read
 * synchronously, before the first frame, to avoid a flash of the wrong theme.
 */
object ThemePreference {

    private const val FILE = "ui"
    private const val KEY = "theme"

    fun get(context: Context): ThemeMode =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)
            ?.let { saved -> ThemeMode.entries.firstOrNull { it.name == saved } }
            ?: ThemeMode.SYSTEM

    fun set(activity: Activity, mode: ThemeMode) {
        if (mode == get(activity)) return
        activity.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putString(KEY, mode.name) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            activity.getSystemService(UiModeManager::class.java).setApplicationNightMode(
                when (mode) {
                    ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                    ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                    ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                },
            )
        } else {
            activity.recreate()
        }
    }

    /**
     * Before Android 12: [base] with its night bit forced to the choice.
     * Call from the activity's attachBaseContext. Android 12+ needs nothing
     * here: the system already applies it.
     */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return base
        val night = when (get(base)) {
            ThemeMode.SYSTEM -> return base
            ThemeMode.LIGHT -> Configuration.UI_MODE_NIGHT_NO
            ThemeMode.DARK -> Configuration.UI_MODE_NIGHT_YES
        }
        val config = Configuration(base.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        }
        return base.createConfigurationContext(config)
    }
}

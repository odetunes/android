package com.example.audioplay.ui.settings

import android.content.Context
import android.os.PowerManager
import com.example.audioplay.R

/**
 * Whether Android's battery saving may stop the app in the background. Plain
 * Android keeps a playing song going (the playback service and its
 * notification); some phones' own battery savers (realme, Xiaomi and others)
 * still stop a paused or swiped-away player unless the app is exempted. The
 * Background play row shows this and opens the app's info page, where battery
 * use is set: no special permission (Android's popup that asks directly needs
 * one that Google Play allows only for a few kinds of app).
 */
enum class BatteryUse {
    /** Exempt from battery saving: Android won't stop the app. */
    UNRESTRICTED,

    /** Android's default: it may stop the app in the background. */
    OPTIMISED;

    /** The Background play row's summary; takes the app's name. */
    val summary: Int
        get() = when (this) {
            UNRESTRICTED -> R.string.settings_background_play_unrestricted
            OPTIMISED -> R.string.settings_background_play_optimised
        }

    companion object {
        fun of(exempt: Boolean): BatteryUse = if (exempt) UNRESTRICTED else OPTIMISED

        /** As Android has it now (it's changed in Android's settings, so read it again on return). */
        fun of(context: Context): BatteryUse =
            of(context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true)
    }
}

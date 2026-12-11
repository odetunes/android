package com.example.audioplay.widget

import android.content.Context
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition

/**
 * How one widget looks, chosen on its settings screen (WidgetSettingsActivity).
 * Each widget keeps its own, in Glance's per-widget state.
 */
data class WidgetLook(
    /** How solid the background (the cover, or the theme's colour) is, 0-100. */
    val opacity: Int = 100,
    /** A pill, or a circle at 2 x 2, instead of rounded corners (Android 12+, see [isRound]). */
    val round: Boolean = false,
    /**
     * Shows how far into the song, as a time and as a progress ring (on the
     * play button, or around the circle), both moving while it plays. See
     * WidgetClock.
     */
    val livePlayback: Boolean = false,
) {
    /** Round only where widgets can be rounded at all: Android 12+. */
    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    val isRound get() = round && canBeRound

    fun writeTo(prefs: MutablePreferences) {
        prefs[OPACITY] = opacity
        prefs[ROUND] = round
        prefs[LIVE_PLAYBACK] = livePlayback
    }

    companion object {
        private val OPACITY = intPreferencesKey("opacity")
        private val ROUND = booleanPreferencesKey("round")
        private val LIVE_PLAYBACK = booleanPreferencesKey("live_playback")

        /** Widgets get rounded corners, or any shape, from Android 12. */
        @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
        val canBeRound = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        fun from(prefs: Preferences) = WidgetLook(
            opacity = prefs[OPACITY] ?: 100,
            round = prefs[ROUND] ?: false,
            livePlayback = prefs[LIVE_PLAYBACK] ?: false,
        )

        suspend fun read(context: Context, id: GlanceId) =
            from(getAppWidgetState(context, PreferencesGlanceStateDefinition, id))

        suspend fun write(context: Context, id: GlanceId, look: WidgetLook) {
            updateAppWidgetState(context, id) { look.writeTo(it) }
            WidgetClock.widgetsChanged()
        }
    }
}

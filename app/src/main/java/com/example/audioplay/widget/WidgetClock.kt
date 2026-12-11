package com.example.audioplay.widget

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import androidx.glance.appwidget.GlanceAppWidgetManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Moves the live playback ([WidgetLook.livePlayback]) of the widgets that
 * show it, while a song plays.
 *
 * A widget can't move a progress fill or ring by itself: only its time
 * counts by itself, at normal speed (PlayerWidget's TimeText). So once a
 * second, with the time, they're drawn again where the song has got to
 * ([WidgetTime.positionAt] at [now]). Not while the screen is off, when no
 * one sees them; not for widgets without live playback.
 */
object WidgetClock {

    private val ticks = MutableStateFlow(SystemClock.elapsedRealtime())

    /** The last step's SystemClock.elapsedRealtime(): the widgets draw the song's place at it. */
    val now: StateFlow<Long> = ticks.asStateFlow()

    /** Steps while a song plays: the playback service runs it then, and cancels it when it stops. */
    suspend fun run(context: Context) {
        val power = context.getSystemService(PowerManager::class.java)
        val widgets = GlanceAppWidgetManager(context)
        val widget = PlayerWidget()
        while (true) {
            delay(STEP_MS)
            if (!power.isInteractive) continue
            val live = widgets.getGlanceIds(PlayerWidget::class.java).filter { WidgetLook.read(context, it).livePlayback }
            if (live.isEmpty()) continue
            // A widget being drawn redraws from the new step. Glance stops
            // drawing a widget soon after its last update; updating each one
            // keeps it drawn, or starts drawing it again.
            ticks.value = SystemClock.elapsedRealtime()
            live.forEach { widget.update(context, it) }
        }
    }

    /** As often as the time changes: the progress moves with it. */
    private const val STEP_MS = 1_000L
}

package com.example.audioplay.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.GlanceAppWidgetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Moves the live playback ([WidgetLook.livePlayback]) of the widgets that
 * show it, while a song plays.
 *
 * A widget can't move a progress ring by itself: only its time
 * counts by itself, at normal speed (PlayerWidget's TimeText). So once a
 * second, with the time, they're drawn again where the song has got to
 * ([WidgetTime.positionAt] at [now]). Not while the screen is off, when no
 * one sees them; not for widgets without live playback.
 */
object WidgetClock {

    private val ticks = MutableStateFlow(SystemClock.elapsedRealtime())

    /** The last step's SystemClock.elapsedRealtime(): the widgets draw the song's place at it. */
    val now: StateFlow<Long> = ticks.asStateFlow()

    /** Counts changes to which widgets show live playback (see [widgetsChanged]). */
    private val changes = MutableStateFlow(0)

    /** A widget was added or removed, or its look saved: which ones show live playback is read again. */
    fun widgetsChanged() = changes.update { it + 1 }

    /**
     * Steps while a song plays: the playback service runs it then, and
     * cancels it when it stops. Off the main thread, where the playback
     * session runs. It sleeps, without waking at all, while the screen is off
     * or no widget shows live playback, and starts stepping again (drawing
     * the place at once) when the screen comes on or such a widget appears.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun run(context: Context) = withContext(Dispatchers.Default) {
        val widgets = GlanceAppWidgetManager(context)
        val widget = PlayerWidget()
        // The widgets showing live playback, read again only when they change.
        val live = changes.mapLatest {
            widgets.getGlanceIds(PlayerWidget::class.java).filter { WidgetLook.read(context, it).livePlayback }
        }
        combine(screenOn(context), live) { on, ids -> if (on) ids else emptyList() }
            .distinctUntilChanged()
            .collectLatest { ids ->
                if (ids.isEmpty()) return@collectLatest
                while (true) {
                    // A widget being drawn redraws from the new step. Glance stops
                    // drawing a widget soon after its last update; updating each one
                    // keeps it drawn, or starts drawing it again.
                    ticks.value = SystemClock.elapsedRealtime()
                    ids.forEach { widget.update(context, it) }
                    delay(STEP_MS)
                }
            }
    }

    /** Whether the screen is on: now, then each time it turns on or off (Android's own broadcasts). */
    private fun screenOn(context: Context): Flow<Boolean> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(intent.action == Intent.ACTION_SCREEN_ON)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        trySend(context.getSystemService(PowerManager::class.java).isInteractive)
        awaitClose { context.unregisterReceiver(receiver) }
    }

    /** As often as the time changes: the progress moves with it. */
    private const val STEP_MS = 1_000L
}

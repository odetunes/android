package com.example.audioplay.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.MainActivity
import com.example.audioplay.data.PlaybackStore
import com.example.audioplay.data.db.PlaybackStateEntity
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Owns the player. Runs independently of the UI, so playback continues with
 * the app closed. Everything (our UI, the notification, lock screen, headset
 * buttons, Bluetooth, cars, watches) controls playback through [session].
 *
 * Media3 promotes this to a foreground service with a media notification while
 * playing, and demotes it when paused so the system can reclaim it.
 *
 * It also remembers the queue and position across restarts, and counts plays
 * for Recent / Top N.
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    private lateinit var app: AudioPlayApp
    private lateinit var store: PlaybackStore
    private lateinit var playCounter: PlayCounter

    /** Timers and delays that belong to this service; cancelled when it stops. */
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var queueSaveJob: Job? = null
    private var tickJob: Job? = null

    /** The queue as last saved, so an unchanged queue isn't rewritten. */
    private var savedQueueKeys: List<String>? = null

    override fun onCreate() {
        super.onCreate()
        app = application as AudioPlayApp
        store = app.playbackStore
        playCounter = PlayCounter(
            now = SystemClock::elapsedRealtime, // a clock that never jumps (unlike wall time)
            onCounted = { songKey -> app.appScope.launch { store.recordPlay(songKey) } },
        )

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true, // pause for calls, duck for navigation voice
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .setWakeMode(C.WAKE_MODE_LOCAL) // keep the CPU awake while playing, screen off
            .build()
        player.addListener(PlayerEvents())

        // Tapping the notification opens the app (singleTop: reuses the open screen).
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, player)
            .setCallback(SessionCallback)
            .setSessionActivity(openApp)
            .build()

        serviceScope.launch { restore(player) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.run {
            playCounter.check()
            saveState(player)
            player.release()
            release()
        }
        session = null
        serviceScope.cancel()
        super.onDestroy()
    }

    /** Loads the saved queue, paused at the saved position. */
    private suspend fun restore(player: Player) {
        val saved = store.load() ?: return
        // The user may have started something while we were reading.
        if (player.mediaItemCount > 0) return
        savedQueueKeys = saved.songs.map { it.key }
        player.setMediaItems(saved.songs.map { it.toMediaItem() }, saved.index, saved.positionMs)
        player.shuffleModeEnabled = saved.shuffle
        player.repeatMode = saved.repeatMode
        player.prepare()
    }

    // Saving. Player state is read here on the main thread; the database write
    // runs in the app scope so it completes even if this service is stopping.

    private fun state(player: Player) = PlaybackStateEntity(
        currentIndex = player.currentMediaItemIndex,
        positionMs = player.currentPosition,
        shuffle = player.shuffleModeEnabled,
        repeatMode = player.repeatMode,
    )

    private fun saveState(player: Player) {
        if (player.mediaItemCount == 0) return
        val state = state(player)
        app.appScope.launch { store.saveState(state) }
    }

    /**
     * Saves the queue a moment after it changes: a burst of edits (e.g. adding
     * many songs) becomes one write.
     */
    private fun scheduleQueueSave(player: Player) {
        queueSaveJob?.cancel()
        queueSaveJob = serviceScope.launch {
            delay(QUEUE_SAVE_DELAY_MS)
            val keys = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
            val state = state(player)
            if (keys == savedQueueKeys) {
                app.appScope.launch { store.saveState(state) }
            } else {
                savedQueueKeys = keys
                app.appScope.launch { store.saveQueue(keys, state) }
            }
        }
    }

    /** While playing: count plays as they cross the threshold, save the position now and then. */
    private fun startTicking(player: Player) {
        tickJob?.cancel()
        tickJob = serviceScope.launch {
            while (isActive) {
                delay(TICK_MS)
                playCounter.check()
                saveState(player)
            }
        }
    }

    private inner class PlayerEvents : Player.Listener {
        private val player get() = session?.player

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val player = player ?: return
            // Also fires when a song repeats, which correctly counts as a new play.
            playCounter.onItemStarted(mediaItem?.mediaId, player.duration.orZero(), player.isPlaying)
            saveState(player)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = player ?: return
            if (playbackState == Player.STATE_READY) playCounter.onDurationKnown(player.duration.orZero())
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val player = player ?: return
            playCounter.onIsPlayingChanged(isPlaying)
            if (isPlaying) {
                startTicking(player)
            } else {
                tickJob?.cancel()
                saveState(player) // paused: remember exactly where
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            val player = player ?: return
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) scheduleQueueSave(player)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            player?.let(::saveState)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            player?.let(::saveState)
        }
    }

    private object SessionCallback : MediaSession.Callback {
        /**
         * Items arriving from a controller may lack their playable address: a
         * MediaItem's local URI isn't guaranteed to survive the trip to the
         * session (always stripped for controllers in other processes). The
         * address travels in requestMetadata.mediaUri instead, and we restore it here.
         * Setting media items goes through this callback too.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(
                mediaItems.map { item ->
                    item.buildUpon().setUri(item.requestMetadata.mediaUri).build()
                }.toMutableList(),
            )
    }

    private companion object {
        const val QUEUE_SAVE_DELAY_MS = 1_000L
        const val TICK_MS = 15_000L

        /** Player durations are C.TIME_UNSET (negative) until known. */
        fun Long.orZero() = if (this > 0) this else 0L
    }
}

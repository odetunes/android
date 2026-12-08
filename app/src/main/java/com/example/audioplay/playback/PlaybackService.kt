package com.example.audioplay.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.MainActivity
import com.example.audioplay.data.PlaybackStore
import com.example.audioplay.data.db.PlaybackStateEntity
import com.example.audioplay.playback.eq.EqualizerAudioProcessor
import com.example.audioplay.widget.PlayerWidget
import com.example.audioplay.widget.WidgetSong
import com.example.audioplay.widget.WidgetState
import androidx.glance.appwidget.updateAll
import androidx.media3.common.util.Util
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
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
    private lateinit var sleepTimer: SleepTimer
    private val equalizer = EqualizerAudioProcessor()

    /** Timers and delays that belong to this service; cancelled when it stops. */
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var queueSaveJob: Job? = null
    private var tickJob: Job? = null

    /** The queue as last saved, so an unchanged queue isn't rewritten. */
    private var savedQueueKeys: List<String>? = null

    // setShuffleOrder is @UnstableApi.
    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        app = application as AudioPlayApp
        store = app.playbackStore
        playCounter = PlayCounter(
            now = SystemClock::elapsedRealtime, // a clock that never jumps (unlike wall time)
            onCounted = { songKey -> app.appScope.launch { store.recordPlay(songKey) } },
        )

        // Our equalizer goes into the audio sink, the part of ExoPlayer that
        // feeds the phone's audio output; everything played passes through it.
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                // Float output would skip audio processors, the equalizer included.
                .setEnableFloatOutput(false)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .setAudioProcessors(arrayOf(equalizer))
                .build()
        }
        val player = ExoPlayer.Builder(this, renderers)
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
        // Our own shuffle rules (see QueueShuffleOrder); the queue is empty now.
        player.setShuffleOrder(QueueShuffleOrder())
        player.addListener(PlayerEvents())
        sleepTimer = SleepTimer(serviceScope, player) { state ->
            // Publish to every connected controller (our UI reads it from there).
            session?.setSessionExtras(SleepProtocol.toExtras(state))
        }

        // Tapping the notification opens the app (singleTop: reuses the open screen).
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .setSessionActivity(openApp)
            .build()

        serviceScope.launch { restore(player) }
        serviceScope.launch { dropMissingSongs(player) }
        // Follow the equalizer for the current output: a change, or a switch
        // to other headphones, is heard within milliseconds.
        serviceScope.launch { app.equalizerRepository.current.collect { (_, eq) -> equalizer.settings = eq.settings } }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.run {
            // The widget must not keep showing "playing" once the service is gone.
            WidgetState.read(this@PlaybackService)?.let { song ->
                if (WidgetState.write(this@PlaybackService, song.copy(playing = false))) {
                    app.appScope.launch { PlayerWidget().updateAll(this@PlaybackService) }
                }
            }
            playCounter.check()
            // A queue change still waiting for its delayed save (e.g. the
            // queue was just cleared) is written now, or it would be lost
            // and the old queue would come back next time.
            if (queueSaveJob?.isActive == true) {
                queueSaveJob?.cancel()
                saveQueue(player)
            } else {
                saveState(player)
            }
            player.release()
            release()
        }
        session = null
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Tells the home-screen widget what's playing. It only redraws when
     * something it shows changed (not on every position tick).
     */
    @OptIn(UnstableApi::class)
    private fun updateWidget(player: Player) {
        val item = player.currentMediaItem
        val song = item?.let {
            WidgetSong(
                key = it.mediaId,
                title = it.mediaMetadata.title?.toString().orEmpty(),
                artist = it.mediaMetadata.artist?.toString(),
                uri = it.requestMetadata.mediaUri,
                // What the play/pause button would show: "ended" counts as not playing.
                playing = !Util.shouldShowPlayButton(player),
            )
        }
        if (WidgetState.write(this, song)) {
            app.appScope.launch { PlayerWidget().updateAll(this@PlaybackService) }
        }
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

    /**
     * Takes songs whose file is gone (deleted here or elsewhere, or on a
     * removed SD card) out of the queue, so playback never stops on a missing
     * file. Follows the library in the database; hidden songs stay.
     */
    private suspend fun dropMissingSongs(player: Player) {
        app.database.songs().observePresentKeys().collect { keys ->
            val present = keys.toHashSet()
            // From the end, so earlier indices stay valid while removing.
            for (i in player.mediaItemCount - 1 downTo 0) {
                if (player.getMediaItemAt(i).mediaId !in present) player.removeMediaItem(i)
            }
        }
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
            saveQueue(player)
        }
    }

    /** Saves the queue now (only the position if the songs are unchanged). An empty queue saves as nothing to resume. */
    private fun saveQueue(player: Player) {
        val keys = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
        val state = state(player)
        if (keys == savedQueueKeys) {
            app.appScope.launch { store.saveState(state) }
        } else {
            savedQueueKeys = keys
            app.appScope.launch { store.saveQueue(keys, state) }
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

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                )
            ) {
                updateWidget(player)
            }
        }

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
            // The user may have switched outputs in the system's output
            // switcher, which Android doesn't announce to apps.
            if (isPlaying) app.audioOutputs.refresh()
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

        @OptIn(UnstableApi::class)
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            val player = session?.player as? ExoPlayer ?: return
            // Shuffle turned on mid-queue: a fresh shuffle starting from the
            // current song, so every other song still gets played.
            if (shuffleModeEnabled && player.mediaItemCount > 0) {
                player.setShuffleOrder(QueueShuffleOrder.shuffled(player.mediaItemCount, player.currentMediaItemIndex))
            }
            saveState(player)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            player?.let(::saveState)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            sleepTimer.onPlayWhenReadyChanged(playWhenReady, reason)
        }
    }

    private inner class SessionCallback : MediaSession.Callback {

        /**
         * Decides what each connecting controller may do. Our own app also
         * gets the sleep-timer commands; other apps (Bluetooth, a car, a
         * watch) get the standard playback commands only.
         */
        // The per-controller builder and DEFAULT_SESSION_COMMANDS are @UnstableApi.
        @OptIn(UnstableApi::class)
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            if (controller.packageName != packageName) return super.onConnect(session, controller)
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SleepProtocol.SET)
                .add(SleepProtocol.CANCEL)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(commands)
                .build()
        }

        /**
         * Play was pressed with nothing loaded: a headset button or the
         * widget while the app was closed, or the system's "resume" card
         * after a reboot. Answers with the saved queue and position; Media3
         * then loads it and (if [isForPlayback]) starts playing.
         */
        @OptIn(UnstableApi::class)
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            serviceScope.launch {
                val saved = try {
                    store.load()
                } catch (e: Exception) {
                    result.setException(e)
                    return@launch
                }
                if (saved == null) {
                    result.setException(UnsupportedOperationException("Nothing to resume"))
                    return@launch
                }
                savedQueueKeys = saved.songs.map { it.key }
                mediaSession.player.shuffleModeEnabled = saved.shuffle
                mediaSession.player.repeatMode = saved.repeatMode
                result.set(
                    MediaSession.MediaItemsWithStartPosition(
                        saved.songs.map { it.toMediaItem() },
                        saved.index,
                        saved.positionMs,
                    ),
                )
            }
            return result
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                SleepProtocol.SET.customAction ->
                    if (args.getBoolean(SleepProtocol.ARG_END_OF_SONG)) {
                        sleepTimer.startEndOfSong()
                    } else {
                        sleepTimer.startMinutes(args.getInt(SleepProtocol.ARG_MINUTES).coerceAtLeast(1))
                    }
                SleepProtocol.CANCEL.customAction -> sleepTimer.cancel()
                else -> return super.onCustomCommand(session, controller, customCommand, args)
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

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

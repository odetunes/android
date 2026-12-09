package com.example.audioplay.playback

import androidx.media3.common.PlaybackParameters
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
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.example.audioplay.playback.gain.LevellingAudioProcessor
import com.example.audioplay.playback.gain.ReplayGain
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.MainActivity
import com.example.audioplay.data.AudioOutput
import com.example.audioplay.data.LockScreenButtons
import com.example.audioplay.data.PlaybackStore
import com.example.audioplay.data.SavedPlayback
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
 * It owns the queue (see QueueScope): the player's playlist is always the
 * current scope, the list or the queue, and [list] is the list behind an
 * active queue. Everything outside sees the player through [scoped], which
 * adds the one thing ExoPlayer can't do: Next from the queue's last song back
 * into the list.
 *
 * It also remembers the playlist, the list behind the queue and the position
 * across restarts, and counts plays for Recent / Top N.
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private lateinit var exo: ExoPlayer
    private lateinit var scoped: ScopedPlayer

    /** The list behind the queue; null = no queue (the playlist is the list). */
    private var list: ListContext<MediaItem>? = null

    /**
     * After Clear, the queued song still playing sits in the list only until
     * playback moves off it: its index then, null if there's none.
     */
    private var guestIndex: Int? = null

    /**
     * Where the list was started from (see SourceProtocol); null = unknown.
     * It stays with the list: through a queue and back, until another list
     * is loaded or the player is closed. [pendingSource] is the one sent for
     * the list about to load.
     */
    private var source: String? = null
    private var pendingSource: String? = null

    /**
     * Where music was playing when a call (or other short interruption)
     * took the sound; null when none is under way. See [onCallRoutePause].
     */
    private var interruptedOn: AudioOutput? = null

    /** Which buttons the system controls show beside previous and next (Settings). */
    private var lockScreenButtons = LockScreenButtons.SHUFFLE_CLOSE

    /** The sleep timer's state, published with the queue's in the session extras. */
    private var sleep: SleepState = SleepState.Off

    private lateinit var app: AudioPlayApp
    private lateinit var store: PlaybackStore
    private lateinit var playCounter: PlayCounter
    private lateinit var sleepTimer: SleepTimer
    private val equalizer = EqualizerAudioProcessor()
    private val levelling = LevellingAudioProcessor()

    /** Timers and delays that belong to this service; cancelled when it stops. */
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var queueSaveJob: Job? = null
    private var tickJob: Job? = null

    /** The playlist, list and anchor as last saved, so unchanged ones aren't rewritten. */
    private var savedQueueKeys: List<String>? = null
    private var savedListKeys: List<String>? = null
    private var savedAnchor: Int? = null
    private var savedSource: String? = null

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

        // Volume levelling and our equalizer go into the audio sink, the part of
        // ExoPlayer that feeds the phone's audio output; everything played passes
        // through them. The sink is told each song's format as it reads it,
        // tags included: that's where levelling gets each song's ReplayGain.
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean,
            ): AudioSink = object : ForwardingAudioSink(
                DefaultAudioSink.Builder(context)
                    // Float output would skip audio processors, the equalizer included.
                    .setEnableFloatOutput(false)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                    .setAudioProcessors(arrayOf(levelling, equalizer))
                    .build(),
            ) {
                override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
                    levelling.noteStream(audioSinkConfig.mediaPeriodId?.periodUid, ReplayGain.from(audioSinkConfig.format.metadata))
                    super.configure(audioSinkConfig)
                }
            }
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
        exo = player
        // Our own shuffle rules (see QueueShuffleOrder); the queue is empty now.
        player.setShuffleOrder(QueueShuffleOrder())
        player.addListener(PlayerEvents())
        scoped = ScopedPlayer(
            player,
            canLeaveQueue = ::canLeaveQueue,
            leaveQueue = { finishQueue(play = exo.playWhenReady) },
            addItems = ::enqueue,
        )
        sleepTimer = SleepTimer(serviceScope, player) { state ->
            sleep = state
            publishExtras()
        }

        // Tapping the notification opens the app (singleTop: reuses the open screen).
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, scoped)
            .setCallback(SessionCallback())
            .setSessionActivity(openApp)
            .setMediaButtonPreferences(MediaButtons.preferences(lockScreenButtons, player.shuffleModeEnabled, player.repeatMode))
            .build()
        publishExtras()

        serviceScope.launch { restore(player) }
        serviceScope.launch { dropMissingSongs(player) }
        // The system controls' two buttons, as chosen in Settings.
        serviceScope.launch {
            app.settings.lockScreenButtons.collect {
                lockScreenButtons = it
                publishButtons()
            }
        }
        // Follow the equalizer for the current output: a change, or a switch
        // to other headphones, is heard within milliseconds.
        serviceScope.launch { app.equalizerRepository.current.collect { (_, eq) -> equalizer.settings = eq.settings } }
        // Skip silence (Settings): ExoPlayer trims silent stretches as it plays.
        serviceScope.launch { app.settings.skipSilence.collect { player.skipSilenceEnabled = it } }
        // Volume levelling (Settings): heard from the next buffer, a few milliseconds.
        serviceScope.launch { app.settings.volumeLevelling.collect { levelling.mode = it } }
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
                saveQueue(exo)
            } else {
                saveState(exo)
            }
            player.release() // the scoped player: releases ExoPlayer too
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

    /** Loads the saved playlist (and queue), paused at the saved position. */
    private suspend fun restore(player: Player) {
        store.loadSpeed()?.let(player::setPlaybackSpeed)
        val saved = store.load() ?: return
        // The user may have started something while we were reading.
        if (player.mediaItemCount > 0) return
        adopt(saved)
        player.setMediaItems(saved.songs.map { it.toMediaItem() }, saved.index, saved.positionMs)
        player.shuffleModeEnabled = saved.shuffle
        player.repeatMode = saved.repeatMode
        player.prepare()
    }

    /** Takes on a saved playback's queue state, before its songs are loaded into the player. */
    private fun adopt(saved: SavedPlayback) {
        savedQueueKeys = saved.songs.map { it.key }
        savedListKeys = saved.list?.songs?.map { it.key }.orEmpty()
        savedAnchor = saved.list?.anchor
        savedSource = saved.source
        source = saved.source
        list = saved.list?.map { it.toMediaItem() }
        scoped.refresh()
        publishExtras()
    }

    // The queue (see QueueScope). Each change goes through [setList], which
    // tells everyone (Next's availability, the UI's "queue active") and saves.

    private fun setList(new: ListContext<MediaItem>?) {
        guestIndex = null
        if (new == list) return
        list = new
        scoped.refresh()
        publishExtras()
        scheduleQueueSave(exo)
    }

    /** The system controls' two buttons, for the player's shuffle and repeat now. */
    // setMediaButtonPreferences is @UnstableApi.
    @OptIn(UnstableApi::class)
    private fun publishButtons() {
        session?.setMediaButtonPreferences(MediaButtons.preferences(lockScreenButtons, exo.shuffleModeEnabled, exo.repeatMode))
    }

    /** The extras every controller sees: the sleep timer, whether a queue is active, and where the list is from. */
    private fun publishExtras() {
        val extras = Bundle(SleepProtocol.toExtras(sleep))
        QueueProtocol.putActive(extras, list != null)
        SourceProtocol.put(extras, source)
        session?.setSessionExtras(extras)
    }

    /** On the queue's last song, with the list continuing after it. */
    private fun canLeaveQueue(): Boolean =
        list?.resumeIndex != null && exo.mediaItemCount > 0 && !exo.hasNextMediaItem()

    /**
     * Songs added at [index]: Play next (right after the current song) or Add
     * to queue (at the end). The first add starts the queue: the list is kept
     * behind it, and the playlist is cut down to the playing song (which
     * plays on undisturbed), the new songs following it (where either kind of
     * add lands then).
     */
    private fun enqueue(index: Int, items: List<MediaItem>) {
        if (items.isEmpty()) return
        if (list == null) {
            val count = exo.mediaItemCount
            if (count == 0) {
                // Nothing loaded: a queue of just these, with no list behind it.
                setList(ListContext(emptyList(), anchor = -1))
                exo.setMediaItems(items)
                exo.prepare()
                exo.play()
                return
            }
            val current = exo.currentMediaItemIndex
            // Before trimming, so the playlist changes below are seen as the queue's.
            setList(ListContext(List(count) { exo.getMediaItemAt(it) }, anchor = current))
            if (current + 1 < count) exo.removeMediaItems(current + 1, count)
            if (current > 0) exo.removeMediaItems(0, current)
            exo.addMediaItems(items)
            return
        }
        exo.addMediaItems(index.coerceIn(0, exo.mediaItemCount), items)
    }

    /**
     * The queue is done (played out, emptied, or Next on its last song): the
     * list comes back, from the song after the queue's first one. [play]:
     * whether it goes on playing.
     */
    private fun finishQueue(play: Boolean) {
        val context = list ?: return
        setList(null)
        val at = context.resumeIndex
        when {
            at != null -> {
                exo.setMediaItems(context.songs, at, 0)
                exo.prepare()
                exo.playWhenReady = play
            }
            // The queue started at the list's last song: nothing follows.
            // The list comes back, stopped at its end.
            context.songs.isNotEmpty() -> {
                exo.setMediaItems(context.songs, context.songs.lastIndex, 0)
                exo.prepare()
                exo.playWhenReady = false
            }
            // No list behind it: the queue's songs stay as the list.
        }
    }

    /**
     * Clear on the Queue screen: the song playing plays on, now within the
     * list (in its own place if it's the queue's first song, else right
     * after it); the list continues after it.
     */
    @OptIn(UnstableApi::class) // setShuffleOrder
    private fun clearQueue() {
        val context = list ?: return
        setList(null)
        val count = exo.mediaItemCount
        if (count == 0) return
        val current = exo.currentMediaItemIndex
        val anchorId = context.songs.getOrNull(context.anchor)?.mediaId
        val isAnchor = anchorId != null && anchorId == exo.currentMediaItem?.mediaId
        val (before, after) = context.around(currentIsAnchor = isAnchor)
        if (current + 1 < count) exo.removeMediaItems(current + 1, count)
        if (current > 0) exo.removeMediaItems(0, current)
        if (before.isNotEmpty()) exo.addMediaItems(0, before)
        if (after.isNotEmpty()) exo.addMediaItems(after)
        // A song queued from elsewhere isn't part of the list: it leaves once played.
        guestIndex = exo.currentMediaItemIndex.takeIf { !isAnchor }
        // A fresh shuffle of the list from here: the songs just put back
        // would otherwise play in list order.
        if (exo.shuffleModeEnabled) {
            exo.setShuffleOrder(QueueShuffleOrder.shuffled(exo.mediaItemCount, exo.currentMediaItemIndex))
        }
    }

    /**
     * "Headphones gone" during a call. Bluetooth headphones moving over to
     * the call look to Android just like being disconnected, and that pause
     * would outlast the call. So if the headphones music was playing on are
     * still connected, playing is asked for again: Android hands the sound
     * back when the call ends (the player accepts focus late), and music
     * resumes. Truly disconnected (or disconnected later in the call: this
     * runs again) it stays paused, so nothing starts on the speaker.
     */
    private fun onCallRoutePause(playingOn: AudioOutput) {
        if (!app.audioOutputs.isConnected(playingOn)) {
            interruptedOn = null
            return
        }
        // Posted, not changed from inside the player's own callback.
        serviceScope.launch(Dispatchers.Main) { exo.playWhenReady = true }
    }

    /** ✕ (mini player or system controls): stop, empty the player, drop the queue. */
    private fun close() {
        source = null
        setList(null)
        publishExtras()
        exo.stop()
        exo.clearMediaItems()
    }

    /**
     * Takes songs whose file is gone (deleted here or elsewhere, or on a
     * removed SD card) out of the queue, so playback never stops on a missing
     * file. Follows the library in the database; hidden songs stay.
     */
    private suspend fun dropMissingSongs(player: Player) {
        app.database.songs().observePresentKeys().collect { keys ->
            val present = keys.toHashSet()
            list?.let { context -> setList(context.filter { it.mediaId in present }) }
            guestIndex = null // indices may shift below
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
        speed = player.playbackParameters.speed,
        // As last saved with the lists (saveQueue): a position save between
        // a queue change and its delayed save must not pair a new anchor
        // with the old list. The same for where the list is from.
        queueAnchor = savedAnchor,
        source = savedSource,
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

    /**
     * Saves the playlist and the list behind the queue now (only the position
     * if neither changed). An empty playlist saves as nothing to resume.
     */
    private fun saveQueue(player: Player) {
        val keys = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
        val listKeys = list?.songs?.map { it.mediaId }.orEmpty()
        val anchor = list?.anchor
        if (keys == savedQueueKeys && listKeys == savedListKeys && anchor == savedAnchor && source == savedSource) {
            val state = state(player)
            app.appScope.launch { store.saveState(state) }
        } else {
            savedQueueKeys = keys
            savedListKeys = listKeys
            savedAnchor = anchor
            savedSource = source
            val state = state(player)
            app.appScope.launch { store.saveQueue(keys, listKeys, state) }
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
        private val player: Player? get() = if (session != null) exo else null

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
            // Moved off the song left over from a cleared queue: it leaves the list.
            guestIndex?.let { guest ->
                if (exo.currentMediaItemIndex != guest) {
                    guestIndex = null
                    serviceScope.launch(Dispatchers.Main) {
                        if (guest < exo.mediaItemCount) exo.removeMediaItem(guest)
                    }
                }
            }
            // Also fires when a song repeats, which correctly counts as a new play.
            playCounter.onItemStarted(mediaItem?.mediaId, player.duration.orZero(), player.isPlaying)
            saveState(player)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = player ?: return
            if (playbackState == Player.STATE_READY) playCounter.onDurationKnown(player.duration.orZero())
            // The queue played out (repeat off): the list continues. Posted,
            // not changed from inside the player's own callback.
            if (playbackState == Player.STATE_ENDED && list != null) {
                serviceScope.launch(Dispatchers.Main) { if (exo.playbackState == Player.STATE_ENDED) finishQueue(play = exo.playWhenReady) }
            }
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
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                scheduleQueueSave(player)
                // Every song removed from the queue: done with it, like played out.
                if (player.mediaItemCount == 0 && list != null) {
                    serviceScope.launch(Dispatchers.Main) { if (exo.mediaItemCount == 0) finishQueue(play = exo.playWhenReady) }
                }
            }
        }

        @OptIn(UnstableApi::class)
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            val player = this.player as? ExoPlayer ?: return
            // Shuffle turned on mid-queue: a fresh shuffle starting from the
            // current song, so every other song still gets played.
            if (shuffleModeEnabled && player.mediaItemCount > 0) {
                player.setShuffleOrder(QueueShuffleOrder.shuffled(player.mediaItemCount, player.currentMediaItemIndex))
            }
            // The system controls' shuffle button shows the new state.
            publishButtons()
            saveState(player)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            publishButtons() // the system controls' repeat button shows the new mode
            player?.let(::saveState)
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            player?.let(::saveState)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            sleepTimer.onPlayWhenReadyChanged(playWhenReady, reason)
            if (playWhenReady) return
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) {
                interruptedOn?.let(::onCallRoutePause)
            } else {
                interruptedOn = null // paused for real: the user, the sleep timer, the end
            }
        }

        override fun onPlaybackSuppressionReasonChanged(reason: Int) {
            when {
                reason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS ->
                    if (interruptedOn == null) interruptedOn = app.audioOutputs.current.value
                // The sound came back on its own, still meant to play: over.
                exo.playWhenReady -> interruptedOn = null
            }
        }
    }

    private inner class SessionCallback : MediaSession.Callback {

        /**
         * Decides what each connecting controller may do. Our own app also
         * gets the sleep-timer commands and the system controls' extra
         * buttons (the system's media controls connect through our own
         * process, so they count as ours); other apps (Bluetooth, a car, a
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
                .apply { MediaButtons.commands.forEach(::add) }
                .apply { QueueProtocol.commands.forEach(::add) }
                .add(SourceProtocol.SET)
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
                adopt(saved)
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
                MediaButtons.SHUFFLE_ON.customAction -> session.player.shuffleModeEnabled = true
                MediaButtons.SHUFFLE_OFF.customAction -> session.player.shuffleModeEnabled = false
                MediaButtons.REPEAT.customAction ->
                    session.player.repeatMode = nextRepeatMode(session.player.repeatMode)
                MediaButtons.CLOSE.customAction -> close()
                QueueProtocol.CLEAR.customAction -> clearQueue()
                SourceProtocol.SET.customAction -> pendingSource = args.getString(SourceProtocol.ARG_SOURCE)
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
        /**
         * A controller loads a new list (a song tapped, Play all, Shuffle):
         * that starts a new scope, so any queue is thrown away. The list's
         * source is the one sent just before (none if it wasn't).
         */
        @OptIn(UnstableApi::class)
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            source = pendingSource
            pendingSource = null
            setList(null) // also forgets a leftover song from a cleared queue
            publishExtras()
            return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }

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

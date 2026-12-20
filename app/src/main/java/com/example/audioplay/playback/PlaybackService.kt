package com.example.audioplay.playback

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Bundle
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.StuckPlayerException
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.MainActivity
import com.example.audioplay.R
import com.example.audioplay.data.Crossfade
import com.example.audioplay.data.VolumeLevelling
import com.example.audioplay.playback.eq.EqSettings
import com.example.audioplay.data.LockScreenButtons
import com.example.audioplay.data.PlaybackStore
import com.example.audioplay.data.SavedPlayback
import com.example.audioplay.data.SeekStep
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongPrivacy
import com.example.audioplay.data.SortKeysFor
import com.example.audioplay.data.SortOrder
import com.example.audioplay.data.db.PlaybackStateEntity
import com.example.audioplay.data.sortedBy
import com.example.audioplay.data.toSong
import com.example.audioplay.logBackgroundFailures
import com.example.audioplay.playback.QueueProtocol.addId
import com.example.audioplay.playback.crossfade.Fade
import com.example.audioplay.playback.crossfade.crossfadesInto
import com.example.audioplay.playback.eq.EqualizerAudioProcessor
import com.example.audioplay.playback.gain.LevellingAudioProcessor
import com.example.audioplay.playback.gain.ReplayGain
import com.example.audioplay.playback.library.ArtProvider
import com.example.audioplay.playback.library.LibrarySource
import com.example.audioplay.playback.library.LibraryTree
import com.example.audioplay.playback.library.PlaylistRef
import com.example.audioplay.ui.common.resolve
import com.example.audioplay.ui.navigation.PlaySource
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.widget.WidgetClock
import com.example.audioplay.widget.WidgetSong
import com.example.audioplay.widget.WidgetState
import com.example.audioplay.widget.WidgetTime
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlin.coroutines.resume
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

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
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    /**
     * Two players that take turns, so one song can fade into the next (see
     * [startCrossfade]). [active] is the one everything sees: the session's
     * player, the queue, the saving and counting below. The other, [spare],
     * is idle or playing out the end of the song a crossfade left ([tail]).
     * It exists only while crossfade is on or a fade still plays out (see
     * [releaseSpareIfUnused]): a player holds its own thread and decoders.
     */
    private lateinit var active: Voice
    private var spare: Voice? = null
    /** The spare player, built when first needed. */
    private val standby: Voice get() = spare ?: Voice(active.hiRes).also { spare = it }
    private val exo: ExoPlayer get() = active.exo
    private val scoped: ScopedPlayer get() = active.scoped

    /** The player fading out the song a crossfade left; null when none is. */
    private var tail: Voice? = null

    /** The sleep timer's fade out: each player's volume is this times its own crossfade fade (see [Voice.applyVolume]). */
    private var sleepGain = 1f

    /** While a crossfade's fades run: each player's volume following its song (see [followFades]). */
    private var fadeTicker: Job? = null

    /** The latest of the settings every player is built with (see [Voice]). */
    private var eqSettings = EqSettings.FLAT
    private var levellingMode = VolumeLevelling.OFF
    private var skipSilence = false
    private var crossfade = Crossfade.OFF
    private var seekStep = SeekStep.S10
    private var crossfadeWatch: Job? = null
    private var tailEnd: Job? = null

    /** The list behind the queue; null = no queue (the playlist is the list). */
    private var list: ListContext<MediaItem>? = null

    /** The add that started the queue, and the list's shuffle order then (see [undoAdd]); null without a queue. */
    private var queueStart: QueueStart? = null

    @OptIn(UnstableApi::class) // ShuffleOrder
    private class QueueStart(val addId: String, val shuffleOrder: ShuffleOrder)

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

    /** Music silenced by a call, and headphones unplugged (see CallInterruption). */
    private lateinit var call: CallInterruption

    /**
     * Songs that wouldn't play one after another (see [skipUnplayable]); back
     * to 0 once one plays, or a new list loads.
     */
    private var failedInARow = 0

    /** The song [restartStuck] last played again; null once another song comes on. */
    private var restartedStuck: String? = null

    /** Whether the system's controls show the song or hide it (Settings; see [ScopedPlayer]). */
    private var songPrivacy = SongPrivacy.SHOW

    /**
     * Whether the phone is locked, or its screen is off (it locks then, or
     * soon will, and the screen may still show our controls). Asked of the
     * system each time, not kept from [lockWatch]: its broadcasts can come
     * late, and a late one must not leave a stale answer behind.
     */
    private fun isLocked() =
        !getSystemService(PowerManager::class.java).isInteractive ||
            getSystemService(KeyguardManager::class.java).isKeyguardLocked

    /** The screen turning off or on, or the phone unlocking: the controls re-read [isLocked]. */
    private val lockWatch = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (songPrivacy == SongPrivacy.HIDE_WHILE_LOCKED) voices.forEach { it.scoped.refresh() }
        }
    }

    /** Which buttons the system controls show beside previous and next (Settings). */
    private var lockScreenButtons = LockScreenButtons.SHUFFLE_CLOSE

    /** The sleep timer's state, published with the queue's in the session extras. */
    private var sleep: SleepState = SleepState.Off

    /** A-B repeat on the song playing (see [Loop], [setLoop]); null = none. Published in the session extras. */
    private var loop: Loop? = null

    /** A loop sent for a song that isn't playing yet: it starts when that song does (see [setLoop]). */
    private var pendingLoop: Loop? = null

    /** Cancels the message that takes playback back to A each time it reaches B (see [armLoop]); null when none is sent. */
    private var cancelLoopEnd: (() -> Unit)? = null

    private lateinit var app: AudioPlayApp
    private lateinit var store: PlaybackStore
    private lateinit var playCounter: PlayCounter
    private lateinit var sleepTimer: SleepTimer

    /** Timers and delays that belong to this service; cancelled when it stops. */
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + logBackgroundFailures(TAG))
    private var queueSaveJob: Job? = null

    /** Loading the saved playback at start-up, or for [ResumeProtocol.RESUME] (see [afterRestore]). */
    private var restoring: Job? = null

    /**
     * The song closed by ✕ in the system's media controls ([stop]), shown
     * by the app until it or something else loads (see ResumeProtocol).
     */
    private var resumable: MediaItem? = null
    private var tickJob: Job? = null

    /** Moves the widgets' live playback while playing (WidgetClock). */
    private var widgetClock: Job? = null

    /** The playlist, list and anchor as last saved, so unchanged ones aren't rewritten. */
    private var savedQueueKeys: List<String>? = null
    private var savedListKeys: List<String>? = null
    private var savedAnchor: Int? = null
    private var savedSource: String? = null

    // setShuffleOrder and setShowNotificationForIdlePlayer are @UnstableApi.
    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // A stopped player (the system's ✕, see stop) has no notification:
        // Media3 would keep one, with Play, after a stop. Unplayable songs
        // are skipped (see onPlayerError), so none is wanted after an error either.
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER)
        app = application as AudioPlayApp
        call = CallInterruption(app.audioOutputs::isConnected)
        store = app.playbackStore
        playCounter = PlayCounter(
            now = SystemClock::elapsedRealtime, // a clock that never jumps (unlike wall time)
            onCounted = { songKey -> app.appScope.launch { store.recordPlay(songKey) } },
        )

        // 16-bit until the saved choice of output is read (see restore and setOutputMode).
        active = Voice(hiRes = false)
        active.exo.setAudioAttributes(MUSIC, /* handleAudioFocus = */ true)
        val player = exo
        sleepTimer = SleepTimer(serviceScope, { exo }, { gain ->
            sleepGain = gain
            voices.forEach { it.applyVolume() }
        }) { state ->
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

        session = MediaLibrarySession.Builder(this, scoped, SessionCallback())
            .setSessionActivity(openApp)
            // Media3's own cover loader (as it builds it), with the app's stand-in for songs without one.
            .setBitmapLoader(
                PlaceholderArtLoader(
                    this,
                    DataSourceBitmapLoader.Builder(this)
                        .setMaximumOutputDimension(MediaSession.getBitmapDimensionLimit(this) * 2 - 1)
                        .build(),
                ),
            )
            .setMediaButtonPreferences(MediaButtons.preferences(this, lockScreenButtons, player.shuffleModeEnabled, player.repeatMode))
            .build()

        // Published while it loads (see RestoreProtocol), before any controller
        // can connect: connections are handled on this thread, after onCreate.
        startRestore()
        publishExtras()
        serviceScope.launch { followLibrary() }
        // The system controls' two buttons, as chosen in Settings.
        serviceScope.launch {
            app.settings.lockScreenButtons.collect {
                lockScreenButtons = it
                publishButtons()
            }
        }
        // Follow the equalizer for the current output: a change, or a switch
        // to other headphones, is heard within milliseconds.
        serviceScope.launch {
            app.equalizerRepository.current.collect { (_, eq) ->
                eqSettings = eq.settings
                voices.forEach { it.equalizer.settings = eq.settings }
            }
        }
        // Skip silence (Settings): ExoPlayer trims silent stretches as it plays.
        serviceScope.launch {
            app.settings.skipSilence.collect { on ->
                skipSilence = on
                voices.forEach { it.applySkipSilence() }
            }
        }
        // Volume levelling (Settings): heard from the next buffer, a few milliseconds.
        serviceScope.launch {
            app.settings.volumeLevelling.collect { mode ->
                levellingMode = mode
                voices.forEach { it.levelling.mode = mode }
            }
        }
        // Hi-res output (Settings): the players are rebuilt for it, playback carrying on.
        serviceScope.launch { app.settings.hiResOutput.collect(::setOutputMode) }
        // Crossfade (Settings): from the next song that ends.
        serviceScope.launch {
            app.settings.crossfade.collect {
                crossfade = it
                if (exo.isPlaying) watchForCrossfade() // starts or stops the watch
                releaseSpareIfUnused()
            }
        }
        // Seek step (Settings): every controller's back and forward, from the next press.
        serviceScope.launch {
            app.settings.seekStep.collect { step ->
                seekStep = step
                voices.forEach { it.scoped.refresh() }
            }
        }
        // Song in system controls (Settings): hidden while locked follows the phone locking and unlocking.
        ContextCompat.registerReceiver(
            this,
            lockWatch,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            // Exported: unlocking is announced by the system UI, an app of its
            // own, which a not-exported receiver never hears. Safe: all three
            // are protected broadcasts, which only the system may send.
            ContextCompat.RECEIVER_EXPORTED,
        )
        // Headphones unplugged (see onUnplugged). Not exported: it's the system's own broadcast.
        ContextCompat.registerReceiver(
            this,
            unplugWatch,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        serviceScope.launch {
            app.audioOutputs.connected.collect { if (call.onOutputsChanged(it)) exo.playWhenReady = false }
        }
        serviceScope.launch { app.settings.pauseOnUnplug.collect { call.pauseOnUnplug = it } }
        serviceScope.launch {
            app.settings.songPrivacy.collect {
                songPrivacy = it
                voices.forEach { it.scoped.refresh() }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    private val voices get() = listOfNotNull(active, spare)

    /**
     * One ExoPlayer and its own audio steps (an audio step belongs to one
     * player's pipeline): volume levelling and our equalizer, which go into
     * the audio sink, the part of ExoPlayer that feeds the phone's audio
     * output; everything played passes through them. The sink is told each
     * song's format as it reads it, tags included: that's where levelling
     * gets each song's ReplayGain.
     *
     * Built for one output, fixed for the player's life ([setOutputMode]
     * builds new ones):
     * - 16-bit: songs pass through those steps and Media3's own (speed, skip
     *   silence), 24-bit songs cut to 16-bit first.
     * - Hi-res ([hiRes], Settings): float, keeping 24-bit songs' detail.
     *   Media3 runs no audio step on float output, and asks every decoder for
     *   float (MP3 too), so none is given to it: every song plays the same way
     *   (a 16-bit WAV, the one kind still arriving as 16-bit, isn't quietly
     *   equalized). Skip silence stays off; speed is Android's own
     *   (AudioTrack's playback parameters).
     *
     * Its volume is the sleep timer's fade times its own crossfade [fade]
     * ([applyVolume]): volume acts on any output, float included.
     *
     * Audio focus and the headphones-unplugged pause belong to the active
     * player only (see [takeOver]): a fading tail mustn't take the focus
     * from the song after it.
     */
    @OptIn(UnstableApi::class)
    private inner class Voice(val hiRes: Boolean) {
        val levelling = LevellingAudioProcessor().also { it.mode = levellingMode }
        val equalizer = EqualizerAudioProcessor(eqSettings)

        /** The crossfade's fade of this player's song, while one is under way; its volume follows it. */
        var fade: Fade? = null
            set(value) {
                field = value
                applyVolume()
            }

        private val renderers = object : DefaultRenderersFactory(this@PlaybackService) {
            // Android decodes what it can; FFmpeg takes the songs it can't (ALAC, AC-3, DTS).
            init { setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON) }

            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean,
            ): AudioSink = object : ForwardingAudioSink(
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(hiRes)
                    .setEnableAudioOutputPlaybackParameters(hiRes || enableAudioOutputPlaybackParams)
                    .setAudioProcessorChain(SpeedPitchAudioChain(if (hiRes) emptyArray() else arrayOf(levelling, equalizer)))
                    .build(),
            ) {
                override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
                    levelling.noteStream(audioSinkConfig.mediaPeriodId?.periodUid, ReplayGain.from(audioSinkConfig.format.metadata))
                    super.configure(audioSinkConfig)
                }
            }
        }

        val exo: ExoPlayer = ExoPlayer.Builder(this@PlaybackService, renderers)
            .setMediaSourceFactory(SongSources(this@PlaybackService))
            .setAudioAttributes(MUSIC, /* handleAudioFocus = */ false)
            .setWakeMode(C.WAKE_MODE_LOCAL) // keep the CPU awake while playing, screen off
            .build()
            .apply {
                // Our own shuffle rules (see QueueShuffleOrder); the queue is empty now.
                setShuffleOrder(QueueShuffleOrder())
                addListener(PlayerEvents(this@Voice))
            }

        val scoped = ScopedPlayer(
            exo,
            canLeaveQueue = ::canLeaveQueue,
            leaveQueue = { finishQueue(play = exo.playWhenReady) },
            addItems = ::enqueue,
            seekStepMs = { seekStep.ms },
            hidesDetails = {
                when (songPrivacy) {
                    SongPrivacy.SHOW -> false
                    SongPrivacy.HIDE_WHILE_LOCKED -> isLocked()
                    SongPrivacy.ALWAYS_HIDE -> true
                }
            },
            plainTitle = getString(R.string.app_name),
        )

        init {
            applySkipSilence()
            applyVolume()
        }

        fun applySkipSilence() {
            exo.skipSilenceEnabled = skipSilence && !hiRes
        }

        /**
         * Sets the volume for where its song is now: the sleep timer's fade
         * times the crossfade's (a fade in that has played out is done with).
         */
        fun applyVolume() {
            val positionUs = exo.currentPosition * 1000
            fade?.let { if (it.isDoneAt(positionUs)) fade = null } // the setter applies the volume again
            exo.volume = sleepGain * (fade?.gain(positionUs) ?: 1f)
        }
    }

    // Crossfade: one song fading into the next as it ends by itself.

    /** While the active player plays with crossfade on: looks out for a song's last seconds. */
    private fun watchForCrossfade() {
        crossfadeWatch?.cancel()
        if (crossfade == Crossfade.OFF) return
        crossfadeWatch = serviceScope.launch {
            while (isActive) {
                delay(CROSSFADE_CHECK_MS)
                maybeStartCrossfade()
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun maybeStartCrossfade() {
        val lengthMs = crossfade.seconds * 1000L
        if (lengthMs == 0L || tail != null) return
        val player = exo
        // Repeat one replays the song; the sleep timer's end-of-song stops at its end.
        if (!player.isPlaying || player.repeatMode == Player.REPEAT_MODE_ONE || player.pauseAtEndOfMediaItems) return
        // A-B repeat never lets the song reach its end.
        if (loop?.isOn == true) return
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0 || duration - player.currentPosition > lengthMs) return
        val next = player.nextMediaItemIndex
        if (next == C.INDEX_UNSET) return // the last song (also the queue's last: the list follows by a switch)
        val current = player.currentMediaItem ?: return
        if (!crossfadesInto(current, player.getMediaItemAt(next), duration, lengthMs)) return
        startCrossfade(next, duration, lengthMs)
    }

    /**
     * The crossfade: the idle player takes over (see [takeOver]) at the next
     * song, starting it silent, rising; the old one plays out the song it's
     * playing, falling silent at its end ([tail]), and pauses there. No song
     * moves between players mid-play, so nothing stutters. Both fades follow
     * each song's own position (see [followFades]), so the incoming one's
     * moment to start loading doesn't matter: it's silent then.
     */
    @OptIn(UnstableApi::class)
    private fun startCrossfade(nextIndex: Int, durationMs: Long, lengthMs: Long) {
        val outgoing = active
        val incoming = standby
        val from = outgoing.exo
        val to = incoming.exo
        outgoing.fade = Fade.Out(durationMs * 1000, lengthMs * 1000)
        takeOver(outgoing, incoming, nextIndex, 0, play = true, fade = Fade.In(lengthMs * 1000))
        spare = outgoing
        tail = outgoing
        // The outgoing player stops at the end of its song (now that it's not the
        // active one). It keeps the songs: the next takeover changes only what
        // changed since (see takeSongsOf).
        from.pauseAtEndOfMediaItems = true
        // In case it never reports its end (a stall): it's silent by then anyway.
        tailEnd = serviceScope.launch {
            delay((lengthMs / from.playbackParameters.speed).toLong() + TAIL_GRACE_MS)
            endTail()
        }
        followFades()

        // What the active player's events would have done for the new song.
        onSongChanged(to.currentMediaItem?.mediaId, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        updateWidget(to)
        publishButtons()
    }

    /**
     * Another song came on in the active player ([key]; [reason] as Media3
     * gives it): by a song change of its own, or by a crossfade (see
     * [startCrossfade]), which both must handle alike.
     */
    private fun onSongChanged(key: String?, reason: Int) {
        loopOnSongChange(key, reason)
        // Moved off the song left over from a cleared queue: it leaves the list.
        guestIndex?.let { guest ->
            if (exo.currentMediaItemIndex != guest) {
                guestIndex = null
                serviceScope.launch(Dispatchers.Main) {
                    if (guest < exo.mediaItemCount) exo.removeMediaItem(guest)
                }
            }
        }
        // Also comes when a song repeats, which correctly counts as a new play.
        playCounter.onItemStarted(key, exo.duration.orZero(), exo.isPlaying)
        restartedStuck = null
        saveState()
    }

    /**
     * [to] takes over playback from [from] and becomes the active player, the
     * one the session and everything else follow: the same songs in the same
     * play order, the same modes, speed and end-of-song stop, from [index] at
     * [positionMs], playing if [play], with [fade]. Set up while it's still
     * the idle one, so its events don't count as the active player's. The
     * audio focus goes with it (dropped first, so [from] isn't told it lost
     * it and pause).
     */
    @OptIn(UnstableApi::class)
    private fun takeOver(from: Voice, to: Voice, index: Int, positionMs: Long, play: Boolean, fade: Fade? = null) {
        val a = from.exo
        val b = to.exo
        val hasSongs = a.mediaItemCount > 0
        b.takeSongsOf(a)
        if (hasSongs) b.seekTo(index, positionMs)
        // From where its song now starts: it may still be at the end of the song it last faded out.
        to.fade = fade
        b.shuffleModeEnabled = a.shuffleModeEnabled
        b.setShuffleOrder(a.shuffleOrder) // after the items: setting them resets it
        b.repeatMode = a.repeatMode
        b.playbackParameters = a.playbackParameters
        b.pauseAtEndOfMediaItems = a.pauseAtEndOfMediaItems
        a.setAudioAttributes(MUSIC, false)
        b.setAudioAttributes(MUSIC, true)
        if (hasSongs) b.prepare()
        b.playWhenReady = play
        active = to
        session?.setPlayer(to.scoped)
        armLoop() // the jump back to A is the new player's now
    }

    /**
     * Hi-res output (Settings) turned on or off. A player's output is fixed
     * when it's built (see [Voice]), so both are built anew: the new active
     * one takes over where playback is (same songs, position, playing or
     * not), a crossfade under way ending first, and the old ones are released.
     */
    private fun setOutputMode(hiRes: Boolean) {
        if (hiRes == active.hiRes) return
        cutCrossfade(keepFadeIn = false)
        val old = active
        val oldSpare = spare
        val fresh = Voice(hiRes)
        takeOver(old, fresh, old.exo.currentMediaItemIndex, old.exo.currentPosition, old.exo.playWhenReady)
        spare = null // the next crossfade builds one for the new output
        old.exo.release()
        oldSpare?.exo?.release()
    }

    /**
     * Keeps each player's volume on its crossfade fade while one with a fade
     * plays: a step about every frame, so it follows the curve, not jumps.
     * Stops once no fade is left or no fading player plays (paused, the
     * volume stays where it is; playing again starts it anew).
     */
    private fun followFades() {
        if (fadeTicker?.isActive == true) return
        fadeTicker = serviceScope.launch {
            while (voices.any { it.fade != null && it.exo.isPlaying }) {
                voices.forEach { it.applyVolume() }
                delay(FADE_STEP_MS)
            }
        }
    }

    /**
     * The song playing wouldn't play (a damaged or unreadable file, a format
     * the phone can't decode): it's skipped the way Next would (into the list
     * from the queue's last song too), and every controller is told; ours
     * shows it. Once every song has failed in a row, playback stops there
     * rather than going round forever.
     */
    // sendError is @UnstableApi.
    @OptIn(UnstableApi::class)
    private fun skipUnplayable() {
        val player = exo
        if (player.playerError == null) return
        val after = LibraryFollow.afterFailure(
            playWhenReady = player.playWhenReady,
            failedInARow = failedInARow + 1,
            songCount = player.mediaItemCount,
            canSkip = scoped.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM),
        )
        // Loaded paused (as when the app opens): it waits, quietly. If its
        // file moved, followLibrary loads it again from the new address.
        if (after == LibraryFollow.AfterFailure.WAIT) return
        val title = player.currentMediaItem?.mediaMetadata?.title?.toString()
        failedInARow++
        val skip = after == LibraryFollow.AfterFailure.SKIP
        val message = when {
            title.isNullOrBlank() -> getString(if (skip) R.string.playback_error_skipped else R.string.playback_error)
            else -> getString(if (skip) R.string.playback_error_named_skipped else R.string.playback_error_named, title)
        }
        session?.sendError(SessionError(SessionError.ERROR_UNKNOWN, message))
        if (skip) {
            scoped.seekToNextMediaItem()
            exo.prepare() // out of the error; the active player may have changed (into the list)
        }
    }

    /**
     * Media3 stopped the player for making no progress (no sound out, or the
     * position not moving): that's the player's fault, not the song's, so it
     * plays again from where it stopped, on fresh audio output. Stuck again
     * before another song comes on, the song is taken as unplayable.
     */
    private fun restartStuck() {
        val player = exo
        if (player.playerError == null) return
        val id = player.currentMediaItem?.mediaId
        if (id != null && id == restartedStuck) return skipUnplayable()
        restartedStuck = id
        player.prepare() // keeps the position and whether it plays
    }

    /**
     * The fading song is done (or cut short): its player goes idle, keeping
     * its songs for the next takeover (see takeSongsOf).
     */
    private fun endTail() {
        val voice = tail ?: return
        tail = null
        tailEnd?.cancel()
        voice.exo.stop()
        voice.fade = null
        releaseSpareIfUnused()
    }

    /** Crossfade off and no fade playing out: the spare player goes (built again when crossfade is next on). */
    private fun releaseSpareIfUnused() {
        if (crossfade != Crossfade.OFF || tail != null) return
        spare?.exo?.release()
        spare = null
    }

    // A-B repeat (see Loop).

    /**
     * Sets the loop; null ends it. A loop for the song playing starts now;
     * one for another song waits for that song to start (a section picked
     * from a song's options: its song is sent to play right after, or just
     * before). Too short a part is ignored: the loop stays as it was.
     */
    private fun setLoop(new: Loop?) {
        if (new != null && new.songKey != exo.currentMediaItem?.mediaId) {
            pendingLoop = new
            return
        }
        pendingLoop = null
        applyLoop(new)
    }

    /**
     * Makes [new] the loop of the song playing (null: none). Playing from
     * outside the part, playback moves to A: a loop is heard from its start.
     */
    private fun applyLoop(new: Loop?) {
        val fitted = new?.normalized(exo.duration.takeIf { it != C.TIME_UNSET })
        if (new != null && fitted == null) return
        if (fitted == loop) return
        loop = fitted
        armLoop()
        if (fitted != null && fitted.isOn && !fitted.contains(exo.currentPosition)) exo.seekTo(fitted.startMs)
        publishExtras()
        saveState()
    }

    /**
     * The jump back: a message the active player delivers when playback
     * reaches B (on this thread), again after every pass, since it isn't
     * deleted after delivery. Exact to the player's own position, and no
     * timer to keep running while the screen is off.
     */
    @OptIn(UnstableApi::class) // PlayerMessage
    private fun armLoop() {
        cancelLoopEnd?.invoke()
        cancelLoopEnd = null
        val current = loop ?: return
        val end = current.endMs ?: return
        val player = exo
        if (player.currentMediaItem?.mediaId != current.songKey) return
        val message = player.createMessage { _, _ -> onLoopEnd() }
            .setLooper(Looper.getMainLooper())
            .setPosition(player.currentMediaItemIndex, end)
            .setDeleteAfterDelivery(false)
            .send()
        cancelLoopEnd = { message.cancel() }
    }

    /**
     * Playback reached B: back to A. With the sleep timer set to the end of
     * the song, one pass of the loop is the song: it stops there instead.
     */
    private fun onLoopEnd() {
        val current = loop ?: return
        if (!current.isOn || exo.currentMediaItem?.mediaId != current.songKey) return
        if (sleep == SleepState.EndOfSong) {
            exo.pause()
            sleepTimer.cancel()
        }
        exo.seekTo(current.startMs)
    }

    /**
     * The song's length became known (it ended a moment ago where it was
     * guessed): the loop is fitted to it again (see Loop.normalized).
     */
    private fun fitLoopToSong() {
        val current = loop ?: return
        val fitted = current.normalized(exo.duration.takeIf { it != C.TIME_UNSET })
        if (fitted != current) applyLoop(fitted)
    }

    /**
     * Another song came on: a loop waiting for it starts, and the song
     * before's loop ends. Only a song repeating by itself (repeat one) keeps
     * its loop (just its A: a loop on never lets the song end).
     */
    private fun loopOnSongChange(key: String?, reason: Int) {
        val waiting = pendingLoop
        if (waiting != null && waiting.songKey == key) {
            pendingLoop = null
            // Posted: it may seek, which isn't done from inside the player's own callback.
            serviceScope.launch(Dispatchers.Main) {
                if (exo.currentMediaItem?.mediaId == waiting.songKey) applyLoop(waiting)
            }
            return
        }
        if (key != null) pendingLoop = null
        val current = loop ?: return
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT && current.songKey == key) armLoop() else applyLoop(null)
    }

    /**
     * A seek (a tap on the seek bar, back or forward, Previous restarting
     * the song) out of the part, with the loop on: back to A. While it's
     * on, only the part plays.
     */
    private fun keepInLoop() {
        val current = loop ?: return
        if (!current.isOn || exo.currentMediaItem?.mediaId != current.songKey) return
        if (!current.contains(exo.currentPosition)) exo.seekTo(current.startMs)
    }

    /**
     * The listener changed course (stopped playing, skipped, picked another
     * song, sought): a fading song stops now. Unless [keepFadeIn], the active
     * one plays at full volume from wherever it is, its fade in done with,
     * even if the fading song already ended: sought back into its first
     * seconds, it must not rise again.
     */
    private fun cutCrossfade(keepFadeIn: Boolean) {
        endTail()
        if (!keepFadeIn) active.fade = null
    }

    /**
     * The library's songs (as its tab has them before sorting). Kept, and
     * following the library's changes, from the first read until a minute
     * after the last one: a car browsing asks again and again, and gets the
     * same list (which lets LibraryTree keep its work); unused, it's let go.
     */
    private val visibleSongs by lazy {
        app.database.songs().observeVisible()
            .map { rows -> rows.map { it.toSong() } }
            .flowOn(Dispatchers.Default)
            .shareIn(serviceScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 60_000, replayExpirationMillis = 0), replay = 1)
    }

    private suspend fun librarySongs(): List<Song> = visibleSongs.first()

    /** The library as media browsers (Android Auto) see it. */
    private val tree by lazy {
        LibraryTree(
            source = object : LibrarySource {
                override suspend fun songs() = librarySongs()
                override suspend fun playlists() = app.playlistRepository.playlists().first()
                    .map { PlaylistRef(it.playlist.id, it.playlist.name, it.songCount) }
                override suspend fun playlistSongs(id: Long) = app.playlistRepository.songs(id).first().map { it.song }
                override suspend fun favorites() = app.playlistRepository.favoriteSongs().first()
                override suspend fun recent() = app.playlistRepository.recent(RECENT_IN_CAR).first()
            },
            artUri = { ArtProvider.uri(this, it.key) },
            text = { it.resolve(resources) },
        )
    }

    /**
     * Items a controller asks to play, made playable. From this app they carry
     * their file address (see onAddMediaItems). From a media browser (Android
     * Auto) they carry only a media id from [tree], or a voice search: a song
     * tapped in a list plays that list from it ([single], one item set), a
     * search plays its matches, and a plain song key plays that song.
     *
     * Nothing to play (a search with no match, a song since removed) refuses
     * the request: the controller is told why, and the player, queue and all,
     * stays as it is (a failed future is a request the session ignores).
     */
    // MediaItemsWithStartPosition and sendError are @UnstableApi.
    @OptIn(UnstableApi::class)
    private suspend fun resolve(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        items: List<MediaItem>,
        single: Boolean,
    ): MediaSession.MediaItemsWithStartPosition {
        val out = ArrayList<MediaItem>()
        var start = 0
        for (item in items) {
            val query = item.requestMetadata.searchQuery
            when {
                item.hasAddress -> out += item.withAddress()
                query != null -> {
                    val matches = tree.voiceSearch(query)
                    out += matches.map { it.toMediaItem() }
                    // Just "play music": the whole library, shuffled.
                    if (query.isBlank() && matches.isNotEmpty()) exo.shuffleModeEnabled = true
                }
                else -> {
                    val inList = tree.playable(item.mediaId)
                    when {
                        inList != null && single -> {
                            out += inList.first.map { it.toMediaItem() }
                            start = inList.second
                        }
                        inList != null -> out += inList.first[inList.second].toMediaItem()
                        else -> tree.songs(LibraryTree.SONGS)?.firstOrNull { it.key == item.mediaId }?.let { out += it.toMediaItem() }
                    }
                }
            }
        }
        if (out.isEmpty()) {
            val query = items.firstNotNullOfOrNull { it.requestMetadata.searchQuery }
            val message = if (query.isNullOrBlank()) getString(R.string.playback_not_in_library) else getString(R.string.playback_no_match, query)
            session.sendError(controller, SessionError(SessionError.ERROR_BAD_VALUE, message))
            throw NoSuchElementException(message)
        }
        return MediaSession.MediaItemsWithStartPosition(out, start, C.TIME_UNSET)
    }

    /** A search's matches, loaded and played (see [SearchProtocol]); nothing changes without a match. */
    // MediaItemsWithStartPosition's fields are @UnstableApi.
    @OptIn(UnstableApi::class)
    private fun playSearch(session: MediaSession, controller: MediaSession.ControllerInfo, query: String) = serviceScope.future {
        val search = MediaItem.Builder()
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(query).build())
            .build()
        val found = resolve(session, controller, listOf(search), single = true)
        startList(null)
        session.player.run {
            setMediaItems(found.mediaItems, found.startIndex, found.startPositionMs)
            prepare()
            play()
        }
        SessionResult(SessionResult.RESULT_SUCCESS)
    }

    /** A new list loads: it starts a new scope, so any queue is thrown away. */
    private fun startList(listSource: String?) {
        failedInARow = 0
        source = listSource
        setList(null) // also forgets a leftover song from a cleared queue
        publishExtras()
    }

    override fun onDestroy() {
        session?.run {
            // The widget must not keep showing "playing" once the service is gone.
            WidgetState.showStopped(this@PlaybackService, app.appScope)
            playCounter.check()
            // A queue change still waiting for its delayed save (e.g. the
            // queue was just cleared) is written now, or it would be lost
            // and the old queue would come back next time.
            if (queueSaveJob?.isActive == true) {
                queueSaveJob?.cancel()
                saveQueue()
            } else {
                saveState()
            }
            endTail()
            player.release() // the scoped player: releases its ExoPlayer too
            spare?.exo?.release()
            release()
        }
        session = null
        unregisterReceiver(lockWatch)
        unregisterReceiver(unplugWatch)
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Tells the home-screen widget what's playing. It only redraws when
     * something it shows changed (not on every position tick: its live
     * playback moves on by itself from here, see WidgetClock).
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
                shuffle = player.shuffleModeEnabled,
                repeatMode = player.repeatMode,
                time = widgetTime(player),
            )
        }
        WidgetState.show(this, song, app.appScope)
    }

    private fun widgetTime(player: Player): WidgetTime {
        val speed = if (player.isPlaying) player.playbackParameters.speed else 0f
        return WidgetTime(
            position = player.currentPosition,
            readAt = if (speed != 0f) SystemClock.elapsedRealtime() else 0,
            duration = player.duration,
            speed = speed,
        )
    }

    /**
     * Applies a press (shuffle, repeat, the widget's previous and next) once
     * the saved playback has loaded. A press arriving first (the widget or
     * the lock screen with the app closed starts the service) would act on
     * an empty player, or be undone by the loading (it sets both modes too).
     */
    private fun startRestore() {
        restoring = serviceScope.launch {
            try {
                restore()
            } finally {
                restoring = null
                publishExtras()
            }
        }
    }

    /**
     * [ResumeProtocol.RESUME]: loads the saved playback again, as at
     * start-up, then does [then]. With nothing left to load (its songs were
     * deleted meanwhile), the app stops showing the closed song.
     */
    @OptIn(UnstableApi::class) // Util.handlePlayButtonAction
    private fun resumeClosed(then: ResumeProtocol.Then) = serviceScope.future {
        // A start-up load still running brings the same playback.
        restoring?.join()
        if (exo.mediaItemCount == 0 && resumable != null) {
            startRestore()
            publishExtras() // the app keeps the player as it is while it loads
            restoring?.join()
        }
        val player = session?.player
        if (player == null || exo.mediaItemCount == 0) {
            if (resumable != null) {
                resumable = null
                publishExtras()
            }
        } else {
            when (then) {
                ResumeProtocol.Then.NOTHING -> Unit
                // As the session's own Play: a song that failed to load while paused (see skipUnplayable) loads again.
                ResumeProtocol.Then.PLAY -> Util.handlePlayButtonAction(player)
                ResumeProtocol.Then.NEXT -> player.seekToNext()
                ResumeProtocol.Then.PREVIOUS -> player.seekToPrevious()
            }
        }
        SessionResult(SessionResult.RESULT_SUCCESS)
    }

    private fun afterRestore(change: () -> Unit) = serviceScope.future {
        restoring?.join()
        change()
        SessionResult(SessionResult.RESULT_SUCCESS)
    }

    /**
     * Loads the saved playlist (and queue), paused at the saved position.
     * Returns once the session's player shows it (see [awaitSessionPlayer]).
     */
    // MediaItemsWithStartPosition is @UnstableApi.
    @OptIn(UnstableApi::class)
    private suspend fun restore() {
        // The players built for the chosen output before anything loads into them.
        setOutputMode(app.settings.hiResOutput.first())
        store.loadSpeed()?.let { exo.playbackParameters = PlaybackParameters(it.speed, it.pitch) }
        val saved = store.load() ?: return
        // Read after the waits: the output (so the player) may have changed meanwhile.
        val player = exo
        // The user may have started something while we were reading.
        if (player.mediaItemCount > 0) return
        val resumed = resume(saved, player)
        player.setMediaItems(resumed.mediaItems, resumed.startIndex, resumed.startPositionMs)
        player.prepare()
        awaitSessionPlayer()
    }

    /**
     * Waits until the session's player (ScopedPlayer) shows the playlist just
     * loaded into ExoPlayer. It re-reads ExoPlayer's state only when
     * ExoPlayer's change events arrive, which ExoPlayer posts for a moment
     * later: a command sent before then acts on the old, empty playlist
     * (Next isn't available there, so it's ignored).
     */
    private suspend fun awaitSessionPlayer() {
        val shown = session?.player ?: return
        fun caughtUp() = shown.mediaItemCount == exo.mediaItemCount && shown.currentMediaItemIndex == exo.currentMediaItemIndex
        if (caughtUp()) return
        suspendCancellableCoroutine { done ->
            val listener = object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (!caughtUp()) return
                    shown.removeListener(this)
                    done.resume(Unit)
                }
            }
            shown.addListener(listener)
            done.invokeOnCancellation { shown.removeListener(listener) }
        }
    }

    /**
     * Takes on a saved playback: its queue state, and the player's shuffle
     * and repeat. Used at start-up ([restore]) and by playback resumption.
     *
     * @return its songs and position, for the player to load next. Loaded
     *   after the modes are set, a shuffle starts from the saved song (see
     *   QueueShuffleOrder.cloneAndSet).
     */
    // MediaItemsWithStartPosition is @UnstableApi.
    @OptIn(UnstableApi::class)
    private suspend fun resume(saved: SavedPlayback, player: Player): MediaSession.MediaItemsWithStartPosition {
        // A saved queue can be a whole library: too much for the main thread.
        val (items, listItems) = withContext(Dispatchers.Default) {
            saved.songs.map { it.toMediaItem() } to saved.list?.map { it.toMediaItem() }
        }
        savedQueueKeys = saved.songs.map { it.key }
        savedListKeys = saved.list?.songs?.map { it.key }.orEmpty()
        savedAnchor = saved.list?.anchor
        savedSource = saved.source
        source = saved.source
        list = listItems
        scoped.refresh()
        publishExtras()
        player.shuffleModeEnabled = saved.shuffle
        player.repeatMode = saved.repeatMode
        // Starts as its song loads (see loopOnSongChange).
        pendingLoop = saved.loop
        return MediaSession.MediaItemsWithStartPosition(items, saved.index, saved.positionMs)
    }

    /**
     * Play with nothing to resume: the library, as its tab lists it (its
     * sort), as the tab's Play all / Shuffle would: from the top, or with
     * shuffle on, from a random song. Refused if the library is empty.
     */
    @OptIn(UnstableApi::class)
    private suspend fun playLibrary(player: Player): MediaSession.MediaItemsWithStartPosition {
        val order = app.settings.sortOrder(Tab.LIBRARY.name, SortOrder.DEFAULT).first()
        val items = withContext(Dispatchers.Default) { librarySongs().sortedBy(order, SortKeysFor.songs).map { it.toMediaItem() } }
        if (items.isEmpty()) throw UnsupportedOperationException("Nothing to play")
        startList(PlaySource.encode(PlaySource.Library))
        val start = if (player.shuffleModeEnabled) Random.nextInt(items.size) else 0
        return MediaSession.MediaItemsWithStartPosition(items, start, 0L)
    }

    // The queue (see QueueScope). Each change goes through [setList], which
    // tells everyone (Next's availability, the UI's "queue active") and saves.

    private fun setList(new: ListContext<MediaItem>?) {
        if (new == list) return
        guestIndex = null
        queueStart = null
        list = new
        scoped.refresh()
        publishExtras()
        scheduleQueueSave()
    }

    /** The system controls' two buttons, for the player's shuffle and repeat now. */
    // setMediaButtonPreferences is @UnstableApi.
    @OptIn(UnstableApi::class)
    private fun publishButtons() {
        session?.setMediaButtonPreferences(MediaButtons.preferences(this, lockScreenButtons, exo.shuffleModeEnabled, exo.repeatMode))
    }

    /**
     * The extras every controller sees: the sleep timer, whether a queue is
     * active, where the list is from, and whether the saved playback is still
     * loading.
     */
    private fun publishExtras() {
        val extras = Bundle(SleepProtocol.toExtras(sleep))
        QueueProtocol.putActive(extras, list != null)
        SourceProtocol.put(extras, source)
        // Active, not just set: a loading that ended before launch returned
        // (nothing to read) leaves its finished job in [restoring].
        RestoreProtocol.putRestoring(extras, restoring?.isActive == true)
        LoopProtocol.put(extras, loop)
        ResumeProtocol.put(extras, resumable)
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
    @OptIn(UnstableApi::class) // shuffleOrder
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
            val shuffleOrder = exo.shuffleOrder
            // Before trimming, so the playlist changes below are seen as the queue's.
            setList(ListContext(List(count) { exo.getMediaItemAt(it) }, anchor = current))
            queueStart = items.first().addId?.let { QueueStart(it, shuffleOrder) }
            exo.keepOnlyCurrent()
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
    private fun clearQueue() {
        val context = list ?: return
        setList(null)
        if (exo.mediaItemCount == 0) return
        backToList(context, isAnchor = context.isAnchor(exo.currentMediaItem), shuffleOrder = null)
    }

    /**
     * Undo of a Play next or Add to queue ([addId], see QueueProtocol.inAdd):
     * the queue as it was before it. Its songs leave the queue, unless one
     * of them is playing (taking it away would cut it off; then all stay).
     * If the add started the queue and the queue is still just the song
     * that was playing then and the add's songs, the queue ends instead: the
     * list comes back exactly as it was, shuffle order too ([queueStart]).
     */
    private fun undoAdd(addId: String) {
        val added = (0 until exo.mediaItemCount).filter { exo.getMediaItemAt(it).addId == addId }
        if (added.isEmpty() || exo.currentMediaItemIndex in added) return
        val start = queueStart
        val context = list
        if (start?.addId == addId && context != null && exo.mediaItemCount == added.size + 1 && context.isAnchor(exo.currentMediaItem)) {
            setList(null)
            backToList(context, isAnchor = true, start.shuffleOrder)
            return
        }
        // From the end, so the indices still to go stay put.
        added.asReversed().forEach(exo::removeMediaItem)
    }

    /** Whether [item] is the song that was playing when the queue started. */
    private fun ListContext<MediaItem>.isAnchor(item: MediaItem?): Boolean {
        val anchorId = songs.getOrNull(anchor)?.mediaId
        return anchorId != null && anchorId == item?.mediaId
    }

    /**
     * The queue's over ([context] its list): the song playing plays on, now
     * within the list (in its own place if [isAnchor], else right after it),
     * the list continuing after it. In [shuffleOrder] if given (the list's
     * own, from before the queue), else freshly shuffled from here.
     */
    @OptIn(UnstableApi::class) // setShuffleOrder
    private fun backToList(context: ListContext<MediaItem>, isAnchor: Boolean, shuffleOrder: ShuffleOrder?) {
        val (before, after) = context.around(currentIsAnchor = isAnchor)
        exo.keepOnlyCurrent()
        if (before.isNotEmpty()) exo.addMediaItems(0, before)
        if (after.isNotEmpty()) exo.addMediaItems(after)
        // A song queued from elsewhere isn't part of the list: it leaves once played.
        guestIndex = exo.currentMediaItemIndex.takeIf { !isAnchor }
        when {
            // The list as it was (unless songs have gone from it since).
            shuffleOrder != null && shuffleOrder.length == exo.mediaItemCount -> exo.setShuffleOrder(shuffleOrder)
            // A fresh shuffle of the list from here: the songs just put back
            // would otherwise play in list order.
            exo.shuffleModeEnabled ->
                exo.setShuffleOrder(QueueShuffleOrder.shuffled(exo.mediaItemCount, exo.currentMediaItemIndex))
        }
    }

    /** Android's "headphones gone" signal (see CallInterruption.onUnplugged). */
    private val unplugWatch = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val silenced = exo.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
            if (call.onUnplugged(silenced)) exo.playWhenReady = false
        }
    }

    /** The app's ✕ (mini player): stop, empty the player, drop the queue. */
    private fun close() {
        source = null
        loop = null
        pendingLoop = null
        armLoop()
        setList(null)
        publishExtras()
        endTail()
        exo.stop()
        exo.clearMediaItems()
    }

    /**
     * ✕ in the system's media controls (notification, lock screen, quick
     * settings, car): closes the player as the app's own ✕ does ([close]),
     * whether the app is on screen or not, and ends the service. What was
     * playing stays saved (queue, position, modes) as the playback to load
     * next time ([restore]); the app's own ✕ forgets it.
     *
     * The player must be emptied, not just stopped: some phones' media
     * panels (realme's, for one) keep a card for as long as the session
     * holds a song, even a stopped one.
     */
    @OptIn(UnstableApi::class) // pauseAllPlayersAndStopSelf
    private fun stop() {
        queueSaveJob?.cancel()
        saveQueue()
        // Set before close() publishes: the app never sees the player empty
        // without it, so its mini player stays (see ResumeProtocol).
        resumable = exo.currentMediaItem?.let(ResumeProtocol::summary)
        close()
        // The emptied player's own save (scheduleQueueSave, onDestroy) then
        // finds nothing changed since the one above, and leaves it in place.
        savedQueueKeys = emptyList()
        savedListKeys = emptyList()
        savedAnchor = null
        savedSource = null
        pauseAllPlayersAndStopSelf()
    }

    /**
     * The app's ✕ on the song closed by the system's ✕: forgets it for good,
     * as the app's ✕ always does (the saved playback goes too).
     */
    private fun forgetClosed() {
        if (resumable == null) return
        resumable = null
        queueSaveJob?.cancel()
        store.saveQueue(emptyList(), emptyList(), state(exo))
    }

    /**
     * Something loaded after the system's ✕: the app stops showing the
     * closed song, but only once the session shows the new songs, so it
     * never sees an empty player without either (see awaitSessionPlayer).
     */
    private fun settleResumed() {
        serviceScope.launch {
            awaitSessionPlayer()
            if (exo.mediaItemCount > 0 && resumable != null) {
                resumable = null
                publishExtras()
            }
        }
    }

    /**
     * The player's songs follow the library in the database (see
     * [LibraryFollow]), so playback never stops on a missing or moved file:
     * a song whose file is gone (deleted here or elsewhere, or on a removed
     * SD card) leaves the queue and the list behind it; one whose file moved
     * (another SD card, another folder) plays from its new address. Hidden
     * songs stay. The song on keeps its place; if it had failed to load (an
     * old address), it loads again.
     */
    private suspend fun followLibrary() {
        app.database.songs().observePresentAddresses()
            .map { rows -> rows.associateTo(HashMap(rows.size * 2)) { it.key to it.uri.toString() } }
            .flowOn(Dispatchers.Default)
            .collect { library ->
                val player = exo
                list?.let { context -> setList(context.filter { it.mediaId in library }) }
                // Only addresses change: the same list (setList would forget its queue's start).
                list?.let { context -> context.map { it.withAddressFrom(library) }.takeIf { it != context }?.let { list = it } }
                // Read on the main thread, as the player must be (one lookup per song).
                val songs = List(player.mediaItemCount) { player.getMediaItemAt(it).let { item -> LibraryFollow.Song(item.mediaId, item.address) } }
                val current = player.currentMediaItemIndex
                val changes = LibraryFollow.changes(songs, library, current)
                if (changes.isEmpty()) return@collect
                val currentKey = player.currentMediaItem?.mediaId
                val positionMs = player.currentPosition
                var currentMoved = false
                for (change in changes) when (change) {
                    is LibraryFollow.Change.Remove -> {
                        player.removeMediaItems(change.start, change.end)
                        // The song left over from a cleared queue keeps its
                        // mark, moved with the songs removed before it (or
                        // dropped with it).
                        guestIndex = guestIndex?.let { guest ->
                            when {
                                guest >= change.end -> guest - (change.end - change.start)
                                guest >= change.start -> null
                                else -> guest
                            }
                        }
                    }

                    is LibraryFollow.Change.Readdress -> {
                        if (change.start == current) { // alone (see LibraryFollow.changes): it stays at its index
                            currentMoved = true
                            // Its A-B loop waits for it, as after a restore,
                            // instead of ending with the old song (see loopOnSongChange).
                            if (pendingLoop == null && loop?.songKey == currentKey) pendingLoop = loop
                        }
                        val moved = change.addresses.mapIndexed { i, address -> player.getMediaItemAt(change.start + i).withAddress(address) }
                        player.replaceMediaItems(change.start, change.end, moved)
                    }
                }
                if (currentMoved) {
                    // A new address is a new source: the player starts it from 0.
                    player.seekTo(player.currentMediaItemIndex, positionMs)
                    armLoop() // B's jump back is placed in the new song
                }
                // A song that failed to load (see skipUnplayable) loads again:
                // at its new address, or the next song if its file is gone.
                if (player.playerError != null) player.prepare()
            }
    }

    // Saving. Always the active player's state (it changes with each
    // crossfade), read here on the main thread; the store writes it in order
    // in the app scope, so it completes even if this service is stopping.

    private fun state(player: Player) = PlaybackStateEntity(
        currentIndex = player.currentMediaItemIndex,
        loopStartMs = loop?.takeIf { it.songKey == player.currentMediaItem?.mediaId }?.startMs,
        loopEndMs = loop?.takeIf { it.songKey == player.currentMediaItem?.mediaId }?.endMs,
        positionMs = player.currentPosition,
        shuffle = player.shuffleModeEnabled,
        repeatMode = player.repeatMode,
        speed = player.playbackParameters.speed,
        pitch = player.playbackParameters.pitch,
        // As last saved with the lists (saveQueue): a position save between
        // a queue change and its delayed save must not pair a new anchor
        // with the old list. The same for where the list is from.
        queueAnchor = savedAnchor,
        source = savedSource,
    )

    private fun saveState() {
        if (exo.mediaItemCount == 0) return
        store.saveState(state(exo))
    }

    /**
     * Saves the queue a moment after it changes: a burst of edits (e.g. adding
     * many songs) becomes one write.
     */
    private fun scheduleQueueSave() {
        queueSaveJob?.cancel()
        queueSaveJob = serviceScope.launch {
            delay(QUEUE_SAVE_DELAY_MS)
            saveQueue()
        }
    }

    /**
     * Saves the playlist and the list behind the queue now (only the position
     * if neither changed). An empty playlist saves as nothing to resume.
     */
    private fun saveQueue() {
        val keys = List(exo.mediaItemCount) { exo.getMediaItemAt(it).mediaId }
        val listKeys = list?.songs?.map { it.mediaId }.orEmpty()
        val anchor = list?.anchor
        if (keys == savedQueueKeys && listKeys == savedListKeys && anchor == savedAnchor && source == savedSource) {
            saveState()
            return
        }
        savedQueueKeys = keys
        savedListKeys = listKeys
        savedAnchor = anchor
        savedSource = source
        store.saveQueue(keys, listKeys, state(exo))
    }

    /** While playing: count plays as they cross the threshold, save the position now and then. */
    private fun startTicking() {
        tickJob?.cancel()
        tickJob = serviceScope.launch {
            while (isActive) {
                delay(TICK_MS)
                playCounter.check()
                saveState()
            }
        }
    }

    /**
     * Events of one player. Only the active one's count; the idle or fading
     * one is only watched for its fade ending.
     */
    private inner class PlayerEvents(private val voice: Voice) : Player.Listener {
        private val isActive get() = session != null && voice === active
        private val player: Player? get() = if (isActive) exo else null

        override fun onEvents(player: Player, events: Player.Events) {
            if (!isActive) return
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                    // The live playback: it starts or stops moving, jumps, or changes speed.
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                )
            ) {
                updateWidget(player)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (!isActive) return
            // Another song: Next, Previous, or one picked. (The crossfade's own
            // move happens while the incoming player is still the idle one: it
            // calls onSongChanged itself.)
            cutCrossfade(keepFadeIn = false)
            onSongChanged(mediaItem?.mediaId, reason)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (voice === tail && playbackState == Player.STATE_ENDED) {
                // Posted, not changed from inside the player's own callback.
                serviceScope.launch(Dispatchers.Main) { if (voice === tail) endTail() }
            }
            val player = player ?: return
            if (playbackState == Player.STATE_READY) {
                failedInARow = 0
                playCounter.onDurationKnown(player.duration.orZero())
                // Posted: it may seek, which isn't done from inside the player's own callback.
                serviceScope.launch(Dispatchers.Main) { fitLoopToSong() }
            }
            // The queue played out (repeat off): the list continues. Posted,
            // not changed from inside the player's own callback.
            if (playbackState == Player.STATE_ENDED && list != null) {
                serviceScope.launch(Dispatchers.Main) { if (exo.playbackState == Player.STATE_ENDED) finishQueue(play = exo.playWhenReady) }
            }
        }

        // StuckPlayerException is @UnstableApi.
        @OptIn(UnstableApi::class)
        override fun onPlayerError(error: PlaybackException) {
            // Posted, not changed from inside the player's own callback.
            when {
                voice === tail -> serviceScope.launch(Dispatchers.Main) { if (voice === tail) endTail() }
                isActive && error.cause is StuckPlayerException -> {
                    Log.w(TAG, "Stuck on ${voice.exo.currentMediaItem?.mediaId}", error)
                    serviceScope.launch(Dispatchers.Main) { restartStuck() }
                }
                isActive -> {
                    Log.w(TAG, "Couldn't play ${voice.exo.currentMediaItem?.mediaId}", error)
                    serviceScope.launch(Dispatchers.Main) { skipUnplayable() }
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val player = player ?: return
            playCounter.onIsPlayingChanged(isPlaying)
            // The user may have switched outputs in the system's output
            // switcher, which Android doesn't announce to apps.
            if (isPlaying) app.audioOutputs.refresh()
            if (isPlaying) {
                startTicking()
                widgetClock?.cancel()
                widgetClock = serviceScope.launch { WidgetClock.run(this@PlaybackService) }
                watchForCrossfade()
                followFades() // a fade in paused part way rises on
            } else {
                tickJob?.cancel()
                widgetClock?.cancel()
                crossfadeWatch?.cancel()
                // Not playing (paused, the sound taken by a call, stopped,
                // ended): a fading song is done too; the active one keeps its
                // fade in, to rise on from where it was.
                cutCrossfade(keepFadeIn = true)
                saveState() // remember exactly where
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            val player = player ?: return
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                if (player.mediaItemCount > 0 && resumable != null) settleResumed()
                scheduleQueueSave()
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
            saveState()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (!isActive) return
            publishButtons() // the system controls' repeat button shows the new mode
            saveState()
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            if (isActive) saveState()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // The fading song played out: it pauses at its end (see startCrossfade).
            if (voice === tail && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                // Posted, not changed from inside the player's own callback.
                serviceScope.launch(Dispatchers.Main) { if (voice === tail) endTail() }
            }
            if (!isActive) return
            sleepTimer.onPlayWhenReadyChanged(playWhenReady, reason)
            if (!playWhenReady) call.onPaused()
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (!isActive) return
            if (reason == Player.DISCONTINUITY_REASON_SEEK) cutCrossfade(keepFadeIn = false)
            if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
                // Posted, not changed from inside the player's own callback.
                serviceScope.launch(Dispatchers.Main) { keepInLoop() }
            }
        }

        override fun onPlaybackSuppressionReasonChanged(reason: Int) {
            if (!isActive) return
            when {
                reason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS ->
                    call.onSilenced(app.audioOutputs.current.value)
                // The sound came back on its own, still meant to play.
                exo.playWhenReady ->
                    if (call.onSoundBack()) {
                        // Posted, not changed from inside the player's own callback.
                        serviceScope.launch(Dispatchers.Main) { exo.playWhenReady = false }
                    }
            }
        }
    }

    private inner class SessionCallback : MediaLibrarySession.Callback {

        /**
         * Decides what each connecting controller may do. Our own app also
         * gets the sleep-timer commands and the system controls' extra
         * buttons (the system's media controls connect through our own
         * process, so they count as ours).
         *
         * Trusted apps (the system, and apps Android lets control media:
         * Android Auto, Wear, Assistant) get the standard commands and may
         * browse the library and read the covers. Any other app gets Media3's
         * defaults for apps it doesn't trust: it can see what's playing but
         * not control it, and can't list the user's music.
         */
        // The per-controller builder and DEFAULT_SESSION_COMMANDS are @UnstableApi.
        @OptIn(UnstableApi::class)
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            if (controller.packageName != packageName) {
                if (!controller.isTrusted) {
                    // Without the library commands Media3 refuses every browse request.
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                        .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS)
                        .build()
                }
                // A trusted browser may show the covers of the songs it lists.
                ArtProvider.grant(this@PlaybackService, controller.packageName)
                return super.onConnect(session, controller)
            }
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SleepProtocol.SET)
                .add(SleepProtocol.CANCEL)
                .apply { MediaButtons.commands.forEach(::add) }
                .apply { QueueProtocol.commands.forEach(::add) }
                .apply { WidgetProtocol.commands.forEach(::add) }
                .add(SourceProtocol.SET)
                .add(SearchProtocol.PLAY)
                .apply { LoopProtocol.commands.forEach(::add) }
                .add(ResumeProtocol.RESUME)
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
         *
         * With none saved, a press of Play starts the whole library
         * ([playLibrary]). Not when [isForPlayback] is false: that's the
         * system asking at start-up what its resume card could offer, and
         * nothing was played to offer.
         */
        @OptIn(UnstableApi::class)
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = serviceScope.future {
            val saved = store.load()
            when {
                saved != null -> resume(saved, mediaSession.player)
                isForPlayback -> playLibrary(mediaSession.player)
                else -> throw UnsupportedOperationException("Nothing to resume")
            }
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
                MediaButtons.SHUFFLE_ON.customAction -> return afterRestore { session.player.shuffleModeEnabled = true }
                MediaButtons.SHUFFLE_OFF.customAction -> return afterRestore { session.player.shuffleModeEnabled = false }
                MediaButtons.REPEAT.customAction ->
                    return afterRestore { session.player.repeatMode = nextRepeatMode(session.player.repeatMode) }
                MediaButtons.CLOSE.customAction -> stop()
                QueueProtocol.CLOSE_PLAYER.customAction -> {
                    forgetClosed()
                    close()
                }
                ResumeProtocol.RESUME.customAction -> return resumeClosed(ResumeProtocol.then(args))
                WidgetProtocol.PREVIOUS.customAction -> return afterRestore { session.player.seekToPrevious() }
                WidgetProtocol.NEXT.customAction -> return afterRestore { session.player.seekToNext() }
                QueueProtocol.CLEAR.customAction -> clearQueue()
                QueueProtocol.UNDO_ADD.customAction -> QueueProtocol.addId(args)?.let(::undoAdd)
                SourceProtocol.SET.customAction -> pendingSource = args.getString(SourceProtocol.ARG_SOURCE)
                SearchProtocol.PLAY.customAction -> return playSearch(session, controller, args.getString(SearchProtocol.ARG_QUERY).orEmpty())
                // After the saved playback loads: it may bring its own loop.
                LoopProtocol.SET.customAction -> return afterRestore { LoopProtocol.fromArgs(args)?.let(::setLoop) }
                LoopProtocol.CLEAR.customAction -> return afterRestore { setLoop(null) }
                else -> return super.onCustomCommand(session, controller, customCommand, args)
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        /**
         * A controller loads a new list (a song tapped, Play all, Shuffle):
         * see [startList]. The list's source is the one sent just before
         * (none if it wasn't). A media browser's request starts the list only
         * once it has something to play (see [resolve]).
         */
        @OptIn(UnstableApi::class)
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val listSource = pendingSource
            pendingSource = null
            if (mediaItems.all { it.hasAddress }) {
                startList(listSource)
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
            return serviceScope.future {
                resolve(mediaSession, controller, mediaItems, single = mediaItems.size == 1).also { startList(listSource) }
            }
        }

        /**
         * Items arriving from a controller may lack their playable address: a
         * MediaItem's local URI isn't guaranteed to survive the trip to the
         * session (always stripped for controllers in other processes). The
         * address travels in requestMetadata.mediaUri instead, and we restore it
         * here (and in [onSetMediaItems], through the default implementation,
         * which calls this).
         */
        @OptIn(UnstableApi::class)
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            if (mediaItems.all { it.hasAddress }) {
                Futures.immediateFuture(mediaItems.map { it.withAddress() }.toMutableList())
            } else {
                serviceScope.future { resolve(mediaSession, controller, mediaItems, single = false).mediaItems.toMutableList() }
            }

        // The library for media browsers (Android Auto): see LibraryTree.

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> = serviceScope.future {
            // "Recent" roots feed a car's start-up suggestions; resumption covers that.
            if (params?.isRecent == true) LibraryResult.ofError(SessionError.ERROR_NOT_SUPPORTED)
            else LibraryResult.ofItem(tree.item(LibraryTree.ROOT)!!, params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = serviceScope.future {
            tree.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future {
            tree.children(parentId, page, pageSize)?.let { LibraryResult.ofItemList(it, params) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = serviceScope.future {
            session.notifySearchResultChanged(browser, query, tree.searchCount(query), params)
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future {
            LibraryResult.ofItemList(tree.searchResults(query, page, pageSize), params)
        }
    }

    private companion object {
        const val TAG = "PlaybackService"
        const val QUEUE_SAVE_DELAY_MS = 1_000L
        const val TICK_MS = 15_000L

        /** How often a playing song is checked for its crossfade's start. */
        const val CROSSFADE_CHECK_MS = 200L

        /** After a crossfade's length, how long a fading song may still take to end. */
        const val TAIL_GRACE_MS = 2_000L

        /** How often a crossfade's volumes follow their songs: about a frame, so the curve is smooth. */
        const val FADE_STEP_MS = 20L

        /** Music, for both players; each handles audio focus only while active. */
        val MUSIC: AudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        /** How many recently played songs the car lists. */
        const val RECENT_IN_CAR = 50

        /** Player durations are C.TIME_UNSET (negative) until known. */
        fun Long.orZero() = if (this > 0) this else 0L
    }
}

/**
 * Gives this player [from]'s songs, changing only the stretch between the
 * part at the start and the part at the end that are already the same: after
 * a crossfade with no change to the songs since the last one, nothing. Once
 * copied, the songs are the same objects in both players, so they compare by
 * identity (a cheap check, even for thousands).
 */
private fun Player.takeSongsOf(from: Player) {
    val songs = List(from.mediaItemCount) { from.getMediaItemAt(it) }
    val mine = List(mediaItemCount) { getMediaItemAt(it) }
    var start = 0
    while (start < songs.size && start < mine.size && songs[start] === mine[start]) start++
    if (start == songs.size && start == mine.size) return
    var end = 0
    while (end < songs.size - start && end < mine.size - start && songs[songs.size - 1 - end] === mine[mine.size - 1 - end]) end++
    replaceMediaItems(start, mine.size - end, songs.subList(start, songs.size - end))
}

/** Removes every song but the current one, which plays on without a break. */
private fun Player.keepOnlyCurrent() {
    val current = currentMediaItemIndex
    if (current + 1 < mediaItemCount) removeMediaItems(current + 1, mediaItemCount)
    if (current > 0) removeMediaItems(0, current)
}

/**
 * Sent by this app: the item carries its file address in requestMetadata
 * (see PlaybackService's onAddMediaItems), so it plays as it is.
 */
private val MediaItem.hasAddress: Boolean get() = requestMetadata.mediaUri != null

/** The item with the file address it carries put back as its own. */
private fun MediaItem.withAddress(): MediaItem = buildUpon().setUri(requestMetadata.mediaUri).build()

/** Where the item's file is read from; null before it has one. */
private val MediaItem.address: String? get() = (localConfiguration?.uri ?: requestMetadata.mediaUri)?.toString()

/** The item reading its file from [address] (both the player's address and the one it carries for the session). */
private fun MediaItem.withAddress(address: String): MediaItem {
    val uri = address.toUri()
    return buildUpon()
        .setUri(uri)
        .setRequestMetadata(requestMetadata.buildUpon().setMediaUri(uri).build())
        .build()
}

/** The item at the address [library] has for its song, if that changed. */
private fun MediaItem.withAddressFrom(library: Map<String, String>): MediaItem {
    val address = library[mediaId] ?: return this
    return if (address == this.address) this else withAddress(address)
}

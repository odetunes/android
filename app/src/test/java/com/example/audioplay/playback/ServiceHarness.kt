package com.example.audioplay.playback

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import androidx.media3.common.Player
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.data.Crossfade
import com.example.audioplay.data.LockScreenButtons
import com.example.audioplay.data.SavedPlayback
import com.example.audioplay.data.SeekStep
import com.example.audioplay.data.Settings
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongPrivacy
import com.example.audioplay.data.VolumeLevelling
import com.example.audioplay.data.db.SongEntity
import com.example.audioplay.data.db.markRemoved
import com.example.audioplay.data.db.putSongs
import com.example.audioplay.data.db.song
import com.example.audioplay.data.toSong
import com.google.common.util.concurrent.ListenableFuture
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowLooper

/**
 * The real PlaybackService under Robolectric, driven the way the app drives
 * it: through MediaControllers (and MediaBrowsers) connected to its session.
 *
 * Songs are tiny WAV files (8 kHz mono, a buzz) with matching rows in the
 * app's own database, so the service's two ExoPlayers really load and play
 * them. Time is Robolectric's clock: [idle] moves it on, letting the
 * service's coroutines and the players run.
 */
class ServiceHarness {
    // Test classes using it run with
    // @Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO]).

    val app: AudioPlayApp = ApplicationProvider.getApplicationContext()
    private val name = ComponentName(app, PlaybackService::class.java)

    var service: ServiceController<PlaybackService>? = null
        private set
    private val controllers = mutableListOf<MediaController>()

    /** Errors the service sent to the controllers made by [connect]. */
    val errors = mutableListOf<SessionError>()

    // Settings (a DataStore file shared by the whole test run): every test starts from the defaults.

    fun settings(change: suspend Settings.() -> Unit) = runBlocking { app.settings.change() }

    fun resetSettings() = settings {
        setCrossfade(Crossfade.OFF)
        setHiResOutput(false)
        setSongPrivacy(SongPrivacy.SHOW)
        setLockScreenButtons(LockScreenButtons.SHUFFLE_CLOSE)
        setSkipSilence(false)
        setVolumeLevelling(VolumeLevelling.OFF)
        setSeekStep(SeekStep.S10)
    }

    // Songs.

    /** A WAV file of [seconds] of sound; [broken]: a file no player can read. */
    fun wav(key: String, seconds: Int, broken: Boolean = false): Uri {
        val file = File(app.filesDir, "$key.wav")
        if (broken) {
            file.writeBytes(ByteArray(4_000) { (it * 7).toByte() })
            return Uri.fromFile(file)
        }
        val rate = 8_000
        val data = seconds * rate * 2
        RandomAccessFile(file, "rw").use { f ->
            fun le32(v: Int) = f.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            fun le16(v: Int) = f.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
            f.setLength(0)
            f.writeBytes("RIFF"); le32(36 + data); f.writeBytes("WAVE")
            f.writeBytes("fmt "); le32(16); le16(1); le16(1); le32(rate); le32(rate * 2); le16(2); le16(16)
            f.writeBytes("data"); le32(data)
            f.write(ByteArray(data) { if (it % 40 < 20) 40 else -40 })
        }
        return Uri.fromFile(file)
    }

    /** Songs [keys] in the library, each [seconds] long, as the app lists them. */
    fun songs(vararg keys: String, seconds: Int = 60, artist: String? = null, broken: Set<String> = emptySet()): List<Song> {
        val rows = keys.map { key ->
            song(key, title = "Song $key", artist = artist, mediaStoreId = null,
                documentUri = wav(key, seconds, broken = key in broken).toString(), durationMs = seconds * 1000L)
        }
        putRows(rows)
        return rows.map { it.toSong() }
    }

    fun putRows(rows: List<SongEntity>) {
        app.database.putSongs(*rows.toTypedArray())
        app.database.invalidationTracker.refreshAsync()
    }

    /** The song's file is gone, as a scan finds. */
    fun remove(key: String) {
        app.database.markRemoved(key)
        app.database.invalidationTracker.refreshAsync()
    }

    // The service.

    /** Creates the service (as Android does on the first connection). */
    fun startService(): PlaybackService {
        val created = Robolectric.buildService(PlaybackService::class.java).create()
        service = created
        val binder = created.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE).setComponent(name))
        shadowOf(app).setComponentNameAndServiceForBindService(name, binder)
        return created.get()
    }

    /** Connects a controller as [context]'s app (ours by default), once the saved playback has loaded. */
    fun connect(context: Context = app): MediaController {
        val controller = await(MediaController.Builder(context, SessionToken(app, name)).setListener(object : MediaController.Listener {
            override fun onError(controller: MediaController, sessionError: SessionError) {
                errors += sessionError
            }
        }).buildAsync())
        controllers += controller
        until("restore") { !RestoreProtocol.isRestoring(controller.sessionExtras) }
        return controller
    }

    fun browser(context: Context = app): MediaBrowser =
        await(MediaBrowser.Builder(context, SessionToken(app, name)).buildAsync()).also { controllers += it }

    /** Starts the service and connects our app's controller. */
    fun start(): MediaController {
        startService()
        return connect()
    }

    fun stopService() {
        controllers.forEach { it.release() }
        controllers.clear()
        service?.destroy()
        service = null
        idle(100)
    }

    /** Releases everything; the database file stays for the next start (it's this test's own). */
    fun tearDown() {
        stopService()
        idle(200)
    }

    // Time.

    /** Moves time on by [ms], letting the main thread, the players and background work run. */
    fun idle(ms: Long) {
        var left = ms
        while (left > 0) {
            ShadowLooper.idleMainLooper(STEP_MS, TimeUnit.MILLISECONDS)
            catchUpPlayers()
            Thread.sleep(1)
            left -= STEP_MS
        }
    }

    /**
     * Waits until each player's own thread has done what was due by now:
     * that thread runs for real, and the clock moving on faster than it
     * works would starve the audio output (the song stalling, then jumping).
     */
    private fun catchUpPlayers() {
        val threads = Thread.getAllStackTraces().keys.filter { it is HandlerThread && it.name == "ExoPlayer:Playback" && it.isAlive }
        for (thread in threads) {
            val looper = (thread as HandlerThread).looper ?: continue
            val done = CountDownLatch(1)
            if (Handler(looper).post { done.countDown() }) done.await(1, TimeUnit.SECONDS)
        }
    }

    fun until(what: String, timeoutMs: Long = 30_000, seen: () -> Any? = { null }, condition: () -> Boolean) {
        var waited = 0L
        while (!condition()) {
            if (waited > timeoutMs) throw AssertionError("Timed out waiting for $what" + (seen()?.let { "; was $it" } ?: ""))
            idle(STEP_MS)
            waited += STEP_MS
        }
    }

    fun <T> await(future: ListenableFuture<T>): T {
        until("future") { future.isDone }
        return future.get()
    }

    fun MediaController.send(command: SessionCommand, args: Bundle = Bundle.EMPTY): SessionResult =
        await(sendCustomCommand(command, args))

    // What's saved.

    fun saved(): SavedPlayback? = runBlocking { app.playbackStore.load() }

    /** Waits until the saved playback matches [check] (saves are written in the background). */
    fun untilSaved(what: String, check: (SavedPlayback?) -> Boolean) = until("saved: $what", seen = { saved()?.let { "${it.songs.map { s -> s.key }} at ${it.index} ${it.positionMs}ms" } }) { check(saved()) }

    // Reading the player.

    /** The session's own player, as the service sets it: its position is the player's, a controller's is the controller's estimate. */
    val sessionPlayer: Player get() = service!!.get().sessions.single().player

    val MediaController.keys: List<String> get() = List(mediaItemCount) { getMediaItemAt(it).mediaId }
    val MediaController.currentKey: String? get() = currentMediaItem?.mediaId
    val MediaController.queueActive: Boolean get() = QueueProtocol.isActive(sessionExtras)
    val MediaController.source: String? get() = SourceProtocol.from(sessionExtras)

    /** Loads [songs] from [index] as the app does (playNow), and waits for it to play. */
    fun MediaController.play(songs: List<Song>, index: Int = 0, source: String? = "src") {
        playNow(songs, index, source)
        until("playing ${songs[index].key}") { isPlaying && currentKey == songs[index].key }
    }

    /** Loads [songs] paused, ready at [index]. */
    fun MediaController.load(songs: List<Song>, index: Int = 0, source: String? = "src") {
        sendCustomCommand(SourceProtocol.SET, Bundle().apply { putString(SourceProtocol.ARG_SOURCE, source) })
        setMediaItems(songs.map { it.toMediaItem() }, index, 0)
        prepare()
        until("ready at ${songs[index].key}") { playbackState == Player.STATE_READY && currentKey == songs[index].key }
    }

    companion object {
        const val STEP_MS = 10L
    }
}

/** The app's own connection over [this] controller (Play next, Add to queue, Undo, Clear, ✕, sleep, A-B). */
fun MediaController.ui() = PlaybackConnection(
    this,
    androidx.compose.runtime.mutableStateOf<SleepState>(SleepState.Off),
    androidx.compose.runtime.mutableStateOf(false),
    androidx.compose.runtime.mutableStateOf<String?>(null),
    androidx.compose.runtime.mutableStateOf(false),
    androidx.compose.runtime.mutableStateOf<Loop?>(null),
    androidx.compose.runtime.mutableStateOf<androidx.media3.common.MediaItem?>(null),
)

/**
 * Media3's clock and audio output, made to read Robolectric's clock: their
 * System.nanoTime() is otherwise the real one, which runs at its own pace
 * beside Robolectric's, and ExoPlayer's playing position drifts and jumps.
 */
const val MEDIA3_CLOCK = "androidx.media3.common.util"
const val MEDIA3_AUDIO = "androidx.media3.exoplayer.audio"

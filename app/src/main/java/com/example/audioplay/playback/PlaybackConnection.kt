package com.example.audioplay.playback

import android.content.ComponentName
import android.os.Bundle
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionError
import androidx.media3.session.SessionToken
import com.example.audioplay.data.Song
import com.example.audioplay.playback.QueueProtocol.inAdd
import com.google.common.util.concurrent.ListenableFuture
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException

/** The UI's connection to [PlaybackService]: the controller plus the service's extra state. */
@Stable
class PlaybackConnection internal constructor(
    val controller: MediaController,
    private val sleepState: MutableState<SleepState>,
    private val queueState: MutableState<Boolean>,
    private val sourceState: MutableState<String?>,
    private val restoringState: MutableState<Boolean>,
    private val loopState: MutableState<Loop?>,
    private val resumeState: MutableState<MediaItem?>,
) {
    /** The sleep timer, as the service last reported it. */
    val sleep: SleepState by sleepState

    /** Whether a queue is active (see QueueScope); the player's playlist is then the queue. */
    val queueActive: Boolean by queueState

    /** Where the list playing was started from, as sent with it (see PlaySource); null = unknown. */
    val source: String? by sourceState

    /**
     * Whether the service is still loading the saved playback (see
     * RestoreProtocol): the player is empty meanwhile, but not closed.
     */
    val restoring: Boolean by restoringState

    /** The A-B repeat on the song playing, as the service last reported it; null = none. */
    val loop: Loop? by loopState

    /**
     * The song closed by ✕ in the system's media controls, while the player
     * is empty: shown until it or something else loads (see ResumeProtocol).
     */
    val closedSong: MediaItem? by resumeState

    /** Loads the closed song's playback again ([closedSong]), then does [then]. */
    internal fun resume(then: ResumeProtocol.Then) {
        controller.sendCustomCommand(ResumeProtocol.RESUME, ResumeProtocol.args(then))
    }

    /**
     * The player's A-B button: the first press marks A where the song is,
     * the second marks B (the part between then repeats), the third ends
     * the loop. A B too close to A is ignored by the service: A stays marked.
     */
    fun pressLoopButton() {
        val song = controller.currentMediaItem?.mediaId ?: return
        val position = controller.currentPosition
        val current = loop?.takeIf { it.songKey == song }
        when {
            current == null -> setLoop(Loop(song, position, null))
            !current.isOn -> setLoop(current.copy(endMs = position))
            else -> clearLoop()
        }
    }

    /** Repeats [loop]; for a song that isn't playing, it starts when that song does (see [playSection]). */
    fun setLoop(loop: Loop) {
        controller.sendCustomCommand(LoopProtocol.SET, LoopProtocol.args(loop))
    }

    fun clearLoop() {
        controller.sendCustomCommand(LoopProtocol.CLEAR, Bundle.EMPTY)
    }

    /**
     * Repeats part of [song], from [startMs] to [endMs]: in place if it's
     * the song playing (the list stays); otherwise the song starts, as Play
     * in its options does, and the loop with it.
     */
    fun playSection(song: Song, startMs: Long, endMs: Long) {
        setLoop(Loop(song.key, startMs, endMs))
        if (controller.currentMediaItem?.mediaId != song.key) controller.playNow(listOf(song))
        else controller.play()
    }

    /**
     * Plays [songs] right after the current song; the first add starts the
     * queue (the service's rules). Returns the add's id for [undoAdd]; null
     * when nothing was loaded, as the songs then simply start playing.
     */
    fun playNext(songs: List<Song>): String? {
        val at = if (controller.mediaItemCount == 0) 0 else controller.currentMediaItemIndex + 1
        return add(songs) { controller.addMediaItems(at, it) }
    }

    /** Adds [songs] at the end of the queue; the first add starts it. Returns the id for [undoAdd], as [playNext]. */
    fun addToQueue(songs: List<Song>): String? = add(songs) { controller.addMediaItems(it) }

    private fun add(songs: List<Song>, add: (List<MediaItem>) -> Unit): String? {
        val undoable = controller.mediaItemCount > 0
        val id = UUID.randomUUID().toString()
        add(songs.map { it.toMediaItem().inAdd(id) })
        return id.takeIf { undoable }
    }

    /**
     * Takes back the add [addId] ([playNext], [addToQueue]): the queue as it
     * was before (see PlaybackService.undoAdd). A song from it that has
     * started playing stays.
     */
    fun undoAdd(addId: String) {
        controller.sendCustomCommand(QueueProtocol.UNDO_ADD, QueueProtocol.undoArgs(addId))
    }

    /** Ends the queue; the song playing plays on, and the list continues after it. */
    fun clearQueue() {
        controller.sendCustomCommand(QueueProtocol.CLEAR, Bundle.EMPTY)
    }

    /** Stops playback and empties the player (the queue too). */
    fun close() {
        controller.sendCustomCommand(QueueProtocol.CLOSE_PLAYER, Bundle.EMPTY)
    }

    fun sleepAfter(minutes: Int) {
        controller.sendCustomCommand(SleepProtocol.SET, Bundle().apply { putInt(SleepProtocol.ARG_MINUTES, minutes) })
    }

    fun sleepAtEndOfSong() {
        controller.sendCustomCommand(SleepProtocol.SET, Bundle().apply { putBoolean(SleepProtocol.ARG_END_OF_SONG, true) })
    }

    fun cancelSleep() {
        controller.sendCustomCommand(SleepProtocol.CANCEL, Bundle.EMPTY)
    }
}

/**
 * Connects to [PlaybackService] while the screen is started, and disconnects
 * when it stops. Returns null until connected. [onMessage] gets the service's
 * messages for the user (a song it couldn't play), sent as session errors.
 *
 * Disconnecting on stop matters: a connected controller keeps the service
 * bound, and a bound service is never stopped, even after playback ends.
 *
 * If the link drops while the screen is up (the service shut down, e.g.
 * after ✕ in the system's media controls), it connects again at once, so
 * the UI never keeps a dead controller that ignores every tap.
 */
@Composable
fun rememberPlaybackConnection(onMessage: (String) -> Unit): PlaybackConnection? {
    val context = LocalContext.current
    val currentOnMessage by rememberUpdatedState(onMessage)
    var connection by remember { mutableStateOf<PlaybackConnection?>(null) }
    val sleepState = remember { mutableStateOf<SleepState>(SleepState.Off) }
    val queueState = remember { mutableStateOf(false) }
    val sourceState = remember { mutableStateOf<String?>(null) }
    val restoringState = remember { mutableStateOf(false) }
    val loopState = remember { mutableStateOf<Loop?>(null) }
    val resumeState = remember { mutableStateOf<MediaItem?>(null) }
    // Bumped when the link drops by itself: restarts the effect, which connects anew.
    var attempt by remember { mutableIntStateOf(0) }

    LifecycleStartEffect(attempt) {
        // Set when we let go ourselves (screen stopped), so that isn't taken for a drop.
        var releasing = false
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                // The service publishes the sleep timer and the queue in the session's extras.
                override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                    sleepState.value = SleepProtocol.fromExtras(extras)
                    queueState.value = QueueProtocol.isActive(extras)
                    sourceState.value = SourceProtocol.from(extras)
                    restoringState.value = RestoreProtocol.isRestoring(extras)
                    loopState.value = LoopProtocol.from(extras)
                    resumeState.value = ResumeProtocol.from(extras)
                }

                @OptIn(UnstableApi::class) // SessionError
                override fun onError(controller: MediaController, sessionError: SessionError) {
                    currentOnMessage(sessionError.message)
                }

                // Also called after our own release(); only a drop reconnects.
                override fun onDisconnected(controller: MediaController) {
                    if (releasing) return
                    connection = null
                    attempt++
                }
            })
            .buildAsync()
        future.addListener(
            {
                // null also when we stopped before it connected (the future is cancelled).
                val controller = future.connectedOrNull() ?: return@addListener
                sleepState.value = SleepProtocol.fromExtras(controller.sessionExtras)
                queueState.value = QueueProtocol.isActive(controller.sessionExtras)
                sourceState.value = SourceProtocol.from(controller.sessionExtras)
                restoringState.value = RestoreProtocol.isRestoring(controller.sessionExtras)
                loopState.value = LoopProtocol.from(controller.sessionExtras)
                resumeState.value = ResumeProtocol.from(controller.sessionExtras)
                connection = PlaybackConnection(controller, sleepState, queueState, sourceState, restoringState, loopState, resumeState)
            },
            ContextCompat.getMainExecutor(context),
        )
        onStopOrDispose {
            releasing = true
            connection = null
            MediaController.releaseFuture(future)
        }
    }
    return connection
}

/**
 * The connected controller, or null if it didn't connect: the service
 * refused, or the future was cancelled. For the future's own listener, when
 * get() returns at once.
 */
internal fun ListenableFuture<MediaController>.connectedOrNull(): MediaController? =
    try {
        get()
    } catch (e: ExecutionException) {
        // Not expected from this app's own service: worth a trace when it happens.
        Log.w("PlaybackConnection", "The playback service refused the connection", e.cause)
        null
    } catch (_: CancellationException) {
        null
    }

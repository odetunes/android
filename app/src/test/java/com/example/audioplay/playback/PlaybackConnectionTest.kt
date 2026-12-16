package com.example.audioplay.playback

import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.Song
import com.example.audioplay.playback.QueueProtocol.addId
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The UI's side of the service: a real controller connected to a session
 * that records what arrives, in the order it arrives (the service's side is
 * PlaybackService's own tests).
 */
@RunWith(AndroidJUnit4::class)
class PlaybackConnectionTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val player = testExoPlayer()

    /** What reached the session: "COMMAND args" or "set <index> <keys>". */
    private val received = mutableListOf<String>()
    private val receivedArgs = mutableListOf<Bundle>()
    private val addedItems = mutableListOf<MediaItem>()

    private val custom = SleepProtocol.run { listOf(SET, CANCEL) } + QueueProtocol.commands + LoopProtocol.commands + SourceProtocol.SET +
        ResumeProtocol.RESUME

    private val session = MediaSession.Builder(context, player).setCallback(object : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo) =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(SessionCommands.Builder().addSessionCommands(custom).build())
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            received += customCommand.customAction.substringAfterLast('.')
            receivedArgs += args
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            received += "add " + mediaItems.joinToString(",") { it.mediaId }
            addedItems += mediaItems
            return Futures.immediateFuture(mediaItems)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            received += "set $startIndex " + mediaItems.joinToString(",") { it.mediaId }
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
        }
    }).build()

    private val controllerFuture = MediaController.Builder(context, session.token).buildAsync()
    private val controller: MediaController by lazy { settle(); controllerFuture.get() }

    private val sleep = mutableStateOf<SleepState>(SleepState.Off)
    private val queue = mutableStateOf(false)
    private val source = mutableStateOf<String?>(null)
    private val restoring = mutableStateOf(false)
    private val loop = mutableStateOf<Loop?>(null)
    private val closed = mutableStateOf<MediaItem?>(null)
    private val connection by lazy { PlaybackConnection(controller, sleep, queue, source, restoring, loop, closed) }

    @After fun release() {
        MediaController.releaseFuture(controllerFuture)
        session.release()
        player.release()
    }

    private fun settle() = repeat(3) { player.settle() }

    /** Does [block] with the connection and returns what reached the session. */
    private fun sent(block: PlaybackConnection.() -> Unit): List<String> {
        connection // connected before anything is recorded
        settle()
        received.clear()
        receivedArgs.clear()
        connection.block()
        settle()
        return received.toList()
    }

    private fun song(key: String) = Song(
        key = key, mediaStoreId = key.hashCode().toLong() and 0xffff, title = "Title $key", artist = null, album = null,
        albumId = 0, durationMs = 200_000, dateAddedSec = 0, folder = "Music/", year = null, track = null, bitrate = null,
    )

    private fun loadSongs(vararg keys: String, at: Int = 0) {
        controller.setMediaItems(keys.map { song(it).toMediaItem() }, at, 0)
        controller.prepare()
        settle()
    }

    // State

    @Test fun `the connection shows the service's last reported state`() {
        sleep.value = SleepState.EndOfSong
        queue.value = true
        source.value = "album:1"
        restoring.value = true
        loop.value = Loop("a", 1, 2)
        closed.value = MediaItem.Builder().setMediaId("b").build()
        assertEquals(SleepState.EndOfSong, connection.sleep)
        assertTrue(connection.queueActive)
        assertEquals("album:1", connection.source)
        assertTrue(connection.restoring)
        assertEquals(Loop("a", 1, 2), connection.loop)
        assertEquals("b", connection.closedSong?.mediaId)
    }

    // A-B repeat

    @Test fun `the A-B button with nothing loaded does nothing`() {
        assertEquals(emptyList<String>(), sent { pressLoopButton() })
    }

    @Test fun `the A-B button marks A, then B, then ends the loop`() {
        loadSongs("a")
        controller.seekTo(10_000)
        assertEquals(listOf("LOOP_SET"), sent { pressLoopButton() })
        assertEquals(Loop("a", 10_000, null), LoopProtocol.fromArgs(receivedArgs.single()))

        loop.value = Loop("a", 10_000, null)
        controller.seekTo(25_000)
        sent { pressLoopButton() }
        assertEquals(Loop("a", 10_000, 25_000), LoopProtocol.fromArgs(receivedArgs.single()))

        loop.value = Loop("a", 10_000, 25_000)
        assertEquals(listOf("LOOP_CLEAR"), sent { pressLoopButton() })
    }

    @Test fun `a loop left from another song doesn't count, A is marked on this one`() {
        loadSongs("a")
        controller.seekTo(4_000)
        loop.value = Loop("other", 1_000, 2_000)
        sent { pressLoopButton() }
        assertEquals(Loop("a", 4_000, null), LoopProtocol.fromArgs(receivedArgs.single()))
    }

    @Test fun `a section of the song playing repeats in place`() {
        loadSongs("a", "b")
        assertEquals(listOf("LOOP_SET"), sent { playSection(song("a"), 5_000, 9_000) })
        assertEquals(Loop("a", 5_000, 9_000), LoopProtocol.fromArgs(receivedArgs.single()))
        assertTrue(player.playWhenReady)
        assertEquals(2, player.mediaItemCount) // the list stays
    }

    @Test fun `a section of another song starts that song, the loop set first`() {
        loadSongs("a", "b")
        assertEquals(listOf("LOOP_SET", "SOURCE_SET", "set 0 c"), sent { playSection(song("c"), 5_000, 9_000) })
        assertEquals(Loop("c", 5_000, 9_000), LoopProtocol.fromArgs(receivedArgs.first()))
        assertTrue(player.playWhenReady)
    }

    // Play next, Add to queue

    @Test fun `play next on an empty player starts the songs, with nothing to undo`() {
        var id: String? = "unset"
        assertEquals(listOf("add a,b"), sent { id = playNext(listOf(song("a"), song("b"))) })
        assertNull(id)
        assertEquals(listOf("a", "b"), (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId })
    }

    @Test fun `play next goes right after the current song, marked with its add`() {
        loadSongs("a", "b", "c", at = 1)
        var id: String? = null
        sent { id = playNext(listOf(song("x"), song("y"))) }
        assertNotNull(id)
        assertEquals(listOf("a", "b", "x", "y", "c"), (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId })
        assertEquals(listOf(id, id), addedItems.map { it.addId })
    }

    @Test fun `add to queue goes at the end, marked with its add`() {
        loadSongs("a", "b", at = 0)
        var id: String? = null
        sent { id = addToQueue(listOf(song("x"))) }
        assertNotNull(id)
        assertEquals(listOf("a", "b", "x"), (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId })
        assertEquals(id, addedItems.single().addId)
    }

    @Test fun `add to queue on an empty player has nothing to undo`() {
        var id: String? = "unset"
        sent { id = addToQueue(listOf(song("x"))) }
        assertNull(id)
        assertNotNull(addedItems.single().addId) // still marked
    }

    @Test fun `each add gets its own id`() {
        loadSongs("a")
        var first: String? = null
        var second: String? = null
        sent {
            first = addToQueue(listOf(song("x")))
            second = playNext(listOf(song("y")))
        }
        assertNotEquals(first, second)
        assertEquals(listOf(first, second), addedItems.map { it.addId })
    }

    @Test fun `undo sends the add's id`() {
        assertEquals(listOf("QUEUE_UNDO_ADD"), sent { undoAdd("add-7") })
        assertEquals("add-7", QueueProtocol.addId(receivedArgs.single()))
    }

    @Test fun `clear and close send their commands`() {
        assertEquals(listOf("QUEUE_CLEAR"), sent { clearQueue() })
        assertEquals(listOf("CLOSE_PLAYER"), sent { close() })
    }

    @Test fun `resume sends what to do once loaded`() {
        for (then in ResumeProtocol.Then.entries) {
            assertEquals(listOf("RESUME"), sent { resume(then) })
            assertEquals(then, ResumeProtocol.then(receivedArgs.last()))
        }
    }

    // Sleep

    @Test fun `sleep after minutes sends the minutes`() {
        assertEquals(listOf("SLEEP_SET"), sent { sleepAfter(45) })
        assertEquals(45, receivedArgs.single().getInt(SleepProtocol.ARG_MINUTES))
        assertFalse(receivedArgs.single().getBoolean(SleepProtocol.ARG_END_OF_SONG))
    }

    @Test fun `sleep at the end of the song says so`() {
        assertEquals(listOf("SLEEP_SET"), sent { sleepAtEndOfSong() })
        assertTrue(receivedArgs.single().getBoolean(SleepProtocol.ARG_END_OF_SONG))
        assertFalse(receivedArgs.single().containsKey(SleepProtocol.ARG_MINUTES))
    }

    @Test fun `cancelling sleep sends cancel`() {
        assertEquals(listOf("SLEEP_CANCEL"), sent { cancelSleep() })
    }

    // Starting a list (QueueActions)

    @Test fun `play now sends where the list is from, then the list, and plays`() {
        assertEquals(listOf("SOURCE_SET", "set 2 a,b,c"), sent { controller.playNow(listOf(song("a"), song("b"), song("c")), 2, "album:9") })
        assertEquals("album:9", receivedArgs.first().getString(SourceProtocol.ARG_SOURCE))
        assertEquals(2, player.currentMediaItemIndex)
        assertTrue(player.playWhenReady)
    }

    @Test fun `play now without a source says it's from nowhere, from the first song`() {
        assertEquals(listOf("SOURCE_SET", "set 0 a"), sent { controller.playNow(listOf(song("a"))) })
        assertTrue(receivedArgs.first().containsKey(SourceProtocol.ARG_SOURCE))
        assertNull(receivedArgs.first().getString(SourceProtocol.ARG_SOURCE))
    }

    @Test fun `play all plays in order from the first, shuffle off`() {
        player.shuffleModeEnabled = true
        assertEquals(listOf("SOURCE_SET", "set 0 a,b,c"), sent { controller.playAll(listOf(song("a"), song("b"), song("c")), shuffle = false, "playlist:1") })
        assertFalse(player.shuffleModeEnabled)
        assertEquals("playlist:1", receivedArgs.first().getString(SourceProtocol.ARG_SOURCE))
    }

    @Test fun `shuffle turns shuffle on and starts from a random song`() {
        val songs = (1..10).map { song("s$it") }
        val starts = (1..20).map {
            val got = sent { controller.playAll(songs, shuffle = true) }
            assertTrue(player.shuffleModeEnabled)
            got.last().split(' ')[1].toInt()
        }
        assertTrue(starts.all { it in 0..9 })
        assertTrue(starts.distinct().size > 1)
    }

    @Test fun `play all with no songs does nothing`() {
        assertEquals(emptyList<String>(), sent { controller.playAll(emptyList(), shuffle = true) })
        assertFalse(player.shuffleModeEnabled)
    }

    // connectedOrNull

    @Test fun `a connected controller is handed over`() {
        val future = SettableFuture.create<MediaController>().apply { set(controller) }
        assertSame(controller, future.connectedOrNull())
    }

    @Test fun `a refused or cancelled connection is no controller`() {
        assertNull(SettableFuture.create<MediaController>().apply { setException(SecurityException("refused")) }.connectedOrNull())
        assertNull(SettableFuture.create<MediaController>().apply { cancel(false) }.connectedOrNull())
    }
}

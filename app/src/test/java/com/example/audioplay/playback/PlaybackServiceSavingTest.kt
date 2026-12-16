package com.example.audioplay.playback

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.db.PlaybackStateEntity
import com.example.audioplay.ui.navigation.PlaySource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * PlaybackService remembering what was playing: saving as it changes,
 * loading it again on start, the system's ✕ (keeps it) against the app's ✕
 * (forgets it), and Play with nothing loaded.
 */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO])
class PlaybackServiceSavingTest {

    private val h = ServiceHarness()

    @Before fun setUp() = h.resetSettings()

    @After fun tearDown() = h.tearDown()

    private fun h(block: ServiceHarness.() -> Unit) = h.block()

    private fun ServiceHarness.settle() = idle(300)

    /** The service stops and starts again (as after the app was closed and opened); the new controller. */
    private fun ServiceHarness.restart(): MediaController {
        stopService()
        return start()
    }

    private val ServiceHarness.savedKeys get() = saved()?.songs?.map { it.key }

    // Saving.

    @Test fun `the playlist and song are saved a moment after the list loads`() = h {
        val list = songs("a", "b", "c")
        val c = start()
        c.play(list, 1)
        untilSaved("list") { it?.songs?.map { s -> s.key } == listOf("a", "b", "c") && it.index == 1 }
        assertEquals("src", saved()!!.source)
        assertNull(saved()!!.list)
    }

    @Test fun `a queue is saved with the list behind it`() = h {
        val list = songs("a", "b", "c")
        val c = start()
        c.play(list, 1)
        c.ui().addToQueue(songs("x"))
        untilSaved("queue") { it?.songs?.map { s -> s.key } == listOf("b", "x") }
        val saved = saved()!!
        assertEquals(listOf("a", "b", "c"), saved.list!!.songs.map { it.key })
        assertEquals(1, saved.list!!.anchor)
    }

    @Test fun `pausing saves the position where it paused`() = h {
        val list = songs("a")
        val c = start()
        c.play(list)
        idle(3_000)
        c.pause()
        until("paused") { !sessionPlayer.playWhenReady }
        val at = sessionPlayer.currentPosition
        untilSaved("position near $at") { it != null && kotlin.math.abs(it.positionMs - at) < 250 }
        assertTrue("at $at", at > 2_000)
    }

    @Test fun `while playing, the position is saved every 15 seconds`() = h {
        val list = songs("a", seconds = 120)
        val c = start()
        c.play(list)
        idle(10_000)
        // Only as the list was saved, a second in.
        assertTrue("not yet: ${saved()?.positionMs}", saved()!!.positionMs <= 1_100)
        idle(7_000)
        val saved = saved()!!.positionMs
        assertTrue("saved $saved", saved in 12_000..17_000)
    }

    @Test fun `shuffle, repeat and speed are saved as they change`() = h {
        val list = songs("a", "b")
        val c = start()
        c.play(list)
        c.shuffleModeEnabled = true
        c.repeatMode = Player.REPEAT_MODE_ALL
        c.setPlaybackSpeed(1.5f)
        until("saved modes") {
            val state = kotlinx.coroutines.runBlocking { app.database.queue().loadState() }
            state != null && state.shuffle && state.repeatMode == Player.REPEAT_MODE_ALL && state.speed == 1.5f
        }
    }

    @Test fun `a song heard for half its length counts as played`() = h {
        val list = songs("a", seconds = 20)
        val c = start()
        c.play(list)
        idle(4_000)
        assertEquals(0, plays("a"))
        idle(16_000) // past half, and a position tick
        until("counted") { plays("a") == 1 }
    }

    // Loading it again.

    @Test fun `a new start loads the saved list paused at the saved song and position`() = h {
        val list = songs("a", "b", "c")
        var c = start()
        c.play(list, 1, source = "album:1")
        idle(3_000)
        c.pause()
        until("paused") { !sessionPlayer.playWhenReady }
        val at = sessionPlayer.currentPosition
        untilSaved("position near $at") { it != null && kotlin.math.abs(it.positionMs - at) < 250 && it.index == 1 }
        stopService() // saves once more as it stops
        val saved = saved()!!.positionMs
        c = start()
        until("loaded") { c.playbackState == Player.STATE_READY }
        assertEquals(listOf("a", "b", "c"), c.keys)
        assertEquals("b", c.currentKey)
        assertEquals(saved, sessionPlayer.currentPosition)
        assertFalse(c.playWhenReady)
        assertEquals("album:1", c.source)
        assertFalse(c.queueActive)
    }

    @Test fun `a new start keeps shuffle, repeat and speed`() = h {
        val list = songs("a", "b", "c")
        var c = start()
        c.play(list)
        c.shuffleModeEnabled = true
        c.repeatMode = Player.REPEAT_MODE_ONE
        c.playbackParameters = PlaybackParameters(1.25f, 0.9f)
        settle()
        c.pause()
        settle()
        c = restart()
        assertTrue(c.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ONE, c.repeatMode)
        assertEquals(PlaybackParameters(1.25f, 0.9f), c.playbackParameters)
    }

    @Test fun `a new start brings back the queue, and the list after it`() = h {
        val list = songs("a", "b", "c")
        var c = start()
        c.play(list, 1)
        c.ui().addToQueue(songs("x"))
        untilSaved("queue") { it?.songs?.map { s -> s.key } == listOf("b", "x") }
        c = restart()
        assertEquals(listOf("b", "x"), c.keys)
        assertTrue(c.queueActive)
        c.seekToNext()
        until("x") { c.currentKey == "x" }
        settle()
        c.seekToNext()
        until("back to the list") { c.keys == listOf("a", "b", "c") }
        assertEquals("c", c.currentKey)
    }

    @Test fun `a new start with the saved song gone resumes at the next one from its start`() = h {
        val list = songs("a", "b", "c")
        var c = start()
        c.play(list, 1)
        idle(4_000)
        c.pause()
        untilSaved("position") { it!!.positionMs > 1_000 }
        stopService()
        remove("b")
        c = start()
        until("loaded") { c.keys == listOf("a", "c") }
        assertEquals("c", c.currentKey)
        assertEquals(0, c.currentPosition)
    }

    @Test fun `a new start with every saved song gone leaves the player empty`() = h {
        val list = songs("a", "b")
        var c = start()
        c.play(list)
        untilSaved("list") { it != null }
        stopService()
        remove("a")
        remove("b")
        c = start()
        idle(500)
        assertEquals(0, c.mediaItemCount)
    }

    @Test fun `a new start brings back the A-B loop of the saved song`() = h {
        val list = songs("a", "b")
        var c = start()
        c.play(list, 1)
        c.ui().setLoop(Loop("b", 1_000, 5_000))
        until("loop") { LoopProtocol.from(c.sessionExtras) == Loop("b", 1_000, 5_000) }
        c.pause()
        settle()
        untilSaved("loop") { it?.loop == Loop("b", 1_000, 5_000) }
        c = restart()
        until("loop back") { LoopProtocol.from(c.sessionExtras) == Loop("b", 1_000, 5_000) }
    }

    @Test fun `a queue cleared just before the service stops stays cleared`() = h {
        val list = songs("a", "b", "c")
        var c = start()
        c.play(list, 1)
        c.ui().addToQueue(songs("x"))
        untilSaved("queue") { it?.songs?.map { s -> s.key } == listOf("b", "x") }
        c.ui().clearQueue()
        idle(100) // well inside the delay before a queue change is saved
        c = restart()
        assertEquals(listOf("a", "b", "c"), c.keys)
        assertFalse(c.queueActive)
    }

    // The two ✕.

    @Test fun `the system's close empties the player, ends the service and keeps everything for next time`() = h {
        val list = songs("a", "b", "c")
        var c = start()
        c.play(list, 1, source = "album:2")
        c.ui().addToQueue(songs("x"))
        c.shuffleModeEnabled = true
        c.repeatMode = Player.REPEAT_MODE_ALL
        idle(4_000)
        val at = sessionPlayer.currentPosition
        val service = service!!.get()
        c.send(MediaButtons.CLOSE)
        until("emptied") { c.mediaItemCount == 0 }
        assertTrue("the service ends", shadowOf(service).isStoppedBySelf)
        untilSaved("kept") { it?.songs?.map { s -> s.key } == listOf("b", "x") }
        assertTrue("saved ${saved()!!.positionMs}, was at $at", kotlin.math.abs(saved()!!.positionMs - at) < 1_000)

        c = restart()
        assertEquals(listOf("b", "x"), c.keys)
        assertEquals("b", c.currentKey)
        assertEquals(saved()!!.positionMs, sessionPlayer.currentPosition)
        assertFalse("restored paused", c.playWhenReady)
        assertTrue(c.queueActive)
        assertTrue(c.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, c.repeatMode)
        assertEquals("album:2", c.source)
    }

    @Test fun `the app's close leaves nothing to load next time`() = h {
        val list = songs("a", "b")
        var c = start()
        c.play(list, 1)
        untilSaved("list") { it != null }
        c.ui().close()
        untilSaved("nothing") { it == null }
        c = restart()
        idle(300)
        assertEquals(0, c.mediaItemCount)
        assertNull(c.source)
    }

    @Test fun `the app's close keeps the speed for next time`() = h {
        val list = songs("a")
        var c = start()
        c.play(list)
        c.setPlaybackSpeed(0.75f)
        settle()
        c.ui().close()
        settle()
        c = restart()
        assertEquals(0.75f, c.playbackParameters.speed)
    }

    // Presses that arrive as the service starts (the widget, the lock screen, with the app closed).

    @Test fun `the widget's next with the app closed moves on in the saved list`() = h {
        val list = songs("a", "b", "c")
        val c = start()
        c.play(list)
        c.pause()
        untilSaved("list") { it?.index == 0 }
        stopService()
        startService()
        val job = CoroutineScope(Dispatchers.Main).launch { sendCommand(app, WidgetProtocol.NEXT) }
        until("sent") { job.isCompleted }
        val again = connect()
        until("next") { again.currentKey == "b" }
        assertEquals(listOf("a", "b", "c"), again.keys)
    }

    @Test fun `the widget's previous with the app closed goes back in the saved list`() = h {
        val list = songs("a", "b", "c")
        val c = start()
        c.load(list, 2)
        untilSaved("list") { it?.index == 2 }
        stopService()
        startService()
        val job = CoroutineScope(Dispatchers.Main).launch { sendCommand(app, WidgetProtocol.PREVIOUS) }
        until("sent") { job.isCompleted }
        val again = connect()
        until("previous") { again.currentKey == "b" }
    }

    @Test fun `the system's shuffle pressed as the service starts isn't undone by the loading`() = h {
        val list = songs("a", "b", "c")
        val c = start()
        c.load(list)
        untilSaved("list") { it != null && !it.shuffle }
        stopService()
        startService()
        val job = CoroutineScope(Dispatchers.Main).launch { sendCommand(app, MediaButtons.SHUFFLE_ON) }
        until("sent") { job.isCompleted }
        val again = connect()
        until("loaded") { again.mediaItemCount == 3 }
        assertTrue(again.shuffleModeEnabled)
    }

    // Play with nothing loaded (a headset button, the system's resume card).

    @Test fun `play with nothing loaded and nothing saved plays the library from the top`() = h {
        songs("b", "a", "c")
        val c = start()
        c.play()
        until("playing") { c.isPlaying }
        assertEquals(listOf("a", "b", "c"), c.keys)
        assertEquals("a", c.currentKey)
        assertEquals(PlaySource.encode(PlaySource.Library), c.source)
    }

    @Test fun `play with nothing loaded and an empty library plays nothing`() = h {
        val c = start()
        c.play()
        idle(1_000)
        assertEquals(0, c.mediaItemCount)
        assertFalse(c.isPlaying)
    }

    @Test fun `play with nothing loaded plays what was saved`() = h {
        songs("a", "b", "c")
        val c = start()
        // Saved after this service loaded (nothing then): as the playback a previous run left.
        app.playbackStore.saveQueue(listOf("c", "a"), emptyList(), PlaybackStateEntity(currentIndex = 1, positionMs = 1_500, shuffle = false, repeatMode = Player.REPEAT_MODE_ALL))
        untilSaved("written") { it != null }
        c.play()
        until("playing") { c.isPlaying }
        assertEquals(listOf("c", "a"), c.keys)
        assertEquals("a", c.currentKey)
        assertTrue(c.currentPosition >= 1_500)
        assertEquals(Player.REPEAT_MODE_ALL, c.repeatMode)
    }

    private fun ServiceHarness.plays(key: String): Int =
        app.database.openHelper.readableDatabase.query("SELECT plays FROM song_plays WHERE songKey = ?", arrayOf(key)).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
}

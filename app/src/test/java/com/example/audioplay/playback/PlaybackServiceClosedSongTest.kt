package com.example.audioplay.playback

import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The system's ✕ with the app still connected (on screen): the player
 * empties, but the closed song stays in the session's extras for the app to
 * show, until it's loaded again (ResumeProtocol.RESUME, then the press),
 * something else plays, or the app's own ✕ forgets it.
 */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO])
class PlaybackServiceClosedSongTest {

    private val h = ServiceHarness()

    @Before fun setUp() = h.resetSettings()

    @After fun tearDown() = h.tearDown()

    private fun h(block: ServiceHarness.() -> Unit) = h.block()

    private val MediaController.closed get() = ResumeProtocol.from(sessionExtras)

    private fun ServiceHarness.resume(c: MediaController, then: ResumeProtocol.Then) = c.send(ResumeProtocol.RESUME, ResumeProtocol.args(then))

    /** a b c d, playing b with a queue (b, x), shuffle off, repeat all; then the system's ✕. Returns where b was. */
    private fun ServiceHarness.closedAt(c: MediaController): Long {
        val list = songs("a", "b", "c")
        c.play(list, 1, source = "album:2")
        c.ui().addToQueue(songs("x"))
        c.repeatMode = Player.REPEAT_MODE_ALL
        idle(4_000)
        val at = sessionPlayer.currentPosition
        c.send(MediaButtons.CLOSE)
        until("emptied, b kept") { c.mediaItemCount == 0 && c.closed?.mediaId == "b" }
        untilSaved("kept") { it?.songs?.map { s -> s.key } == listOf("b", "x") }
        return at
    }

    @Test fun `the system's close keeps the closed song for the app, with what it shows`() = h {
        val c = start()
        closedAt(c)
        val song = c.closed!!
        assertEquals("b", song.mediaId)
        assertEquals("Song b", song.mediaMetadata.title.toString())
        assertTrue("its file, for the cover", song.requestMetadata.mediaUri != null)
        assertEquals(0, c.mediaItemCount)
        assertFalse(c.isPlaying)
    }

    @Test fun `nothing is closed before the system's close`() = h {
        val c = start()
        c.play(songs("a"))
        assertNull(c.closed)
    }

    @Test fun `play loads it all again where it was, and plays`() = h {
        val c = start()
        val at = closedAt(c)
        resume(c, ResumeProtocol.Then.PLAY)
        until("playing b") { c.isPlaying && c.currentKey == "b" }
        assertEquals(listOf("b", "x"), c.keys)
        assertTrue(c.queueActive)
        assertEquals(Player.REPEAT_MODE_ALL, c.repeatMode)
        assertEquals("album:2", c.source)
        assertTrue("from ${sessionPlayer.currentPosition}, was at $at", kotlin.math.abs(sessionPlayer.currentPosition - at) < 1_500)
        until("no longer closed") { c.closed == null }
    }

    @Test fun `opening loads it paused`() = h {
        val c = start()
        closedAt(c)
        resume(c, ResumeProtocol.Then.NOTHING)
        until("b loaded") { c.currentKey == "b" }
        idle(300)
        assertFalse(c.playWhenReady)
        until("no longer closed") { c.closed == null }
    }

    @Test fun `next loads it and goes to the next song`() = h {
        val c = start()
        closedAt(c)
        resume(c, ResumeProtocol.Then.NEXT)
        until("x") { c.currentKey == "x" }
        assertEquals(listOf("b", "x"), c.keys)
        assertNull(c.closed)
    }

    @Test fun `previous loads it and starts the song again`() = h {
        val c = start()
        closedAt(c)
        resume(c, ResumeProtocol.Then.PREVIOUS)
        until("b from its start") { c.currentKey == "b" && sessionPlayer.currentPosition < 1_000 }
        assertNull(c.closed)
    }

    @Test fun `a second press while it loads doesn't load it twice`() = h {
        val c = start()
        closedAt(c)
        val first = c.sendCustomCommand(ResumeProtocol.RESUME, ResumeProtocol.args(ResumeProtocol.Then.NOTHING))
        resume(c, ResumeProtocol.Then.PLAY)
        await(first)
        until("playing b") { c.isPlaying && c.currentKey == "b" }
        assertEquals(listOf("b", "x"), c.keys)
    }

    @Test fun `playing something else replaces it`() = h {
        val c = start()
        closedAt(c)
        c.play(songs("y", "z"))
        until("no longer closed") { c.closed == null }
        assertEquals(listOf("y", "z"), c.keys)
    }

    @Test fun `the app's close forgets it, and the saved playback with it`() = h {
        var c = start()
        closedAt(c)
        c.ui().close()
        until("forgotten") { c.closed == null }
        untilSaved("nothing") { it == null }
        stopService()
        c = start()
        idle(300)
        assertEquals(0, c.mediaItemCount)
    }

    @Test fun `with its songs gone meanwhile, loading it ends with nothing closed`() = h {
        val c = start()
        closedAt(c)
        remove("b")
        remove("x")
        idle(300)
        resume(c, ResumeProtocol.Then.PLAY)
        until("forgotten") { c.closed == null }
        assertEquals(0, c.mediaItemCount)
        assertFalse(c.isPlaying)
    }

    @Test fun `after the service ends and starts again, it loads as at start-up, nothing closed`() = h {
        var c = start()
        closedAt(c)
        stopService()
        c = start()
        assertEquals("b", c.currentKey)
        assertNull(c.closed)
    }
}

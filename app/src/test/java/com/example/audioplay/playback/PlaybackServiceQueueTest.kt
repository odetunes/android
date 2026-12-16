package com.example.audioplay.playback

import androidx.media3.common.C
import androidx.media3.common.Player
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

/** PlaybackService's lists and queue (see QueueScope), driven through a real controller as the app does. */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO])
class PlaybackServiceQueueTest {

    private val h = ServiceHarness()

    @Before fun setUp() = h.resetSettings()

    @After fun tearDown() = h.tearDown()

    private fun h(block: ServiceHarness.() -> Unit) = h.block()

    /** List a, b, c, d playing b; the controller. */
    private fun playingB() = h.run {
        val list = songs("a", "b", "c", "d")
        val c = start()
        c.play(list, 1)
        c
    }

    private fun ServiceHarness.untilKeys(c: androidx.media3.session.MediaController, vararg keys: String) =
        until("playlist ${keys.toList()}", seen = { "${c.keys} at ${c.currentKey}" }) { c.keys == keys.toList() }.also { settle() }

    /**
     * Lets the service act on what the controller sent: the controller shows
     * a change at once, and a custom command sent next could overtake it.
     */
    private fun ServiceHarness.settle() = idle(300)

    private fun ServiceHarness.next(c: androidx.media3.session.MediaController, key: String) {
        c.seekToNext()
        until("next to $key") { c.currentKey == key }
        settle()
    }

    // Loading a list.

    @Test fun `a list plays from the song picked, with its source published`() = h {
        val list = songs("a", "b", "c")
        val c = start()
        c.play(list, 1, source = "album:7")
        assertEquals(listOf("a", "b", "c"), c.keys)
        assertEquals("b", c.currentKey)
        assertEquals("album:7", c.source)
        assertFalse(c.queueActive)
    }

    @Test fun `a list loaded without a source has none, even after one with a source`() = h {
        val list = songs("a", "b")
        val c = start()
        c.play(list, 0, source = "album:7")
        c.setMediaItems(list.map { it.toMediaItem() }, 1, 0)
        c.play()
        until("b") { c.currentKey == "b" && c.source == null }
    }

    // Play next and Add to queue.

    @Test fun `play next starts the queue - the song playing then the added song`() = h {
        val c = playingB()
        songs("x")
        c.ui().playNext(songs("x"))
        untilKeys(c, "b", "x")
        until("queue active") { c.queueActive }
        assertEquals("b", c.currentKey)
        assertTrue("the song plays on undisturbed", c.isPlaying)
        assertEquals("the source stays with the list", "src", c.source)
    }

    @Test fun `add to queue goes to the end, play next right after the current song`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x"))
        untilKeys(c, "b", "x")
        c.ui().addToQueue(songs("y"))
        untilKeys(c, "b", "x", "y")
        c.ui().playNext(songs("z"))
        untilKeys(c, "b", "z", "x", "y")
    }

    @Test fun `several songs added at once keep their order`() = h {
        val c = playingB()
        c.ui().playNext(songs("x", "y", "z"))
        untilKeys(c, "b", "x", "y", "z")
    }

    @Test fun `adding with nothing loaded plays the songs as a queue with no list behind it`() = h {
        songs("x", "y")
        val c = start()
        c.ui().playNext(songs("x", "y"))
        until("playing x") { c.isPlaying && c.currentKey == "x" }
        assertEquals(listOf("x", "y"), c.keys)
        assertTrue(c.queueActive)
    }

    @Test fun `adding with nothing loaded returns no undo`() = h {
        val c = start()
        assertNull(c.ui().addToQueue(songs("x")))
    }

    // Leaving the queue.

    @Test fun `next on the queue's last song goes back to the list after the song that was playing`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x"))
        untilKeys(c, "b", "x")
        next(c, "x")
        assertTrue("next is offered on the queue's last song", c.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        c.seekToNext()
        untilKeys(c, "a", "b", "c", "d")
        assertEquals("c", c.currentKey)
        assertFalse(c.queueActive)
        until("playing c") { c.isPlaying }
    }

    @Test fun `next on the queue's last song while paused goes back to the list paused`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x"))
        untilKeys(c, "b", "x")
        next(c, "x")
        c.pause()
        c.seekToNext()
        untilKeys(c, "a", "b", "c", "d")
        assertEquals("c", c.currentKey)
        idle(500)
        assertFalse(c.playWhenReady)
    }

    @Test fun `the queue played out continues the list after the song that was playing`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x", seconds = 2))
        untilKeys(c, "b", "x")
        next(c, "x")
        until("back to the list", timeoutMs = 60_000) { c.keys == listOf("a", "b", "c", "d") }
        assertEquals("c", c.currentKey)
        assertFalse(c.queueActive)
        until("playing c") { c.isPlaying }
    }

    @Test fun `a queue started on the list's last song ends with the list stopped at its last song`() = h {
        val list = songs("a", "b")
        val c = start()
        c.play(list, 1)
        c.ui().addToQueue(songs("x", seconds = 2))
        untilKeys(c, "b", "x")
        assertFalse("nothing follows the queue: next isn't offered on its last song", run {
            next(c, "x"); c.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT)
        })
        until("back to the list", timeoutMs = 60_000) { c.keys == listOf("a", "b") }
        assertEquals("b", c.currentKey)
        assertFalse(c.playWhenReady)
        assertFalse(c.queueActive)
    }

    @Test fun `removing every song from the queue brings the list back`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x"))
        untilKeys(c, "b", "x")
        c.removeMediaItems(0, 2)
        untilKeys(c, "a", "b", "c", "d")
        assertEquals("c", c.currentKey)
        assertFalse(c.queueActive)
    }

    @Test fun `loading another list throws the queue away`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x"))
        until("queue") { c.queueActive }
        val other = songs("p", "q")
        c.play(other, 0, source = "playlist:3")
        assertEquals(listOf("p", "q"), c.keys)
        assertFalse(c.queueActive)
        assertEquals("playlist:3", c.source)
    }

    // Clear.

    @Test fun `clear on the song that was playing puts it back in its place in the list`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x", "y"))
        untilKeys(c, "b", "x", "y")
        c.ui().clearQueue()
        untilKeys(c, "a", "b", "c", "d")
        assertEquals("b", c.currentKey)
        assertTrue(c.isPlaying)
        assertFalse(c.queueActive)
    }

    @Test fun `clear on a queued song keeps it after the song the queue started on, until playback moves off it`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x", "y"))
        untilKeys(c, "b", "x", "y")
        next(c, "x")
        c.ui().clearQueue()
        untilKeys(c, "a", "b", "x", "c", "d")
        assertEquals("x", c.currentKey)
        c.seekToNext()
        untilKeys(c, "a", "b", "c", "d")
        assertEquals("c", c.currentKey)
    }

    @Test fun `going back from a cleared queue's song also lets it leave the list`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x"))
        untilKeys(c, "b", "x")
        next(c, "x")
        c.ui().clearQueue()
        untilKeys(c, "a", "b", "x", "c", "d")
        c.seekToPreviousMediaItem()
        untilKeys(c, "a", "b", "c", "d")
        assertEquals("b", c.currentKey)
    }

    @Test fun `clear with no queue changes nothing`() = h {
        val c = playingB()
        c.ui().clearQueue()
        idle(300)
        assertEquals(listOf("a", "b", "c", "d"), c.keys)
        assertEquals("b", c.currentKey)
    }

    // Undo.

    @Test fun `undo of the add that started the queue brings the list back as it was`() = h {
        val c = playingB()
        val id = c.ui().playNext(songs("x", "y"))!!
        untilKeys(c, "b", "x", "y")
        c.ui().undoAdd(id)
        untilKeys(c, "a", "b", "c", "d")
        assertEquals("b", c.currentKey)
        assertTrue(c.isPlaying)
        assertFalse(c.queueActive)
    }

    @Test fun `undo of a later add takes only its songs out`() = h {
        val c = playingB()
        c.ui().playNext(songs("x"))
        untilKeys(c, "b", "x")
        val second = c.ui().addToQueue(songs("y", "z"))!!
        untilKeys(c, "b", "x", "y", "z")
        c.ui().undoAdd(second)
        untilKeys(c, "b", "x")
        assertTrue(c.queueActive)
    }

    @Test fun `undo of the first add after more were added takes only its songs out`() = h {
        val c = playingB()
        val first = c.ui().playNext(songs("x"))!!
        untilKeys(c, "b", "x")
        c.ui().addToQueue(songs("y"))
        untilKeys(c, "b", "x", "y")
        c.ui().undoAdd(first)
        untilKeys(c, "b", "y")
        assertTrue(c.queueActive)
    }

    @Test fun `undo does nothing once one of the add's songs is playing`() = h {
        val c = playingB()
        val id = c.ui().playNext(songs("x", "y"))!!
        untilKeys(c, "b", "x", "y")
        next(c, "x")
        c.ui().undoAdd(id)
        idle(300)
        assertEquals(listOf("b", "x", "y"), c.keys)
        assertEquals("x", c.currentKey)
    }

    @Test fun `undo of an unknown add changes nothing`() = h {
        val c = playingB()
        c.ui().playNext(songs("x"))
        untilKeys(c, "b", "x")
        c.ui().undoAdd("nope")
        idle(300)
        assertEquals(listOf("b", "x"), c.keys)
    }

    @Test fun `undo of the queue's first add brings back the list's own shuffle order`() = h {
        val list = songs("a", "b", "c", "d", "e", "f", "g", "h")
        val c = start()
        c.shuffleModeEnabled = true
        c.play(list, 0)
        val order = playOrder(c)
        val id = c.ui().playNext(songs("x"))!!
        untilKeys(c, "a", "x")
        c.ui().undoAdd(id)
        until("list back") { c.mediaItemCount == 8 }
        assertEquals(order, playOrder(c))
    }

    // Songs whose file is gone.

    @Test fun `a song whose file is gone leaves the playlist`() = h {
        val c = playingB()
        remove("c")
        untilKeys(c, "a", "b", "d")
        assertEquals("b", c.currentKey)
    }

    @Test fun `songs gone from the list behind the queue are gone when the queue ends`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x"))
        untilKeys(c, "b", "x")
        remove("c")
        idle(300)
        next(c, "x")
        c.seekToNext()
        untilKeys(c, "a", "b", "d")
        assertEquals("d", c.currentKey)
    }

    @Test fun `next on the queue's last song stops being offered when the rest of the list is gone`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x"))
        untilKeys(c, "b", "x")
        next(c, "x")
        assertTrue(c.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        remove("c")
        remove("d")
        until("next not offered") { !c.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT) }
    }

    @Test fun `a gone song removed before a cleared queue's song keeps that song's mark`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x"))
        untilKeys(c, "b", "x")
        next(c, "x")
        c.ui().clearQueue()
        untilKeys(c, "a", "b", "x", "c", "d")
        remove("a")
        untilKeys(c, "b", "x", "c", "d")
        c.seekToNext()
        untilKeys(c, "b", "c", "d")
        assertEquals("c", c.currentKey)
    }

    // Close (the app's ✕).

    @Test fun `the app's close empties the player and forgets the queue and source`() = h {
        val c = playingB()
        c.ui().addToQueue(songs("x"))
        until("queue") { c.queueActive }
        c.ui().close()
        until("empty") { c.mediaItemCount == 0 }
        assertFalse(c.queueActive)
        assertNull(c.source)
        assertEquals(Player.STATE_IDLE, c.playbackState)
        untilSaved("nothing to resume") { it == null }
    }

    /** The song keys in play order (shuffled or not), from the current song's position in it. */
    private fun playOrder(c: androidx.media3.session.MediaController): List<String> {
        val t = c.currentTimeline
        val out = mutableListOf<String>()
        var i = t.getFirstWindowIndex(c.shuffleModeEnabled)
        while (i != C.INDEX_UNSET) {
            out += c.getMediaItemAt(i).mediaId
            i = t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
        }
        return out
    }
}

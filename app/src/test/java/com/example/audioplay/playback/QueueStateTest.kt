package com.example.audioplay.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.SongArt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QueueStateTest {

    @get:Rule val compose = createComposeRule()

    private val player = testExoPlayer()
    private lateinit var queue: QueueSnapshot

    @After fun release() = player.release()

    private fun show(p: Player = player) = compose.setContent { queue = rememberQueue(p) }

    /** Changes the player, then lets the screen catch up. */
    private fun change(block: ExoPlayer.() -> Unit) {
        compose.runOnIdle { player.block() }
        player.settle()
        compose.waitForIdle()
    }

    private fun load(vararg ids: String, at: Int = 0) = change { load(ids.map { testSong(it) }, at) }

    private val keys get() = queue.items.map { it.key }
    private val indexes get() = queue.items.map { it.index }

    @Test fun `an empty player has an empty queue`() {
        show()
        assertEquals(emptyList<QueueItem>(), queue.items)
        assertFalse(queue.shuffled)
    }

    @Test fun `each song shows its key, place, title, artist and art`() {
        show()
        load("a", "b")
        assertEquals(
            QueueItem("a#1", "a", 0, "Title a", "Artist a", SongArt("a", songUriFor("a"))),
            queue.items[0],
        )
        assertEquals(listOf(0, 1), indexes)
        assertEquals(0, queue.currentIndex)
    }

    @Test fun `a song queued more than once gets a numbered key for each copy`() {
        show()
        load("a", "b", "a", "a")
        assertEquals(listOf("a#1", "b#1", "a#2", "a#3"), keys)
        assertEquals(listOf("a", "b", "a", "a"), queue.items.map { it.songKey })
        assertEquals(keys.distinct(), keys)
    }

    @Test fun `shuffled, the songs come in play order and keep their places in the queue`() {
        show()
        load("a", "b", "c", "d")
        change {
            setShuffleOrder(DefaultShuffleOrder(intArrayOf(2, 0, 3, 1), 0))
            shuffleModeEnabled = true
        }
        assertTrue(queue.shuffled)
        assertEquals(listOf(2, 0, 3, 1), indexes)
        assertEquals(listOf("c#1", "a#1", "d#1", "b#1"), keys)
    }

    @Test fun `copies are numbered in queue order even when shuffled`() {
        show()
        load("a", "b", "a")
        change {
            setShuffleOrder(DefaultShuffleOrder(intArrayOf(2, 1, 0), 0))
            shuffleModeEnabled = true
        }
        // The copy at place 2 plays first, but is still the second copy.
        assertEquals(listOf("a#2", "b#1", "a#1"), keys)
    }

    @Test fun `turning shuffle off goes back to queue order`() {
        show()
        load("a", "b", "c")
        change {
            setShuffleOrder(DefaultShuffleOrder(intArrayOf(1, 2, 0), 0))
            shuffleModeEnabled = true
        }
        change { shuffleModeEnabled = false }
        assertFalse(queue.shuffled)
        assertEquals(listOf(0, 1, 2), indexes)
    }

    @Test fun `the current song is its place in the queue, not in play order`() {
        show()
        load("a", "b", "c")
        change {
            setShuffleOrder(DefaultShuffleOrder(intArrayOf(2, 0, 1), 0))
            shuffleModeEnabled = true
            seekTo(1, 0)
        }
        assertEquals(1, queue.currentIndex)
    }

    @Test fun `moving to another song updates the current one`() {
        show()
        load("a", "b", "c")
        change { seekToNextMediaItem() }
        assertEquals(1, queue.currentIndex)
        change { seekTo(2, 0) }
        assertEquals(2, queue.currentIndex)
    }

    @Test fun `adding, moving and removing songs update the queue`() {
        show()
        load("a", "b")
        change { addMediaItem(testSong("c")) }
        assertEquals(listOf("a#1", "b#1", "c#1"), keys)
        change { moveMediaItem(2, 0) }
        assertEquals(listOf("c#1", "a#1", "b#1"), keys)
        change { removeMediaItem(1) }
        assertEquals(listOf("c#1", "b#1"), keys)
        assertEquals(listOf(0, 1), indexes)
    }

    @Test fun `clearing the player empties the queue`() {
        show()
        load("a", "b")
        change { clearMediaItems() }
        assertEquals(emptyList<QueueItem>(), queue.items)
    }

    @Test fun `repeat doesn't make the play order go round forever`() {
        show()
        load("a", "b", "c")
        change { repeatMode = Player.REPEAT_MODE_ALL }
        change { addMediaItem(testSong("d")) }
        assertEquals(listOf("a#1", "b#1", "c#1", "d#1"), keys)
        change {
            repeatMode = Player.REPEAT_MODE_ONE
            shuffleModeEnabled = true
        }
        assertEquals(4, queue.items.size)
    }

    @Test fun `missing details are blank, and a song without an address has no art`() {
        show()
        val bare = MediaItem.Builder().setMediaId("x").setUri(songUriFor("x")).build()
        val noKey = testSong("").buildUpon().setMediaId("").build()
        change { load(listOf(testSong("a", title = null, artist = null), bare, noKey)) }
        assertEquals("", queue.items[0].title)
        assertNull(queue.items[0].artist)
        assertNull(queue.items[1].art) // no address in its request (see toMediaItem)
        assertNull(queue.items[2].art) // no key to cache it by
        assertEquals("#1", queue.items[2].key)
    }

    @Test fun `a new player gives its own queue`() {
        val other = testExoPlayer()
        try {
            var shown by mutableStateOf<Player>(player)
            compose.setContent { queue = rememberQueue(shown) }
            load("a")
            compose.runOnIdle {
                other.setMediaItems(listOf(testSong("x"), testSong("y")))
            }
            other.settle()
            compose.runOnIdle { shown = other }
            compose.waitForIdle()
            assertEquals(listOf("x#1", "y#1"), keys)
            // The old player no longer moves it.
            load("b", "c", "d")
            assertEquals(listOf("x#1", "y#1"), keys)
        } finally {
            other.release()
        }
    }
}

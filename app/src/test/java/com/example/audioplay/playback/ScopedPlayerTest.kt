package com.example.audioplay.playback

import androidx.media3.common.Player
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScopedPlayerTest {

    private val exo = testExoPlayer()

    private var canLeaveQueue = false
    private var leaves = 0
    private val adds = mutableListOf<Pair<Int, List<String>>>()
    private var stepMs = 10_000L
    private var hides = false

    private val player = ScopedPlayer(
        exo,
        canLeaveQueue = { canLeaveQueue },
        leaveQueue = { leaves++ },
        addItems = { index, items -> adds += index to items.map { it.mediaId } },
        seekStepMs = { stepMs },
        hidesDetails = { hides },
        plainTitle = "Ode Tunes",
    )

    @After fun release() = player.release()

    private fun song(id: String) = testSong(id)

    private fun load(vararg ids: String, at: Int = 0) = exo.load(ids.map(::song), at)

    private fun idle() = exo.settle()

    private fun refreshed() {
        player.refresh()
        idle()
    }

    // Adding songs

    @Test fun `adding songs goes to the queue's rules, not straight to the player`() {
        load("a", "b")
        player.addMediaItems(1, listOf(song("x"), song("y")))
        idle()
        assertEquals(listOf(1 to listOf("x", "y")), adds)
        assertEquals(2, exo.mediaItemCount)
    }

    @Test fun `adding at the end says where the end is`() {
        load("a", "b", "c")
        player.addMediaItems(listOf(song("x")))
        idle()
        assertEquals(listOf(3 to listOf("x")), adds)
    }

    @Test fun `adding to an empty player goes to the queue's rules too`() {
        player.addMediaItem(song("x"))
        idle()
        assertEquals(listOf(0 to listOf("x")), adds)
    }

    // Leaving the queue

    @Test fun `on the queue's last song Next leaves the queue`() {
        load("a", "b", at = 1)
        canLeaveQueue = true
        refreshed()
        assertTrue(player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
        player.seekToNext()
        idle()
        assertEquals(1, leaves)
        player.seekToNextMediaItem()
        idle()
        assertEquals(2, leaves)
        assertEquals(1, exo.currentMediaItemIndex)
    }

    @Test fun `before the queue's last song Next just moves on`() {
        load("a", "b")
        canLeaveQueue = true
        refreshed()
        player.seekToNext()
        idle()
        assertEquals(0, leaves)
        assertEquals(1, exo.currentMediaItemIndex)
    }

    @Test fun `with nothing to leave to, Next on the last song isn't offered`() {
        load("a", "b", at = 1)
        refreshed()
        assertFalse(player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        player.seekToNext()
        idle()
        assertEquals(0, leaves)
        assertEquals(1, exo.currentMediaItemIndex)
    }

    @Test fun `once leaving is no longer possible, a refresh takes Next away`() {
        load("a", "b", at = 1)
        canLeaveQueue = true
        refreshed()
        assertTrue(player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        canLeaveQueue = false
        refreshed()
        assertFalse(player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
    }

    // Repeat one

    @Test fun `repeat one, Next on the last song goes to the first`() {
        load("a", "b", "c", at = 2)
        exo.repeatMode = Player.REPEAT_MODE_ONE
        idle()
        assertTrue(player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        player.seekToNext()
        idle()
        assertEquals(0, exo.currentMediaItemIndex)
    }

    @Test fun `repeat one, Next song on the last song goes to the first`() {
        load("a", "b", "c", at = 2)
        exo.repeatMode = Player.REPEAT_MODE_ONE
        idle()
        player.seekToNextMediaItem()
        idle()
        assertEquals(0, exo.currentMediaItemIndex)
    }

    @Test fun `repeat one, Next in the middle moves on as usual`() {
        load("a", "b", "c", at = 1)
        exo.repeatMode = Player.REPEAT_MODE_ONE
        idle()
        player.seekToNext()
        idle()
        assertEquals(2, exo.currentMediaItemIndex)
    }

    @Test fun `repeat one, Previous at the start of the first song goes to the last`() {
        load("a", "b", "c")
        exo.repeatMode = Player.REPEAT_MODE_ONE
        idle()
        assertTrue(player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
        player.seekToPrevious()
        idle()
        assertEquals(2, exo.currentMediaItemIndex)
    }

    @Test fun `repeat one, Previous song on the first song goes to the last`() {
        load("a", "b", "c")
        exo.repeatMode = Player.REPEAT_MODE_ONE
        idle()
        player.seekToPreviousMediaItem()
        idle()
        assertEquals(2, exo.currentMediaItemIndex)
    }

    @Test fun `repeat one, Previous well into the first song restarts it`() {
        load("a", "b", "c")
        exo.repeatMode = Player.REPEAT_MODE_ONE
        exo.seekTo(0, 30_000)
        idle()
        player.seekToPrevious()
        idle()
        assertEquals(0, exo.currentMediaItemIndex)
        assertEquals(0L, exo.currentPosition)
    }

    @Test fun `repeat one, Previous in the middle goes back a song as usual`() {
        load("a", "b", "c", at = 1)
        exo.repeatMode = Player.REPEAT_MODE_ONE
        idle()
        player.seekToPrevious()
        idle()
        assertEquals(0, exo.currentMediaItemIndex)
    }

    @Test fun `repeat one wraps in the shuffled order`() {
        load("a", "b", "c")
        exo.setShuffleOrder(DefaultShuffleOrder(intArrayOf(2, 0, 1), 0))
        exo.shuffleModeEnabled = true
        exo.repeatMode = Player.REPEAT_MODE_ONE
        exo.seekTo(1, 0) // last in play order: c, a, b
        idle()
        player.seekToNext()
        idle()
        assertEquals(2, exo.currentMediaItemIndex)
        player.seekToPreviousMediaItem() // c is first in play order: back round to b
        idle()
        assertEquals(1, exo.currentMediaItemIndex)
    }

    @Test fun `repeat one with a single song, Next and Previous stay on it`() {
        load("a")
        exo.repeatMode = Player.REPEAT_MODE_ONE
        idle()
        player.seekToNext()
        idle()
        assertEquals(0, exo.currentMediaItemIndex)
        player.seekToPreviousMediaItem()
        idle()
        assertEquals(0, exo.currentMediaItemIndex)
    }

    @Test fun `repeat one on the queue's last song leaves the queue rather than wrapping`() {
        load("a", "b", at = 1)
        canLeaveQueue = true
        exo.repeatMode = Player.REPEAT_MODE_ONE
        idle()
        player.seekToNext()
        idle()
        assertEquals(1, leaves)
        assertEquals(1, exo.currentMediaItemIndex)
    }

    @Test fun `repeat off and repeat all leave the ends to the player`() {
        load("a", "b", "c")
        idle()
        assertFalse(player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
        exo.repeatMode = Player.REPEAT_MODE_ALL
        exo.seekTo(2, 0)
        idle()
        player.seekToNext()
        idle()
        assertEquals(0, exo.currentMediaItemIndex)
    }

    @Test fun `repeat one with nothing loaded offers nothing extra`() {
        exo.repeatMode = Player.REPEAT_MODE_ONE
        idle()
        assertFalse(player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertFalse(player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
    }

    // Seek step

    @Test fun `back and forward use the step from Settings`() {
        load("a")
        stepMs = 7_000
        refreshed()
        assertEquals(7_000L, player.seekBackIncrement)
        assertEquals(7_000L, player.seekForwardIncrement)
        exo.seekTo(0, 20_000)
        idle()
        player.seekBack()
        idle()
        assertEquals(13_000L, exo.currentPosition)
        player.seekForward()
        idle()
        assertEquals(20_000L, exo.currentPosition)
    }

    @Test fun `a new step applies after a refresh`() {
        load("a")
        stepMs = 5_000
        refreshed()
        assertEquals(5_000L, player.seekBackIncrement)
        stepMs = 30_000
        refreshed()
        assertEquals(30_000L, player.seekForwardIncrement)
        exo.seekTo(0, 40_000)
        idle()
        player.seekBack()
        idle()
        assertEquals(10_000L, exo.currentPosition)
    }

    @Test fun `back near the start stops at 0`() {
        load("a")
        exo.seekTo(0, 3_000)
        idle()
        player.seekBack()
        idle()
        assertEquals(0L, exo.currentPosition)
    }

    @Test fun `a plain seek is passed on as it is`() {
        load("a", "b")
        player.seekTo(1, 42_000)
        idle()
        assertEquals(1, exo.currentMediaItemIndex)
        assertEquals(42_000L, exo.currentPosition)
    }

    // Hiding the song's details

    @Test fun `hidden details show only the plain title, keeping the length`() {
        load("a", "b")
        hides = true
        refreshed()
        val shown = player.mediaMetadata
        assertEquals("Ode Tunes", shown.title.toString())
        assertNull(shown.artist)
        assertNull(shown.artworkData)
        assertEquals(200_000L, shown.durationMs)
    }

    @Test fun `hidden details leave each song's own details`() {
        load("a", "b")
        hides = true
        refreshed()
        assertEquals("Title a", player.getMediaItemAt(0).mediaMetadata.title.toString())
        assertEquals("Artist b", player.getMediaItemAt(1).mediaMetadata.artist.toString())
        assertEquals("a", player.currentMediaItem?.mediaId)
    }

    @Test fun `shown details are the song's own, and come back after hiding`() {
        load("a")
        assertEquals("Title a", player.mediaMetadata.title.toString())
        hides = true
        refreshed()
        assertEquals("Ode Tunes", player.mediaMetadata.title.toString())
        hides = false
        refreshed()
        assertEquals("Title a", player.mediaMetadata.title.toString())
        assertEquals("Artist a", player.mediaMetadata.artist.toString())
    }

    @Test fun `hidden details stay hidden as the song changes`() {
        load("a", "b")
        hides = true
        refreshed()
        player.seekToNext()
        idle()
        assertEquals("b", player.currentMediaItem?.mediaId)
        assertEquals("Ode Tunes", player.mediaMetadata.title.toString())
    }
}

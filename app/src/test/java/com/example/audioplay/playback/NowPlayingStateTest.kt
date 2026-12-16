package com.example.audioplay.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.test.utils.robolectric.TestPlayerRunHelper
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
class NowPlayingStateTest {

    @get:Rule val compose = createComposeRule()

    private val player = testExoPlayer(songMs = 10_000)
    private var nowPlaying: NowPlaying? = null
    private var playing = false

    @After fun release() = player.release()

    private fun show(p: Player = player) = compose.setContent {
        nowPlaying = rememberNowPlaying(p)
        playing = rememberIsPlaying(p)
    }

    private fun change(block: ExoPlayer.() -> Unit) {
        compose.runOnIdle { player.block() }
        player.settle()
        compose.waitForIdle()
    }

    @Test fun `nothing loaded is nothing playing`() {
        show()
        assertNull(nowPlaying)
        assertFalse(playing)
    }

    @Test fun `the loaded song shows its key, title, artist and art`() {
        show()
        change { load(listOf(testSong("a"), testSong("b"))) }
        assertEquals(NowPlaying("a", "Title a", "Artist a", SongArt("a", songUriFor("a"))), nowPlaying)
    }

    @Test fun `a song loaded before the screen shows at once`() {
        player.load(listOf(testSong("a")))
        show()
        assertEquals("a", nowPlaying?.key)
    }

    @Test fun `the next song replaces it`() {
        show()
        change { load(listOf(testSong("a"), testSong("b"))) }
        change { seekToNextMediaItem() }
        assertEquals("b", nowPlaying?.key)
        assertEquals("Title b", nowPlaying?.title)
    }

    @Test fun `new details for the same song show`() {
        show()
        change { load(listOf(testSong("a"))) }
        change { replaceMediaItem(0, testSong("a", title = "Renamed")) }
        assertEquals("Renamed", nowPlaying?.title)
    }

    @Test fun `clearing the player shows nothing playing`() {
        show()
        change { load(listOf(testSong("a"))) }
        change { clearMediaItems() }
        assertNull(nowPlaying)
    }

    @Test fun `missing details are blank, and a song without an address or key has no art`() {
        show()
        change { load(listOf(testSong("a", title = null, artist = null))) }
        assertEquals("", nowPlaying?.title)
        assertNull(nowPlaying?.artist)
        change { load(listOf(MediaItem.Builder().setMediaId("x").setUri(songUriFor("x")).build())) }
        assertEquals("x", nowPlaying?.key)
        assertNull(nowPlaying?.art)
        change { load(listOf(testSong("y").buildUpon().setMediaId("").build())) }
        assertNull(nowPlaying?.art)
    }

    @Test fun `playing follows play, pause, and the end`() {
        show()
        change { load(listOf(testSong("a"))) }
        assertFalse(playing)
        change { play() }
        TestPlayerRunHelper.run(player).untilPositionAtLeast(1_000)
        compose.waitForIdle()
        assertTrue(playing)
        change { pause() }
        assertFalse(playing)
        change { play() }
        TestPlayerRunHelper.run(player).untilState(Player.STATE_ENDED)
        compose.waitForIdle()
        assertFalse(playing)
    }

    @Test fun `play pressed with nothing loaded isn't playing`() {
        show()
        change { play() }
        assertFalse(playing)
    }

    @Test fun `a new player shows its own song`() {
        val other = testExoPlayer()
        try {
            other.load(listOf(testSong("x")))
            var shown by mutableStateOf<Player>(player)
            compose.setContent { nowPlaying = rememberNowPlaying(shown) }
            change { load(listOf(testSong("a"))) }
            compose.runOnIdle { shown = other }
            compose.waitForIdle()
            assertEquals("x", nowPlaying?.key)
            change { load(listOf(testSong("b"))) }
            assertEquals("x", nowPlaying?.key)
        } finally {
            other.release()
        }
    }
}

package com.example.audioplay.ui

import android.os.Bundle
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.playback.MEDIA3_AUDIO
import com.example.audioplay.playback.MEDIA3_CLOCK
import com.example.audioplay.playback.MediaButtons
import com.example.audioplay.playback.PacedAudioTrack
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * ✕ in the system's media controls (the notification, quick settings) while
 * the app is open: the player empties, so the system's media card goes, but
 * the mini player keeps the song, and using it brings the song back.
 */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO], qualifiers = PHONE)
class ClosedSongFlowTest {

    @get:Rule val compose = createEmptyComposeRule()
    private val app = AppScreens(compose)

    @After fun tearDown() = app.close()

    private fun screens(test: AppScreens.() -> Unit) = app.test()

    private fun AppScreens.pressMini(label: Int) = mini(label).performClick().also { step(300) }

    /** The app open on a, b, c; b playing a few seconds in. Returns where it was. */
    private fun AppScreens.playingB(): Long {
        songs("a", "b", "c")
        open()
        untilShown(hasText("Song b"))
        text("Song b").performClick()
        until("playing b") { player.isPlaying && player.currentKey == "b" }
        step(1_000)
        until("5 s in") { player.currentPosition > 5_000 }
        return player.currentPosition
    }

    /** ✕ in the system's media controls, the app staying open. */
    private fun AppScreens.systemClose() {
        player.sendCustomCommand(MediaButtons.CLOSE, Bundle.EMPTY)
        until("player empty") { player.mediaItemCount == 0 }
        step(1_000)
    }

    @Test fun `the mini player keeps the song, with every button on`() = screens {
        playingB()
        systemClose()
        // The row and the mini player.
        assertEquals(2, compose.onAllNodes(hasText("Song b")).fetchSemanticsNodes().size)
        for (label in listOf(R.string.action_previous, R.string.action_play, R.string.action_next, R.string.player_close)) {
            mini(label).assertIsEnabled()
        }
        assertEquals("the player stays empty until it's used", 0, player.mediaItemCount)
        assertFalse(player.isPlaying)
    }

    @Test fun `its play brings the song back where it was and plays`() = screens {
        val at = playingB()
        systemClose()
        pressMini(R.string.action_play)
        until("playing b") { player.isPlaying && player.currentKey == "b" }
        assertEquals(listOf("a", "b", "c"), player.keys)
        assertTrue("from ${player.currentPosition}, was at $at", player.currentPosition >= at - 1_000)
        step(500)
        mini(R.string.action_pause).assertExists()
    }

    @Test fun `its next brings the list back on the next song`() = screens {
        playingB()
        systemClose()
        pressMini(R.string.action_next)
        until("on c") { player.currentKey == "c" }
        assertEquals(listOf("a", "b", "c"), player.keys)
        step(500)
        assertEquals(2, compose.onAllNodes(hasText("Song c")).fetchSemanticsNodes().size)
    }

    @Test fun `its previous brings the song back from its start`() = screens {
        playingB()
        systemClose()
        pressMini(R.string.action_previous)
        until("b from the start") { player.currentKey == "b" && player.currentPosition < 2_000 }
    }

    @Test fun `opening the full player brings the song back, paused`() = screens {
        playingB()
        systemClose()
        openPlayerByTap()
        untilShown(hasContentDescription(string(R.string.player_seek)))
        until("b loaded") { player.currentKey == "b" }
        step(500)
        assertFalse(player.playWhenReady)
        full(R.string.action_play).performClick()
        step(300)
        until("playing b") { player.isPlaying && player.currentKey == "b" }
    }

    @Test fun `closed with the full player open, it goes back to the mini player with the song`() = screens {
        playingB()
        openPlayerByTap()
        untilShown(hasContentDescription(string(R.string.player_seek)))
        step(600)
        systemClose()
        untilGone(hasContentDescription(string(R.string.player_seek)))
        step(600)
        mini(R.string.action_play).assertIsEnabled()
        assertEquals("not loaded again by itself", 0, player.mediaItemCount)
    }

    @Test fun `its close takes it away, and nothing comes back next time`() = screens {
        playingB()
        systemClose()
        pressMini(R.string.player_close)
        untilGone(hasContentDescription(string(R.string.player_close)))
        h.untilSaved("nothing") { it == null }
        assertEquals(0, player.mediaItemCount)
    }

    @Test fun `playing another song from the list replaces it`() = screens {
        playingB()
        systemClose()
        // The row (the first "Song a": the mini player shows b).
        compose.onAllNodes(hasText("Song a"))[0].performClick()
        until("playing a") { player.isPlaying && player.currentKey == "a" }
        step(500)
        assertEquals(1, compose.onAllNodes(hasText("Song b")).fetchSemanticsNodes().size)
    }
}

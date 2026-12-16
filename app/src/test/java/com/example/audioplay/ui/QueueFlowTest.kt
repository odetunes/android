package com.example.audioplay.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.playback.MEDIA3_AUDIO
import com.example.audioplay.playback.MEDIA3_CLOCK
import com.example.audioplay.playback.PacedAudioTrack
import com.example.audioplay.playback.QueueProtocol
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The queue as a listener builds and edits it: Play next and Add to queue
 * from a song's options (with Undo), then the Queue screen: tap to jump,
 * remove (swipe, or TalkBack's action) with Undo, move, Clear.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO], qualifiers = PHONE)
class QueueFlowTest {

    @get:Rule val compose = createEmptyComposeRule()
    private val app = AppScreens(compose)

    @After fun tearDown() = app.close()

    private fun screens(test: AppScreens.() -> Unit) = app.test()

    private val AppScreens.queueActive get() = QueueProtocol.isActive(player.sessionExtras)

    /** The library a..e, a playing. */
    private fun AppScreens.playingA() {
        songs("a", "b", "c", "d", "e")
        open()
        untilShown(hasText("Song a"))
        text("Song a").performClick()
        until("playing a") { player.isPlaying && player.currentKey == "a" }
        step(1_000)
    }

    /** Opens the Queue screen from the full player's ⋯ menu. */
    private fun AppScreens.openQueue() {
        openPlayerByTap()
        untilShown(hasContentDescription(string(R.string.player_seek)))
        step(600)
        full(R.string.action_more_options).performClick()
        step(400)
        compose.onNode(hasText(string(R.string.tab_queue)) and hasAnyAncestor(isPopup())).performClick()
        untilShown(hasText(string(R.string.action_clear)))
        step(600)
    }

    /** A queue row: its song's title (the row merges its text). */
    private fun AppScreens.row(key: String) = compose.onNode(hasText("Song $key") and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))

    // Play next and Add to queue, from a song's options.

    @Test fun `play next starts the queue with the song right after the one playing`() = screens {
        playingA()
        songOption("c", R.string.song_play_next)
        until("queue") { queueActive && player.keys == listOf("a", "c") }
        untilShown(hasText(string(R.string.song_playing_next)))
        assertEquals("a", player.currentKey)
    }

    @Test fun `add to queue puts songs at the queue's end, play next right after the song playing`() = screens {
        playingA()
        songOption("c", R.string.song_add_to_queue)
        until("c queued") { player.keys == listOf("a", "c") }
        songOption("d", R.string.song_add_to_queue)
        until("d at the end") { player.keys == listOf("a", "c", "d") }
        songOption("e", R.string.song_play_next)
        until("e next") { player.keys == listOf("a", "e", "c", "d") }
        untilShown(hasText(string(R.string.song_playing_next)))
    }

    @Test fun `adding to an empty player still says so, with no undo`() = screens {
        songs("a", "b", "c")
        open()
        untilShown(hasText("Song a"))
        songOption("c", R.string.song_add_to_queue)
        until("c queued") { player.keys == listOf("c") }
        untilShown(hasText(string(R.string.song_added_to_queue)))
        assertEquals(0, compose.onAllNodes(hasText(string(R.string.action_undo))).fetchSemanticsNodes().size)
    }

    @Test fun `undo in the message takes the add back`() = screens {
        playingA()
        songOption("c", R.string.song_add_to_queue)
        until("c queued") { player.keys == listOf("a", "c") }
        songOption("d", R.string.song_add_to_queue)
        until("d queued") { player.keys == listOf("a", "c", "d") }
        untilShown(hasText(string(R.string.song_added_to_queue)))
        undo()
        until("d taken out") { player.keys == listOf("a", "c") }
        assertTrue(queueActive)
    }

    @Test fun `the mini player says Queue while a queue is active`() = screens {
        playingA()
        assertEquals(0, compose.onAllNodes(hasText(string(R.string.player_queue), substring = true) and hasClickLabel(string(R.string.mini_player_open))).fetchSemanticsNodes().size)
        songOption("c", R.string.song_play_next)
        until("queue") { queueActive }
        step(300)
        compose.onNode(hasText(string(R.string.player_queue), substring = true) and hasClickLabel(string(R.string.mini_player_open))).assertExists()
    }

    // The Queue screen.

    @Test fun `the queue screen lists the queue with its count, the song playing marked`() = screens {
        playingA()
        songOption("c", R.string.song_add_to_queue)
        songOption("d", R.string.song_add_to_queue)
        until("queued") { player.keys == listOf("a", "c", "d") }
        openQueue()
        untilShown(hasText(compose.res(R.plurals.count_songs, 3)))
        for (key in listOf("a", "c", "d")) row(key).assertExists()
        row("b").assertDoesNotExist()
    }

    @Test fun `tapping a queued song plays it`() = screens {
        playingA()
        songOption("c", R.string.song_add_to_queue)
        songOption("d", R.string.song_add_to_queue)
        until("queued") { player.keys == listOf("a", "c", "d") }
        openQueue()
        row("d").performClick()
        until("d playing") { player.currentKey == "d" && player.isPlaying }
    }

    @Test fun `remove takes a song out, and undo puts it back where it was`() = screens {
        playingA()
        songOption("c", R.string.song_add_to_queue)
        songOption("d", R.string.song_add_to_queue)
        until("queued") { player.keys == listOf("a", "c", "d") }
        openQueue()
        row("c").performCustomAccessibilityActionWithLabel(string(R.string.action_remove))
        until("c removed") { player.keys == listOf("a", "d") }
        untilShown(hasText(string(R.string.song_removed_from, string(R.string.tab_queue))))
        undo()
        until("c back") { player.keys == listOf("a", "c", "d") }
    }

    @Test fun `swiping a song toward the start removes it`() = screens {
        playingA()
        songOption("c", R.string.song_add_to_queue)
        songOption("d", R.string.song_add_to_queue)
        until("queued") { player.keys == listOf("a", "c", "d") }
        openQueue()
        row("d").performTouchInput { swipeLeft(durationMillis = 200) }
        step(1_000)
        until("d removed") { player.keys == listOf("a", "c") }
    }

    @Test fun `removing the song playing plays the next, and undo brings it back playing where it was`() = screens {
        playingA()
        songOption("c", R.string.song_add_to_queue)
        until("queued") { player.keys == listOf("a", "c") }
        until("3 s in") { player.currentPosition > 3_000 }
        openQueue()
        row("a").performCustomAccessibilityActionWithLabel(string(R.string.action_remove))
        until("c playing") { player.currentKey == "c" }
        undo()
        until("a back") { player.currentKey == "a" }
        assertTrue("from where it was, was ${player.currentPosition}", player.currentPosition >= 3_000)
    }

    @Test fun `move down and move to top reorder the queue`() = screens {
        playingA()
        for (k in listOf("c", "d", "e")) songOption(k, R.string.song_add_to_queue)
        until("queued") { player.keys == listOf("a", "c", "d", "e") }
        openQueue()
        row("c").performCustomAccessibilityActionWithLabel(string(R.string.reorder_move_down))
        until("c after d") { player.keys == listOf("a", "d", "c", "e") }
        step(300)
        row("e").performCustomAccessibilityActionWithLabel(string(R.string.reorder_move_to_top))
        until("e at the top") { player.keys == listOf("e", "a", "d", "c") }
        // The song playing plays on.
        assertEquals("a", player.currentKey)
    }

    @Test fun `clear ends the queue and the song playing plays on`() = screens {
        playingA()
        songOption("c", R.string.song_add_to_queue)
        until("queue") { queueActive }
        openQueue()
        text(string(R.string.action_clear)).performClick()
        until("queue ended") { !queueActive }
        untilShown(hasText(string(R.string.queue_empty)))
        assertEquals("a", player.currentKey)
        assertTrue(player.isPlaying)
        assertEquals(listOf("a", "b", "c", "d", "e"), player.keys)
    }

    @Test fun `the full player's clear queue ends the queue`() = screens {
        playingA()
        songOption("c", R.string.song_add_to_queue)
        until("queue") { queueActive }
        openPlayerByTap()
        untilShown(hasContentDescription(string(R.string.player_seek)))
        step(600)
        full(R.string.action_more_options).performClick()
        step(400)
        compose.onNode(hasText(string(R.string.player_clear_queue)) and hasAnyAncestor(isPopup())).performClick()
        until("queue ended") { !queueActive }
        assertFalse(queueActive)
    }

    @Test fun `long pressing a queued song selects it, and Remove in the bar takes the ticked songs out`() = screens {
        playingA()
        for (k in listOf("c", "d", "e")) songOption(k, R.string.song_add_to_queue)
        until("queued") { player.keys == listOf("a", "c", "d", "e") }
        openQueue()
        row("c").performTouchInput { longClick() }
        step(600)
        untilShown(hasText(compose.res(R.plurals.selection_selected, 1)))
        compose.onNode(hasText("Song e")).performClick()
        step(300)
        untilShown(hasText(compose.res(R.plurals.selection_selected, 2)))
        compose.onNode(hasContentDescription(string(R.string.action_remove))).performClick()
        until("c and e removed") { player.keys == listOf("a", "d") }
        untilGone(hasText(compose.res(R.plurals.selection_selected, 2)))
        undo()
        until("back") { player.keys == listOf("a", "c", "d", "e") }
    }
}

package com.example.audioplay.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isPopup
import kotlin.math.abs
import kotlin.math.pow
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.playback.MEDIA3_AUDIO
import com.example.audioplay.playback.MEDIA3_CLOCK
import com.example.audioplay.playback.PacedAudioTrack
import com.example.audioplay.playback.SleepProtocol
import com.example.audioplay.playback.SleepState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Playing from a list, then the mini player and the full player, pressed as
 * a listener presses them, each checked by what the player then does.
 */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO], qualifiers = PHONE)
class PlayFromListTest {

    @get:Rule val compose = createEmptyComposeRule()
    private val app = AppScreens(compose)

    @After fun tearDown() = app.close()

    private fun screens(test: AppScreens.() -> Unit) = app.test()

    /** The app open on the library with a, b, c; [at] tapped and playing. */
    private fun playing(at: String = "a", vararg keys: String = arrayOf("a", "b", "c")) = screens {
        songs(*keys)
        open()
        untilShown(hasText("Song $at"))
        text("Song $at").performClick()
        until("playing $at") { player.isPlaying && player.currentKey == at }
        untilShown(hasContentDescription(string(R.string.player_close)))
        // The mini player slides up into place.
        step(1_000)
    }

    private fun AppScreens.pressMini(label: Int) = mini(label).performClick().also { step(300) }
    private fun AppScreens.pressFull(label: Int) = full(label).performClick().also { step(300) }

    /** Opens the full player by tapping the mini player, and waits until it's up. */
    private fun AppScreens.openFullPlayer() {
        openPlayerByTap()
        untilShown(hasContentDescription(string(R.string.player_seek)))
        step(600)
    }

    // Playing from a list.

    @Test fun `tapping a song in the library plays the library from it`() = screens {
        playing(at = "b")
        assertEquals(listOf("a", "b", "c"), player.keys)
        assertEquals("b", player.currentKey)
    }

    @Test fun `the song playing is marked now playing in the list, and only it`() = screens {
        playing(at = "b")
        val marked = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, string(R.string.common_now_playing)))
            .fetchSemanticsNodes()
        assertEquals(1, marked.size)
        assertTrue(marked.single().config.toString().contains("Song b"))
    }

    @Test fun `the mini player shows the song playing and follows it to the next one`() = screens {
        playing(at = "a")
        // The row and the mini player.
        assertEquals(2, compose.onAllNodes(hasText("Song a")).fetchSemanticsNodes().size)
        pressMini(R.string.action_next)
        until("b") { player.currentKey == "b" }
        step(300)
        assertEquals(2, compose.onAllNodes(hasText("Song b")).fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodes(hasText("Song a")).fetchSemanticsNodes().size)
    }

    // The mini player's buttons.

    @Test fun `the mini player's pause pauses, and its play resumes`() = screens {
        playing()
        pressMini(R.string.action_pause)
        until("paused") { !player.isPlaying }
        // The same button, now Play.
        pressMini(R.string.action_play)
        until("playing") { player.isPlaying }
        assertEquals("a", player.currentKey)
    }

    @Test fun `the mini player's next plays the next song, and previous goes back to it`() = screens {
        playing(at = "a")
        pressMini(R.string.action_next)
        until("b") { player.currentKey == "b" && player.isPlaying }
        pressMini(R.string.action_previous)
        until("a") { player.currentKey == "a" && player.isPlaying }
    }

    @Test fun `previous a few seconds into the first song starts it again`() = screens {
        playing(at = "a")
        until("5 s in") { player.currentPosition > 5_000 }
        pressMini(R.string.action_previous)
        until("back at the start") { player.currentPosition < 2_000 }
        assertEquals("a", player.currentKey)
    }

    @Test fun `next is off on the last song`() = screens {
        playing(at = "c")
        mini(R.string.action_next).assertIsNotEnabled()
    }

    @Test fun `the mini player's close stops playback and the bar goes away`() = screens {
        playing()
        pressMini(R.string.player_close)
        until("player empty") { player.mediaItemCount == 0 }
        untilGone(hasContentDescription(string(R.string.action_pause)))
        assertFalse(player.isPlaying)
    }

    @Test fun `closing with a queue asks first - cancel keeps it playing, close ends it`() = screens {
        playing()
        // Play next on c starts a queue.
        compose.onNode(hasContentDescription(string(R.string.common_options_for, "Song c"))).performClick()
        step(600)
        text(string(R.string.song_play_next)).performClick()
        until("queue") { com.example.audioplay.playback.QueueProtocol.isActive(player.sessionExtras) }
        step(300)

        pressMini(R.string.player_close)
        untilShown(hasText(string(R.string.shell_close_player_title)))
        text(string(R.string.action_cancel)).performClick()
        step(600)
        untilGone(hasText(string(R.string.shell_close_player_title)))
        assertTrue(player.isPlaying)
        assertTrue(player.mediaItemCount > 0)

        pressMini(R.string.player_close)
        untilShown(hasText(string(R.string.shell_close_player_title)))
        text(string(R.string.action_close)).performClick()
        until("player empty") { player.mediaItemCount == 0 }
    }

    // The full player.

    @Test fun `tapping the mini player opens the full player, and its close brings the mini player back`() = screens {
        playing(at = "b")
        openFullPlayer()
        // The row, the mini player under the full one, and the full player.
        assertEquals(3, compose.onAllNodes(hasText("Song b")).fetchSemanticsNodes().size)
        pressFull(R.string.player_close)
        step(600)
        untilGone(hasContentDescription(string(R.string.player_seek)))
        // Still playing; the mini player is there.
        assertTrue(player.isPlaying)
        mini(R.string.action_pause).assertExists()
    }

    @Test fun `the full player's play, pause, next and previous control the player`() = screens {
        playing(at = "a")
        openFullPlayer()
        pressFull(R.string.action_pause)
        until("paused") { !player.isPlaying }
        pressFull(R.string.action_play)
        until("playing") { player.isPlaying }
        pressFull(R.string.action_next)
        until("b") { player.currentKey == "b" }
        pressFull(R.string.action_previous)
        until("a") { player.currentKey == "a" }
    }

    @Test fun `forward and back move by the seek step`() = screens {
        playing(at = "a")
        openFullPlayer()
        pressFull(R.string.action_pause)
        until("paused") { !player.isPlaying }
        val start = player.currentPosition
        compose.onNode(hasContentDescription(compose.res(R.plurals.player_seek_forward, 10))).performClick()
        until("forward") { player.currentPosition >= start + 9_500 }
        val there = player.currentPosition
        compose.onNode(hasContentDescription(compose.res(R.plurals.player_seek_back, 10))).performClick()
        until("back") { player.currentPosition <= there - 9_500 }
    }

    @Test fun `shuffle turns shuffle on and off`() = screens {
        playing()
        openFullPlayer()
        compose.onNode(hasContentDescription(string(R.string.action_shuffle))).performClick()
        until("shuffled") { player.shuffleModeEnabled }
        compose.onNode(hasContentDescription(string(R.string.action_shuffle))).performClick()
        until("not shuffled") { !player.shuffleModeEnabled }
    }

    @Test fun `repeat goes off, one, all, off, its name saying which`() = screens {
        playing()
        openFullPlayer()
        assertEquals(Player.REPEAT_MODE_OFF, player.repeatMode)
        compose.onNode(hasContentDescription(string(R.string.player_repeat))).performClick()
        until("one") { player.repeatMode == Player.REPEAT_MODE_ONE }
        step(300)
        compose.onNode(hasContentDescription(string(R.string.player_repeat_one))).performClick()
        until("all") { player.repeatMode == Player.REPEAT_MODE_ALL }
        step(300)
        compose.onNode(hasContentDescription(string(R.string.player_repeat_all))).performClick()
        until("off") { player.repeatMode == Player.REPEAT_MODE_OFF }
    }

    @Test fun `the heart adds the song to Favorite and takes it out again`() = screens {
        playing(at = "b")
        openFullPlayer()
        compose.onNode(hasContentDescription(string(R.string.song_add_favorite))).performClick()
        until("favourite") { favorites() == setOf("b") }
        untilShown(hasContentDescription(string(R.string.song_remove_favorite)))
        compose.onNode(hasContentDescription(string(R.string.song_remove_favorite))).performClick()
        until("not favourite") { favorites().isEmpty() }
    }

    @Test fun `A-B marks the start, then the end, then stops repeating`() = screens {
        playing()
        openFullPlayer()
        val ab = hasContentDescription(string(R.string.loop_ab_repeat))
        compose.onNode(ab).assertStateIs(string(R.string.loop_state_off))
        until("2 s in") { player.currentPosition > 2_000 }
        compose.onNode(ab).performClick()
        until("A marked") { com.example.audioplay.playback.LoopProtocol.from(player.sessionExtras) != null }
        step(300)
        assertTrue(compose.onNode(ab).stateDescription()!!.startsWith("Start marked at 0:0"))
        // The first time, a tip says how to mark the end.
        untilShown(hasText(string(R.string.loop_tip)))
        until("6 s in") { player.currentPosition > 6_000 }
        compose.onNode(ab).performClick()
        until("B marked") { com.example.audioplay.playback.LoopProtocol.from(player.sessionExtras)?.endMs != null }
        step(300)
        assertTrue(compose.onNode(ab).stateDescription()!!.startsWith("Repeating 0:0"))
        compose.onNode(ab).performClick()
        until("loop off") { com.example.audioplay.playback.LoopProtocol.from(player.sessionExtras) == null }
        step(300)
        compose.onNode(ab).assertStateIs(string(R.string.loop_state_off))
    }

    @Test fun `the sleep timer is set from the full player's menu, and turned off again`() = screens {
        playing()
        openFullPlayer()
        openMenuItem(R.string.sleep_title)
        untilShown(hasText(compose.res(R.plurals.sleep_minutes, 15)))
        text(compose.res(R.plurals.sleep_minutes, 15)).performClick()
        until("sleep set") { SleepProtocol.fromExtras(player.sessionExtras) is SleepState.At }
        val at = SleepProtocol.fromExtras(player.sessionExtras) as SleepState.At
        val left = at.endsAtMs - System.currentTimeMillis()
        assertTrue("about 15 minutes, was $left ms", left in 14 * 60_000L..15 * 60_000L + 5_000)
        untilGone(hasText(string(R.string.sleep_title)))

        openMenuItem(R.string.sleep_title)
        // The dialog says what's set.
        untilShown(hasText(string(R.string.sleep_now, compose.res(R.plurals.top_bar_sleep_minutes_left, 15))))
        text(string(R.string.sleep_turn_off)).performClick()
        until("sleep off") { SleepProtocol.fromExtras(player.sessionExtras) == SleepState.Off }
    }

    @Test fun `end of current song sets the sleep timer to the song's end`() = screens {
        playing()
        openFullPlayer()
        openMenuItem(R.string.sleep_title)
        untilShown(hasText(string(R.string.sleep_end_of_current_song)))
        text(string(R.string.sleep_end_of_current_song)).performClick()
        until("end of song") { SleepProtocol.fromExtras(player.sessionExtras) == SleepState.EndOfSong }
    }

    @Test fun `a sleep timer of the user's own minutes starts once a number is typed`() = screens {
        playing()
        openFullPlayer()
        openMenuItem(R.string.sleep_title)
        untilShown(hasText(string(R.string.sleep_start)))
        text(string(R.string.sleep_start)).assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("7")
        step(300)
        text(string(R.string.sleep_start)).performClick()
        until("sleep set") { SleepProtocol.fromExtras(player.sessionExtras) is SleepState.At }
        val left = (SleepProtocol.fromExtras(player.sessionExtras) as SleepState.At).endsAtMs - System.currentTimeMillis()
        assertTrue("about 7 minutes, was $left ms", left in 6 * 60_000L..7 * 60_000L + 5_000)
    }

    @Test fun `the menu offers clear queue only while a queue is active`() = screens {
        playing()
        openFullPlayer()
        full(R.string.action_more_options).performClick()
        step(400)
        compose.onNode(hasText(string(R.string.player_clear_queue)) and hasAnyAncestor(isPopup())).assertDoesNotExist()
    }

    /** Opens the full player's ⋯ menu and picks [label]. */
    private fun AppScreens.openMenuItem(label: Int) {
        full(R.string.action_more_options).performClick()
        step(400)
        compose.onNode(hasText(string(label)) and hasAnyAncestor(isPopup())).performClick()
        step(600)
    }

    @Test fun `the speed button opens speed and pitch, and a speed there plays at it`() = screens {
        playing()
        openFullPlayer()
        compose.onNode(hasContentDescription(string(R.string.player_speed, "1×"))).performClick()
        untilShown(hasText("1.5×"))
        step(1_000)
        text("1.5×").performClick()
        until("1.5x") { player.playbackParameters.speed == 1.5f }
        // Pitch doesn't follow speed unless asked: it stays as recorded.
        assertEquals(1f, player.playbackParameters.pitch, 0.001f)
        compose.onNode(hasContentDescription(string(R.string.player_pitch_raise))).performClick()
        until("a semitone up") { abs(player.playbackParameters.pitch - SEMITONE) < 0.001f }
        assertEquals(1.5f, player.playbackParameters.speed)
        // Following the speed, the semitone is on top of it.
        text(string(R.string.player_pitch_follows_speed)).performClick()
        until("pitch with speed") { abs(player.playbackParameters.pitch - 1.5f * SEMITONE) < 0.001f }
        text(string(R.string.player_pitch_reset)).performClick()
        until("pitch reset") { abs(player.playbackParameters.pitch - 1.5f) < 0.001f }
    }

    @Test fun `the menu's Queue opens the queue`() = screens {
        playing()
        openFullPlayer()
        full(R.string.action_more_options).performClick()
        step(400)
        compose.onNode(hasText(string(R.string.tab_queue)) and hasAnyAncestor(isPopup())).performClick()
        untilShown(hasText(string(R.string.queue_empty)))
    }


    private companion object {
        val SEMITONE = 2f.pow(1f / 12)
    }
}

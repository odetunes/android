package com.example.audioplay.ui

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.playback.MEDIA3_AUDIO
import com.example.audioplay.playback.MEDIA3_CLOCK
import com.example.audioplay.playback.PacedAudioTrack
import com.example.audioplay.playback.QueueProtocol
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
 * Selecting songs in the library: a long press starts it, taps tick and
 * untick, Select all, ✕; then the bar's actions on what's ticked, and the
 * song options' own actions (Select, Exclude, Details, Favorite).
 */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO], qualifiers = PHONE)
class SelectionFlowTest {

    @get:Rule val compose = createEmptyComposeRule()
    private val app = AppScreens(compose)

    @After fun tearDown() = app.close()

    private fun screens(test: AppScreens.() -> Unit) = app.test()

    private fun AppScreens.start() {
        songs("a", "b", "c", "d")
        open()
        untilShown(hasText("Song a"))
    }

    /** A song's row in the list: the clickable row holding its title. */
    private fun AppScreens.row(key: String) = compose.onNode(hasText("Song $key") and hasClickAction() and !hasClickLabel(string(R.string.mini_player_open)))

    private fun AppScreens.longPress(key: String) {
        row(key).performTouchInput { longClick() }
        step(800)
    }

    private fun AppScreens.selected(n: Int) = hasText(compose.res(R.plurals.selection_selected, n))

    /**
     * The selection bar's action [label]. The bar scrolls sideways when its
     * actions don't fit: one out of view is scrolled to first, as a person
     * would (only then, as scrolling runs the clock: see scrollTo).
     */
    private fun AppScreens.bar(label: Int) {
        val action = compose.onNode(hasContentDescription(string(label)))
        if (!action.isDisplayed()) scrollTo(action)
        action.performClick()
        step(600)
    }

    @Test fun `a long press starts a selection with that song ticked, the others not`() = screens {
        start()
        longPress("b")
        untilShown(selected(1))
        row("b").assertIsSelected()
        row("a").assertIsNotSelected()
        // The song's options are gone while selecting.
        compose.onNode(hasContentDescription(string(R.string.common_options_for, "Song a"))).assertDoesNotExist()
    }

    @Test fun `taps tick and untick songs, and the count follows`() = screens {
        start()
        longPress("b")
        row("c").performClick(); step(300)
        row("d").performClick(); step(300)
        untilShown(selected(3))
        row("c").performClick(); step(300)
        untilShown(selected(2))
        row("c").assertIsNotSelected()
        row("d").assertIsSelected()
    }

    @Test fun `unticking the last song ends the selection`() = screens {
        start()
        longPress("b")
        untilShown(selected(1))
        row("b").performClick()
        step(800)
        untilGone(selected(1))
        compose.onNode(hasContentDescription(string(R.string.common_options_for, "Song a"))).assertExists()
    }

    @Test fun `select all ticks every song, then goes away`() = screens {
        start()
        longPress("a")
        text(string(R.string.selection_select_all)).performClick()
        step(600)
        untilShown(selected(4))
        for (k in listOf("a", "b", "c", "d")) row(k).assertIsSelected()
        text(string(R.string.selection_select_all)).assertDoesNotExist()
    }

    @Test fun `the close button ends the selection`() = screens {
        start()
        longPress("a")
        untilShown(selected(1))
        compose.onNode(hasContentDescription(string(R.string.selection_cancel))).performClick()
        step(800)
        untilGone(selected(1))
        // Not selecting: no row is tickable.
        row("a").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
    }

    @Test fun `leaving the page ends the selection`() = screens {
        start()
        longPress("a")
        untilShown(selected(1))
        openTab(R.string.tab_playlists)
        untilGone(selected(1))
    }

    @Test fun `while selecting a tap ticks instead of playing`() = screens {
        start()
        longPress("a")
        row("c").performClick()
        step(600)
        assertEquals(0, player.mediaItemCount)
    }

    // The bar's actions.

    @Test fun `play plays the ticked songs in list order and ends the selection`() = screens {
        start()
        longPress("d")
        row("b").performClick(); step(300)
        bar(R.string.action_play)
        until("playing") { player.isPlaying }
        assertEquals(listOf("b", "d"), player.keys)
        untilGone(selected(2))
    }

    @Test fun `shuffle plays the ticked songs shuffled`() = screens {
        start()
        longPress("a")
        row("b").performClick(); row("c").performClick(); step(300)
        bar(R.string.action_shuffle)
        until("playing") { player.isPlaying }
        assertTrue(player.shuffleModeEnabled)
        assertEquals(setOf("a", "b", "c"), player.keys.toSet())
    }

    @Test fun `add to queue queues the ticked songs after the one playing`() = screens {
        start()
        text("Song a").let { row("a").performClick() }
        until("a playing") { player.isPlaying && player.currentKey == "a" }
        step(1_000)
        longPress("c")
        row("d").performClick(); step(300)
        bar(R.string.song_add_to_queue)
        until("queued") { player.keys == listOf("a", "c", "d") && QueueProtocol.isActive(player.sessionExtras) }
        untilShown(hasText(string(R.string.song_added_to_queue)))
    }

    @Test fun `add to favorite marks every ticked song, and undo unmarks them`() = screens {
        start()
        longPress("a")
        row("c").performClick(); step(300)
        bar(R.string.song_add_favorite)
        until("favourites") { favorites() == setOf("a", "c") }
        undo()
        until("none") { favorites().isEmpty() }
    }

    @Test fun `with every ticked song a favourite the bar offers remove from favorite`() = screens {
        start()
        runBlocking { h.app.playlistRepository.setFavorite(listOf("a", "b"), true) }
        longPress("a")
        row("b").performClick(); step(600)
        bar(R.string.song_remove_favorite)
        until("unmarked") { favorites().isEmpty() }
    }

    @Test fun `add to playlist adds the ticked songs to a new playlist`() = screens {
        start()
        longPress("b")
        row("a").performClick(); step(300)
        bar(R.string.song_add_to_playlist)
        untilShown(hasText(string(R.string.playlist_new)))
        step(600)
        text(string(R.string.playlist_new)).performClick()
        nameIt("Picked", R.string.action_create)
        until("made") { playlists() == mapOf("Picked" to listOf("a", "b")) }
    }

    @Test fun `exclude takes the ticked songs out of the library, and undo brings them back`() = screens {
        start()
        longPress("b")
        row("c").performClick(); step(300)
        bar(R.string.song_exclude)
        until("excluded") { excluded() == setOf("b", "c") }
        untilGone(hasText("Song b"))
        compose.onNode(hasText("Song c")).assertDoesNotExist()
        undo()
        until("back") { excluded().isEmpty() }
        untilShown(hasText("Song b"))
    }

    @Test fun `play next queues the ticked songs right after the one playing`() = screens {
        start()
        row("a").performClick()
        until("a playing") { player.isPlaying && player.currentKey == "a" }
        step(1_000)
        longPress("d")
        bar(R.string.song_play_next)
        until("queued") { player.keys == listOf("a", "d") }
        untilShown(hasText(string(R.string.song_playing_next)))
    }

    // The song options' own actions.

    @Test fun `select in a song's options starts a selection with it`() = screens {
        start()
        songOption("c", R.string.action_select)
        untilShown(selected(1))
        row("c").assertIsSelected()
    }

    @Test fun `play in a song's options plays just that song`() = screens {
        start()
        songOption("c", R.string.action_play)
        until("c playing") { player.isPlaying && player.currentKey == "c" }
        assertEquals(listOf("c"), player.keys)
    }

    @Test fun `exclude in a song's options takes it out of the library, and undo brings it back`() = screens {
        start()
        songOption("b", R.string.song_exclude)
        until("excluded") { excluded() == setOf("b") }
        untilShown(hasText(string(R.string.song_excluded)))
        untilGone(hasText("Song b"))
        undo()
        until("back") { excluded().isEmpty() }
        untilShown(hasText("Song b"))
    }

    @Test fun `favorite in a song's options marks it, and again unmarks it`() = screens {
        start()
        songOption("b", R.string.song_add_favorite)
        until("marked") { favorites() == setOf("b") }
        step(1_000)
        songOption("b", R.string.song_remove_favorite)
        until("unmarked") { favorites().isEmpty() }
        untilShown(hasText(string(R.string.song_removed_favorite)))
    }

    @Test fun `details shows the song's facts, and close closes it`() = screens {
        start()
        songOption("b", R.string.song_details)
        untilShown(hasText(string(R.string.song_detail_title)))
        // Its title, beside the row's.
        assertEquals(2, compose.onAllNodes(hasText("Song b")).fetchSemanticsNodes().size)
        text(string(R.string.action_close)).performClick()
        step(600)
        untilGone(hasText(string(R.string.song_detail_title)))
    }

    @Test fun `the library's song rows each name their options button`() = screens {
        start()
        for (k in listOf("a", "b", "c", "d")) compose.onNode(hasContentDescription(string(R.string.common_options_for, "Song $k"))).assertExists()
        assertFalse(compose.onAllNodes(isSelectable() and hasText("Song a")).fetchSemanticsNodes().isNotEmpty())
    }
}

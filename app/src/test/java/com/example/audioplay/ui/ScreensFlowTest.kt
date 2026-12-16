package com.example.audioplay.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.playback.MEDIA3_AUDIO
import com.example.audioplay.playback.MEDIA3_CLOCK
import com.example.audioplay.playback.PacedAudioTrack
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Getting around: the bottom bar's pages, the sidebar's, the header's
 * Search, an artist's page; the Equalizer and About; and on each screen
 * visited, every control named for TalkBack.
 */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO], qualifiers = PHONE)
class ScreensFlowTest {

    @get:Rule val compose = createEmptyComposeRule()
    private val app = AppScreens(compose)

    @After fun tearDown() = app.close()

    private fun screens(test: AppScreens.() -> Unit) = app.test()

    private fun AppScreens.start() {
        songs("a", "b", seconds = 60, artist = "Ana")
        songs("c", seconds = 60, artist = "Ben")
        open()
        untilShown(hasText("Song a"))
    }

    private fun AppScreens.openSidebarPage(title: Int) {
        compose.onNode(hasContentDescription(string(R.string.top_bar_open_menu))).performClick()
        step(800)
        text(string(title)).performClick()
        step(800)
    }

    private fun AppScreens.back() {
        compose.onNode(hasContentDescription(string(R.string.action_back))).performClick()
        step(800)
    }

    // The bottom bar.

    @Test fun `the bottom bar opens each page, marking it`() = screens {
        start()
        val tab = { label: Int -> compose.onNode(hasText(string(label)) and isSelectable()) }
        tab(R.string.tab_library).assertIsSelected()
        openTab(R.string.tab_artists)
        tab(R.string.tab_artists).assertIsSelected()
        untilShown(hasText("Ana"))
        compose.onNode(hasText("Ben")).assertExists()
        openTab(R.string.tab_folders)
        tab(R.string.tab_folders).assertIsSelected()
        untilShown(hasText("Music"))
        openTab(R.string.tab_playlists)
        untilShown(hasText(string(R.string.playlist_new)))
    }

    @Test fun `an artist's page lists its songs, and plays from them`() = screens {
        start()
        openTab(R.string.tab_artists)
        untilShown(hasText("Ana"))
        text("Ana").performClick()
        untilShown(hasText(string(R.string.action_play_all)))
        step(600)
        compose.onNode(hasText("Song c")).assertDoesNotExist()
        compose.onNode(hasText("Song b") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).performClick()
        until("b playing") { player.isPlaying && player.currentKey == "b" }
        assertEquals(listOf("a", "b"), player.keys)
        assertEveryButtonNamed()
    }

    @Test fun `the player's header says where the list is from, and leads back there`() = screens {
        start()
        openTab(R.string.tab_artists)
        untilShown(hasText("Ana"))
        text("Ana").performClick()
        untilShown(hasText(string(R.string.action_play_all)))
        step(600)
        compose.onNode(hasText("Song b") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).performClick()
        until("b playing") { player.isPlaying && player.currentKey == "b" }
        step(1_000)
        // Back to the tabs, then the full player.
        back()
        openPlayerByTap()
        untilShown(hasClickLabel(string(R.string.player_go_to_list)))
        step(600)
        compose.onNode(hasClickLabel(string(R.string.player_go_to_list)) and hasText("Ana", substring = true)).performClick()
        step(1_500)
        // The artist's page is open again.
        untilShown(hasText(string(R.string.action_play_all)))
        untilGone(hasContentDescription(string(R.string.player_seek)))
    }

    // Search.

    @Test fun `search finds songs by name, and a result plays`() = screens {
        start()
        compose.onNode(hasContentDescription(string(R.string.tab_search))).performClick()
        untilShown(hasSetTextAction())
        step(600)
        compose.onNode(hasSetTextAction()).performTextInput("song c")
        step(800)
        untilShown(hasText("Song c") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
        compose.onNode(hasText("Song a") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).assertDoesNotExist()
        compose.onNode(hasText("Song c") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).performClick()
        until("c playing") { player.isPlaying && player.currentKey == "c" }
        assertEveryButtonNamed()
    }

    @Test fun `search's clear button empties the field`() = screens {
        start()
        compose.onNode(hasContentDescription(string(R.string.tab_search))).performClick()
        untilShown(hasSetTextAction())
        step(600)
        compose.onNode(hasSetTextAction()).performTextInput("ana")
        step(600)
        compose.onNode(hasContentDescription(string(R.string.search_clear))).performClick()
        step(600)
        compose.onNode(hasContentDescription(string(R.string.search_clear))).assertDoesNotExist()
    }

    // The sidebar's pages.

    @Test fun `the equalizer's switch turns it on, and a preset sets its bands`() = screens {
        start()
        openSidebarPage(R.string.eq_title)
        untilShown(hasText(string(R.string.eq_preamp)))
        val switch = compose.onNode(hasContentDescription(string(R.string.eq_title)) and isToggleable())
        switch.assertIsOff()
        untilShown(hasText(string(R.string.eq_turn_on_hint)))
        switch.performClick()
        step(600)
        switch.assertIsOn()
        until("saved on") { eq().enabled }
        text(string(R.string.eq_preset_button, string(R.string.eq_preset_flat))).performClick()
        untilShown(hasText(string(R.string.eq_preset_bass_boost)))
        step(600)
        text(string(R.string.eq_preset_bass_boost)).performClick()
        step(600)
        until("bass boost") { eq().bands.first().gainDb > 0f }
        untilShown(hasText(string(R.string.eq_preset_button, string(R.string.eq_preset_bass_boost))))
        // Reset goes back to flat.
        text(string(R.string.eq_reset)).performClick()
        until("flat") { eq().bands.all { it.gainDb == 0f } }
        assertEveryButtonNamed()
    }

    @Test fun `about lists the app's facts and opens the licences`() = screens {
        start()
        openSidebarPage(R.string.about_title)
        untilShown(hasText(string(R.string.about_description)))
        assertEveryButtonNamed()
        text(string(R.string.about_licenses)).performClick()
        step(1_000)
        // The licences page, over About.
        untilGone(hasText(string(R.string.about_description)))
        text(string(R.string.about_licenses)).assertExists()
        assertEveryButtonNamed()
    }

    @Test fun `support opens from the sidebar, and back returns to the library`() = screens {
        start()
        openSidebarPage(R.string.support_title)
        untilGone(hasText("Song a"))
        assertEveryButtonNamed()
        back()
        untilShown(hasText("Song a"))
    }

    // Every control named, on the screens a listener uses most.

    @Test fun `the library, mini player and full player name every control`() = screens {
        start()
        assertEveryButtonNamed()
        text("Song a").performClick()
        until("playing") { player.isPlaying }
        step(1_000)
        assertEveryButtonNamed()
        openPlayerByTap()
        untilShown(hasContentDescription(string(R.string.player_seek)))
        step(600)
        assertEveryButtonNamed()
    }

    @Test fun `the playlists tab names every control`() = screens {
        start()
        runBlocking { h.app.playlistRepository.create("Road", listOf("a")) }
        openTab(R.string.tab_playlists)
        untilShown(hasText("Road"))
        assertEveryButtonNamed()
        text("Road").performClick()
        untilShown(hasContentDescription(string(R.string.playlist_options)))
        step(600)
        assertEveryButtonNamed()
    }

    @Test fun `the sidebar names every item`() = screens {
        start()
        compose.onNode(hasContentDescription(string(R.string.top_bar_open_menu))).performClick()
        step(800)
        for (t in listOf(R.string.eq_title, R.string.settings_title, R.string.about_title, R.string.support_title)) text(string(t)).assertExists()
        assertEveryButtonNamed()
    }

    private fun AppScreens.eq() = runBlocking { h.app.equalizerRepository.current.first().second.settings }
}

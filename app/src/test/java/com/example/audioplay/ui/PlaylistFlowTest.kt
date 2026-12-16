package com.example.audioplay.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.playback.MEDIA3_AUDIO
import com.example.audioplay.playback.MEDIA3_CLOCK
import com.example.audioplay.playback.PacedAudioTrack
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Playlists as a listener makes and edits them: new, add songs (from a
 * song's options), play, remove with Undo, move, rename, delete.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO], qualifiers = PHONE)
class PlaylistFlowTest {

    @get:Rule val compose = createEmptyComposeRule()
    private val app = AppScreens(compose)

    @After fun tearDown() = app.close()

    private fun screens(test: AppScreens.() -> Unit) = app.test()

    /** Songs a..d in the library, and [lists] made before the app opens (name to song keys). */
    private fun AppScreens.start(vararg lists: Pair<String, List<String>>) {
        songs("a", "b", "c", "d")
        runBlocking { lists.forEach { (name, keys) -> h.app.playlistRepository.create(name, keys) } }
        open()
        untilShown(hasText("Song a"))
    }

    /** Opens playlist [name] from the Playlists tab. */
    private fun AppScreens.openPlaylist(name: String) {
        openTab(R.string.tab_playlists)
        untilShown(hasText(name))
        text(name).performClick()
        untilShown(hasContentDescription(string(R.string.playlist_options)))
        step(600)
    }

    /** A song's row on a playlist page (its row has the move actions). */
    private fun AppScreens.entry(key: String) =
        compose.onNode(hasText("Song $key") and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))

    // Making one.

    @Test fun `with no playlists the tab says how to make one`() = screens {
        start()
        openTab(R.string.tab_playlists)
        untilShown(hasText(string(R.string.playlist_list_empty)))
    }

    @Test fun `new playlist asks a name, makes it empty, and opens it`() = screens {
        start()
        openTab(R.string.tab_playlists)
        text(string(R.string.playlist_new)).performClick()
        nameIt("Road trip", R.string.action_create)
        until("made") { playlists() == mapOf("Road trip" to emptyList<String>()) }
        untilShown(hasText(string(R.string.playlist_empty)))
        compose.onNode(hasContentDescription(string(R.string.playlist_options))).assertExists()
    }

    @Test fun `a blank name can't be saved`() = screens {
        start()
        openTab(R.string.tab_playlists)
        text(string(R.string.playlist_new)).performClick()
        untilShown(hasSetTextAction())
        step(300)
        text(string(R.string.action_create)).assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("   ")
        step(200)
        text(string(R.string.action_create)).assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement(" x ")
        step(200)
        text(string(R.string.action_create)).assertIsEnabled()
        text(string(R.string.action_cancel)).performClick()
        step(600)
        assertEquals(emptyMap<String, List<String>>(), playlists())
    }

    // Adding songs.

    @Test fun `add to playlist from a song's options adds it to the playlist picked`() = screens {
        start("Road" to listOf("a"), "Gym" to emptyList())
        songOption("c", R.string.song_add_to_playlist)
        untilShown(hasText("Gym"))
        step(600)
        text("Gym").performClick()
        until("added") { playlists()["Gym"] == listOf("c") }
        untilShown(hasText(string(R.string.song_added_to, "Gym")))
        assertEquals(listOf("a"), playlists()["Road"])
    }

    @Test fun `a song added twice is in the playlist twice`() = screens {
        start("Road" to listOf("a"))
        songOption("a", R.string.song_add_to_playlist)
        untilShown(hasText("Road"))
        step(600)
        text("Road").performClick()
        until("added") { playlists()["Road"] == listOf("a", "a") }
    }

    @Test fun `add to playlist's new playlist makes one with the song in it`() = screens {
        start()
        songOption("b", R.string.song_add_to_playlist)
        untilShown(hasText(string(R.string.playlist_new)))
        step(600)
        text(string(R.string.playlist_new)).performClick()
        nameIt("Fresh", R.string.action_create)
        until("made") { playlists() == mapOf("Fresh" to listOf("b")) }
    }

    // Playing one.

    @Test fun `tapping a song on a playlist plays the playlist, in its order, from that song`() = screens {
        start("Road" to listOf("c", "a", "d"))
        openPlaylist("Road")
        entry("a").performClick()
        until("a playing") { player.isPlaying && player.currentKey == "a" }
        assertEquals(listOf("c", "a", "d"), player.keys)
    }

    @Test fun `play all plays the playlist from its first song`() = screens {
        start("Road" to listOf("c", "a", "d"))
        openPlaylist("Road")
        text(string(R.string.action_play_all)).performClick()
        until("c playing") { player.isPlaying && player.currentKey == "c" }
        assertEquals(listOf("c", "a", "d"), player.keys)
        assertTrue(!player.shuffleModeEnabled)
    }

    @Test fun `shuffle plays the playlist shuffled`() = screens {
        start("Road" to listOf("c", "a", "d"))
        openPlaylist("Road")
        compose.onNode(hasText(string(R.string.action_shuffle)) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).performClick()
        until("playing") { player.isPlaying }
        assertTrue(player.shuffleModeEnabled)
        assertEquals(setOf("c", "a", "d"), player.keys.toSet())
    }

    // Editing one.

    @Test fun `remove from playlist takes the song out, and undo puts it back`() = screens {
        start("Road" to listOf("a", "b", "c"))
        openPlaylist("Road")
        songOption("b", string(R.string.song_remove_from_playlist, "Road"))
        until("removed") { playlists()["Road"] == listOf("a", "c") }
        untilShown(hasText(string(R.string.song_removed_from, "Road")))
        undo()
        until("back") { playlists()["Road"] == listOf("a", "b", "c") }
    }

    @Test fun `move down, move up, move to top and to bottom reorder the playlist`() = screens {
        start("Road" to listOf("a", "b", "c", "d"))
        openPlaylist("Road")
        entry("a").performCustomAccessibilityActionWithLabel(string(R.string.reorder_move_down))
        until("a after b") { playlists()["Road"] == listOf("b", "a", "c", "d") }
        step(300)
        entry("c").performCustomAccessibilityActionWithLabel(string(R.string.reorder_move_up))
        until("c before a") { playlists()["Road"] == listOf("b", "c", "a", "d") }
        step(300)
        entry("d").performCustomAccessibilityActionWithLabel(string(R.string.reorder_move_to_top))
        until("d first") { playlists()["Road"] == listOf("d", "b", "c", "a") }
        step(300)
        entry("b").performCustomAccessibilityActionWithLabel(string(R.string.reorder_move_to_bottom))
        until("b last") { playlists()["Road"] == listOf("d", "c", "a", "b") }
    }

    @Test fun `rename from the playlist's menu renames it, and the page shows the new name`() = screens {
        start("Road" to listOf("a"))
        openPlaylist("Road")
        compose.onNode(hasContentDescription(string(R.string.playlist_options))).performClick()
        step(400)
        menuItem(string(R.string.action_rename)).performClick()
        step(400)
        nameIt("Long road", R.string.action_rename)
        until("renamed") { playlists().keys == setOf("Long road") }
        untilShown(hasText("Long road"))
    }

    @Test fun `delete from the playlist's menu asks, then deletes it and goes back`() = screens {
        start("Road" to listOf("a"))
        openPlaylist("Road")
        compose.onNode(hasContentDescription(string(R.string.playlist_options))).performClick()
        step(400)
        menuItem(string(R.string.playlist_delete)).performClick()
        untilShown(hasText(string(R.string.playlist_delete_title, "Road")))
        step(300)
        text(string(R.string.action_delete)).performClick()
        until("deleted") { playlists().isEmpty() }
        untilShown(hasText(string(R.string.playlist_list_empty)))
    }

    @Test fun `cancelling a delete keeps the playlist`() = screens {
        start("Road" to listOf("a"))
        openTab(R.string.tab_playlists)
        untilShown(hasText("Road"))
        compose.onNode(hasContentDescription(string(R.string.common_options_for, "Road"))).performClick()
        step(400)
        menuItem(string(R.string.playlist_delete)).performClick()
        untilShown(hasText(string(R.string.playlist_delete_title, "Road")))
        step(300)
        text(string(R.string.action_cancel)).performClick()
        step(600)
        assertEquals(mapOf("Road" to listOf("a")), playlists())
    }

    @Test fun `a playlist row's menu plays it`() = screens {
        start("Road" to listOf("b", "a"))
        openTab(R.string.tab_playlists)
        untilShown(hasText("Road"))
        compose.onNode(hasContentDescription(string(R.string.common_options_for, "Road"))).performClick()
        step(400)
        menuItem(string(R.string.action_play_all)).performClick()
        until("b playing") { player.isPlaying && player.currentKey == "b" }
        assertEquals(listOf("b", "a"), player.keys)
    }

    @Test fun `the Favorite list shows the songs marked favourite`() = screens {
        start()
        songOption("c", R.string.song_add_favorite)
        until("favourite") { favorites() == setOf("c") }
        untilShown(hasText(string(R.string.song_added_favorite)))
        openTab(R.string.tab_playlists)
        untilShown(hasText(string(R.string.tab_favorites)))
        compose.onNode(hasText(string(R.string.tab_favorites)) and hasText(compose.res(R.plurals.count_songs, 1))).performClick()
        step(800)
        untilShown(hasContentDescription(string(R.string.common_options_for, "Song c")))
        compose.onNode(hasContentDescription(string(R.string.common_options_for, "Song a"))).assertDoesNotExist()
    }
}

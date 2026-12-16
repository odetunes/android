package com.example.audioplay.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.data.db.song
import com.example.audioplay.playback.MEDIA3_AUDIO
import com.example.audioplay.playback.MEDIA3_CLOCK
import com.example.audioplay.playback.PacedAudioTrack
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * What the library lists: a song excluded and included again, a folder
 * excluded or shown alone from the Folder tab, and the rules undone from
 * Settings → Include & exclude.
 */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO], qualifiers = PHONE)
class IncludeExcludeFlowTest {

    @get:Rule val compose = createEmptyComposeRule()
    private val app = AppScreens(compose)

    @After fun tearDown() = app.close()

    private fun screens(test: AppScreens.() -> Unit) = app.test()

    /** a, b in Music/; p in Podcasts/. */
    private fun AppScreens.start() {
        songs("a", "b")
        h.putRows(listOf(song("p", title = "Song p", folder = "Podcasts/", mediaStoreId = null, documentUri = h.wav("p", 60).toString(), durationMs = 60_000)))
        open()
        untilShown(hasText("Song a"))
        untilShown(hasText("Song p"))
    }

    private fun AppScreens.libraryShows(vararg keys: String) {
        for (k in listOf("a", "b", "p")) {
            val row = compose.onNode(hasText("Song $k") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
            if (k in keys) row.assertExists() else row.assertDoesNotExist()
        }
    }

    private fun AppScreens.openIncludeExclude() {
        // The last change's snackbar (with Undo) times out first.
        untilGone(hasText(string(R.string.action_undo)), 30_000)
        compose.onNode(hasContentDescription(string(R.string.top_bar_open_menu))).performClick()
        step(800)
        text(string(R.string.settings_title)).performClick()
        untilShown(hasText(string(R.string.settings_include_exclude_title)))
        step(600)
        scrollTo(text(string(R.string.settings_include_exclude_title))).performClick()
        untilShown(hasText(string(R.string.include_only_title)))
        step(600)
    }

    private fun AppScreens.folderMenu(name: String, item: Int) {
        openTab(R.string.tab_folders)
        untilShown(hasContentDescription(string(R.string.common_options_for, name)))
        compose.onNode(hasContentDescription(string(R.string.common_options_for, name))).performClick()
        step(400)
        menuItem(string(item)).performClick()
        step(800)
    }

    private fun AppScreens.backToLibrary() {
        repeat(2) {
            if (compose.onAllNodes(hasContentDescription(string(R.string.action_back))).fetchSemanticsNodes().isNotEmpty()) {
                compose.onAllNodes(hasContentDescription(string(R.string.action_back)))[0].performClick()
                step(800)
            }
        }
        openTab(R.string.tab_library)
    }

    @Test fun `an excluded song is listed under Exclude, and Include again brings it back`() = screens {
        start()
        songOption("b", R.string.song_exclude)
        until("excluded") { excluded() == setOf("b") }
        openIncludeExclude()
        // Listed there, with no "None".
        untilShown(hasContentDescription(string(R.string.common_options_for, "Song b")))
        text(string(R.string.include_none)).assertDoesNotExist()
        songOption("b", R.string.song_include_again)
        until("included") { excluded().isEmpty() }
        untilShown(hasText(string(R.string.include_none)))
        backToLibrary()
        untilShown(hasText("Song b"))
    }

    @Test fun `excluding a folder from the Folder tab leaves its songs out, and removing the rule brings them back`() = screens {
        start()
        folderMenu("Music", R.string.folder_exclude)
        until("rule") { rules() == listOf("Music/" to false) }
        untilShown(hasText(string(R.string.folder_excluded, "Music")))
        openTab(R.string.tab_library)
        untilGone(hasText("Song a"))
        libraryShows("p")

        openIncludeExclude()
        val remove = SemanticsMatcher("removes a folder") { node ->
            val names = if (androidx.compose.ui.semantics.SemanticsProperties.ContentDescription in node.config) node.config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription] else emptyList()
            names.any { it.startsWith(string(R.string.include_remove_folder, "")) }
        }
        untilShown(remove)
        compose.onNode(remove).performClick()
        until("no rule") { rules().isEmpty() }
        backToLibrary()
        untilShown(hasText("Song a"))
        libraryShows("a", "b", "p")
    }

    @Test fun `show only this folder lists that folder's songs alone, and undo lists them all again`() = screens {
        start()
        folderMenu("Podcasts", R.string.folder_show_only)
        until("rule") { rules() == listOf("Podcasts/" to true) }
        untilShown(hasText(string(R.string.folder_showing_only, "Podcasts")))
        undo()
        until("no rule") { rules().isEmpty() }
        openTab(R.string.tab_library)
        libraryShows("a", "b", "p")
    }

    @Test fun `the song length row opens its choices`() = screens {
        start()
        openIncludeExclude()
        scrollTo(text(string(R.string.include_song_length))).performClick()
        untilShown(hasText(string(R.string.include_length_message)))
        text(string(R.string.include_shortest)).assertExists()
        text(string(R.string.include_longest)).assertExists()
        assertEveryButtonNamed()
    }

    @Test fun `include and exclude names every control`() = screens {
        start()
        folderMenu("Music", R.string.folder_exclude)
        until("rule") { rules().isNotEmpty() }
        openIncludeExclude()
        assertEveryButtonNamed()
        assertEquals(listOf("Music/" to false), rules())
    }

    /** The folder rules saved: folder to include (true) or exclude (false). */
    private fun AppScreens.rules(): List<Pair<String, Boolean>> =
        h.app.database.openHelper.readableDatabase.query("SELECT folder, include FROM folder_rules ORDER BY folder").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0) to (c.getInt(1) != 0)) }
        }
}

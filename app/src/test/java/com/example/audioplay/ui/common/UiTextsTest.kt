package com.example.audioplay.ui.common

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.data.ArtworkColors
import com.example.audioplay.data.Crossfade
import com.example.audioplay.data.LockScreenButtons
import com.example.audioplay.data.MiniPlayerStyle
import com.example.audioplay.data.SeekStep
import com.example.audioplay.data.SongPrivacy
import com.example.audioplay.data.SortField
import com.example.audioplay.data.UiText
import com.example.audioplay.data.VolumeLevelling
import com.example.audioplay.ui.settings.restoredMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Texts decided in plain logic, put into the app's language where shown; and each choice's name. */
@RunWith(AndroidJUnit4::class)
class UiTextsTest {

    @get:Rule val compose = createComposeRule()

    private val res = ApplicationProvider.getApplicationContext<Context>().resources

    @Test fun `the user's own words are shown as they are`() {
        assertEquals("Road trip %1\$s", UiText.Plain("Road trip %1\$s").resolve(res))
        assertEquals("", UiText.Plain("").resolve(res))
    }

    @Test fun `the app's text is looked up, with its arguments filled in`() {
        assertEquals("Queue", UiText.Res(R.string.tab_queue).resolve(res))
        assertEquals("Top 50", UiText.Res(R.string.list_top, listOf(50)).resolve(res))
    }

    @Test fun `an argument that is itself a text is looked up too`() {
        assertEquals("Removed from Queue", UiText.Res(R.string.song_removed_from, listOf(UiText.Res(R.string.tab_queue))).resolve(res))
        assertEquals("Removed from Mix", UiText.Res(R.string.song_removed_from, listOf(UiText.Plain("Mix"))).resolve(res))
    }

    @Test fun `a count takes its plural, with the number written out`() {
        assertEquals("1 song", UiText.Count(R.plurals.count_songs, 1).resolve(res))
        assertEquals("0 songs", UiText.Count(R.plurals.count_songs, 0).resolve(res))
        assertEquals("1,248 songs", UiText.Count(R.plurals.count_songs, 1248).resolve(res))
    }

    @Test fun `a restore says how many of its songs aren't on this phone, if any`() {
        assertEquals("Backup restored.", restoredMessage(0).resolve(res))
        assertEquals("Backup restored. 1 of its songs isn't on this phone.", restoredMessage(1).resolve(res))
        assertEquals("Backup restored. 12 of its songs aren't on this phone.", restoredMessage(12).resolve(res))
    }

    @Test fun `every choice has its name in the app's language`() {
        val labels = mutableMapOf<String, String>()
        compose.setContent {
            SortField.entries.forEach { labels["sort.$it"] = it.label }
            MiniPlayerStyle.entries.forEach { labels["mini.$it"] = it.label }
            ArtworkColors.entries.forEach { labels["art.$it"] = it.label }
            LockScreenButtons.entries.forEach { labels["lock.$it"] = it.label }
            VolumeLevelling.entries.forEach { labels["level.$it"] = it.label }
            SongPrivacy.entries.forEach { labels["privacy.$it"] = it.label }
            Crossfade.entries.forEach { labels["fade.$it"] = it.label }
            SeekStep.entries.forEach { labels["seek.$it"] = it.label }
        }
        compose.waitForIdle()
        assertEquals("Alphabetical", labels["sort.ALPHABETICAL"])
        assertEquals("Card", labels["mini.CARD"])
        assertEquals("Whole app", labels["art.APP"])
        assertEquals("Off", labels["art.OFF"])
        assertEquals("Repeat and close", labels["lock.REPEAT_CLOSE"])
        assertEquals("Per album", labels["level.ALBUM"])
        assertEquals("Hidden while locked", labels["privacy.HIDE_WHILE_LOCKED"])
        assertEquals("Off", labels["fade.OFF"])
        assertEquals("2 seconds", labels["fade.S2"])
        assertEquals("12 seconds", labels["fade.S12"])
        assertEquals("5 seconds", labels["seek.S5"])
        assertEquals("30 seconds", labels["seek.S30"])
        // None blank, and the choices of one setting all tell apart.
        assertTrue(labels.values.none { it.isBlank() })
        for (prefix in listOf("sort", "mini", "art", "lock", "level", "privacy", "fade", "seek")) {
            val names = labels.filterKeys { it.startsWith("$prefix.") }.values
            assertEquals(prefix, names.size, names.toSet().size)
        }
    }
}

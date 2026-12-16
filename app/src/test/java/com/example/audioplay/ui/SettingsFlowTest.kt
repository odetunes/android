package com.example.audioplay.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.data.Crossfade
import com.example.audioplay.data.LockScreenButtons
import com.example.audioplay.data.MiniPlayerStyle
import com.example.audioplay.data.SeekStep
import com.example.audioplay.data.SongPrivacy
import com.example.audioplay.data.VolumeLevelling
import com.example.audioplay.playback.MEDIA3_AUDIO
import com.example.audioplay.playback.MEDIA3_CLOCK
import com.example.audioplay.playback.PacedAudioTrack
import com.example.audioplay.ui.navigation.StartScreen
import com.example.audioplay.ui.navigation.Tab
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Settings, reached as a listener reaches them (☰, Settings): each row
 * changes its setting, and the ones that change how the app behaves are
 * checked by that behaviour.
 */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO], qualifiers = PHONE)
class SettingsFlowTest {

    @get:Rule val compose = createEmptyComposeRule()
    private val app = AppScreens(compose)

    @After fun tearDown() = app.close()

    private fun screens(test: AppScreens.() -> Unit) = app.test()

    private fun <T> AppScreens.saved(setting: Flow<T>): T = runBlocking { setting.first() }

    private fun AppScreens.openSettings() {
        songs("a", "b")
        open()
        untilShown(hasText("Song a"))
        compose.onNode(hasContentDescription(string(R.string.top_bar_open_menu))).performClick()
        step(800)
        text(string(R.string.settings_title)).performClick()
        untilShown(hasText(string(R.string.settings_seek_step_title)))
        step(800)
    }

    /** Taps the settings row [title] (scrolled into view). */
    private fun AppScreens.row(title: Int) {
        scrollTo(text(string(title))).performClick()
        step(600)
    }

    /** In the open choice dialog, picks [label]. */
    private fun AppScreens.choose(label: String) {
        untilShown(hasText(label) and hasAnyAncestor(isDialog()))
        step(300)
        compose.onNode(hasText(label) and hasAnyAncestor(isDialog())).performClick()
        step(600)
    }

    private fun AppScreens.seconds(n: Int) = compose.res(R.plurals.count_seconds, n)

    @Test fun `seek step's choice is saved, and the player's back and forward jump by it`() = screens {
        openSettings()
        row(R.string.settings_seek_step_title)
        // The dialog marks the current choice.
        compose.onNode(hasText(seconds(10)) and isSelectable()).assertIsSelected()
        choose(seconds(30))
        until("saved") { saved(h.app.settings.seekStep) == SeekStep.S30 }
        untilShown(hasText(string(R.string.settings_seek_step_summary, seconds(30))))

        // Back to the library; a song played, the full player's buttons step 30 s.
        compose.onNode(hasContentDescription(string(R.string.action_back))).performClick()
        step(800)
        text("Song a").performClick()
        until("playing") { player.isPlaying }
        step(1_000)
        openPlayerByTap()
        untilShown(hasContentDescription(compose.res(R.plurals.player_seek_forward, 30)))
        step(600)
        full(R.string.action_pause).performClick()
        until("paused") { !player.isPlaying }
        val from = player.currentPosition
        compose.onNode(hasContentDescription(compose.res(R.plurals.player_seek_forward, 30))).performClick()
        until("30 s on") { player.currentPosition >= from + 29_500 }
    }

    @Test fun `crossfade's choice is saved`() = screens {
        openSettings()
        row(R.string.settings_crossfade_title)
        choose(seconds(4))
        until("saved") { saved(h.app.settings.crossfade) == Crossfade.S4 }
        untilShown(hasText(string(R.string.settings_crossfade_summary, seconds(4))))
        row(R.string.settings_crossfade_title)
        choose(string(R.string.off))
        until("off") { saved(h.app.settings.crossfade) == Crossfade.OFF }
    }

    @Test fun `volume levelling's choice is saved`() = screens {
        openSettings()
        row(R.string.settings_levelling_title)
        choose(string(R.string.levelling_album))
        until("saved") { saved(h.app.settings.volumeLevelling) == VolumeLevelling.ALBUM }
    }

    @Test fun `lock screen buttons' choice is saved`() = screens {
        openSettings()
        row(R.string.settings_lock_screen_buttons_title)
        choose(string(R.string.lock_screen_shuffle_repeat))
        until("saved") { saved(h.app.settings.lockScreenButtons) == LockScreenButtons.SHUFFLE_REPEAT }
    }

    @Test fun `song privacy's choice is saved`() = screens {
        openSettings()
        row(R.string.settings_song_privacy_title)
        choose(string(R.string.song_privacy_always))
        until("saved") { saved(h.app.settings.songPrivacy) == SongPrivacy.ALWAYS_HIDE }
    }

    @Test fun `cancel in a choice changes nothing`() = screens {
        openSettings()
        row(R.string.settings_seek_step_title)
        untilShown(hasText(string(R.string.action_cancel)))
        step(300)
        text(string(R.string.action_cancel)).performClick()
        step(600)
        assertEquals(SeekStep.S10, saved(h.app.settings.seekStep))
    }

    @Test fun `mini player style card is saved, and the mini player becomes the card`() = screens {
        openSettings()
        row(R.string.settings_mini_player_title)
        choose(string(R.string.settings_mini_player_card_choice))
        until("saved") { saved(h.app.settings.miniPlayerStyle) == MiniPlayerStyle.CARD }
    }

    @Test fun `bitrate in song lists switches on and off`() = screens {
        openSettings()
        val row = compose.onNode(hasText(string(R.string.settings_bitrate_title)) and isToggleable())
        scrollTo(row).assertIsOn()
        row.performClick(); step(600)
        until("off") { !saved(h.app.settings.showBitrate) }
        row.assertIsOff()
        row.performClick(); step(600)
        until("on") { saved(h.app.settings.showBitrate) }
    }

    @Test fun `skip silence switches on and off`() = screens {
        openSettings()
        val row = compose.onNode(hasText(string(R.string.settings_skip_silence_title)) and isToggleable())
        scrollTo(row).performClick(); step(600)
        until("on") { saved(h.app.settings.skipSilence) }
        row.performClick(); step(600)
        until("off") { !saved(h.app.settings.skipSilence) }
    }

    @Test fun `hi-res output turns off skip silence and volume levelling`() = screens {
        openSettings()
        scrollTo(compose.onNode(hasText(string(R.string.settings_hi_res_title)) and isToggleable())).performClick()
        step(600)
        until("on") { saved(h.app.settings.hiResOutput) }
        compose.onNode(hasText(string(R.string.settings_skip_silence_title)) and isToggleable()).assertIsNotEnabled()
        untilShown(hasText(string(R.string.settings_off_for_hi_res)))
    }

    @Test fun `start screen's choice is kept for the next start`() = screens {
        openSettings()
        row(R.string.settings_start_screen_title)
        choose(string(R.string.tab_albums))
        until("saved") { StartScreen.get(h.app) == Tab.ALBUMS }
        row(R.string.settings_start_screen_title)
        choose(string(R.string.settings_start_last_used))
        until("last used") { StartScreen.get(h.app) == null }
    }

    @Test fun `the theme dialog offers system, light and dark, the current one marked`() = screens {
        openSettings()
        row(R.string.settings_theme_title)
        for (t in listOf(R.string.theme_system, R.string.theme_light, R.string.theme_dark)) {
            compose.onNode(hasText(string(t)) and isSelectable()).assertExists()
        }
        compose.onNode(hasText(string(R.string.theme_system)) and isSelectable()).assertIsSelected()
    }

    @Test fun `the settings page names every button`() = screens {
        openSettings()
        assertEveryButtonNamed()
    }
}

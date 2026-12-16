package com.example.audioplay.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingKeysTest {

    @Test
    fun knownSettingsAreOfTheirOwnKind() {
        assertTrue(SettingKeys.isText(SettingKeys.CROSSFADE.name))
        assertTrue(SettingKeys.isSwitch(SettingKeys.LYRICS_ON.name))
    }

    @Test
    fun pauseOnUnplugIsASwitchSoBackupsRestoreIt() {
        assertTrue(SettingKeys.isSwitch("player.pauseOnUnplug"))
    }

    @Test
    fun aSettingIsNotTheOtherKind() {
        assertFalse(SettingKeys.isSwitch(SettingKeys.CROSSFADE.name))
        assertFalse(SettingKeys.isText(SettingKeys.LYRICS_ON.name))
    }

    @Test
    fun familyKeysAreText() {
        assertTrue(SettingKeys.isText(SettingKeys.SORT.key("LIBRARY").name))
        assertTrue(SettingKeys.isText("equalizer.speaker"))
        assertFalse(SettingKeys.isSwitch("view.ALBUMS"))
    }

    @Test
    fun aFamilyNeedsAnId() {
        assertFalse(SettingKeys.isText("sort."))
        assertFalse(SettingKeys.isText("sort"))
        assertFalse(SettingKeys.isText("sorting.LIBRARY"))
    }

    @Test
    fun unknownNamesAreNeither() {
        assertFalse(SettingKeys.isText("player.unknown"))
        assertFalse(SettingKeys.isSwitch("player.unknown"))
    }

    @Test
    fun everyTextSettingIsText() {
        listOf(
            SettingKeys.MINI_PLAYER_STYLE, SettingKeys.CARD_CORNER, SettingKeys.ARTWORK_COLORS, SettingKeys.VOLUME_LEVELLING,
            SettingKeys.CROSSFADE, SettingKeys.SEEK_STEP, SettingKeys.LOCK_SCREEN_BUTTONS, SettingKeys.SONG_PRIVACY,
        ).forEach {
            assertTrue(it.name, SettingKeys.isText(it.name))
            assertFalse(it.name, SettingKeys.isSwitch(it.name))
        }
    }

    @Test
    fun everySwitchIsASwitch() {
        listOf(
            SettingKeys.BARS_BLUR, SettingKeys.SHOW_BITRATE, SettingKeys.LOCK_HIDING, SettingKeys.LYRICS_ON,
            SettingKeys.SKIP_SILENCE, SettingKeys.PITCH_FOLLOWS_SPEED, SettingKeys.HI_RES_OUTPUT, SettingKeys.LOOP_TIP_SEEN,
        ).forEach {
            assertTrue(it.name, SettingKeys.isSwitch(it.name))
            assertFalse(it.name, SettingKeys.isText(it.name))
        }
    }

    @Test
    fun eachFamilyNamesItsKeysPrefixDotId() {
        assertTrue(SettingKeys.SORT.key("LIBRARY").name == "sort.LIBRARY")
        assertTrue(SettingKeys.VIEW.key("ALBUMS").name == "view.ALBUMS")
        assertTrue(SettingKeys.EQUALIZER.key("bt:Buds").name == "equalizer.bt:Buds")
        assertTrue(SettingKeys.isText("view.ALBUMS"))
        assertTrue(SettingKeys.isText("equalizer.bt:Buds"))
        // An id may hold dots of its own.
        assertTrue(SettingKeys.isText("equalizer.usb.DAC 2"))
    }

    @Test
    fun theStoredNamesStayAsTheyWere() {
        // Saved files and backups use these names: renaming one loses users' choices.
        val names = listOf(
            SettingKeys.MINI_PLAYER_STYLE.name to "miniPlayer.style", SettingKeys.CARD_CORNER.name to "miniPlayer.corner",
            SettingKeys.BARS_BLUR.name to "miniPlayer.blur", SettingKeys.SHOW_BITRATE.name to "songs.bitrate",
            SettingKeys.ARTWORK_COLORS.name to "player.artworkColors", SettingKeys.LOCK_HIDING.name to "library.lockHiding",
            SettingKeys.LYRICS_ON.name to "player.lyrics", SettingKeys.SKIP_SILENCE.name to "player.skipSilence",
            SettingKeys.PITCH_FOLLOWS_SPEED.name to "player.pitchFollowsSpeed", SettingKeys.HI_RES_OUTPUT.name to "player.hiResOutput",
            SettingKeys.VOLUME_LEVELLING.name to "player.volumeLevelling", SettingKeys.CROSSFADE.name to "player.crossfade",
            SettingKeys.SEEK_STEP.name to "player.seekStep", SettingKeys.LOCK_SCREEN_BUTTONS.name to "lockScreen.buttons",
            SettingKeys.SONG_PRIVACY.name to "systemControls.song", SettingKeys.LOOP_TIP_SEEN.name to "tips.abRepeat",
        )
        names.forEach { (actual, expected) -> assertTrue("$actual != $expected", actual == expected) }
    }
}

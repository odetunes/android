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
}

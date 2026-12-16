package com.example.audioplay.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.playback.eq.EqBand
import com.example.audioplay.playback.eq.EqSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Every setting: its default, kept once chosen, and what a damaged or foreign value reads as. */
@RunWith(AndroidJUnit4::class)
class SettingsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = Settings(context)

    @Before fun empty() = clearSettings(context)

    @Test fun `with nothing saved, every setting reads its default`() = runTest {
        assertEquals(MiniPlayerStyle.BAR, settings.miniPlayerStyle.first())
        assertEquals(LockScreenButtons.SHUFFLE_CLOSE, settings.lockScreenButtons.first())
        assertTrue(settings.barsBlur.first())
        assertEquals(ArtworkColors.PLAYER, settings.artworkColors.first())
        assertFalse(settings.lockHiding.first())
        assertTrue(settings.showBitrate.first())
        assertFalse(settings.pitchFollowsSpeed.first())
        assertEquals(SongPrivacy.SHOW, settings.songPrivacy.first())
        assertFalse(settings.loopTipSeen.first())
        assertFalse(settings.skipSilence.first())
        assertFalse(settings.hiResOutput.first())
        assertEquals(VolumeLevelling.OFF, settings.volumeLevelling.first())
        assertEquals(Crossfade.OFF, settings.crossfade.first())
        assertEquals(SeekStep.S10, settings.seekStep.first())
        assertEquals(CardCorner.BOTTOM_END, settings.cardCorner.first())
        assertFalse(settings.lyricsOn.first())
        assertEquals(SortOrder.DEFAULT, settings.sortOrder("LIBRARY", SortOrder.DEFAULT).first())
        assertEquals(ViewMode.GRID, settings.viewMode("ALBUMS", ViewMode.GRID).first())
        assertEquals(OutputEq(EqSettings.FLAT, own = true), settings.equalizer(AudioOutput.SPEAKER.key).first())
    }

    @Test fun `every choice is kept, and read back by a new Settings (as after a restart)`() = runTest {
        settings.setMiniPlayerStyle(MiniPlayerStyle.CARD)
        settings.setLockScreenButtons(LockScreenButtons.SHUFFLE_REPEAT)
        settings.setBarsBlur(false)
        settings.setArtworkColors(ArtworkColors.APP)
        settings.setLockHiding(true)
        settings.setShowBitrate(false)
        settings.setPitchFollowsSpeed(true)
        settings.setSongPrivacy(SongPrivacy.HIDE_WHILE_LOCKED)
        settings.setLoopTipSeen()
        settings.setSkipSilence(true)
        settings.setHiResOutput(true)
        settings.setVolumeLevelling(VolumeLevelling.ALBUM)
        settings.setCrossfade(Crossfade.S6)
        settings.setSeekStep(SeekStep.S30)
        settings.setCardCorner(CardCorner.TOP_START)
        settings.setLyricsOn(true)

        val again = Settings(context)
        assertEquals(MiniPlayerStyle.CARD, again.miniPlayerStyle.first())
        assertEquals(LockScreenButtons.SHUFFLE_REPEAT, again.lockScreenButtons.first())
        assertFalse(again.barsBlur.first())
        assertEquals(ArtworkColors.APP, again.artworkColors.first())
        assertTrue(again.lockHiding.first())
        assertFalse(again.showBitrate.first())
        assertTrue(again.pitchFollowsSpeed.first())
        assertEquals(SongPrivacy.HIDE_WHILE_LOCKED, again.songPrivacy.first())
        assertTrue(again.loopTipSeen.first())
        assertTrue(again.skipSilence.first())
        assertTrue(again.hiResOutput.first())
        assertEquals(VolumeLevelling.ALBUM, again.volumeLevelling.first())
        assertEquals(Crossfade.S6, again.crossfade.first())
        assertEquals(SeekStep.S30, again.seekStep.first())
        assertEquals(CardCorner.TOP_START, again.cardCorner.first())
        assertTrue(again.lyricsOn.first())
    }

    @Test fun `a switch turned back off reads off, not its default`() = runTest {
        settings.setLyricsOn(true)
        settings.setLyricsOn(false)
        assertFalse(settings.lyricsOn.first())
        settings.setBarsBlur(false)
        settings.setBarsBlur(true)
        assertTrue(settings.barsBlur.first())
    }

    @Test fun `each list keeps its own sort and view`() = runTest {
        val byDate = SortOrder(SortField.DATE_ADDED, ascending = false)
        settings.setSortOrder("LIBRARY", byDate)
        settings.setViewMode("ALBUMS", ViewMode.LIST)
        assertEquals(byDate, settings.sortOrder("LIBRARY", SortOrder.DEFAULT).first())
        assertEquals(SortOrder.DEFAULT, settings.sortOrder("ARTISTS", SortOrder.DEFAULT).first())
        assertEquals(ViewMode.LIST, settings.viewMode("ALBUMS", ViewMode.GRID).first())
        assertEquals(ViewMode.LIST, settings.viewMode("ARTISTS", ViewMode.LIST).first())
        // A list never chosen for reads the default it's asked with.
        assertEquals(ViewMode.GRID, settings.viewMode("ARTISTS", ViewMode.GRID).first())
    }

    @Test fun `every sort order is kept as it was`() = runTest {
        for (field in SortField.entries) for (ascending in listOf(true, false)) {
            val order = SortOrder(field, ascending)
            settings.setSortOrder("FOLDERS", order)
            assertEquals(order, settings.sortOrder("FOLDERS", SortOrder.DEFAULT).first())
        }
    }

    @Test fun `a saved value this version doesn't know reads as the default`() = runTest {
        // As a backup from another version, or a value of a choice since dropped.
        settings.putAll(
            text = mapOf(
                SettingKeys.MINI_PLAYER_STYLE.name to "FLOATING",
                SettingKeys.CROSSFADE.name to "S99",
                SettingKeys.SEEK_STEP.name to "",
                SettingKeys.SONG_PRIVACY.name to "show", // names are exact
                SettingKeys.SORT.key("LIBRARY").name to "SHUFFLED:asc",
                SettingKeys.VIEW.key("ALBUMS").name to "CAROUSEL",
                SettingKeys.EQUALIZER.key("speaker").name to "garbage",
            ),
            switches = emptyMap(),
        )
        assertEquals(MiniPlayerStyle.BAR, settings.miniPlayerStyle.first())
        assertEquals(Crossfade.OFF, settings.crossfade.first())
        assertEquals(SeekStep.S10, settings.seekStep.first())
        assertEquals(SongPrivacy.SHOW, settings.songPrivacy.first())
        assertEquals(SortOrder.DEFAULT, settings.sortOrder("LIBRARY", SortOrder.DEFAULT).first())
        assertEquals(ViewMode.GRID, settings.viewMode("ALBUMS", ViewMode.GRID).first())
        assertEquals(EqSettings.FLAT, settings.equalizer("speaker").first().settings)
    }

    @Test fun `a sort with no direction or too many parts reads as the default`() = runTest {
        for (damaged in listOf("ALPHABETICAL", "ALPHABETICAL:asc:x", ":asc", "")) {
            settings.putAll(mapOf(SettingKeys.SORT.key("LIBRARY").name to damaged), emptyMap())
            assertEquals(damaged, SortOrder.DEFAULT, settings.sortOrder("LIBRARY", SortOrder.DEFAULT).first())
        }
    }

    @Test fun `an output never tuned borrows the speaker's equalizer, and says so`() = runTest {
        val speaker = EqSettings(enabled = true, preampDb = -2f, bands = EqSettings.FLAT.bands.map { it.copy(gainDb = 3f) })
        settings.setEqualizer(AudioOutput.SPEAKER.key, speaker)
        assertEquals(OutputEq(speaker, own = false), settings.equalizer("bt:Buds").first())
        assertEquals(OutputEq(speaker, own = true), settings.equalizer(AudioOutput.SPEAKER.key).first())
    }

    @Test fun `an output tuned keeps its own equalizer, apart from the speaker's`() = runTest {
        val buds = EqSettings(enabled = true, preampDb = 1.5f, bands = listOf(EqBand(31, 6f), EqBand(62, -12f)))
        settings.setEqualizer("bt:Buds", buds)
        assertEquals(OutputEq(buds, own = true), settings.equalizer("bt:Buds").first())
        assertEquals(OutputEq(EqSettings.FLAT, own = true), settings.equalizer(AudioOutput.SPEAKER.key).first())
        // And the speaker changing later doesn't touch it.
        settings.setEqualizer(AudioOutput.SPEAKER.key, EqSettings.FLAT.copy(enabled = true))
        assertEquals(buds, settings.equalizer("bt:Buds").first().settings)
    }

    @Test fun `a backup's snapshot holds every saved setting by kind, and nothing unsaved`() = runTest {
        assertEquals(emptyMap<String, String>() to emptyMap<String, Boolean>(), settings.snapshot())
        settings.setCrossfade(Crossfade.S4)
        settings.setSortOrder("ALBUMS", SortOrder(SortField.DURATION, ascending = false))
        settings.setLyricsOn(true)
        settings.setBarsBlur(false)
        val (text, switches) = settings.snapshot()
        assertEquals(
            mapOf("player.crossfade" to "S4", "sort.ALBUMS" to "DURATION:desc"),
            text,
        )
        assertEquals(mapOf("player.lyrics" to true, "miniPlayer.blur" to false), switches)
    }

    @Test fun `a snapshot put back restores every setting it holds`() = runTest {
        settings.setSeekStep(SeekStep.S5)
        settings.setSkipSilence(true)
        settings.setEqualizer("usb:DAC", EqSettings.FLAT.copy(enabled = true, preampDb = -6f))
        settings.setViewMode("ARTISTS", ViewMode.GRID)
        val (text, switches) = settings.snapshot()
        clearSettings(context)
        assertEquals(SeekStep.S10, settings.seekStep.first())

        settings.putAll(text, switches)
        assertEquals(SeekStep.S5, settings.seekStep.first())
        assertTrue(settings.skipSilence.first())
        assertEquals(-6f, settings.equalizer("usb:DAC").first().settings.preampDb)
        assertEquals(ViewMode.GRID, settings.viewMode("ARTISTS", ViewMode.LIST).first())
    }

    @Test fun `a restore keeps the settings it doesn't name`() = runTest {
        settings.setCardCorner(CardCorner.TOP_END)
        settings.setLockHiding(true)
        settings.putAll(mapOf(SettingKeys.SEEK_STEP.name to "S15"), mapOf(SettingKeys.LYRICS_ON.name to true))
        assertEquals(CardCorner.TOP_END, settings.cardCorner.first())
        assertTrue(settings.lockHiding.first())
        assertEquals(SeekStep.S15, settings.seekStep.first())
        assertTrue(settings.lyricsOn.first())
    }

    @Test fun `a restore leaves out unknown settings and values of the wrong kind`() = runTest {
        settings.putAll(
            text = mapOf("player.unknown" to "x", SettingKeys.LYRICS_ON.name to "true", "sort." to "ALPHABETICAL:asc"),
            switches = mapOf("player.other" to true, SettingKeys.CROSSFADE.name to true),
        )
        assertEquals(emptyMap<String, String>() to emptyMap<String, Boolean>(), settings.snapshot())
        // Reading them back doesn't fail.
        assertFalse(settings.lyricsOn.first())
        assertEquals(Crossfade.OFF, settings.crossfade.first())
    }

    @Test fun `a setting's flow sends a change once, not repeats of the same value`() = runTest {
        val seen = mutableListOf<Crossfade>()
        val job = launch { settings.crossfade.toList(seen) }
        suspend fun until(value: Crossfade) {
            while (seen.lastOrNull() != value) Thread.sleep(5).also { yield() }
        }
        until(Crossfade.OFF)
        settings.setCrossfade(Crossfade.S2)
        until(Crossfade.S2)
        settings.setLyricsOn(true) // another setting: no new crossfade value
        settings.setCrossfade(Crossfade.S2) // the same again
        settings.setCrossfade(Crossfade.S12)
        until(Crossfade.S12)
        job.cancel()
        assertEquals(listOf(Crossfade.OFF, Crossfade.S2, Crossfade.S12), seen)
    }

    @Test fun `the bars' blur is kept under its first name, so older backups still apply`() = runTest {
        settings.putAll(emptyMap(), mapOf("miniPlayer.blur" to false))
        assertFalse(settings.barsBlur.first())
    }
}

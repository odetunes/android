package com.example.audioplay.ui.equalizer

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.AudioOutput
import com.example.audioplay.data.AudioOutputs
import com.example.audioplay.data.EqualizerRepository
import com.example.audioplay.data.Settings
import com.example.audioplay.data.UiText
import com.example.audioplay.data.clearSettings
import com.example.audioplay.data.db.testDatabase
import com.example.audioplay.playback.eq.EqPresets
import com.example.audioplay.playback.eq.EqSettings
import com.example.audioplay.ui.MainDispatcherRule
import com.example.audioplay.ui.make
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.AudioDeviceInfoBuilder

/** The equalizer screen: what it shows for the output in use, and what each change saves, for which output. */
@RunWith(AndroidJUnit4::class)
class EqualizerViewModelTest {

    @get:Rule val main = MainDispatcherRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = testDatabase()
    private val settings = Settings(context)
    private val outputs = AudioOutputs(context)
    private val repository = EqualizerRepository(settings, db, outputs)
    private val store = ViewModelStore()
    private lateinit var vm: EqualizerViewModel

    @Before fun fresh() {
        clearSettings(context)
        vm = store.make { EqualizerViewModel(repository, settings) }
    }

    @After fun close() {
        store.clear()
        db.close()
    }

    /** The screen showing: [EqualizerViewModel.state] runs while it's watched. */
    private fun TestScope.showing() = backgroundScope.launch { vm.state.collect {} }

    private suspend fun saved(output: String) = settings.equalizer(output).first()

    /** Plugs in wired headphones: sound goes there now. */
    private fun plugInHeadphones() {
        val headphones = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES).build()
        shadowOf(context.getSystemService(AudioManager::class.java)).setOutputDevices(listOf(headphones))
        outputs.refresh()
    }

    private fun unplug() {
        shadowOf(context.getSystemService(AudioManager::class.java)).setOutputDevices(emptyList())
        outputs.refresh()
    }

    @Test fun `it opens on the speaker, flat and off, with the built-in presets`() = runTest {
        showing()
        // (Its placeholder until read has no preset chosen: wait for the real state.)
        val state = vm.state.first { it.active != null }
        assertEquals(AudioOutput.SPEAKER, state.output)
        assertTrue(state.ownSettings)
        assertEquals(EqSettings.FLAT, state.settings)
        assertEquals(EqPresets.BUILT_IN, state.presets)
        assertEquals("builtin:flat", state.active?.key)
        assertFalse(state.hiResOutput)
    }

    @Test fun `a band moved shows at once and is saved`() = runTest {
        showing()
        vm.state.first()
        vm.setBand(0, 4.5f)
        assertEquals(4.5f, vm.state.first { it.settings.bands[0].gainDb == 4.5f }.settings.bands[0].gainDb)
        assertEquals(4.5f, settings.equalizer("speaker").first { it.settings.bands[0].gainDb == 4.5f }.settings.bands[0].gainDb)
        // The other bands as they were.
        assertTrue(saved("speaker").settings.bands.drop(1).all { it.gainDb == 0f })
    }

    @Test fun `gains and the preamp stay within the range`() = runTest {
        showing()
        vm.state.first()
        vm.setBand(9, 40f)
        vm.setBand(1, -40f)
        vm.setPreamp(-99f)
        val shown = vm.state.first { it.settings.preampDb != 0f }.settings
        assertEquals(EqSettings.MAX_GAIN_DB, shown.bands[9].gainDb)
        assertEquals(-EqSettings.MAX_GAIN_DB, shown.bands[1].gainDb)
        assertEquals(-EqSettings.MAX_GAIN_DB, shown.preampDb)
        assertEquals(shown, settings.equalizer("speaker").first { it.settings == shown }.settings)
    }

    @Test fun `a band that doesn't exist changes nothing`() = runTest {
        showing()
        vm.state.first()
        vm.setBand(10, 3f)
        vm.setBand(-1, 3f)
        assertEquals(EqSettings.FLAT.bands, vm.state.value.settings.bands)
    }

    @Test fun `many quick changes end saved as the last one (a slider dragged)`() = runTest {
        showing()
        vm.state.first()
        for (i in 1..60) vm.setBand(2, i / 10f)
        assertEquals(6f, settings.equalizer("speaker").first { it.settings.bands[2].gainDb == 6f }.settings.bands[2].gainDb)
        // Nothing older lands after it.
        assertEquals(6f, vm.state.first { it.settings.bands[2].gainDb == 6f }.settings.bands[2].gainDb)
        assertEquals(6f, saved("speaker").settings.bands[2].gainDb)
    }

    @Test fun `changes to different sliders all land`() = runTest {
        showing()
        vm.state.first()
        vm.setBand(0, 1f)
        vm.setBand(1, 2f)
        vm.setPreamp(-3f)
        vm.setEnabled(true)
        val all = settings.equalizer("speaker").first { it.settings.enabled }.settings
        assertEquals(listOf(1f, 2f), all.bands.take(2).map { it.gainDb })
        assertEquals(-3f, all.preampDb)
    }

    @Test fun `a change after the last one was saved builds on it (each slider's change is kept)`() = runTest {
        showing()
        vm.state.first()
        for (round in 1..20) {
            val a = round.toFloat() / 2
            vm.setBand(0, a)
            settings.equalizer("speaker").first { it.settings.bands[0].gainDb == a }
            vm.setBand(1, -a)
            val both = settings.equalizer("speaker").first { it.settings.bands[1].gainDb == -a }.settings
            assertEquals("round $round", a, both.bands[0].gainDb)
        }
    }

    @Test fun `once a change is saved and shown, a change saved elsewhere shows`() = runTest {
        showing()
        vm.state.first()
        vm.setBand(0, 2f)
        vm.state.first { it.settings.bands[0].gainDb == 2f }
        settings.equalizer("speaker").first { it.settings.bands[0].gainDb == 2f }
        // A restore comes from another screen, long after the save is shown.
        repeat(50) { Thread.sleep(5); yield() }
        // As a backup restore writes it.
        settings.setEqualizer("speaker", EqSettings.FLAT.copy(preampDb = -4f))
        val shown = vm.state.first { it.settings.preampDb == -4f }.settings
        assertEquals(0f, shown.bands[0].gainDb)
    }

    @Test fun `choosing a preset turns the equalizer on and shows it as chosen`() = runTest {
        showing()
        vm.state.first()
        val rock = EqPresets.BUILT_IN.first { it.key == "builtin:rock" }
        vm.apply(rock)
        val state = vm.state.first { it.active == rock }
        assertTrue(state.settings.enabled)
        assertEquals(rock.gainsDb, state.settings.bands.map { it.gainDb })
        assertTrue(settings.equalizer("speaker").first { it.settings.enabled }.settings.enabled)
        // A slider moved off it: Custom.
        vm.setBand(0, rock.gainsDb[0] + 1f)
        assertNull(vm.state.first { it.active == null }.active)
    }

    @Test fun `turning it off keeps the sliders`() = runTest {
        showing()
        vm.state.first()
        vm.apply(EqPresets.BUILT_IN.first { it.key == "builtin:vocal" })
        vm.setEnabled(false)
        val off = settings.equalizer("speaker").first { !it.settings.enabled && it.settings.bands[0].gainDb != 0f }.settings
        assertEquals(EqPresets.BUILT_IN.first { it.key == "builtin:vocal" }.gainsDb, off.bands.map { it.gainDb })
    }

    @Test fun `the sliders saved as a preset become a preset of the user's, and the chosen one`() = runTest {
        showing()
        vm.state.first()
        vm.setBand(0, 7f)
        vm.setBand(5, -5f)
        vm.state.first { it.settings.bands[5].gainDb == -5f }
        vm.saveAs(" Mine ")
        val state = vm.state.first { it.presets.size == EqPresets.BUILT_IN.size + 1 }
        val mine = state.presets.last()
        assertEquals(UiText.Plain("Mine"), mine.name)
        assertEquals(7f, mine.gainsDb[0])
        assertEquals(-5f, mine.gainsDb[5])
        assertEquals(mine, state.active)
    }

    @Test fun `a user preset is renamed and deleted, built-in ones stay`() = runTest {
        showing()
        vm.state.first()
        vm.setBand(3, 2f)
        vm.state.first { it.settings.bands[3].gainDb == 2f }
        vm.saveAs("Old")
        val old = vm.state.first { it.presets.size > EqPresets.BUILT_IN.size }.presets.last()
        vm.rename(old, "New")
        assertEquals(UiText.Plain("New"), vm.state.first { it.presets.last().name == UiText.Plain("New") }.presets.last().name)
        vm.delete(EqPresets.BUILT_IN.first())
        vm.delete(vm.state.value.presets.last())
        assertEquals(EqPresets.BUILT_IN, vm.state.first { it.presets.size == EqPresets.BUILT_IN.size }.presets)
        // The sliders are as they were.
        assertEquals(2f, vm.state.value.settings.bands[3].gainDb)
    }

    @Test fun `headphones never tuned show the speaker's settings, as borrowed`() = runTest {
        settings.setEqualizer("speaker", EqSettings.FLAT.copy(enabled = true, preampDb = -4f))
        showing()
        plugInHeadphones()
        val state = vm.state.first { it.output.key == "wired" && it.settings.preampDb == -4f }
        assertFalse(state.ownSettings)
        assertTrue(state.settings.enabled)
    }

    @Test fun `the first change to headphones saves under their own name, leaving the speaker's alone`() = runTest {
        settings.setEqualizer("speaker", EqSettings.FLAT.copy(enabled = true, preampDb = -4f))
        showing()
        plugInHeadphones()
        vm.state.first { it.output.key == "wired" && it.settings.preampDb == -4f }
        vm.setBand(0, 3f)
        // Shown as their own at once.
        assertTrue(vm.state.first { it.settings.bands[0].gainDb == 3f }.ownSettings)
        val wired = settings.equalizer("wired").first { it.own }.settings
        assertEquals(3f, wired.bands[0].gainDb)
        // Started from what they borrowed.
        assertEquals(-4f, wired.preampDb)
        assertTrue(wired.enabled)
        assertEquals(0f, saved("speaker").settings.bands[0].gainDb)
    }

    @Test fun `unplugged, the screen follows back to the speaker's own settings`() = runTest {
        showing()
        plugInHeadphones()
        vm.state.first { it.output.key == "wired" }
        vm.setBand(1, 6f)
        settings.equalizer("wired").first { it.settings.bands[1].gainDb == 6f }
        unplug()
        val speaker = vm.state.first { it.output == AudioOutput.SPEAKER }
        assertEquals(0f, speaker.settings.bands[1].gainDb)
        assertTrue(speaker.ownSettings)
    }

    @Test fun `a change made just before the output changed is saved to the output it was made for`() = runTest {
        showing()
        vm.state.first { it.output == AudioOutput.SPEAKER }
        vm.setBand(4, 5f)
        plugInHeadphones()
        assertEquals(5f, settings.equalizer("speaker").first { it.settings.bands[4].gainDb == 5f }.settings.bands[4].gainDb)
        val wired = vm.state.first { it.output.key == "wired" }
        // The headphones borrow the speaker's, now with the change.
        assertEquals(5f, vm.state.first { it.settings.bands[4].gainDb == 5f }.settings.bands[4].gainDb)
        assertFalse(wired.ownSettings)
        assertFalse(saved("wired").own)
    }

    @Test fun `with hi-res output on it says so, and can turn it off`() = runTest {
        settings.setHiResOutput(true)
        showing()
        assertTrue(vm.state.first { it.hiResOutput }.hiResOutput)
        vm.turnOffHiResOutput()
        assertFalse(vm.state.first { !it.hiResOutput }.hiResOutput)
        assertFalse(settings.hiResOutput.first())
    }
}

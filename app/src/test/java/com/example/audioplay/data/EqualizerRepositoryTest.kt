package com.example.audioplay.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.db.EqPresetEntity
import com.example.audioplay.data.db.testDatabase
import com.example.audioplay.playback.eq.EqBand
import com.example.audioplay.playback.eq.EqPresets
import com.example.audioplay.playback.eq.EqSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The user's equalizer presets, kept in the database beside the built-in ones. */
@RunWith(AndroidJUnit4::class)
class EqualizerRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = testDatabase()
    private val repo = EqualizerRepository(Settings(context), db, AudioOutputs(context))

    @After fun close() = db.close()

    private suspend fun userPresets() = repo.allPresets.first().drop(EqPresets.BUILT_IN.size)

    private val sliders = EqSettings(enabled = true, preampDb = -3f, bands = listOf(EqBand(31, 6f), EqBand(62, -1.5f), EqBand(125, 0f)))

    @Test fun `built-in presets come first, then the user's by name`() = runTest {
        repo.saveAs("rock", sliders)
        repo.saveAs("Bass", sliders)
        val all = repo.allPresets.first()
        assertEquals(EqPresets.BUILT_IN, all.take(EqPresets.BUILT_IN.size))
        assertEquals(listOf(UiText.Plain("Bass"), UiText.Plain("rock")), all.drop(EqPresets.BUILT_IN.size).map { it.name })
    }

    @Test fun `saving the sliders as a preset keeps the preamp and every band's gain`() = runTest {
        val id = repo.saveAs("  Mine ", sliders)
        val preset = userPresets().single()
        assertEquals("user:$id", preset.key)
        assertEquals(id, preset.userId)
        assertEquals(UiText.Plain("Mine"), preset.name)
        assertEquals(-3f, preset.preampDb)
        assertEquals(listOf(6f, -1.5f, 0f), preset.gainsDb)
    }

    @Test fun `a stored gain that isn't a number is skipped`() = runTest {
        db.eqPresets().insert(EqPresetEntity(name = "Odd", preampDb = 0f, gainsDb = "1.5,x,,-2", createdAtMs = 0))
        assertEquals(listOf(1.5f, -2f), userPresets().single().gainsDb)
    }

    @Test fun `renaming a user preset trims the name`() = runTest {
        repo.saveAs("Old", sliders)
        repo.rename(userPresets().single(), " New ")
        assertEquals(UiText.Plain("New"), userPresets().single().name)
    }

    @Test fun `deleting a user preset removes it`() = runTest {
        repo.saveAs("A", sliders)
        repo.saveAs("B", sliders)
        repo.delete(userPresets().first())
        assertEquals(listOf(UiText.Plain("B")), userPresets().map { it.name })
    }

    @Test fun `built-in presets can't be renamed or deleted`() = runTest {
        repo.saveAs("Mine", sliders)
        val builtIn = EqPresets.BUILT_IN.first()
        repo.rename(builtIn, "Renamed")
        repo.delete(builtIn)
        assertEquals(EqPresets.BUILT_IN, repo.allPresets.first().take(EqPresets.BUILT_IN.size))
        assertEquals(listOf(UiText.Plain("Mine")), userPresets().map { it.name })
    }
}

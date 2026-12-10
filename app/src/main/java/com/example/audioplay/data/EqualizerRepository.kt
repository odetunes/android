package com.example.audioplay.data

import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.EqPresetEntity
import com.example.audioplay.playback.eq.EqPreset
import com.example.audioplay.playback.eq.EqPresets
import com.example.audioplay.playback.eq.EqSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/**
 * The equalizer's settings (DataStore, followed live by the playback
 * service) and its presets (built-in ones in code, the user's in Room).
 */
class EqualizerRepository(
    private val settings: Settings,
    db: AppDatabase,
    private val outputs: AudioOutputs,
) {

    private val presets = db.eqPresets()

    /** Where sound is going now. */
    val output: StateFlow<AudioOutput> = outputs.current

    /** The equalizer for the current output; switches when the output does. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val current: Flow<Pair<AudioOutput, OutputEq>> =
        outputs.current.flatMapLatest { output -> settings.equalizer(output.key).map { output to it } }

    /** Built-in presets first, then the user's, by name. */
    val allPresets: Flow<List<EqPreset>> = presets.observeAll().map { rows ->
        EqPresets.BUILT_IN + rows.map { it.toPreset() }
    }

    /** Saves [value] as [output]'s equalizer; the playback service picks it up. */
    suspend fun replace(output: AudioOutput, value: EqSettings) = settings.setEqualizer(output.key, value)

    /** Saves the current sliders as a new preset. @return its id. */
    suspend fun saveAs(name: String, from: EqSettings): Long = presets.insert(
        EqPresetEntity(
            name = name.trim(),
            preampDb = from.preampDb,
            gainsDb = from.bands.joinToString(",") { it.gainDb.toString() },
            createdAtMs = System.currentTimeMillis(),
        ),
    )

    suspend fun rename(preset: EqPreset, name: String) {
        preset.userId?.let { presets.rename(it, name.trim()) }
    }

    /** Built-in presets can't be deleted; the sliders keep their values either way. */
    suspend fun delete(preset: EqPreset) {
        preset.userId?.let { presets.delete(it) }
    }

    private fun EqPresetEntity.toPreset() = EqPreset(
        key = "user:$id",
        name = UiText.Plain(name),
        preampDb = preampDb,
        gainsDb = gainsDb.split(',').mapNotNull { it.toFloatOrNull() },
        userId = id,
    )
}

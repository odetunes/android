package com.example.audioplay.ui.equalizer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.data.AudioOutput
import com.example.audioplay.data.EqualizerRepository
import com.example.audioplay.data.OutputEq
import com.example.audioplay.data.Settings
import com.example.audioplay.playback.eq.EqPreset
import com.example.audioplay.playback.eq.EqPresets
import com.example.audioplay.playback.eq.EqSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the equalizer screen shows. */
data class EqualizerState(
    /** The output being tuned: wherever sound is going now. */
    val output: AudioOutput,
    /** false while this output still uses the phone speaker's settings (never tuned). */
    val ownSettings: Boolean,
    val settings: EqSettings,
    /** Built-in first, then the user's. */
    val presets: List<EqPreset>,
    /** The preset the sliders match, or null for "Custom". */
    val active: EqPreset?,
    /** Hi-res output is on (Settings): the player applies no equalizer then. */
    val hiResOutput: Boolean,
)

/**
 * The equalizer screen's logic, ready for whatever layout the screen gets.
 *
 * It always tunes the current output. Each output keeps its own settings and
 * the player switches with the output; an output never tuned borrows the
 * speaker's until the first change, which then saves under its own name.
 *
 * Dragging a slider fires many changes a second. Each one updates [state] at
 * once (the slider follows the finger), while saving is "latest wins": if a
 * save is still running, only the newest value is saved after it. The
 * playback service follows the saved value, so the sound follows within
 * milliseconds without one disk write per frame.
 */
class EqualizerViewModel(private val repository: EqualizerRepository, private val settings: Settings) : ViewModel() {

    /** A change not yet saved, and the output it belongs to. */
    private data class Draft(val output: AudioOutput, val settings: EqSettings)

    /** Shown in preference to the saved value, while it's for the current output. */
    private val draft = MutableStateFlow<Draft?>(null)

    /**
     * The current output and its saved equalizer: the one copy that edits
     * build on, [state] shows and the draft is checked against, so none of
     * them can be behind the others.
     */
    private val saved: StateFlow<Pair<AudioOutput, OutputEq>> = repository.current.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        repository.output.value to OutputEq(EqSettings.FLAT, own = true),
    )

    val state: StateFlow<EqualizerState> =
        combine(saved, draft, repository.allPresets, settings.hiResOutput) { (output, eq), unsaved, presets, hiRes ->
            val pending = unsaved?.takeIf { it.output == output }
            val shown = pending?.settings ?: eq.settings
            EqualizerState(output, pending != null || eq.own, shown, presets, EqPresets.matching(shown, presets), hiRes)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            EqualizerState(repository.output.value, true, EqSettings.FLAT, EqPresets.BUILT_IN, null, hiResOutput = false),
        )

    init {
        viewModelScope.launch {
            draft.filterNotNull().conflate().collect { value ->
                // Saved to the output it was made for, even if the output
                // changed in the meantime.
                repository.replace(value.output, value.settings)
            }
        }
        // The draft goes once [saved] has caught up with it, not when the
        // save returns: until then [saved] still holds the older value, and
        // the next edit would build on it and undo this one. A newer draft
        // (the finger kept moving) stays until it's saved too.
        viewModelScope.launch {
            combine(saved, draft) { (output, eq), unsaved ->
                unsaved?.takeIf { it.output == output && it.settings == eq.settings }
            }.filterNotNull().collect { draft.compareAndSet(it, null) }
        }
    }

    /** The current output's settings as the user last set them: the draft, else the saved value. */
    private fun latest(): Pair<AudioOutput, EqSettings> {
        val (output, eq) = saved.value
        return output to (draft.value?.takeIf { it.output == output }?.settings ?: eq.settings)
    }

    private fun edit(change: (EqSettings) -> EqSettings) {
        val (output, base) = latest()
        draft.value = Draft(output, change(base))
    }

    fun setEnabled(enabled: Boolean) = edit { it.copy(enabled = enabled) }

    /** Turns hi-res output off (Settings), so the equalizer applies again. */
    fun turnOffHiResOutput() {
        viewModelScope.launch { settings.setHiResOutput(false) }
    }

    fun setPreamp(db: Float) = edit { it.copy(preampDb = db.inRange()) }

    fun setBand(index: Int, db: Float) = edit { s ->
        s.copy(bands = s.bands.mapIndexed { i, band -> if (i == index) band.copy(gainDb = db.inRange()) else band })
    }

    fun setBass(db: Float) = edit { it.copy(bassDb = db.coerceIn(0f, EqSettings.MAX_GAIN_DB)) }

    /** Applying a preset also turns the equalizer on: choosing one means wanting to hear it. */
    fun apply(preset: EqPreset) = edit { EqPresets.apply(it, preset).copy(enabled = true) }

    fun reset() = edit(EqPresets::reset)

    /** Saves the current sliders as a new preset of the user's. */
    fun saveAs(name: String) {
        val current = latest().second
        viewModelScope.launch { repository.saveAs(name, current) }
    }

    fun rename(preset: EqPreset, name: String) {
        viewModelScope.launch { repository.rename(preset, name) }
    }

    fun delete(preset: EqPreset) {
        viewModelScope.launch { repository.delete(preset) }
    }

    private fun Float.inRange() = coerceIn(-EqSettings.MAX_GAIN_DB, EqSettings.MAX_GAIN_DB)

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as AudioPlayApp
                EqualizerViewModel(app.equalizerRepository, app.settings)
            }
        }
    }
}

package com.example.audioplay.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.audioplay.playback.eq.EqSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** One file of small key-value settings, created once per process. */
private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * Small user preferences, kept in DataStore: Android's key-value store for
 * settings (Room is for tables, DataStore for preferences). Reads are Flows,
 * writes are suspend functions, and nothing touches the disk on the main thread.
 */
class Settings(context: Context) {

    private val store = context.applicationContext.settingsStore

    /** The sort chosen for a list (e.g. a tab), or [default] if never chosen. */
    fun sortOrder(list: String, default: SortOrder): Flow<SortOrder> =
        store.data
            .map { prefs -> SortOrder.decode(prefs[sortKey(list)]) ?: default }
            .distinctUntilChanged()

    suspend fun setSortOrder(list: String, order: SortOrder) {
        store.edit { it[sortKey(list)] = order.encode() }
    }

    /** How a list (e.g. a tab) is shown, or [default] if never chosen. */
    fun viewMode(list: String, default: ViewMode): Flow<ViewMode> =
        store.data
            .map { prefs -> ViewMode.entries.firstOrNull { it.name == prefs[viewKey(list)] } ?: default }
            .distinctUntilChanged()

    suspend fun setViewMode(list: String, mode: ViewMode) {
        store.edit { it[viewKey(list)] = mode.name }
    }

    /**
     * The equalizer for one output (see AudioOutputs). An output never tuned
     * uses the phone speaker's settings; [OutputEq.own] says which it is.
     */
    fun equalizer(outputKey: String): Flow<OutputEq> =
        store.data.map { prefs ->
            val own = prefs[eqKey(outputKey)]
            OutputEq(
                settings = EqSettings.decode(own ?: prefs[eqKey(AudioOutput.SPEAKER.key)]),
                own = own != null || outputKey == AudioOutput.SPEAKER.key,
            )
        }.distinctUntilChanged()

    suspend fun setEqualizer(outputKey: String, settings: EqSettings) {
        store.edit { it[eqKey(outputKey)] = settings.encode() }
    }

    private fun sortKey(list: String) = stringPreferencesKey("sort.$list")

    /** The mini player's look: a bar along the bottom, or a card in the corner. */
    val miniPlayerStyle: Flow<MiniPlayerStyle> =
        store.data
            .map { prefs -> MiniPlayerStyle.entries.firstOrNull { it.name == prefs[MINI_PLAYER_STYLE] } ?: MiniPlayerStyle.BAR }
            .distinctUntilChanged()

    suspend fun setMiniPlayerStyle(style: MiniPlayerStyle) {
        store.edit { it[MINI_PLAYER_STYLE] = style.name }
    }

    private fun viewKey(list: String) = stringPreferencesKey("view.$list")

    private fun eqKey(outputKey: String) = stringPreferencesKey("equalizer.$outputKey")
}

private val MINI_PLAYER_STYLE = stringPreferencesKey("miniPlayer.style")

/** The mini player as a bar along the bottom, or a card in the bottom-right corner. */
enum class MiniPlayerStyle(val label: String) { BAR("Bar"), CARD("Card") }

/** A list shown as rows, or as a grid of covers. */
enum class ViewMode { LIST, GRID }

/** An output's equalizer; [own] = false while it still borrows the speaker's. */
data class OutputEq(val settings: EqSettings, val own: Boolean)

package com.example.audioplay.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.catch
import java.io.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.audioplay.playback.eq.EqSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.annotation.StringRes
import com.example.audioplay.R

/**
 * One file of small key-value settings, created once per process. A damaged
 * file (cut short by power loss mid-write) is replaced by an empty one: the
 * app starts on default settings rather than failing on every launch.
 */
private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * Small user preferences, kept in DataStore: Android's key-value store for
 * settings (Room is for tables, DataStore for preferences). Reads are Flows,
 * writes are suspend functions, and nothing touches the disk on the main thread.
 */
class Settings(context: Context) {

    private val store = context.applicationContext.settingsStore

    /** Every read goes through here: a file that can't be read reads as defaults. */
    private val data: Flow<Preferences> = store.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    /** The sort chosen for a list (e.g. a tab), or [default] if never chosen. */
    fun sortOrder(list: String, default: SortOrder): Flow<SortOrder> =
        data
            .map { prefs -> SortOrder.decode(prefs[sortKey(list)]) ?: default }
            .distinctUntilChanged()

    suspend fun setSortOrder(list: String, order: SortOrder) {
        store.edit { it[sortKey(list)] = order.encode() }
    }

    /** How a list (e.g. a tab) is shown, or [default] if never chosen. */
    fun viewMode(list: String, default: ViewMode): Flow<ViewMode> =
        data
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
        data.map { prefs ->
            val own = prefs[eqKey(outputKey)]
            OutputEq(
                settings = EqSettings.decode(own ?: prefs[eqKey(AudioOutput.SPEAKER.key)]),
                own = own != null || outputKey == AudioOutput.SPEAKER.key,
            )
        }.distinctUntilChanged()

    suspend fun setEqualizer(outputKey: String, settings: EqSettings) {
        store.edit { it[eqKey(outputKey)] = settings.encode() }
    }

    /** The mini player's look: a bar along the bottom, or a card in the corner. */
    val miniPlayerStyle: Flow<MiniPlayerStyle> =
        data
            .map { prefs -> MiniPlayerStyle.entries.firstOrNull { it.name == prefs[SettingKeys.MINI_PLAYER_STYLE] } ?: MiniPlayerStyle.BAR }
            .distinctUntilChanged()

    suspend fun setMiniPlayerStyle(style: MiniPlayerStyle) {
        store.edit { it[SettingKeys.MINI_PLAYER_STYLE] = style.name }
    }

    /** The two extra buttons in the system's media controls (lock screen, quick settings). */
    val lockScreenButtons: Flow<LockScreenButtons> =
        data
            .map { prefs -> LockScreenButtons.entries.firstOrNull { it.name == prefs[SettingKeys.LOCK_SCREEN_BUTTONS] } ?: LockScreenButtons.SHUFFLE_CLOSE }
            .distinctUntilChanged()

    suspend fun setLockScreenButtons(buttons: LockScreenButtons) {
        store.edit { it[SettingKeys.LOCK_SCREEN_BUTTONS] = buttons.name }
    }

    /** Whether the page behind the mini player and the top and bottom bars is blurred (where Android allows it). */
    val barsBlur: Flow<Boolean> = data.map { it[SettingKeys.BARS_BLUR] ?: true }.distinctUntilChanged()

    suspend fun setBarsBlur(on: Boolean) {
        store.edit { it[SettingKeys.BARS_BLUR] = on }
    }

    /** Where the playing song's cover colours the app (see ArtworkTheme). The players, by default. */
    val artworkColors: Flow<ArtworkColors> = data
        .map { prefs -> ArtworkColors.entries.firstOrNull { it.name == prefs[SettingKeys.ARTWORK_COLORS] } ?: ArtworkColors.PLAYER }
        .distinctUntilChanged()

    suspend fun setArtworkColors(where: ArtworkColors) {
        store.edit { it[SettingKeys.ARTWORK_COLORS] = where.name }
    }

    /** Whether seeing or changing what's hidden asks for the phone's screen lock (see HidingLock). Off by default. */
    val lockHiding: Flow<Boolean> = data.map { it[SettingKeys.LOCK_HIDING] ?: false }.distinctUntilChanged()

    suspend fun setLockHiding(on: Boolean) {
        store.edit { it[SettingKeys.LOCK_HIDING] = on }
    }

    /** Whether song lists show each song's bitrate (see FileDetails). On by default. */
    val showBitrate: Flow<Boolean> = data.map { it[SettingKeys.SHOW_BITRATE] ?: true }.distinctUntilChanged()

    suspend fun setShowBitrate(on: Boolean) {
        store.edit { it[SettingKeys.SHOW_BITRATE] = on }
    }

    /**
     * Whether pitch rises and falls with the speed (slower sounds deeper,
     * like a record played slow), on top of the chosen semitones. Off by
     * default: speed keeps the pitch.
     */
    val pitchFollowsSpeed: Flow<Boolean> = data.map { it[SettingKeys.PITCH_FOLLOWS_SPEED] ?: false }.distinctUntilChanged()

    suspend fun setPitchFollowsSpeed(on: Boolean) {
        store.edit { it[SettingKeys.PITCH_FOLLOWS_SPEED] = on }
    }

    /** Whether the system's media controls show the song playing, or hide it (see [SongPrivacy]). */
    val songPrivacy: Flow<SongPrivacy> =
        data
            .map { prefs -> SongPrivacy.entries.firstOrNull { it.name == prefs[SettingKeys.SONG_PRIVACY] } ?: SongPrivacy.SHOW }
            .distinctUntilChanged()

    suspend fun setSongPrivacy(privacy: SongPrivacy) {
        store.edit { it[SettingKeys.SONG_PRIVACY] = privacy.name }
    }

    /** Whether the A-B repeat's tip (how to mark the end) was shown: it's shown once, the first time A is marked. */
    val loopTipSeen: Flow<Boolean> = data.map { it[SettingKeys.LOOP_TIP_SEEN] ?: false }.distinctUntilChanged()

    suspend fun setLoopTipSeen() {
        store.edit { it[SettingKeys.LOOP_TIP_SEEN] = true }
    }

    /** Whether silent stretches in songs are skipped. Off by default: songs play as they are. */
    val skipSilence: Flow<Boolean> = data.map { it[SettingKeys.SKIP_SILENCE] ?: false }.distinctUntilChanged()

    suspend fun setSkipSilence(on: Boolean) {
        store.edit { it[SettingKeys.SKIP_SILENCE] = on }
    }

    /**
     * Whether music pauses when headphones disconnect (wired or Bluetooth),
     * before it can play on the speaker. On by default; off, it plays on.
     */
    val pauseOnUnplug: Flow<Boolean> = data.map { it[SettingKeys.PAUSE_ON_UNPLUG] ?: true }.distinctUntilChanged()

    suspend fun setPauseOnUnplug(on: Boolean) {
        store.edit { it[SettingKeys.PAUSE_ON_UNPLUG] = on }
    }

    /**
     * Whether songs go out at full precision (float) instead of 16-bit: what
     * 24-bit songs need to keep their detail. Off by default. While on, the
     * player can't apply the equalizer, volume levelling or skip silence
     * (Media3 runs no audio processing on float output).
     */
    val hiResOutput: Flow<Boolean> = data.map { it[SettingKeys.HI_RES_OUTPUT] ?: false }.distinctUntilChanged()

    suspend fun setHiResOutput(on: Boolean) {
        store.edit { it[SettingKeys.HI_RES_OUTPUT] = on }
    }

    /** Whether songs are evened out by their ReplayGain tags. Off by default: songs play as they are. */
    val volumeLevelling: Flow<VolumeLevelling> =
        data
            .map { prefs -> VolumeLevelling.entries.firstOrNull { it.name == prefs[SettingKeys.VOLUME_LEVELLING] } ?: VolumeLevelling.OFF }
            .distinctUntilChanged()

    suspend fun setVolumeLevelling(levelling: VolumeLevelling) {
        store.edit { it[SettingKeys.VOLUME_LEVELLING] = levelling.name }
    }

    /** How long one song fades into the next. Off by default: songs play as they are. */
    val crossfade: Flow<Crossfade> =
        data
            .map { prefs -> Crossfade.entries.firstOrNull { it.name == prefs[SettingKeys.CROSSFADE] } ?: Crossfade.OFF }
            .distinctUntilChanged()

    suspend fun setCrossfade(crossfade: Crossfade) {
        store.edit { it[SettingKeys.CROSSFADE] = crossfade.name }
    }

    /** How far the player's back and forward buttons jump. 10 seconds by default. */
    val seekStep: Flow<SeekStep> =
        data
            .map { prefs -> SeekStep.entries.firstOrNull { it.name == prefs[SettingKeys.SEEK_STEP] } ?: SeekStep.S10 }
            .distinctUntilChanged()

    suspend fun setSeekStep(step: SeekStep) {
        store.edit { it[SettingKeys.SEEK_STEP] = step.name }
    }

    /** The corner the card mini player sits in (dragged there). */
    val cardCorner: Flow<CardCorner> =
        data
            .map { prefs -> CardCorner.entries.firstOrNull { it.name == prefs[SettingKeys.CARD_CORNER] } ?: CardCorner.BOTTOM_END }
            .distinctUntilChanged()

    suspend fun setCardCorner(corner: CardCorner) {
        store.edit { it[SettingKeys.CARD_CORNER] = corner.name }
    }

    /** Whether the player shows lyrics in place of the artwork (when the song has them). */
    val lyricsOn: Flow<Boolean> = data.map { it[SettingKeys.LYRICS_ON] ?: false }.distinctUntilChanged()

    suspend fun setLyricsOn(on: Boolean) {
        store.edit { it[SettingKeys.LYRICS_ON] = on }
    }

    /** Every setting saved, by key: text and on/off values (for a backup). */
    suspend fun snapshot(): Pair<Map<String, String>, Map<String, Boolean>> {
        val all = data.first().asMap().mapKeys { it.key.name }
        return all.filterValues { it is String }.mapValues { it.value as String } to
            all.filterValues { it is Boolean }.mapValues { it.value as Boolean }
    }

    /**
     * Sets each of these, keeping any setting they don't name (a restore).
     * Only settings this app has, with the kind of value it reads for them
     * (see [SettingKeys]): anything else in a backup (another version's,
     * edited by hand) is left out, as reading it back would fail.
     */
    suspend fun putAll(text: Map<String, String>, switches: Map<String, Boolean>) {
        store.edit { prefs ->
            text.forEach { (key, value) -> if (SettingKeys.isText(key)) prefs[stringPreferencesKey(key)] = value }
            switches.forEach { (key, value) -> if (SettingKeys.isSwitch(key)) prefs[booleanPreferencesKey(key)] = value }
        }
    }

    private fun sortKey(list: String) = SettingKeys.SORT.key(list)

    private fun viewKey(list: String) = SettingKeys.VIEW.key(list)

    private fun eqKey(outputKey: String) = SettingKeys.EQUALIZER.key(outputKey)
}

/**
 * Every setting the app keeps, declared here and only here, each with the
 * kind of value it holds: text or on/off. Declaring one records it, so a
 * restore knows exactly what it may set (see [Settings.putAll]).
 */
internal object SettingKeys {
    private val textNames = mutableSetOf<String>()
    private val switchNames = mutableSetOf<String>()
    private val textFamilies = mutableListOf<Family>()

    /** A text setting per something (a list's sort, an output's equalizer): "prefix.<id>". */
    class Family internal constructor(private val prefix: String) {
        fun key(id: String) = stringPreferencesKey("$prefix.$id")
        fun holds(name: String) = name.startsWith("$prefix.") && name.length > prefix.length + 1
    }

    private fun text(name: String) = stringPreferencesKey(name).also { textNames += name }
    private fun switch(name: String) = booleanPreferencesKey(name).also { switchNames += name }
    private fun textFamily(prefix: String) = Family(prefix).also { textFamilies += it }

    val MINI_PLAYER_STYLE = text("miniPlayer.style")
    val CARD_CORNER = text("miniPlayer.corner")
    // Stored under its first name, from when only the mini player blurred: saved choices and backups still apply.
    val BARS_BLUR = switch("miniPlayer.blur")
    val SHOW_BITRATE = switch("songs.bitrate")
    val ARTWORK_COLORS = text("player.artworkColors")
    val LOCK_HIDING = switch("library.lockHiding")
    val LYRICS_ON = switch("player.lyrics")
    val SKIP_SILENCE = switch("player.skipSilence")
    val PAUSE_ON_UNPLUG = switch("player.pauseOnUnplug")
    val PITCH_FOLLOWS_SPEED = switch("player.pitchFollowsSpeed")
    val HI_RES_OUTPUT = switch("player.hiResOutput")
    val VOLUME_LEVELLING = text("player.volumeLevelling")
    val CROSSFADE = text("player.crossfade")
    val SEEK_STEP = text("player.seekStep")
    val LOCK_SCREEN_BUTTONS = text("lockScreen.buttons")
    val SONG_PRIVACY = text("systemControls.song")
    val LOOP_TIP_SEEN = switch("tips.abRepeat")
    val SORT = textFamily("sort")
    val VIEW = textFamily("view")
    val EQUALIZER = textFamily("equalizer")

    fun isText(name: String) = name in textNames || textFamilies.any { it.holds(name) }
    fun isSwitch(name: String) = name in switchNames
}


/**
 * The system's media controls have room for two buttons of the app's own,
 * beside previous and next: which two, from shuffle, repeat and close.
 * [first] sits beside previous, [second] beside next.
 */
enum class LockScreenButtons(@StringRes val labelRes: Int, val first: LockScreenButton, val second: LockScreenButton) {
    SHUFFLE_CLOSE(R.string.lock_screen_shuffle_close, LockScreenButton.SHUFFLE, LockScreenButton.CLOSE),
    REPEAT_CLOSE(R.string.lock_screen_repeat_close, LockScreenButton.REPEAT, LockScreenButton.CLOSE),
    SHUFFLE_REPEAT(R.string.lock_screen_shuffle_repeat, LockScreenButton.SHUFFLE, LockScreenButton.REPEAT),
}

enum class LockScreenButton { SHUFFLE, REPEAT, CLOSE }

/**
 * What the system's media controls (lock screen, notification, cars,
 * watches) show of the song playing: the song, or, hidden, the app's name
 * alone with no artist or artwork. Our own UI always shows the song.
 */
enum class SongPrivacy(@StringRes val labelRes: Int) {
    SHOW(R.string.song_privacy_show),
    HIDE_WHILE_LOCKED(R.string.song_privacy_while_locked),
    ALWAYS_HIDE(R.string.song_privacy_always),
}

/** Crossfade: how many seconds one song fades into the next as it ends (0 = off). */
enum class Crossfade(val seconds: Int) {
    OFF(0), S2(2), S4(4), S6(6), S8(8), S10(10), S12(12),
}

/**
 * How far back and forward jump: in the player, and in every other control
 * that seeks (the system's media controls, headphones, cars).
 */
enum class SeekStep(val seconds: Int) {
    S5(5), S10(10), S15(15), S30(30);

    val ms: Long get() = seconds * 1000L
}

/**
 * Volume levelling by the songs' ReplayGain tags: off, each song on its own,
 * or albums as a whole (so an album's quiet songs stay quieter than its loud ones).
 */
enum class VolumeLevelling(@StringRes val labelRes: Int) {
    OFF(R.string.off),
    TRACK(R.string.levelling_track),
    ALBUM(R.string.levelling_album),
}

/**
 * A corner of the page, for the card mini player. Start and end follow the
 * reading direction: end is the right in left-to-right languages.
 */
enum class CardCorner(val top: Boolean, val end: Boolean) {
    TOP_START(top = true, end = false),
    TOP_END(top = true, end = true),
    BOTTOM_START(top = false, end = false),
    BOTTOM_END(top = false, end = true),
    ;

    companion object {
        fun of(top: Boolean, end: Boolean) = entries.first { it.top == top && it.end == end }
    }
}

/** The mini player as a bar along the bottom, or a card in a corner. */
enum class MiniPlayerStyle(@StringRes val labelRes: Int) { BAR(R.string.mini_player_bar), CARD(R.string.mini_player_card) }

/** Where the playing song's cover colours the app: nowhere, the mini and full player, or every screen. */
enum class ArtworkColors(@StringRes val labelRes: Int) {
    OFF(R.string.off),
    PLAYER(R.string.artwork_colors_player),
    APP(R.string.artwork_colors_app),
}

/** A list shown as rows, or as a grid of covers. */
enum class ViewMode { LIST, GRID }

/** An output's equalizer; [own] = false while it still borrows the speaker's. */
data class OutputEq(val settings: EqSettings, val own: Boolean)

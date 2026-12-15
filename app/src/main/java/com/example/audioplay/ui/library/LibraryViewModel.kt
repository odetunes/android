package com.example.audioplay.ui.library

import android.app.PendingIntent
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.data.AlbumGroup
import com.example.audioplay.data.ArtistGroup
import com.example.audioplay.data.ArtworkColors
import com.example.audioplay.data.BackupRepository
import com.example.audioplay.data.BackupUi
import com.example.audioplay.data.CardCorner
import com.example.audioplay.data.Crossfade
import com.example.audioplay.data.FolderGroup
import com.example.audioplay.data.FolderRule
import com.example.audioplay.data.FolderTree
import com.example.audioplay.data.GenreGroup
import com.example.audioplay.data.LengthLimit
import com.example.audioplay.data.LibraryFilters
import com.example.audioplay.data.LockScreenButtons
import com.example.audioplay.data.MiniPlayerStyle
import com.example.audioplay.data.RestoreResult
import com.example.audioplay.data.SearchIndex
import com.example.audioplay.data.SeekStep
import com.example.audioplay.data.Settings
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongPrivacy
import com.example.audioplay.data.SongRepository
import com.example.audioplay.data.SortKeysFor
import com.example.audioplay.data.SortOrder
import com.example.audioplay.data.ViewMode
import com.example.audioplay.data.VolumeLevelling
import com.example.audioplay.data.albumOrder
import com.example.audioplay.data.db.FolderRuleEntity
import com.example.audioplay.data.groupAlbums
import com.example.audioplay.data.groupArtists
import com.example.audioplay.data.Folders
import com.example.audioplay.data.groupFolders
import com.example.audioplay.data.groupGenres
import com.example.audioplay.data.sortedBy
import com.example.audioplay.ui.navigation.Tab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface LibraryState {
    /** Permission not checked yet, or the first scan is running. */
    data object Loading : LibraryState
    data object NeedsPermission : LibraryState
    data class Ready(val songs: List<Song>) : LibraryState
}

/** The library's songs, and them grouped by album and by artist (in library order). */
private class LibraryGroups(val songs: List<Song>, val albums: List<AlbumGroup>, val artists: List<ArtistGroup>)

/**
 * The library and everything derived from it: the sorted song list, the
 * Artist / Album / Folder groupings, each tab's sort, and the search index.
 * One instance for the whole app, so every tab reads the same library.
 *
 * Derived lists are computed off the main thread and only while some screen
 * shows them (WhileSubscribed).
 */
class LibraryViewModel(
    private val repository: SongRepository,
    private val settings: Settings,
    private val filters: LibraryFilters,
    private val backups: BackupRepository,
    private val folderAccess: Folders,
) : ViewModel() {

    /** The folders the app may read (Settings > Folders; see Folders). */
    val pickedFolders: StateFlow<List<Uri>> = folderAccess.list

    fun addPickedFolder(tree: Uri): Boolean = folderAccess.add(tree)

    fun removePickedFolder(tree: Uri) = folderAccess.remove(tree)

    /** null = not checked yet. The UI reports the real value on every resume. */
    private val permissionGranted = MutableStateFlow<Boolean?>(null)

    /** Each return to the app: the picked folders are read again then (see SongRepository.library). */
    private val resumes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun onPermissionChecked(granted: Boolean) {
        permissionGranted.value = granted
        resumes.tryEmit(Unit)
    }

    /** Where the library comes from: Android's music list (and the picked folders), the folders alone, or nowhere yet. */
    private enum class Source { MUSIC_LIST, FOLDERS_ONLY, NONE }

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<LibraryState> = combine(permissionGranted, folderAccess.list) { granted, folders ->
        when {
            granted == null -> null
            granted -> Source.MUSIC_LIST
            folders.isNotEmpty() -> Source.FOLDERS_ONLY
            else -> Source.NONE
        }
    }
        .distinctUntilChanged()
        // flatMapLatest: when the source changes, stop the old stream and start
        // the new one. The MediaStore observer only runs while access is granted.
        .flatMapLatest { source ->
            when (source) {
                null -> flowOf(LibraryState.Loading)
                Source.NONE -> flowOf(LibraryState.NeedsPermission)
                // No "Loading" here: when this stream restarts (returning to the
                // app after 5s), the current list stays on screen until the
                // fresh result replaces it.
                Source.MUSIC_LIST, Source.FOLDERS_ONLY -> repository.library(resumes).map { LibraryState.Ready(it) }
            }
        }
        // Keep the stream alive 5s after the last screen stops listening, so a
        // rotation (which recreates screens) doesn't restart it.
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState.Loading)

    // Only once read: "no songs" must never stand in for "not read yet",
    // or lists would show their empty message for a moment while loading.
    private val songs: Flow<List<Song>> = state.mapNotNull { (it as? LibraryState.Ready)?.songs }

    /** Each tab's sort, as last chosen (saved across launches). */
    val sorts: Map<Tab, StateFlow<SortOrder>> = Tab.entries.associateWith { tab ->
        settings.sortOrder(tab.name, SortOrder.DEFAULT)
            .stateIn(viewModelScope, SharingStarted.Eagerly, SortOrder.DEFAULT)
    }

    fun setSort(tab: Tab, order: SortOrder) {
        viewModelScope.launch { settings.setSortOrder(tab.name, order) }
    }

    /** The mini player's look (Settings); saved across launches. */
    val miniPlayerStyle: StateFlow<MiniPlayerStyle> =
        settings.miniPlayerStyle.stateIn(viewModelScope, SharingStarted.Eagerly, MiniPlayerStyle.BAR)

    fun setMiniPlayerStyle(style: MiniPlayerStyle) {
        viewModelScope.launch { settings.setMiniPlayerStyle(style) }
    }

    val lockScreenButtons: StateFlow<LockScreenButtons> =
        settings.lockScreenButtons.stateIn(viewModelScope, SharingStarted.Eagerly, LockScreenButtons.SHUFFLE_CLOSE)

    fun setLockScreenButtons(buttons: LockScreenButtons) {
        viewModelScope.launch { settings.setLockScreenButtons(buttons) }
    }

    val barsBlur: StateFlow<Boolean> =
        settings.barsBlur.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setBarsBlur(on: Boolean) {
        viewModelScope.launch { settings.setBarsBlur(on) }
    }

    val artworkColors: StateFlow<ArtworkColors> =
        settings.artworkColors.stateIn(viewModelScope, SharingStarted.Eagerly, ArtworkColors.PLAYER)

    fun setArtworkColors(where: ArtworkColors) {
        viewModelScope.launch { settings.setArtworkColors(where) }
    }

    val lockHiding: StateFlow<Boolean> =
        settings.lockHiding.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setLockHiding(on: Boolean) {
        viewModelScope.launch { settings.setLockHiding(on) }
    }

    val showBitrate: StateFlow<Boolean> =
        settings.showBitrate.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setShowBitrate(on: Boolean) {
        viewModelScope.launch { settings.setShowBitrate(on) }
    }

    // True until read: a tip must not show before we know it was seen.
    val loopTipSeen: StateFlow<Boolean> =
        settings.loopTipSeen.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setLoopTipSeen() {
        viewModelScope.launch { settings.setLoopTipSeen() }
    }

    val songPrivacy: StateFlow<SongPrivacy> =
        settings.songPrivacy.stateIn(viewModelScope, SharingStarted.Eagerly, SongPrivacy.SHOW)

    fun setSongPrivacy(privacy: SongPrivacy) {
        viewModelScope.launch { settings.setSongPrivacy(privacy) }
    }

    val skipSilence: StateFlow<Boolean> =
        settings.skipSilence.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setSkipSilence(on: Boolean) {
        viewModelScope.launch { settings.setSkipSilence(on) }
    }

    val pauseOnUnplug: StateFlow<Boolean> =
        settings.pauseOnUnplug.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setPauseOnUnplug(on: Boolean) {
        viewModelScope.launch { settings.setPauseOnUnplug(on) }
    }

    val pitchFollowsSpeed: StateFlow<Boolean> =
        settings.pitchFollowsSpeed.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setPitchFollowsSpeed(on: Boolean) {
        viewModelScope.launch { settings.setPitchFollowsSpeed(on) }
    }

    val hiResOutput: StateFlow<Boolean> =
        settings.hiResOutput.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setHiResOutput(on: Boolean) {
        viewModelScope.launch { settings.setHiResOutput(on) }
    }

    val volumeLevelling: StateFlow<VolumeLevelling> =
        settings.volumeLevelling.stateIn(viewModelScope, SharingStarted.Eagerly, VolumeLevelling.OFF)

    fun setVolumeLevelling(levelling: VolumeLevelling) {
        viewModelScope.launch { settings.setVolumeLevelling(levelling) }
    }

    val crossfade: StateFlow<Crossfade> =
        settings.crossfade.stateIn(viewModelScope, SharingStarted.Eagerly, Crossfade.OFF)

    fun setCrossfade(crossfade: Crossfade) {
        viewModelScope.launch { settings.setCrossfade(crossfade) }
    }

    val seekStep: StateFlow<SeekStep> =
        settings.seekStep.stateIn(viewModelScope, SharingStarted.Eagerly, SeekStep.S10)

    fun setSeekStep(step: SeekStep) {
        viewModelScope.launch { settings.setSeekStep(step) }
    }

    /** The card mini player's corner; saved across launches. */
    val cardCorner: StateFlow<CardCorner> =
        settings.cardCorner.stateIn(viewModelScope, SharingStarted.Eagerly, CardCorner.BOTTOM_END)

    fun setCardCorner(corner: CardCorner) {
        viewModelScope.launch { settings.setCardCorner(corner) }
    }

    /** List or Grid, for the tabs that offer the choice (see [Tab.defaultView]); saved across launches. */
    val views: Map<Tab, StateFlow<ViewMode>> = Tab.entries.mapNotNull { tab ->
        tab.defaultView?.let { default ->
            tab to settings.viewMode(tab.name, default).stateIn(viewModelScope, SharingStarted.Eagerly, default)
        }
    }.toMap()

    fun setView(tab: Tab, mode: ViewMode) {
        viewModelScope.launch { settings.setViewMode(tab.name, mode) }
    }

    /** The Library tab's songs; null until the first sort is done (not the same as no songs). */
    val sortedSongs: StateFlow<List<Song>?> = songs.combine(sorts.getValue(Tab.LIBRARY)) { list, order ->
        list.sortedBy(order, SortKeysFor.songs)
    }.derived(null)

    /** The library grouped by album and by artist, once for the tabs and the search index. */
    private val groups: Flow<LibraryGroups> = songs.map { LibraryGroups(it, groupAlbums(it), groupArtists(it)) }
        .flowOn(Dispatchers.Default)
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    // The tabs' groups: each null until first made, like sortedSongs.
    val artists: StateFlow<List<ArtistGroup>?> = groups.combine(sorts.getValue(Tab.ARTISTS)) { g, order ->
        g.artists.sortedBy(order, SortKeysFor.artists)
    }.derived(null)

    val albums: StateFlow<List<AlbumGroup>?> = groups.combine(sorts.getValue(Tab.ALBUMS)) { g, order ->
        g.albums.sortedBy(order, SortKeysFor.albums)
    }.derived(null)

    val folders: StateFlow<List<FolderGroup>?> = songs.combine(sorts.getValue(Tab.FOLDERS)) { list, order ->
        groupFolders(list).sortedBy(order, SortKeysFor.folders)
    }.derived(null)

    val genres: StateFlow<List<GenreGroup>?> = songs.combine(sorts.getValue(Tab.GENRES)) { list, order ->
        groupGenres(list).sortedBy(order, SortKeysFor.genres)
    }.derived(null)

    val searchIndex: StateFlow<SearchIndex?> = groups.map { g -> SearchIndex(g.songs, g.albums, g.artists) }.derived(null)

    /** An artist's songs, in the Library tab's sort. */
    fun artistSongs(name: String?): Flow<List<Song>> =
        sortedSongs.filterNotNull().map { list -> list.filter { it.artist == name } }.flowOn(Dispatchers.Default)

    /** The library's song with [key]; null if it's not in the library. */
    suspend fun song(key: String): Song? = songs.first().firstOrNull { it.key == key }

    /** An album's songs, in disc and track order. */
    fun albumSongs(albumId: Long): Flow<List<Song>> =
        songs.map { list -> albumOrder(list.filter { it.albumId == albumId }) }.flowOn(Dispatchers.Default)

    /** A genre's songs, in the Library tab's sort. */
    fun genreSongs(name: String?): Flow<List<Song>> =
        sortedSongs.filterNotNull().map { list -> list.filter { it.genre == name } }.flowOn(Dispatchers.Default)

    /** A folder's songs, in the Library tab's sort. */
    fun folderSongs(path: String): Flow<List<Song>> =
        sortedSongs.filterNotNull().map { list -> list.filter { it.folder == path } }.flowOn(Dispatchers.Default)

    // Hiding and deleting. Suspending, so the caller can follow up (Undo, a message).

    fun hiddenSongs(): Flow<List<Song>> = repository.hiddenSongs()

    suspend fun songFile(song: Song) = repository.file(song.key)

    /** The backup file's text (see BackupRepository). */
    suspend fun backup(ui: BackupUi): String = backups.backup(ui)

    /** Merges a backup file's text into the app's data. */
    suspend fun restore(text: String): RestoreResult = backups.restore(text)

    suspend fun hide(songs: List<Song>) = repository.hide(songs.map { it.key })

    suspend fun unhide(songs: List<Song>) = repository.unhide(songs.map { it.key })

    @RequiresApi(Build.VERSION_CODES.R)
    fun trashRequest(songs: List<Song>): PendingIntent = repository.trashRequest(songs)

    suspend fun deleteFile(song: Song): Boolean = repository.deleteFile(song)

    /** See SongRepository.deleteCueFile. */
    suspend fun deleteCueFile(song: Song) = repository.deleteCueFile(song)

    // Which folders and lengths make up the library (Settings → Folders, the
    // Folder tab's ⋯ menu). Every list follows a change by itself.

    val folderRules: StateFlow<List<FolderRule>> = filters.rules.derived(emptyList())

    val lengthLimit: StateFlow<LengthLimit> = filters.lengthLimit.derived(LengthLimit())

    /** null until first read. */
    val folderTree: StateFlow<FolderTree?> = filters.folderTree.derived(null)

    fun setFolderRule(folder: String, include: Boolean) {
        viewModelScope.launch { filters.setRule(folder, include) }
    }

    fun removeFolderRule(folder: String) {
        viewModelScope.launch { filters.removeRule(folder) }
    }

    fun setLengthLimit(limit: LengthLimit) {
        viewModelScope.launch { filters.setLengthLimit(limit) }
    }

    /** Skips [folders]. @return the rules before, for [restoreFolderRules] (Undo). */
    suspend fun excludeFolders(folders: List<String>): List<FolderRuleEntity> =
        filters.snapshot().also { filters.exclude(folders) }

    /** Shows only [folders]. @return the rules before, for [restoreFolderRules] (Undo). */
    suspend fun showOnlyFolders(folders: List<String>): List<FolderRuleEntity> =
        filters.snapshot().also { filters.includeOnly(folders) }

    suspend fun restoreFolderRules(snapshot: List<FolderRuleEntity>) = filters.restore(snapshot)

    /** Re-reads MediaStore now. @return songs changed, or null if refused. */
    suspend fun refresh(): Int? = repository.refresh()

    private fun <T> Flow<T>.derived(initial: T): StateFlow<T> =
        flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as AudioPlayApp
                LibraryViewModel(app.songRepository, app.settings, app.libraryFilters, app.backupRepository, app.folders)
            }
        }
    }
}

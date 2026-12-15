package com.example.audioplay

import android.app.Application
import android.content.res.Configuration
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.example.audioplay.data.AudioOutputs
import com.example.audioplay.data.BackupRepository
import com.example.audioplay.data.EqualizerRepository
import com.example.audioplay.data.LibraryFilters
import com.example.audioplay.data.Folders
import com.example.audioplay.data.LyricsRepository
import com.example.audioplay.data.PlaybackStore
import com.example.audioplay.data.PlaylistCoverFetcher
import com.example.audioplay.data.PlaylistCovers
import com.example.audioplay.data.PlaylistRepository
import com.example.audioplay.data.Settings
import com.example.audioplay.data.SongArtFetcher
import com.example.audioplay.data.SongRepository
import com.example.audioplay.data.StoragePaths
import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.widget.WidgetPreview
import com.example.audioplay.widget.WidgetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Created once per process, before any screen or service. Holds the app-wide
 * objects (a small hand-written dependency container): the screens and the
 * playback service share one database and one set of repositories.
 *
 * `by lazy` builds each on first use, so launching doesn't pay for all of them.
 */
class AudioPlayApp : Application(), SingletonImageLoader.Factory {

    val database by lazy { AppDatabase.build(this) }
    val storagePaths by lazy { StoragePaths(primaryStorageRoot()) }
    val folders by lazy { Folders(this, storagePaths) }
    val songRepository by lazy { SongRepository(this, database, storagePaths, folders) }
    val libraryFilters by lazy { LibraryFilters(database) }
    val playlistCovers by lazy { PlaylistCovers(this) }
    val playlistRepository by lazy { PlaylistRepository(database, storagePaths, playlistCovers) }
    val playbackStore by lazy { PlaybackStore(database, appScope) }
    val settings by lazy { Settings(this) }
    val audioOutputs by lazy { AudioOutputs(this) }
    val equalizerRepository by lazy { EqualizerRepository(settings, database, audioOutputs) }
    val backupRepository by lazy { BackupRepository(database, settings, storagePaths, playlistCovers) }
    val lyricsRepository by lazy { LyricsRepository(this, songRepository, folders, storagePaths) }

    /**
     * For work that must finish even if the screen or service that started it
     * goes away, such as saving the playback position as the service stops.
     */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + logBackgroundFailures("AudioPlayApp"))

    override fun onCreate() {
        super.onCreate()
        // Nothing can be playing yet in a new process: a saved "playing" was
        // left by one that was killed (onDestroy never ran), so the widget
        // would keep showing Pause.
        WidgetState.showStopped(this, appScope)
        WidgetPreview.refresh(this, appScope)
        appScope.launch { playlistRepository.deleteUnusedCovers() }
    }

    /** The phone's or the app's language may have changed: the widget preview's text with it. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        WidgetPreview.refresh(this, appScope)
    }

    /** The app-wide image loader (Coil asks for it on first use). */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(SongArtFetcher.Factory())
                add(SongArtFetcher.Key())
                add(PlaylistCoverFetcher.Factory())
                add(PlaylistCoverFetcher.Key())
            }
            .build()

    /** Internal storage's folder for this user ("/storage/emulated/0" for the phone's owner). */
    private fun primaryStorageRoot(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getSystemService(StorageManager::class.java).primaryStorageVolume.directory?.let { return it.path }
        }
        // A volume's directory is Android 11+; before, this is the same folder.
        @Suppress("DEPRECATION")
        return Environment.getExternalStorageDirectory().path
    }
}

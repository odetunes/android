package com.example.audioplay.ui

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import com.example.audioplay.data.AUDIO_PERMISSION
import com.example.audioplay.data.BackupRepository
import com.example.audioplay.data.Folders
import com.example.audioplay.data.LibraryFilters
import com.example.audioplay.data.PlaylistCovers
import com.example.audioplay.data.PlaylistRepository
import com.example.audioplay.data.Settings
import com.example.audioplay.data.SongRepository
import com.example.audioplay.data.StoragePaths
import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.ui.library.LibraryViewModel
import com.example.audioplay.ui.playlists.PlaylistsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/**
 * View models launch on Dispatchers.Main; in a test that's a test dispatcher,
 * so their work runs as the test asks for it instead of on Android's main
 * thread (which a blocked test thread never runs).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(UnconfinedTestDispatcher())
    override fun finished(description: Description) = Dispatchers.resetMain()
}

/** [create]'s view model, held by this store as a screen holds it: clear() ends it as leaving the screen does. */
inline fun <reified T : ViewModel> ViewModelStore.make(noinline create: () -> T): T =
    ViewModelProvider.create(this, viewModelFactory { initializer { create() } })[T::class]

/** The app's parts over [db], as AudioPlayApp makes them. */
class TestApp(val db: AppDatabase) {
    val context: Context = ApplicationProvider.getApplicationContext()
    val paths = StoragePaths("/storage/emulated/0")
    val settings = Settings(context)
    val folders = Folders(context, paths)
    val songs = SongRepository(context, db, paths, folders)
    val filters = LibraryFilters(db)
    val covers = PlaylistCovers(context)
    val backups = BackupRepository(db, settings, paths, covers)
    val playlists = PlaylistRepository(db, paths, covers)

    fun library() = LibraryViewModel(songs, settings, filters, backups, folders)
    fun playlistsViewModel() = PlaylistsViewModel(playlists)

    /**
     * Grants the audio permission, with Android's music list not answering:
     * a scan then "fails" and changes nothing, so the library stays what [db]
     * holds (an empty answer would remove its songs after the confirming scan).
     */
    fun grantAudioPermission() {
        shadowOf(context as Application).grantPermissions(AUDIO_PERMISSION)
        Robolectric.setupContentProvider(SilentMediaStore::class.java, MediaStore.AUTHORITY)
    }
}

/** Android's music list, not answering (every query: null). */
class SilentMediaStore : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}

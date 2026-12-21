package com.example.audioplay.ui.library

import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.ArtworkColors
import com.example.audioplay.data.CardCorner
import com.example.audioplay.data.Crossfade
import com.example.audioplay.data.FolderRule
import com.example.audioplay.data.LengthLimit
import com.example.audioplay.data.LockScreenButtons
import com.example.audioplay.data.MiniPlayerStyle
import com.example.audioplay.data.SeekStep
import com.example.audioplay.data.SongPrivacy
import com.example.audioplay.data.SortField
import com.example.audioplay.data.SortOrder
import com.example.audioplay.data.ViewMode
import com.example.audioplay.data.VolumeLevelling
import com.example.audioplay.data.clearSettings
import com.example.audioplay.data.db.putSongs
import com.example.audioplay.data.db.song
import com.example.audioplay.data.db.testDatabase
import com.example.audioplay.ui.MainDispatcherRule
import com.example.audioplay.ui.TestApp
import com.example.audioplay.ui.make
import com.example.audioplay.ui.navigation.Tab
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The library as every tab reads it: whether it's ready, each tab's sort and groups, and the settings it carries. */
@RunWith(AndroidJUnit4::class)
class LibraryViewModelTest {

    @get:Rule val main = MainDispatcherRule()

    private val db = testDatabase()
    private val app = TestApp(db)
    private val store = ViewModelStore()

    @Before fun fresh() = clearSettings(app.context)

    @After fun close() {
        store.clear()
        db.close()
    }

    private fun library() = store.make { app.library() }

    /** The library's rows: three songs over two albums, two artists and two folders. */
    private fun putLibrary() = db.putSongs(
        song("c", title = "Charlie", artist = "Ann", durationMs = 300_000).copy(albumId = 1, album = "One", track = 2, dateAddedSec = 30),
        song("a", title = "alpha", artist = "Ann", durationMs = 100_000).copy(albumId = 1, album = "One", track = 1, dateAddedSec = 10),
        song("b", title = "Bravo", artist = "Bob", folder = "Music/Live/", durationMs = 200_000).copy(albumId = 2, album = "Two", dateAddedSec = 20),
    )

    private suspend fun <T> Flow<T?>.ready(): T = filterNotNull().first()

    // Whether the library can be read

    @Test fun `until the permission is checked, the library is loading`() = runTest {
        val vm = library()
        assertEquals(LibraryState.Loading, vm.state.value)
        assertNull(vm.sortedSongs.value)
    }

    @Test fun `without the permission or a picked folder, it asks for the permission`() = runTest {
        val vm = library()
        vm.onPermissionChecked(false)
        assertEquals(LibraryState.NeedsPermission, vm.state.first { it != LibraryState.Loading })
    }

    @Test fun `with the permission, the library holds the songs`() = runTest {
        app.grantAudioPermission()
        putLibrary()
        val vm = library()
        vm.onPermissionChecked(true)
        val ready = vm.state.first { it is LibraryState.Ready } as LibraryState.Ready
        assertEquals(setOf("a", "b", "c"), ready.songs.map { it.key }.toSet())
    }

    @Test fun `hidden songs leave every list, and come back when shown again`() = runTest {
        app.grantAudioPermission()
        putLibrary()
        val vm = library()
        vm.onPermissionChecked(true)
        val songs = vm.sortedSongs.ready()
        vm.hide(songs.filter { it.key == "b" })
        assertEquals(listOf("a", "c"), vm.sortedSongs.first { it?.size == 2 }!!.map { it.key })
        assertEquals(listOf("b"), vm.hiddenSongs().first().map { it.key })
        vm.unhide(songs.filter { it.key == "b" })
        assertEquals(listOf("a", "b", "c"), vm.sortedSongs.first { it?.size == 3 }!!.map { it.key })
        assertEquals(emptyList<String>(), vm.hiddenSongs().first().map { it.key })
    }

    // Sorting and grouping

    @Test fun `the Library tab lists the songs alphabetically, ignoring case, by default`() = runTest {
        app.grantAudioPermission()
        putLibrary()
        val vm = library()
        vm.onPermissionChecked(true)
        assertEquals(listOf("alpha", "Bravo", "Charlie"), vm.sortedSongs.ready().map { it.title })
        assertEquals(SortOrder.DEFAULT, vm.sorts.getValue(Tab.LIBRARY).value)
    }

    @Test fun `a chosen sort re-sorts the list, and is kept for the next launch`() = runTest {
        app.grantAudioPermission()
        putLibrary()
        val vm = library()
        vm.onPermissionChecked(true)
        vm.sortedSongs.ready()
        val longest = SortOrder(SortField.DURATION, ascending = false)
        vm.setSort(Tab.LIBRARY, longest)
        assertEquals(listOf("c", "b", "a"), vm.sortedSongs.first { it?.first()?.key == "c" }!!.map { it.key })
        assertEquals(longest, vm.sorts.getValue(Tab.LIBRARY).first { it == longest })

        // The next launch.
        store.clear()
        val again = ViewModelStore().make { app.library() }
        assertEquals(longest, again.sorts.getValue(Tab.LIBRARY).first { it == longest })
    }

    @Test fun `each tab keeps its own sort`() = runTest {
        val vm = library()
        val newest = SortOrder(SortField.DATE_ADDED, ascending = false)
        vm.setSort(Tab.ALBUMS, newest)
        assertEquals(newest, vm.sorts.getValue(Tab.ALBUMS).first { it == newest })
        assertEquals(SortOrder.DEFAULT, vm.sorts.getValue(Tab.ARTISTS).value)
        assertEquals(SortOrder.DEFAULT, vm.sorts.getValue(Tab.LIBRARY).value)
        // Every page has a sort, even those without a choice.
        assertEquals(Tab.entries.toSet(), vm.sorts.keys)
    }

    @Test fun `artists, albums and folders are grouped from the library, in their tabs' sorts`() = runTest {
        app.grantAudioPermission()
        putLibrary()
        val vm = library()
        vm.onPermissionChecked(true)
        assertEquals(listOf("Ann", "Bob"), vm.artists.ready().map { it.name })
        assertEquals(listOf(2, 1), vm.artists.ready().map { it.songCount })
        assertEquals(listOf("One", "Two"), vm.albums.ready().map { it.title })
        assertEquals(listOf("Live", "Music"), vm.folders.ready().map { it.name })
        vm.setSort(Tab.ALBUMS, SortOrder(SortField.ALPHABETICAL, ascending = false))
        assertEquals(listOf("Two", "One"), vm.albums.first { it?.first()?.title == "Two" }!!.map { it.title })
    }

    @Test fun `an album's songs come in track order, whatever the Library tab's sort`() = runTest {
        app.grantAudioPermission()
        putLibrary()
        val vm = library()
        vm.onPermissionChecked(true)
        vm.setSort(Tab.LIBRARY, SortOrder(SortField.DURATION, ascending = false))
        assertEquals(listOf("a", "c"), vm.albumSongs(1).first().map { it.key })
        assertEquals(listOf("b"), vm.albumSongs(2).first().map { it.key })
        assertEquals(emptyList<String>(), vm.albumSongs(99).first().map { it.key })
    }

    @Test fun `an artist's and a folder's songs follow the Library tab's sort`() = runTest {
        app.grantAudioPermission()
        putLibrary()
        val vm = library()
        vm.onPermissionChecked(true)
        val longest = SortOrder(SortField.DURATION, ascending = false)
        vm.setSort(Tab.LIBRARY, longest)
        vm.sortedSongs.first { it?.firstOrNull()?.key == "c" }
        assertEquals(listOf("c", "a"), vm.artistSongs("Ann").first().map { it.key })
        assertEquals(listOf("c", "a"), vm.folderSongs("Music/").first().map { it.key })
        assertEquals(listOf("b"), vm.folderSongs("Music/Live/").first().map { it.key })
        assertEquals(emptyList<String>(), vm.artistSongs(null).first())
    }

    @Test fun `the songs with no artist are their own artist`() = runTest {
        app.grantAudioPermission()
        db.putSongs(song("x", title = "Untagged", artist = null), song("y", title = "Tagged", artist = "null"))
        val vm = library()
        vm.onPermissionChecked(true)
        assertEquals(listOf("x"), vm.artistSongs(null).first { it.isNotEmpty() }.map { it.key })
        assertEquals(listOf("y"), vm.artistSongs("null").first { it.isNotEmpty() }.map { it.key })
    }

    @Test fun `search finds songs, albums and artists of the library`() = runTest {
        app.grantAudioPermission()
        putLibrary()
        val vm = library()
        vm.onPermissionChecked(true)
        val results = vm.searchIndex.ready().query("ann")
        assertEquals(listOf("a", "c"), results.songs.map { it.key }.sorted())
        assertEquals(listOf(1L), results.albums.map { it.albumId })
        assertEquals(listOf("Ann"), results.artists.map { it.name })
    }

    // Folder rules and the length limit

    @Test fun `excluding folders can be undone with what it returned`() = runTest {
        val vm = library()
        vm.setFolderRule("Music/Old/", include = false)
        vm.folderRules.first { it.isNotEmpty() }
        val before = vm.excludeFolders(listOf("Music/Live/", "Podcasts/"))
        assertEquals(
            setOf(FolderRule("Music/Old/", false), FolderRule("Music/Live/", false), FolderRule("Podcasts/", false)),
            vm.folderRules.first { it.size == 3 }.toSet(),
        )
        vm.restoreFolderRules(before)
        assertEquals(listOf(FolderRule("Music/Old/", false)), vm.folderRules.first { it.size == 1 })
    }

    @Test fun `showing only folders can be undone with what it returned`() = runTest {
        val vm = library()
        val before = vm.showOnlyFolders(listOf("Music/Live/"))
        assertEquals(listOf(FolderRule("Music/Live/", true)), vm.folderRules.first { it.isNotEmpty() })
        vm.restoreFolderRules(before)
        assertEquals(emptyList<FolderRule>(), vm.folderRules.first { it.isEmpty() })
    }

    @Test fun `a folder rule set and removed`() = runTest {
        val vm = library()
        vm.setFolderRule("Music/", include = true)
        assertEquals(listOf(FolderRule("Music/", true)), vm.folderRules.first { it.isNotEmpty() })
        vm.removeFolderRule("Music/")
        assertEquals(emptyList<FolderRule>(), vm.folderRules.first { it.isEmpty() })
    }

    @Test fun `the length limit is none until set, then kept`() = runTest {
        val vm = library()
        assertEquals(LengthLimit(), vm.lengthLimit.first())
        val limit = LengthLimit(minDurationMs = 30_000, maxDurationMs = 0)
        vm.setLengthLimit(limit)
        assertEquals(limit, vm.lengthLimit.first { it == limit })
    }

    @Test fun `a refresh with Android's music list not answering is reported as refused`() = runTest {
        app.grantAudioPermission()
        assertNull(library().refresh())
    }

    // Settings it carries

    @Test fun `each setting starts as its default before it is read`() = runTest {
        val vm = library()
        assertEquals(MiniPlayerStyle.BAR, vm.miniPlayerStyle.value)
        assertEquals(LockScreenButtons.SHUFFLE_CLOSE, vm.lockScreenButtons.value)
        assertTrue(vm.barsBlur.value)
        assertEquals(ArtworkColors.PLAYER, vm.artworkColors.value)
        assertFalse(vm.lockHiding.value)
        assertTrue(vm.showBitrate.value)
        assertEquals(SongPrivacy.SHOW, vm.songPrivacy.value)
        assertFalse(vm.skipSilence.value)
        assertFalse(vm.pitchFollowsSpeed.value)
        assertFalse(vm.hiResOutput.value)
        assertEquals(VolumeLevelling.OFF, vm.volumeLevelling.value)
        assertEquals(Crossfade.OFF, vm.crossfade.value)
        assertEquals(SeekStep.S10, vm.seekStep.value)
        assertEquals(CardCorner.BOTTOM_END, vm.cardCorner.value)
    }

    @Test fun `the A-B tip is shown until marked seen, then never again`() = runTest {
        val vm = library()
        // (Before the setting is read it counts as seen, so the tip never flashes up; too quick to catch here.)
        assertFalse(vm.loopTipSeen.first { !it })
        vm.setLoopTipSeen()
        assertTrue(vm.loopTipSeen.first { it })
        assertTrue(app.settings.loopTipSeen.first())
    }

    @Test fun `every setting changed here is saved`() = runTest {
        val vm = library()
        vm.setMiniPlayerStyle(MiniPlayerStyle.CARD)
        vm.setLockScreenButtons(LockScreenButtons.REPEAT_CLOSE)
        vm.setBarsBlur(false)
        vm.setArtworkColors(ArtworkColors.OFF)
        vm.setLockHiding(true)
        vm.setShowBitrate(false)
        vm.setSongPrivacy(SongPrivacy.ALWAYS_HIDE)
        vm.setSkipSilence(true)
        vm.setPitchFollowsSpeed(true)
        vm.setHiResOutput(true)
        vm.setVolumeLevelling(VolumeLevelling.TRACK)
        vm.setCrossfade(Crossfade.S8)
        vm.setSeekStep(SeekStep.S15)
        vm.setCardCorner(CardCorner.BOTTOM_START)
        vm.setView(Tab.ALBUMS, ViewMode.LIST)

        assertEquals(CardCorner.BOTTOM_START, vm.cardCorner.first { it == CardCorner.BOTTOM_START })
        val s = app.settings
        // Saved in the order asked: once the last is, all are.
        assertEquals(ViewMode.LIST, s.viewMode("ALBUMS", ViewMode.GRID).first { it == ViewMode.LIST })
        assertEquals(MiniPlayerStyle.CARD, s.miniPlayerStyle.first())
        assertEquals(LockScreenButtons.REPEAT_CLOSE, s.lockScreenButtons.first())
        assertFalse(s.barsBlur.first())
        assertEquals(ArtworkColors.OFF, s.artworkColors.first())
        assertTrue(s.lockHiding.first())
        assertFalse(s.showBitrate.first())
        assertEquals(SongPrivacy.ALWAYS_HIDE, s.songPrivacy.first())
        assertTrue(s.skipSilence.first())
        assertTrue(s.pitchFollowsSpeed.first())
        assertTrue(s.hiResOutput.first())
        assertEquals(VolumeLevelling.TRACK, s.volumeLevelling.first())
        assertEquals(Crossfade.S8, s.crossfade.first())
        assertEquals(SeekStep.S15, s.seekStep.first())
        assertEquals(ViewMode.LIST, s.viewMode("ALBUMS", ViewMode.GRID).first())
        // And the view model shows them.
        assertEquals(Crossfade.S8, vm.crossfade.first { it == Crossfade.S8 })
        assertEquals(ViewMode.LIST, vm.views.getValue(Tab.ALBUMS).first { it == ViewMode.LIST })
    }

    @Test fun `only artists, albums and genres have a list or grid choice, each with its default`() = runTest {
        val vm = library()
        assertEquals(setOf(Tab.ARTISTS, Tab.ALBUMS, Tab.GENRES), vm.views.keys)
        assertEquals(ViewMode.LIST, vm.views.getValue(Tab.ARTISTS).value)
        assertEquals(ViewMode.GRID, vm.views.getValue(Tab.ALBUMS).value)
        assertEquals(ViewMode.LIST, vm.views.getValue(Tab.GENRES).value)
    }
}

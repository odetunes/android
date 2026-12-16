package com.example.audioplay.ui.selection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.compose.runtime.saveable.SaverScope
import com.example.audioplay.data.Song
import com.example.audioplay.playback.QueueItem
import org.junit.Test

class SelectionTest {

    private val folders = listOf("Music/A/", "Music/B/", "Music/C/").map { Pick.Folder(it, it) }
    private fun list(picks: List<Pick> = folders, owner: String = "tab:FOLDERS") = SelectionList(owner, picks, hiddenSongs = false)

    @Test
    fun startTicksTheRowAndTogglesFollow() {
        val selection = Selection()
        selection.start("tab:FOLDERS", folders[1].key)
        selection.shows(list())
        assertEquals(listOf(folders[1]), selection.picks)

        selection.toggle(folders[0].key)
        // In the list's order, not the order ticked.
        assertEquals(listOf(folders[0], folders[1]), selection.picks)
    }

    @Test
    fun uncheckingTheLastRowEndsIt() {
        val selection = Selection()
        selection.start("tab:FOLDERS", folders[0].key)
        selection.toggle(folders[0].key)
        assertFalse(selection.active)
        assertNull(selection.owner)
    }

    @Test
    fun selectAllTicksEveryRow() {
        val selection = Selection()
        selection.start("tab:FOLDERS", folders[0].key)
        selection.shows(list())
        assertFalse(selection.allTicked)
        selection.selectAll()
        assertTrue(selection.allTicked)
        assertEquals(folders, selection.picks)
    }

    @Test
    fun rowsThatLeaveTheListAreUnticked() {
        val selection = Selection()
        selection.start("tab:FOLDERS", folders[0].key)
        selection.toggle(folders[2].key)
        selection.shows(list())
        // Folder C excluded elsewhere: gone from the list.
        selection.shows(list(folders.take(2)))
        assertEquals(setOf(folders[0].key), selection.keys)
        // And A too: nothing ticked is left, so the selection ends.
        selection.shows(list(folders.drop(1).take(1)))
        assertFalse(selection.active)
    }

    @Test
    fun anotherListIsIgnored() {
        val selection = Selection()
        selection.start("tab:FOLDERS", folders[0].key)
        selection.shows(list(emptyList(), owner = "tab:ALBUMS"))
        assertTrue(selection.active)
        assertEquals(setOf(folders[0].key), selection.keys)
    }

    @Test
    fun startingInAnotherListReplacesTheSelection() {
        val selection = Selection()
        selection.start("tab:FOLDERS", folders[0].key)
        selection.shows(list())
        selection.start("tab:ALBUMS", Pick.Album(7, "X").key)
        assertEquals("tab:ALBUMS", selection.owner)
        assertEquals(setOf("album:7"), selection.keys)
        // The folders' list isn't the albums'.
        assertNull(selection.list)
    }

    @Test
    fun keysTellRowsApart() {
        assertEquals("artist", Pick.Artist(null).key)
        assertEquals("artist:null", Pick.Artist("null").key)
    }

    private fun song(key: String) = Song(
        key = key, mediaStoreId = 1, title = key, artist = null, album = null, albumId = 0, durationMs = 1,
        dateAddedSec = 0, folder = "Music/", year = null, track = null, bitrate = null,
    )

    private fun queued(key: String, songKey: String, index: Int) = Pick.Queued(QueueItem(key, songKey, index, songKey, null, null))

    @Test
    fun theBarsShowOnlyOnceTheListHasSaidWhatItShows() {
        val selection = Selection()
        assertFalse(selection.barsShown)
        selection.start("tab:FOLDERS", folders[0].key)
        assertTrue(selection.active)
        assertFalse(selection.barsShown)
        assertEquals(emptyList<Pick>(), selection.picks)
        assertFalse(selection.allTicked)
        selection.shows(list())
        assertTrue(selection.barsShown)
    }

    @Test
    fun startingAgainInTheSameListKeepsItsListAndTicksOnlyTheNewRow() {
        val selection = Selection()
        selection.start("tab:FOLDERS", folders[0].key)
        selection.shows(list())
        selection.toggle(folders[1].key)
        selection.start("tab:FOLDERS", folders[2].key)
        assertEquals(listOf(folders[2]), selection.picks)
        assertTrue(selection.barsShown)
    }

    @Test
    fun selectAllBeforeTheListHasSaidDoesNothing() {
        val selection = Selection()
        selection.start("tab:FOLDERS", folders[0].key)
        selection.selectAll()
        assertEquals(setOf(folders[0].key), selection.keys)
    }

    @Test
    fun clearEndsEverything() {
        val selection = Selection()
        selection.start("tab:FOLDERS", folders[0].key)
        selection.shows(list())
        selection.clear()
        assertFalse(selection.active)
        assertFalse(selection.barsShown)
        assertEquals(emptySet<String>(), selection.keys)
        assertEquals(emptyList<Pick>(), selection.picks)
        // A list showing after the end doesn't bring it back.
        selection.shows(list())
        assertFalse(selection.active)
    }

    @Test
    fun aListShowingTheSameRowsInAnotherOrderKeepsTheTicksInTheNewOrder() {
        val selection = Selection()
        selection.start("tab:FOLDERS", folders[2].key)
        selection.toggle(folders[0].key)
        selection.shows(list(folders.reversed()))
        assertEquals(listOf(folders[2], folders[0]), selection.picks)
    }

    @Test
    fun keptThroughARotationOwnerAndKeys() {
        val selection = Selection()
        selection.start("tab:FOLDERS", folders[0].key)
        selection.toggle(folders[2].key)
        val saved = with(Selection.Saver) { SaverScope { true }.save(selection) }!!
        val restored = Selection.Saver.restore(saved)!!
        assertEquals("tab:FOLDERS", restored.owner)
        assertEquals(setOf(folders[0].key, folders[2].key), restored.keys)
        // Its list says what it shows again after the rotation.
        assertFalse(restored.barsShown)
        restored.shows(list())
        assertEquals(listOf(folders[0], folders[2]), restored.picks)
    }

    @Test
    fun noSelectionIsKeptAsNone() {
        // Nothing is saved: the screen makes a new, empty selection.
        assertNull(with(Selection.Saver) { SaverScope { true }.save(Selection()) })
    }

    @Test
    fun aRowTicksOnlyInItsOwnList() {
        val selection = Selection()
        val folderRows = Selectable(selection, "tab:FOLDERS")
        val albumRows = Selectable(selection, "tab:ALBUMS")
        // Not selecting: no tick shown.
        assertEquals(null, folderRows.row(folders[0]).ticked)
        folderRows.row(folders[0]).start()
        assertTrue(folderRows.selecting)
        assertFalse(albumRows.selecting)
        assertEquals(true, folderRows.row(folders[0]).ticked)
        assertEquals(false, folderRows.row(folders[1]).ticked)
        assertEquals(null, albumRows.row(Pick.Album(1, "A")).ticked)
        folderRows.row(folders[1]).toggle()
        assertEquals(true, folderRows.row(folders[1]).ticked)
        folderRows.row(folders[0]).toggle()
        folderRows.row(folders[1]).toggle()
        assertFalse(selection.active)
    }

    @Test
    fun theSameSongTwiceInAPlaylistOrTheQueueIsTwoRows() {
        val a = song("a")
        val first = Pick.Entry(1, "Mix", entryId = 10, song = a)
        val second = Pick.Entry(1, "Mix", entryId = 11, song = a)
        assertTrue(first.key != second.key)
        val q1 = queued("a#0", "a", 0)
        val q2 = queued("a#1", "a", 3)
        assertTrue(q1.key != q2.key)
        val selection = Selection()
        selection.start("playlist:1", first.key)
        selection.shows(SelectionList("playlist:1", listOf(first, second), hiddenSongs = false))
        assertEquals(listOf(first), selection.picks)
    }

    @Test
    fun keysOfEveryKindAreApart() {
        val picks = listOf(
            Pick.OneSong(song("1")), Pick.Entry(1, "P", 1, song("1")), Pick.Album(1, "A"), Pick.Artist("1"),
            Pick.Folder("1", "1"), Pick.Playlist(1, "1"), queued("1", "1", 0),
        )
        assertEquals(picks.size, picks.map { it.key }.toSet().size)
    }
}

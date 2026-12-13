package com.example.audioplay.ui.selection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
}

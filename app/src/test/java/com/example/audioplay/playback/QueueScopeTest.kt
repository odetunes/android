package com.example.audioplay.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueScopeTest {

    // The album S1..S5; the queue started while S2 played.
    private val album = ListContext(listOf("S1", "S2", "S3", "S4", "S5"), anchor = 1)

    @Test
    fun listContinuesAfterTheAnchor() {
        assertEquals(2, album.resumeIndex) // S3
    }

    @Test
    fun queueStartedAtTheListsLastSongHasNothingToContinue() {
        assertNull(album.copy(anchor = 4).resumeIndex)
    }

    @Test
    fun queueStartedFromAnEmptyPlayerHasNoList() {
        val none = ListContext(emptyList<String>(), anchor = -1)
        assertNull(none.resumeIndex)
        assertEquals(emptyList<String>() to emptyList<String>(), none.around(currentIsAnchor = false))
    }

    @Test
    fun clearWhileTheAnchorPlaysPutsItBackInItsPlace() {
        // S2 keeps playing: S1 before it, S3..S5 after.
        assertEquals(listOf("S1") to listOf("S3", "S4", "S5"), album.around(currentIsAnchor = true))
    }

    @Test
    fun clearWhileAQueuedSongPlaysSlotsItInAfterTheAnchor() {
        // X keeps playing: Previous goes to S2, Next to S3.
        assertEquals(listOf("S1", "S2") to listOf("S3", "S4", "S5"), album.around(currentIsAnchor = false))
    }

    @Test
    fun droppingSongsKeepsTheAnchorOnItsSong() {
        val dropped = album.filter { it != "S1" }
        assertEquals(listOf("S2", "S3", "S4", "S5"), dropped.songs)
        assertEquals(0, dropped.anchor) // still S2
        assertEquals("S3", dropped.songs[dropped.resumeIndex!!])
    }

    @Test
    fun droppingTheAnchorStillContinuesFromTheSameNextSong() {
        val dropped = album.filter { it != "S2" }
        assertEquals(0, dropped.anchor) // S1, the song before
        assertEquals("S3", dropped.songs[dropped.resumeIndex!!])
    }

    @Test
    fun droppingTheFirstSongAsAnchorLeavesNoneBefore() {
        val first = album.copy(anchor = 0).filter { it != "S1" }
        assertEquals(-1, first.anchor)
        assertEquals("S2", first.songs[first.resumeIndex!!])
    }

    @Test
    fun droppingSongsAfterTheAnchorLeavesItAlone() {
        val dropped = album.filter { it != "S3" }
        assertEquals(1, dropped.anchor)
        assertEquals("S4", dropped.songs[dropped.resumeIndex!!])
    }

    @Test
    fun remapAnchorFromSavedRows() {
        // Saved rows 0..4; rows 0 and 2 are gone on load.
        assertEquals(0, ListContext.remapAnchor(listOf(1, 3, 4), anchor = 1))
        assertEquals(0, ListContext.remapAnchor(listOf(1, 3, 4), anchor = 2))
        assertEquals(1, ListContext.remapAnchor(listOf(1, 3, 4), anchor = 3))
    }
}

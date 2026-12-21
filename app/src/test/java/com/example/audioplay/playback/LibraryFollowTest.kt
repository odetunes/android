package com.example.audioplay.playback

import com.example.audioplay.playback.LibraryFollow.AfterFailure
import com.example.audioplay.playback.LibraryFollow.Change.Readdress
import com.example.audioplay.playback.LibraryFollow.Change.Remove
import com.example.audioplay.playback.LibraryFollow.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryFollowTest {

    // Songs a..e, each at its old address.
    private val queue = "abcde".map { Song("$it", "old/$it") }
    private val unchanged = queue.associate { it.key to it.address!! }

    private fun library(vararg changes: Pair<String, String?>): Map<String, String> {
        val library = unchanged.toMutableMap()
        for ((key, address) in changes) if (address == null) library.remove(key) else library[key] = address
        return library
    }

    /** The changes applied to the songs, as the player does. */
    private fun applied(songs: List<Song>, library: Map<String, String>): List<Song> {
        val result = songs.toMutableList()
        for (change in LibraryFollow.changes(songs, library)) when (change) {
            is Remove -> result.subList(change.start, change.end).clear()
            is Readdress -> for (i in change.addresses.indices) result[change.start + i] = result[change.start + i].copy(address = change.addresses[i])
        }
        return result
    }

    @Test
    fun nothingChangedChangesNothing() {
        assertEquals(emptyList<LibraryFollow.Change>(), LibraryFollow.changes(queue, unchanged))
    }

    @Test
    fun emptyQueueChangesNothing() {
        assertEquals(emptyList<LibraryFollow.Change>(), LibraryFollow.changes(emptyList(), unchanged))
    }

    @Test
    fun allMovedIsOneReaddress() {
        // The SD card swap: every file at a new address, one rebuild of the queue.
        val moved = queue.associate { it.key to "new/${it.key}" }
        assertEquals(listOf(Readdress(0, queue.map { "new/${it.key}" })), LibraryFollow.changes(queue, moved))
    }

    @Test
    fun allGoneIsOneRemove() {
        assertEquals(listOf(Remove(0, 5)), LibraryFollow.changes(queue, emptyMap()))
    }

    @Test
    fun neighboursMakeOneChangeEach() {
        val library = library("b" to "new/b", "c" to "new/c", "e" to null)
        assertEquals(
            listOf(Remove(4, 5), Readdress(1, listOf("new/b", "new/c"))),
            LibraryFollow.changes(queue, library),
        )
    }

    @Test
    fun lastFirstSoEarlierIndicesStayValid() {
        // Gone, moved, gone, moved: each change before is at a lower index than the one after it.
        val library = library("a" to null, "b" to "new/b", "c" to null, "d" to "new/d")
        val changes = LibraryFollow.changes(queue, library)
        assertEquals(listOf(Readdress(3, listOf("new/d")), Remove(2, 3), Readdress(1, listOf("new/b")), Remove(0, 1)), changes)
        assertEquals(listOf(Song("b", "new/b"), Song("d", "new/d"), Song("e", "old/e")), applied(queue, library))
    }

    @Test
    fun songOnIsReaddressedAlone() {
        // c is on: the player keeps it at its index only when it's replaced by itself.
        val moved = queue.associate { it.key to "new/${it.key}" }
        assertEquals(
            listOf(Readdress(3, listOf("new/d", "new/e")), Readdress(2, listOf("new/c")), Readdress(0, listOf("new/a", "new/b"))),
            LibraryFollow.changes(queue, moved, current = 2),
        )
    }

    @Test
    fun songOnFirstOrLastIsAloneToo() {
        val moved = queue.associate { it.key to "new/${it.key}" }
        assertEquals(listOf(Readdress(1, listOf("new/b", "new/c", "new/d", "new/e")), Readdress(0, listOf("new/a"))), LibraryFollow.changes(queue, moved, current = 0))
        assertEquals(listOf(Readdress(4, listOf("new/e")), Readdress(0, listOf("new/a", "new/b", "new/c", "new/d"))), LibraryFollow.changes(queue, moved, current = 4))
    }

    @Test
    fun songOnUnmovedLeavesItsNeighboursGrouped() {
        val library = library("a" to "new/a", "b" to "new/b")
        assertEquals(listOf(Readdress(0, listOf("new/a", "new/b"))), LibraryFollow.changes(queue, library, current = 3))
    }

    @Test
    fun goneNextToMovedStaySeparate() {
        val library = library("c" to null, "d" to "new/d")
        assertEquals(listOf(Readdress(3, listOf("new/d")), Remove(2, 3)), LibraryFollow.changes(queue, library))
    }

    @Test
    fun sameSongTwiceFollowsBothTimes() {
        // A song added to the queue twice: both copies move.
        val songs = listOf(Song("a", "old/a"), Song("b", "old/b"), Song("a", "old/a"))
        val library = mapOf("a" to "new/a", "b" to "old/b")
        assertEquals(listOf(Song("a", "new/a"), Song("b", "old/b"), Song("a", "new/a")), applied(songs, library))
    }

    @Test
    fun songWithoutAnAddressGetsOne() {
        val songs = listOf(Song("a", null), Song("b", "old/b"))
        assertEquals(listOf(Readdress(0, listOf("old/a"))), LibraryFollow.changes(songs, unchanged))
    }

    @Test
    fun songsAlreadyAtTheNewAddressAreLeftAlone() {
        // A second pass, after the first applied: nothing more to do.
        val library = library("b" to "new/b", "d" to null)
        assertEquals(emptyList<LibraryFollow.Change>(), LibraryFollow.changes(applied(queue, library), library))
    }

    // After a song fails to play.

    @Test
    fun loadedPausedWaitsQuietly() {
        // The app opened on a song whose file moved: no chain of skips, no messages.
        assertEquals(AfterFailure.WAIT, LibraryFollow.afterFailure(playWhenReady = false, failedInARow = 1, songCount = 5, canSkip = true))
    }

    @Test
    fun playingSkipsToTheNext() {
        assertEquals(AfterFailure.SKIP, LibraryFollow.afterFailure(playWhenReady = true, failedInARow = 1, songCount = 5, canSkip = true))
    }

    @Test
    fun playingStopsOnceEverySongFailed() {
        assertEquals(AfterFailure.STOP, LibraryFollow.afterFailure(playWhenReady = true, failedInARow = 5, songCount = 5, canSkip = true))
    }

    @Test
    fun playingStopsWithNoNextSong() {
        assertEquals(AfterFailure.STOP, LibraryFollow.afterFailure(playWhenReady = true, failedInARow = 1, songCount = 5, canSkip = false))
    }

    @Test
    fun playingTheOnlySongStops() {
        assertEquals(AfterFailure.STOP, LibraryFollow.afterFailure(playWhenReady = true, failedInARow = 1, songCount = 1, canSkip = false))
    }
}

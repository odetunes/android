package com.example.audioplay.ui.common

import com.example.audioplay.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharePlanTest {

    private fun song(n: Int, cueTrack: Int? = null) = Song(
        key = "k$n", mediaStoreId = n.toLong(), title = "t$n", artist = null, album = null,
        albumId = 0, durationMs = 1000, dateAddedSec = 0, folder = "Music/", year = null, track = null, bitrate = null,
        cueTrack = cueTrack,
    )

    @Test fun `songs that are files are all sent, in order`() {
        val songs = listOf(song(1), song(2), song(3))
        assertEquals(SharePlan(songs, skipped = 0, tooMany = false), planShare(songs))
    }

    @Test fun `tracks of an album kept as one file are left out and counted`() {
        val plan = planShare(listOf(song(1), song(2, cueTrack = 1), song(3), song(4, cueTrack = 2)))
        assertEquals(listOf("k1", "k3"), plan.files.map { it.key })
        assertEquals(2, plan.skipped)
    }

    @Test fun `only such tracks, nothing to send and all counted`() {
        val plan = planShare(listOf(song(1, cueTrack = 1), song(2, cueTrack = 2)))
        assertTrue(plan.files.isEmpty())
        assertEquals(2, plan.skipped)
    }

    @Test fun `up to the limit is sent, past it nothing`() {
        assertFalse(planShare((1..MAX_SHARED).map { song(it) }).tooMany)
        assertTrue(planShare((1..MAX_SHARED + 1).map { song(it) }).tooMany)
    }

    @Test fun `left-out tracks don't count toward the limit`() {
        val songs = (1..MAX_SHARED).map { song(it) } + song(0, cueTrack = 1)
        assertFalse(planShare(songs).tooMany)
    }
}

package com.example.audioplay.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayCounterTest {

    private var clock = 0L
    private val counted = mutableListOf<String>()
    private val counter = PlayCounter(now = { clock }, onCounted = { counted += it })

    private fun play(ms: Long) {
        clock += ms
        counter.check()
    }

    @Test fun `counts at half the song`() {
        counter.onItemStarted("a", durationMs = 180_000, isPlaying = true)
        play(89_000)
        assertEquals(emptyList<String>(), counted)
        play(1_000)
        assertEquals(listOf("a"), counted)
    }

    @Test fun `long songs count at 4 minutes`() {
        counter.onItemStarted("a", durationMs = 60 * 60_000, isPlaying = true)
        play(240_000)
        assertEquals(listOf("a"), counted)
    }

    @Test fun `counts once per play`() {
        counter.onItemStarted("a", durationMs = 100_000, isPlaying = true)
        play(60_000)
        play(30_000)
        assertEquals(listOf("a"), counted)
    }

    @Test fun `paused time does not count`() {
        counter.onItemStarted("a", durationMs = 100_000, isPlaying = true)
        play(30_000)
        counter.onIsPlayingChanged(false)
        clock += 600_000 // paused for 10 minutes
        counter.onIsPlayingChanged(true)
        play(10_000)
        assertEquals(emptyList<String>(), counted) // 40s heard of the needed 50s
        play(10_000)
        assertEquals(listOf("a"), counted)
    }

    @Test fun `skipping early does not count`() {
        counter.onItemStarted("a", durationMs = 100_000, isPlaying = true)
        play(10_000)
        counter.onItemStarted("b", durationMs = 100_000, isPlaying = true)
        assertEquals(emptyList<String>(), counted)
    }

    @Test fun `crossing the threshold right before a skip still counts`() {
        counter.onItemStarted("a", durationMs = 100_000, isPlaying = true)
        clock += 50_000 // no tick in between: the skip itself must check
        counter.onItemStarted("b", durationMs = 100_000, isPlaying = true)
        assertEquals(listOf("a"), counted)
    }

    @Test fun `time heard before the duration is known is kept`() {
        counter.onItemStarted("a", durationMs = 0, isPlaying = true)
        play(30_000)
        counter.onIsPlayingChanged(false)
        counter.onIsPlayingChanged(true)
        counter.onDurationKnown(100_000)
        play(20_000)
        assertEquals(listOf("a"), counted)
    }

    @Test fun `repeat counts again`() {
        counter.onItemStarted("a", durationMs = 100_000, isPlaying = true)
        play(100_000)
        counter.onItemStarted("a", durationMs = 100_000, isPlaying = true)
        play(100_000)
        assertEquals(listOf("a", "a"), counted)
    }
}

package com.example.audioplay.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SampleRetimerTest {

    @Test
    fun `an AAC reader's rounded frame times become exact, even after an hour`() {
        // Media3 gives each 1024-sample frame at 44.1 kHz as 23,219 µs.
        val times = SampleRetimer().apply { sampleRate = 44100 }
        val frames = 155_000 // an hour
        var last = 0L
        for (k in 0..frames) last = times.timeOf(k * 23_219L)
        assertEquals(frames * 1024L * 1_000_000 / 44100, last)
    }

    @Test
    fun `after a seek the first sample is at the time given and the rest are counted on exactly`() {
        val times = SampleRetimer().apply { sampleRate = 44100 }
        times.timeOf(0)
        // A reader that counts from 0 after a seek (AC-3, AMR).
        times.seekTo(61_000_000)
        assertEquals(61_000_000L, times.timeOf(0))
        assertEquals(61_000_000L + 2 * 1024L * 1_000_000 / 44100, run { times.timeOf(23_219); times.timeOf(46_438) })
        // A reader that counts from its own estimate (MP3's VBR header), its steps exact but each time rounded.
        times.seekTo(30_000_000)
        assertEquals(30_000_000L, times.timeOf(30_450_000))
        assertEquals(30_000_000L + 1152L * 1_000_000 / 44100, times.timeOf(30_450_000 + 1152L * 1_000_000 / 44100))
    }

    @Test
    fun `frames of differing sample counts are counted each by its own`() {
        // E-AC-3 at 48 kHz: frames of 1, 2, 3 and 6 blocks of 256 samples, each length rounded down.
        val times = SampleRetimer().apply { sampleRate = 48000 }
        var reader = 0L
        var exact = 0L
        times.timeOf(0)
        for (blocks in listOf(1, 2, 3, 6, 6, 1)) {
            reader += 256L * blocks * 1_000_000 / 48000
            exact += 256L * blocks
            assertEquals(exact * 1_000_000 / 48000, times.timeOf(reader))
        }
    }

    @Test
    fun `before any seek, and after one with no known time, the first sample keeps the reader's own time`() {
        val times = SampleRetimer().apply { sampleRate = 8000 }
        assertEquals(52_000L, times.timeOf(52_000))
        assertEquals(72_000L, times.timeOf(72_000))
        times.seekTo(null)
        assertEquals(0L, times.timeOf(0))
        assertEquals(20_000L, times.timeOf(20_000))
    }

    @Test
    fun `without a rate the reader's own spacing is kept, and counting goes on once it's known`() {
        val times = SampleRetimer()
        times.seekTo(10_000_000)
        assertEquals(10_000_000L, times.timeOf(0))
        assertEquals(10_023_219L, times.timeOf(23_219))
        times.sampleRate = 44100
        assertEquals(10_023_219L + 1024L * 1_000_000 / 44100, times.timeOf(46_438))
    }
}

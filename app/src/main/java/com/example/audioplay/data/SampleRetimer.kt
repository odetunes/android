package com.example.audioplay.data

/**
 * Gives a frame reader's samples their exact times: the samples counted
 * since the first one (after a seek, or from the start), over the rate.
 *
 * Media3's AAC and AC-3 readers add each frame's length rounded down to a
 * whole µs (an AAC frame at 44.1 kHz is 23,219.95 µs, given as 23,219), so
 * their times fall behind, some 2.5 ms a minute; and after a seek their
 * times are off (AC-3's and AMR's count from 0; MP3's from its own estimate
 * of the position's time). A frame's count of samples is a whole number, so
 * it's found exactly from its rounded length and the rate.
 *
 * The first sample after [seekTo] is at the time it's given (the time of
 * the frame the seek's position is the start of); before any seek, or after
 * one to a position with no known time (a read started over from the
 * file's start), at the reader's own time.
 */
internal class SampleRetimer {
    /** The samples' rate (from the track's format); 0 until known, the reader's own spacing kept meanwhile. */
    var sampleRate = 0
        set(value) {
            if (value == field) return
            // Counted on from here at the new rate.
            baseUs = currentUs()
            samples = 0
            field = value
        }

    /** The time of the first sample after a seek; null for the reader's own. */
    private var startUs: Long? = null

    /** Whether the next sample is the first after a seek, or ever. */
    private var first = true

    /** The time the count starts from, the reader's latest time, and the samples counted. */
    private var baseUs = 0L
    private var lastUs = 0L
    private var samples = 0L

    fun seekTo(timeUs: Long?) {
        startUs = timeUs
        first = true
    }

    fun timeOf(sampleUs: Long): Long {
        if (first) {
            first = false
            baseUs = startUs ?: sampleUs
            lastUs = sampleUs
            samples = 0
            return baseUs
        }
        val stepUs = sampleUs - lastUs
        lastUs = sampleUs
        if (sampleRate <= 0) {
            baseUs += stepUs
        } else {
            // The frame's whole count of samples: its length is that over the
            // rate, rounded to within a µs.
            samples += (stepUs * sampleRate + 500_000) / 1_000_000
        }
        return currentUs()
    }

    private fun currentUs(): Long = baseUs + if (sampleRate > 0) samples * 1_000_000 / sampleRate else 0
}

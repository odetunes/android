package com.example.audioplay.playback.crossfade

import kotlin.math.PI
import kotlin.math.sin

/**
 * A crossfade's gain over a song's position (µs). Equal-power curves: the
 * incoming song rises as sin, the outgoing falls as cos, so their combined
 * loudness stays level through the crossfade instead of dipping in the middle.
 */
sealed interface Fade {
    fun gain(positionUs: Long): Float

    /** Whether every position in [fromUs, toUs) is at full volume (no work to do). */
    fun isUnity(fromUs: Long, toUs: Long): Boolean

    /** The incoming song: silent at the start, full after [lengthUs]. */
    data class In(val lengthUs: Long) : Fade {
        override fun gain(positionUs: Long) =
            if (positionUs >= lengthUs) 1f else sin(PI / 2 * positionUs.coerceAtLeast(0) / lengthUs).toFloat()

        override fun isUnity(fromUs: Long, toUs: Long) = fromUs >= lengthUs
    }

    /** The outgoing song: full until [lengthUs] before [endUs], silent at the end. */
    data class Out(val endUs: Long, val lengthUs: Long) : Fade {
        override fun gain(positionUs: Long): Float {
            val left = endUs - positionUs
            return if (left >= lengthUs) 1f else sin(PI / 2 * left.coerceAtLeast(0) / lengthUs).toFloat()
        }

        override fun isUnity(fromUs: Long, toUs: Long) = endUs - toUs >= lengthUs
    }
}

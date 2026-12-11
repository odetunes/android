package com.example.audioplay.playback.crossfade

import kotlin.math.PI
import kotlin.math.sin

/**
 * A crossfade's gain over a song's position (µs). Equal-power curves: the
 * incoming song rises as sin, the outgoing falls as cos, so their combined
 * loudness stays level through the crossfade instead of dipping in the middle.
 * The playback service sets each player's volume from it as the song plays.
 */
sealed interface Fade {
    fun gain(positionUs: Long): Float

    /** Whether the fade is over for good from [positionUs] on, as the song plays forward. */
    fun isDoneAt(positionUs: Long): Boolean

    /** The incoming song: silent at the start, full after [lengthUs]. */
    data class In(val lengthUs: Long) : Fade {
        override fun gain(positionUs: Long) =
            if (positionUs >= lengthUs) 1f else sin(PI / 2 * positionUs.coerceAtLeast(0) / lengthUs).toFloat()

        override fun isDoneAt(positionUs: Long) = positionUs >= lengthUs
    }

    /** The outgoing song: full until [lengthUs] before [endUs], silent at the end. */
    data class Out(val endUs: Long, val lengthUs: Long) : Fade {
        override fun gain(positionUs: Long): Float {
            val left = endUs - positionUs
            return if (left >= lengthUs) 1f else sin(PI / 2 * left.coerceAtLeast(0) / lengthUs).toFloat()
        }

        /** Never: it ends with its song (the service then stops that player). */
        override fun isDoneAt(positionUs: Long) = false
    }
}

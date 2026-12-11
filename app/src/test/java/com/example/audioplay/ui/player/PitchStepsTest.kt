package com.example.audioplay.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PitchStepsTest {

    @Test fun `semitones scale the pitch, twelve to an octave`() {
        assertEquals(1f, PitchSteps.pitch(speed = 1.5f, semitones = 0, followsSpeed = false), 1e-6f)
        assertEquals(2f, PitchSteps.pitch(speed = 1f, semitones = 12, followsSpeed = false), 1e-6f)
        assertEquals(0.5f, PitchSteps.pitch(speed = 1f, semitones = -12, followsSpeed = false), 1e-6f)
    }

    @Test fun `following the speed, slower is deeper, with the semitones on top`() {
        assertEquals(0.75f, PitchSteps.pitch(speed = 0.75f, semitones = 0, followsSpeed = true), 1e-6f)
        assertEquals(1.5f, PitchSteps.pitch(speed = 0.75f, semitones = 12, followsSpeed = true), 1e-6f)
    }

    @Test fun `reads back the semitones it was given, at any speed, either way`() {
        for (speed in listOf(0.5f, 0.75f, 1f, 1.25f, 2f)) for (follows in listOf(false, true)) {
            for (semitones in -PitchSteps.MAX..PitchSteps.MAX) {
                val pitch = PitchSteps.pitch(speed, semitones, follows)
                assertEquals(semitones, PitchSteps.semitones(speed, pitch, follows))
            }
        }
    }

    @Test fun `a pitch beyond the range reads as its end`() {
        assertEquals(PitchSteps.MAX, PitchSteps.semitones(speed = 1f, pitch = 8f, followsSpeed = false))
        assertEquals(-PitchSteps.MAX, PitchSteps.semitones(speed = 1f, pitch = 0.1f, followsSpeed = false))
    }
}

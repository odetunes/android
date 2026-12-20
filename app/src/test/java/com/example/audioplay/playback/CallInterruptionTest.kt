package com.example.audioplay.playback

import com.example.audioplay.data.AudioOutput
import com.example.audioplay.data.UiText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallInterruptionTest {

    private val wired = AudioOutput("wired", UiText.Plain("Wired"))
    private val buds = AudioOutput("bt:Buds", UiText.Plain("Buds"))
    private val speaker = AudioOutput.SPEAKER

    /** Android's device list, as the tests change it. */
    private var connected = setOf(wired, buds, speaker)
    private val call = CallInterruption(isConnected = { it in connected })

    /** Android takes [output] off its device list: what the service is told. */
    private fun remove(output: AudioOutput): Boolean {
        connected = connected - output
        return call.onOutputsChanged(connected)
    }

    @Test fun `unplugged while playing pauses at once`() {
        assertTrue(call.onUnplugged(silenced = false))
    }

    @Test fun `call with headphones left in resumes after it`() {
        call.onSilenced(wired)
        assertFalse(call.onSoundBack())
        assertNull(call.interruptedOn)
    }

    @Test fun `wired unplugged during a call stays paused after it`() {
        call.onSilenced(wired)
        // Android still lists them when it says "headphones gone".
        assertFalse(call.onUnplugged(silenced = true))
        // About a second later they leave the list: paused for real.
        assertTrue(remove(wired))
        call.onPaused()
        assertFalse(call.onSoundBack())
    }

    @Test fun `Bluetooth headphones taken by the call resume after it`() {
        call.onSilenced(buds)
        // The call takes them over: the same signal, but they stay connected.
        assertFalse(call.onUnplugged(silenced = true))
        assertFalse(remove(wired)) // another output going changes nothing
        assertFalse(call.onSoundBack())
    }

    @Test fun `headphones already off the list when the signal comes pause at once`() {
        call.onSilenced(wired)
        connected = connected - wired
        assertTrue(call.onUnplugged(silenced = true))
    }

    @Test fun `headphones gone with nothing paused yet are caught when the sound comes back`() {
        call.onSilenced(wired)
        // A phone whose events come in another order: the list changes first, unnoticed.
        assertFalse(remove(wired))
        assertTrue(call.onSoundBack())
    }

    @Test fun `unplugged during a call with no output known pauses at once`() {
        assertTrue(call.onUnplugged(silenced = true))
    }

    @Test fun `paused by the user during a call ends the interruption`() {
        call.onSilenced(wired)
        assertFalse(call.onUnplugged(silenced = true))
        call.onPaused()
        assertNull(call.interruptedOn)
        // Nothing left to watch: a later change of the device list pauses nothing.
        assertFalse(remove(wired))
    }

    @Test fun `devices changing without an unplug do not pause during a call`() {
        call.onSilenced(wired)
        assertFalse(remove(wired))
    }

    @Test fun `a second interruption keeps the first output`() {
        call.onSilenced(wired)
        call.onSilenced(speaker) // the call's own route, read while it holds the sound
        assertTrue(call.interruptedOn == wired)
    }

    @Test fun `the next call starts clean`() {
        call.onSilenced(wired)
        assertFalse(call.onUnplugged(silenced = true))
        assertTrue(remove(wired))
        call.onPaused()
        // Later, on the speaker: the old watch is gone, and the speaker stays listed.
        call.onSilenced(speaker)
        assertFalse(call.onOutputsChanged(connected))
        assertFalse(call.onSoundBack())
    }

    @Test fun `with pause on unplug off, unplugging while playing plays on`() {
        call.pauseOnUnplug = false
        assertFalse(call.onUnplugged(silenced = false))
    }

    @Test fun `with pause on unplug off, unplugged during a call resumes after it`() {
        call.pauseOnUnplug = false
        call.onSilenced(wired)
        assertFalse(call.onUnplugged(silenced = true))
        assertFalse(remove(wired))
        assertFalse(call.onSoundBack())
        assertNull(call.interruptedOn)
    }

    @Test fun `with pause on unplug off, headphones gone unannounced during a call resume after it`() {
        call.pauseOnUnplug = false
        call.onSilenced(buds)
        connected = connected - buds
        assertFalse(call.onSoundBack())
    }

    @Test fun `turned back on, unplugging pauses again`() {
        call.pauseOnUnplug = false
        call.pauseOnUnplug = true
        assertTrue(call.onUnplugged(silenced = false))
        call.onSilenced(wired)
        assertFalse(call.onUnplugged(silenced = true))
        assertTrue(remove(wired))
    }
}

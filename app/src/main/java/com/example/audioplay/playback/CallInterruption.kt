package com.example.audioplay.playback

import com.example.audioplay.data.AudioOutput

/**
 * The rules for music silenced by a call (or another short interruption)
 * and for headphones unplugged, kept apart from the service so they can be
 * tested. The service passes Android's events in; each one that returns
 * true means: pause now, for real.
 *
 * The rule: music never starts on the speaker. After a call it resumes
 * only on the output it was playing on. Unless [pauseOnUnplug] is off
 * (the listener's choice): then headphones leaving never pause, during a
 * call or not, and the music goes on wherever Android sends the sound.
 *
 * Android says "headphones gone" just before it moves the sound to the
 * speaker. During a call that signal comes for Bluetooth headphones the
 * call takes over too, though they stay connected, so it alone can't tell
 * unplugged earphones apart. Unplugged ones leave Android's device list
 * about a second later, always before a call can end: that's when the
 * music is paused for good. Pausing at the signal would give up the claim
 * on the sound at once, and with it the resume after the call.
 *
 * [isConnected]: whether an output is on Android's device list right now.
 */
class CallInterruption(private val isConnected: (AudioOutput) -> Boolean) {

    /** Whether headphones leaving pause the music (the listener's setting; on by default). */
    var pauseOnUnplug = true

    /** Where music was playing when the sound was taken; null when no interruption is under way. */
    var interruptedOn: AudioOutput? = null
        private set

    /** Headphones were unplugged during the interruption: pause once [interruptedOn] leaves the device list. */
    private var watching = false

    /** A call took the sound while music played on [output]. */
    fun onSilenced(output: AudioOutput) {
        if (interruptedOn == null) interruptedOn = output
    }

    /**
     * "Headphones gone". [silenced]: the music is held for a call, not
     * sounding. Playing: pause at once, so nobody nearby hears it.
     */
    fun onUnplugged(silenced: Boolean): Boolean {
        if (!pauseOnUnplug) return false
        if (!silenced) return true
        val playingOn = interruptedOn
        if (playingOn == null || !isConnected(playingOn)) return true
        watching = true
        return false
    }

    /** Android's device list changed to [connected]. */
    fun onOutputsChanged(connected: Set<AudioOutput>): Boolean {
        val playingOn = interruptedOn ?: return false
        return pauseOnUnplug && watching && playingOn !in connected
    }

    /**
     * The sound came back, the music still meant to play. Its output is
     * checked once more: on a phone whose events come in another order, the
     * headphones may be gone with nothing having paused yet.
     */
    fun onSoundBack(): Boolean {
        val playingOn = interruptedOn
        end()
        return pauseOnUnplug && playingOn != null && !isConnected(playingOn)
    }

    /** Paused for real (the user, unplugging, the sleep timer, the end): no resume to wait for. */
    fun onPaused() = end()

    private fun end() {
        interruptedOn = null
        watching = false
    }
}

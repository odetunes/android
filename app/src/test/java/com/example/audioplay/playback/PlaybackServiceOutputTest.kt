package com.example.audioplay.playback

import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.data.Crossfade
import com.example.audioplay.widget.WidgetState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder

/**
 * PlaybackService and the sound: calls and unplugged headphones, hi-res
 * output, crossfade, songs that won't play, and the home-screen widget.
 */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO])
class PlaybackServiceOutputTest {

    private val h = ServiceHarness()
    private val audio get() = shadowOf(h.app.getSystemService(AudioManager::class.java))
    private val speaker = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).build()
    private val headphones = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES).build()

    @Before fun setUp() {
        h.resetSettings()
        // A phone always lists its speaker.
        audio.setOutputDevices(listOf(speaker))
    }

    @After fun tearDown() = h.tearDown()

    private fun h(block: ServiceHarness.() -> Unit) = h.block()

    private fun ServiceHarness.settle() = idle(300)

    private fun ServiceHarness.playing(vararg keys: String, index: Int = 0, seconds: Int = 60): MediaController {
        val list = songs(*keys, seconds = seconds)
        val c = start()
        c.play(list, index)
        return c
    }

    private val playerThreads get() = Thread.getAllStackTraces().keys.count { it.name == "ExoPlayer:Playback" && it.isAlive }

    // Calls and unplugging (CallInterruption's rules, as the service wires them).

    private fun ServiceHarness.focus(change: Int) {
        audio.lastAudioFocusRequest.listener.onAudioFocusChange(change)
        settle()
    }

    private fun ServiceHarness.noisy() {
        app.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        settle()
    }

    @Test fun `headphones unplugged while playing pause the music`() = h {
        val c = playing("a")
        noisy()
        until("paused") { !c.playWhenReady }
    }

    @Test fun `headphones unplugged while paused leave it paused`() = h {
        val c = playing("a")
        c.pause()
        settle()
        noisy()
        assertFalse(c.playWhenReady)
    }

    @Test fun `music silenced by a call comes back after it, on the same headphones`() = h {
        audio.addOutputDevice(headphones, false)
        val c = playing("a")
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse("silenced", c.isPlaying)
        assertTrue("still meant to play", c.playWhenReady)
        // The call takes the headphones (Bluetooth ones say "gone" then), but they stay connected.
        noisy()
        assertTrue(c.playWhenReady)
        focus(AudioManager.AUDIOFOCUS_GAIN)
        until("playing again") { c.isPlaying }
    }

    @Test fun `headphones unplugged during a call keep the music paused after it`() = h {
        audio.addOutputDevice(headphones, false)
        val c = playing("a")
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        noisy()
        assertTrue("not yet: they may only have been taken by the call", c.playWhenReady)
        audio.removeOutputDevice(headphones, true)
        until("paused once they leave the device list") { !c.playWhenReady }
        focus(AudioManager.AUDIOFOCUS_GAIN)
        idle(1_000)
        assertFalse("never on the speaker", c.isPlaying)
    }

    @Test fun `headphones gone when the call ends, with no word from Android, keep the music paused`() = h {
        audio.addOutputDevice(headphones, false)
        val c = playing("a")
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        audio.removeOutputDevice(headphones, false)
        focus(AudioManager.AUDIOFOCUS_GAIN)
        until("paused") { !c.playWhenReady }
        idle(1_000)
        assertFalse(c.isPlaying)
    }

    @Test fun `music on the speaker silenced by a call comes back after it`() = h {
        val c = playing("a")
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        focus(AudioManager.AUDIOFOCUS_GAIN)
        until("playing again") { c.isPlaying }
    }

    @Test fun `with music on the speaker, a headset leaving during a call doesn't stop it coming back there`() = h {
        val c = playing("a")
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        noisy()
        assertTrue(c.playWhenReady)
        focus(AudioManager.AUDIOFOCUS_GAIN)
        until("playing again") { c.isPlaying }
    }

    @Test fun `music paused by the listener during a call stays paused after it`() = h {
        audio.addOutputDevice(headphones, false)
        val c = playing("a")
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        c.pause()
        settle()
        focus(AudioManager.AUDIOFOCUS_GAIN)
        idle(500)
        assertFalse(c.isPlaying)
    }

    // Hi-res output.

    @Test fun `turning hi-res output on carries playback on where it was`() = h {
        val c = playing("a", "b", "c", index = 1)
        c.shuffleModeEnabled = true
        c.repeatMode = Player.REPEAT_MODE_ALL
        c.setPlaybackSpeed(1.25f)
        idle(3_000)
        val before = sessionPlayer
        val at = before.currentPosition
        settings { setHiResOutput(true) }
        until("new player") { sessionPlayer !== before }
        assertEquals("b", c.currentKey)
        assertTrue("from where it was: $at, now ${sessionPlayer.currentPosition}", sessionPlayer.currentPosition in at..at + 1_000)
        until("playing") { c.isPlaying }
        assertTrue(c.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, c.repeatMode)
        assertEquals(1.25f, c.playbackParameters.speed)
        assertEquals(listOf("a", "b", "c"), c.keys)
        until("the old player let go") { playerThreads == 1 }
    }

    @Test fun `turning hi-res output off while paused stays paused where it was`() = h {
        settings { setHiResOutput(true) }
        val c = playing("a", "b")
        idle(2_000)
        c.pause()
        settle()
        val before = sessionPlayer
        val at = before.currentPosition
        settings { setHiResOutput(false) }
        until("new player") { sessionPlayer !== before }
        settle()
        assertEquals(at, sessionPlayer.currentPosition)
        assertFalse(c.playWhenReady)
        assertEquals("a", c.currentKey)
    }

    @Test fun `after switching output the queue still returns to its list`() = h {
        val c = playing("a", "b", "c", index = 1)
        c.ui().addToQueue(songs("x"))
        until("queue") { c.keys == listOf("b", "x") }
        settle()
        val before = sessionPlayer
        settings { setHiResOutput(true) }
        until("new player") { sessionPlayer !== before }
        assertTrue(c.queueActive)
        c.seekToNext()
        until("x") { c.currentKey == "x" }
        settle()
        c.seekToNext()
        until("back to the list") { c.keys == listOf("a", "b", "c") && c.currentKey == "c" }
    }

    @Test fun `songs play with hi-res output on`() = h {
        settings { setHiResOutput(true) }
        val c = playing("a", "b", seconds = 3)
        until("next song") { c.currentKey == "b" }
    }

    // Crossfade.

    @Test fun `with crossfade, the next song rises while the last seconds of the song before play out`() = h {
        settings { setCrossfade(Crossfade.S2) }
        val c = playing("a", "b", seconds = 8)
        until("b", timeoutMs = 15_000) { c.currentKey == "b" }
        assertTrue("b starts quiet: ${c.volume}", c.volume < 0.5f)
        assertEquals("the end of a still plays", 2, playerThreads)
        untilSaved("b saved") { it?.index == 1 }
        until("b at full volume") { c.volume == 1f }
        assertTrue(c.isPlaying)
    }

    @Test fun `with crossfade, the next song comes on before the song before ends`() = h {
        settings { setCrossfade(Crossfade.S4) }
        val c = playing("a", "b", seconds = 10)
        val started = android.os.SystemClock.elapsedRealtime()
        until("b", timeoutMs = 15_000) { c.currentKey == "b" }
        val after = android.os.SystemClock.elapsedRealtime() - started
        assertTrue("b came on after $after ms", after in 5_000..7_500)
    }

    @Test fun `seeking during a crossfade cuts it, the new song at full volume at once`() = h {
        settings { setCrossfade(Crossfade.S4) }
        val c = playing("a", "b", seconds = 8)
        until("b", timeoutMs = 15_000) { c.currentKey == "b" }
        assertTrue(c.volume < 1f)
        c.seekTo(20_000)
        until("full volume") { c.volume == 1f }
    }

    @Test fun `pausing during a crossfade ends the song fading out and keeps the new one's fade in`() = h {
        settings { setCrossfade(Crossfade.S4) }
        val c = playing("a", "b", seconds = 8)
        until("b", timeoutMs = 15_000) { c.currentKey == "b" }
        idle(500)
        c.pause()
        settle()
        val quiet = c.volume
        assertTrue("still part way: $quiet", quiet < 1f)
        c.play()
        until("full volume") { c.volume == 1f }
    }

    @Test fun `repeat one never crossfades, the song repeats`() = h {
        settings { setCrossfade(Crossfade.S2) }
        val c = playing("a", "b", seconds = 4)
        c.repeatMode = Player.REPEAT_MODE_ONE
        var repeats = 0
        sessionPlayer.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) repeats++
            }
        })
        until("repeated", timeoutMs = 15_000) { repeats > 0 }
        assertEquals("a", c.currentKey)
    }

    @Test fun `the sleep timer's end of song never crossfades`() = h {
        settings { setCrossfade(Crossfade.S2) }
        val c = playing("a", "b", seconds = 5)
        c.ui().sleepAtEndOfSong()
        until("paused", timeoutMs = 15_000) { !c.playWhenReady }
        assertEquals("a", c.currentKey)
        assertEquals(1f, c.volume)
    }

    @Test fun `a crossfade into the next song ends the A marked on the song before`() = h {
        settings { setCrossfade(Crossfade.S2) }
        val c = playing("a", "b", seconds = 6)
        c.ui().setLoop(Loop("a", 1_000, null))
        until("A") { LoopProtocol.from(c.sessionExtras) != null }
        until("b", timeoutMs = 15_000) { c.currentKey == "b" }
        settle()
        assertEquals(null, LoopProtocol.from(c.sessionExtras))
    }

    @Test fun `a loop waiting for the next song starts when a crossfade brings it on`() = h {
        settings { setCrossfade(Crossfade.S2) }
        val c = playing("a", "b", seconds = 6)
        c.ui().setLoop(Loop("b", 1_000, 3_000))
        until("b", timeoutMs = 15_000) { c.currentKey == "b" }
        until("b's loop") { LoopProtocol.from(c.sessionExtras) == Loop("b", 1_000, 3_000) }
    }

    @Test fun `a crossfade off a cleared queue's song lets it leave the list`() = h {
        settings { setCrossfade(Crossfade.S2) }
        val c = playing("a", "b", "c", "d", index = 1, seconds = 6)
        c.ui().addToQueue(songs("x", seconds = 6))
        until("queued") { c.keys == listOf("b", "x") }
        settle()
        c.seekToNext()
        until("x") { c.currentKey == "x" }
        settle()
        c.ui().clearQueue()
        until("x kept in the list") { c.keys == listOf("a", "b", "x", "c", "d") }
        until("c", timeoutMs = 15_000) { c.currentKey == "c" }
        until("x gone", seen = { "${c.keys}" }) { c.keys == listOf("a", "b", "c", "d") }
    }

    @Test fun `turning crossfade off lets the second player go`() = h {
        settings { setCrossfade(Crossfade.S2) }
        val c = playing("a", "b", seconds = 5)
        until("b", timeoutMs = 15_000) { c.currentKey == "b" }
        settings { setCrossfade(Crossfade.OFF) }
        until("one player") { playerThreads == 1 }
        assertTrue(c.isPlaying)
    }

    @Test fun `without crossfade the next song starts at full volume`() = h {
        val c = playing("a", "b", seconds = 3)
        until("b") { c.currentKey == "b" }
        assertEquals(1f, c.volume)
        assertEquals(1, playerThreads)
    }

    // Songs that won't play.

    private fun ServiceHarness.list(vararg keys: String, broken: Set<String>, seconds: Int = 60) =
        songs(*keys, seconds = seconds, broken = broken)

    @Test fun `a song that won't play is skipped, with a message naming it`() = h {
        val songs = list("a", "bad", "c", broken = setOf("bad"))
        val c = start()
        c.playNow(songs, 1, "src")
        until("c playing") { c.currentKey == "c" && c.isPlaying }
        assertEquals(app.getString(R.string.playback_error_named_skipped, "Song bad"), errors.single().message)
    }

    @Test fun `when every song fails, playback stops with a message`() = h {
        val songs = list("x", "y", broken = setOf("x", "y"))
        val c = start()
        c.playNow(songs, 0, "src")
        until("two messages") { errors.size == 2 }
        assertEquals(app.getString(R.string.playback_error_named_skipped, "Song x"), errors[0].message)
        assertEquals(app.getString(R.string.playback_error_named, "Song y"), errors[1].message)
        idle(1_000)
        assertFalse(c.isPlaying)
        assertEquals(2, errors.size)
    }

    @Test fun `the count of failures starts again once a song plays`() = h {
        val songs = list("bad1", "a", "bad2", broken = setOf("bad1", "bad2"), seconds = 2)
        val c = start()
        c.repeatMode = Player.REPEAT_MODE_ALL
        c.playNow(songs, 0, "src")
        until("a") { c.currentKey == "a" && c.isPlaying }
        // a plays out, bad2 and bad1 fail (two in a row, of three songs), and a comes round again.
        until("bad2 failed") { errors.size >= 2 }
        until("a again", timeoutMs = 10_000) { errors.size == 3 && c.currentKey == "a" && c.isPlaying }
    }

    @Test fun `a queued song that won't play, last in the queue, goes back into the list`() = h {
        val c = playing("a", "b", "c", index = 1)
        c.ui().addToQueue(list("bad", broken = setOf("bad")))
        until("queue") { c.keys == listOf("b", "bad") }
        settle()
        c.seekToNext()
        until("back to the list") { c.keys == listOf("a", "b", "c") && c.currentKey == "c" }
        until("playing") { c.isPlaying }
    }

    // The home-screen widget.

    @Test fun `the widget shows the song playing, and paused when paused`() = h {
        val c = playing("a", "b")
        until("shown") { WidgetState.read(app)?.let { it.key == "a" && it.playing } == true }
        assertEquals("Song a", WidgetState.read(app)!!.title)
        c.pause()
        until("paused") { WidgetState.read(app)?.playing == false }
        c.shuffleModeEnabled = true
        until("shuffle") { WidgetState.read(app)?.shuffle == true }
        c.seekToNext()
        until("b") { WidgetState.read(app)?.key == "b" }
    }

    @Test fun `the widget stops showing playing when the service ends`() = h {
        playing("a")
        until("playing") { WidgetState.read(app)?.playing == true }
        stopService()
        until("stopped") { WidgetState.read(app)?.playing == false }
    }

    @Test fun `the widget shows nothing once the player is closed`() = h {
        val c = playing("a")
        until("shown") { WidgetState.read(app) != null }
        c.ui().close()
        until("nothing") { WidgetState.read(app) == null }
    }
}

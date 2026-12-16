package com.example.audioplay.playback

import android.app.KeyguardManager
import android.content.Intent
import android.os.PowerManager
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.data.LockScreenButtons
import com.example.audioplay.data.SeekStep
import com.example.audioplay.data.SongPrivacy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * PlaybackService's controls beyond the queue: the system controls' shuffle,
 * repeat and their buttons, A-B repeat, the sleep timer, the seek step, and
 * hiding the song in the system's controls.
 */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO])
class PlaybackServiceControlsTest {

    private val h = ServiceHarness()

    @Before fun setUp() = h.resetSettings()

    @After fun tearDown() = h.tearDown()

    private fun h(block: ServiceHarness.() -> Unit) = h.block()

    private fun ServiceHarness.settle() = idle(300)

    private fun ServiceHarness.playing(vararg keys: String, index: Int = 0, seconds: Int = 60): MediaController {
        val list = songs(*keys, seconds = seconds)
        val c = start()
        c.play(list, index)
        return c
    }

    private val MediaController.loop: Loop? get() = LoopProtocol.from(sessionExtras)
    private val MediaController.sleep: SleepState get() = SleepProtocol.fromExtras(sessionExtras)
    private val MediaController.buttons: List<String?>
        get() = mediaButtonPreferences.map { it.sessionCommand?.customAction?.substringAfterLast('.') }

    // Shuffle and repeat from the system's controls.

    @Test fun `the system's shuffle button turns shuffle on and off`() = h {
        val c = playing("a", "b", "c")
        c.send(MediaButtons.SHUFFLE_ON)
        until("on") { c.shuffleModeEnabled }
        c.send(MediaButtons.SHUFFLE_OFF)
        until("off") { !c.shuffleModeEnabled }
    }

    @Test fun `the system's repeat button goes off, one, all, off`() = h {
        val c = playing("a", "b")
        val seen = (1..3).map {
            c.send(MediaButtons.REPEAT)
            settle()
            c.repeatMode
        }
        assertEquals(listOf(Player.REPEAT_MODE_ONE, Player.REPEAT_MODE_ALL, Player.REPEAT_MODE_OFF), seen)
    }

    @Test fun `the system controls show shuffle and close by default, shuffle showing its state`() = h {
        val c = playing("a", "b")
        until("buttons") { c.buttons == listOf("SHUFFLE_ON", "CLOSE") }
        c.shuffleModeEnabled = true
        until("shuffle lit") { c.buttons == listOf("SHUFFLE_OFF", "CLOSE") }
        assertEquals(CommandButton.ICON_SHUFFLE_ON, c.mediaButtonPreferences[0].icon)
    }

    @Test fun `the lock-screen buttons setting changes the system controls' buttons`() = h {
        val c = playing("a", "b")
        settings { setLockScreenButtons(LockScreenButtons.REPEAT_CLOSE) }
        until("repeat, close") { c.buttons == listOf("REPEAT", "CLOSE") }
        settings { setLockScreenButtons(LockScreenButtons.SHUFFLE_REPEAT) }
        until("shuffle, repeat") { c.buttons == listOf("SHUFFLE_ON", "REPEAT") }
    }

    @Test fun `the repeat button shows the repeat mode`() = h {
        settings { setLockScreenButtons(LockScreenButtons.REPEAT_CLOSE) }
        val c = playing("a", "b")
        until("off") { c.mediaButtonPreferences.firstOrNull()?.icon == CommandButton.ICON_REPEAT_OFF }
        c.repeatMode = Player.REPEAT_MODE_ONE
        until("one") { c.mediaButtonPreferences[0].icon == CommandButton.ICON_REPEAT_ONE }
        c.repeatMode = Player.REPEAT_MODE_ALL
        until("all") { c.mediaButtonPreferences[0].icon == CommandButton.ICON_REPEAT_ALL }
    }

    @Test fun `shuffle turned on mid-list plays every other song once, starting from the current one`() = h {
        val c = playing("a", "b", "c", "d", "e", "f", "g", "h", index = 3)
        c.shuffleModeEnabled = true
        settle()
        val order = playOrder(c)
        assertEquals("d", order.first())
        assertEquals(listOf("a", "b", "c", "d", "e", "f", "g", "h"), order.sorted())
    }

    @Test fun `repeat one still lets next go from the last song to the first`() = h {
        val c = playing("a", "b", index = 1)
        c.repeatMode = Player.REPEAT_MODE_ONE
        settle()
        c.seekToNext()
        until("a") { c.currentKey == "a" }
    }

    // A-B repeat.

    @Test fun `a loop on the song playing is published and playback moves to A`() = h {
        val c = playing("a")
        c.ui().setLoop(Loop("a", 20_000, 30_000))
        until("loop") { c.loop == Loop("a", 20_000, 30_000) }
        until("at A") { sessionPlayer.currentPosition in 19_000..30_000 }
    }

    @Test fun `reaching B goes back to A, again and again`() = h {
        val c = playing("a", "b")
        c.ui().setLoop(Loop("a", 1_000, 3_000))
        until("loop") { c.loop != null }
        var seeks = 0
        sessionPlayer.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK && new.positionMs in 900..1_100) seeks++
            }
        })
        idle(9_000)
        assertTrue("jumped back $seeks times", seeks >= 2)
        assertEquals("a", c.currentKey)
        assertTrue(sessionPlayer.currentPosition < 4_500)
    }

    @Test fun `A and B marked the wrong way round still loop`() = h {
        val c = playing("a")
        c.ui().setLoop(Loop("a", 8_000, 5_000))
        until("loop") { c.loop == Loop("a", 5_000, 8_000) }
    }

    @Test fun `a part shorter than half a second is ignored`() = h {
        val c = playing("a")
        c.ui().setLoop(Loop("a", 5_000, 5_300))
        settle()
        assertNull(c.loop)
    }

    @Test fun `a too-short part leaves the loop as it was`() = h {
        val c = playing("a")
        c.ui().setLoop(Loop("a", 1_000, 9_000))
        until("loop") { c.loop != null }
        c.ui().setLoop(Loop("a", 5_000, 5_100))
        settle()
        assertEquals(Loop("a", 1_000, 9_000), c.loop)
    }

    @Test fun `B past the song's end stops just before it`() = h {
        val c = playing("a", seconds = 10)
        c.ui().setLoop(Loop("a", 2_000, 50_000))
        until("loop") { c.loop == Loop("a", 2_000, 10_000 - Loop.END_MARGIN_MS) }
    }

    @Test fun `only A marked publishes A and the song plays on`() = h {
        val c = playing("a")
        idle(1_000)
        c.ui().setLoop(Loop("a", 500, null))
        until("A") { c.loop == Loop("a", 500, null) }
        idle(4_000)
        assertTrue(sessionPlayer.currentPosition > 2_000)
    }

    @Test fun `clearing the loop ends it`() = h {
        val c = playing("a")
        c.ui().setLoop(Loop("a", 1_000, 9_000))
        until("loop") { c.loop != null }
        c.ui().clearLoop()
        until("none") { c.loop == null }
    }

    @Test fun `seeking out of the loop goes back to A`() = h {
        val c = playing("a")
        c.ui().setLoop(Loop("a", 5_000, 15_000))
        until("loop") { c.loop != null }
        c.seekTo(40_000)
        until("back at A") { sessionPlayer.currentPosition in 4_000..15_000 }
    }

    @Test fun `another song coming on ends the loop`() = h {
        val c = playing("a", "b")
        c.ui().setLoop(Loop("a", 1_000, 9_000))
        until("loop") { c.loop != null }
        c.seekToNext()
        until("b, no loop") { c.currentKey == "b" && c.loop == null }
    }

    @Test fun `a loop for a song not playing waits for that song`() = h {
        val c = playing("a", "b")
        c.ui().setLoop(Loop("b", 20_000, 30_000))
        settle()
        assertNull("not published while it waits", c.loop)
        c.seekToNext()
        until("b's loop") { c.currentKey == "b" && c.loop == Loop("b", 20_000, 30_000) }
        until("at A") { sessionPlayer.currentPosition in 19_000..30_000 }
    }

    @Test fun `a waiting loop is dropped when a different song comes on`() = h {
        val c = playing("a", "b", "c")
        c.ui().setLoop(Loop("c", 20_000, 30_000))
        settle()
        c.seekToNext()
        until("b") { c.currentKey == "b" }
        c.seekToNext()
        until("c") { c.currentKey == "c" }
        settle()
        assertNull(c.loop)
    }

    @Test fun `playing a section of another song starts it with its loop`() = h {
        val list = songs("a", "b")
        val c = start()
        c.play(list)
        c.ui().playSection(list[1], 20_000, 30_000)
        until("b looping") { c.currentKey == "b" && c.loop == Loop("b", 20_000, 30_000) }
        until("at A") { sessionPlayer.currentPosition in 19_000..30_000 }
        assertEquals(listOf("b"), c.keys)
    }

    @Test fun `with only A marked, repeat one keeps it as the song repeats`() = h {
        val c = playing("a", seconds = 3)
        c.repeatMode = Player.REPEAT_MODE_ONE
        c.ui().setLoop(Loop("a", 500, null))
        until("A") { c.loop != null }
        var repeats = 0
        sessionPlayer.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) repeats++
            }
        })
        until("repeated") { repeats > 0 }
        settle()
        assertEquals(Loop("a", 500, null), c.loop)
    }

    @Test fun `the sleep timer's end of song stops at B instead of going back`() = h {
        val c = playing("a", "b")
        c.ui().setLoop(Loop("a", 1_000, 3_000))
        until("loop") { c.loop != null }
        c.ui().sleepAtEndOfSong()
        until("paused", timeoutMs = 10_000) { !c.playWhenReady }
        assertEquals("a", c.currentKey)
        until("timer off") { c.sleep == SleepState.Off }
    }

    @Test fun `the app's close ends the loop`() = h {
        val c = playing("a")
        c.ui().setLoop(Loop("a", 1_000, 9_000))
        until("loop") { c.loop != null }
        c.ui().close()
        until("none") { c.loop == null && c.mediaItemCount == 0 }
    }

    // The sleep timer.

    @Test fun `sleep after minutes is published with when it ends`() = h {
        val c = playing("a")
        val before = System.currentTimeMillis()
        c.ui().sleepAfter(10)
        until("set") { c.sleep is SleepState.At }
        val endsAt = (c.sleep as SleepState.At).endsAtMs
        assertTrue(endsAt - before in 10 * 60_000L..10 * 60_000L + 5_000)
    }

    @Test fun `sleep after no minutes counts as one minute`() = h {
        val c = playing("a")
        val before = System.currentTimeMillis()
        c.ui().sleepAfter(0)
        until("set") { c.sleep is SleepState.At }
        assertTrue((c.sleep as SleepState.At).endsAtMs - before in 60_000L..65_000)
    }

    @Test fun `cancelling the sleep timer turns it off`() = h {
        val c = playing("a")
        c.ui().sleepAfter(5)
        until("set") { c.sleep is SleepState.At }
        c.ui().cancelSleep()
        until("off") { c.sleep == SleepState.Off }
    }

    @Test fun `the sleep timer fades out and pauses when its time is up`() = h {
        val c = playing("a", seconds = 120)
        c.ui().sleepAfter(1)
        idle(61_000)
        assertTrue("fading", c.volume < 1f)
        assertTrue(c.playWhenReady)
        until("paused", timeoutMs = 10_000) { !c.playWhenReady }
        until("off") { c.sleep == SleepState.Off }
        assertEquals("full volume again", 1f, c.volume)
    }

    @Test fun `cancelling mid-fade brings the volume back`() = h {
        val c = playing("a", seconds = 120)
        c.ui().sleepAfter(1)
        idle(62_000)
        assertTrue(c.volume < 1f)
        c.ui().cancelSleep()
        until("full volume") { c.volume == 1f }
        idle(6_000)
        assertTrue("plays on", c.isPlaying)
    }

    @Test fun `sleep at the end of the song pauses as the song ends, before the next one`() = h {
        val c = playing("a", "b", seconds = 3)
        c.ui().sleepAtEndOfSong()
        until("set") { c.sleep == SleepState.EndOfSong }
        until("paused") { !c.playWhenReady }
        assertEquals("a", c.currentKey)
        until("off") { c.sleep == SleepState.Off }
    }

    // The seek step.

    @Test fun `back and forward jump by the seek step in Settings`() = h {
        val c = playing("a")
        assertEquals(10_000, c.seekForwardIncrement)
        settings { setSeekStep(SeekStep.S30) }
        until("30 s") { c.seekForwardIncrement == 30_000L && c.seekBackIncrement == 30_000L }
        c.pause()
        settle()
        c.seekTo(5_000)
        settle()
        c.seekForward()
        until("forward 30 s") { sessionPlayer.currentPosition == 35_000L }
        c.seekBack()
        until("back 30 s") { sessionPlayer.currentPosition == 5_000L }
    }

    // The song in the system's controls.

    private val ServiceHarness.plainTitle get() = app.getString(R.string.app_name)

    @Test fun `always hidden shows only the app's name`() = h {
        settings { setSongPrivacy(SongPrivacy.ALWAYS_HIDE) }
        val c = playing("a")
        until("hidden") { c.mediaMetadata.title == plainTitle }
        assertNull(c.mediaMetadata.artist)
        assertEquals("the song's own details stay", "Song a", c.currentMediaItem!!.mediaMetadata.title)
        settings { setSongPrivacy(SongPrivacy.SHOW) }
        until("shown") { c.mediaMetadata.title == "Song a" }
    }

    @Test fun `hidden while locked follows the screen and the lock`() = h {
        settings { setSongPrivacy(SongPrivacy.HIDE_WHILE_LOCKED) }
        val c = playing("a")
        settle()
        assertEquals("unlocked", "Song a", c.mediaMetadata.title)

        shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(false)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        until("screen off") { c.mediaMetadata.title == plainTitle }

        shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(true)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        settle()
        assertEquals("screen on, still locked", plainTitle, c.mediaMetadata.title)

        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        until("unlocked") { c.mediaMetadata.title == "Song a" }
    }

    @Test fun `shown, the song shows whatever the lock`() = h {
        val c = playing("a")
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        settle()
        assertEquals("Song a", c.mediaMetadata.title)
    }

    private fun playOrder(c: MediaController): List<String> {
        val t = c.currentTimeline
        val out = mutableListOf<String>()
        var i = t.getFirstWindowIndex(c.shuffleModeEnabled)
        while (i != C.INDEX_UNSET) {
            out += c.getMediaItemAt(i).mediaId
            i = t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
        }
        return out
    }
}

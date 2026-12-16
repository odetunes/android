package com.example.audioplay.playback

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SleepTimerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val first = TestExoPlayerBuilder(context).build().apply { play() }
    private val second = TestExoPlayerBuilder(context).build().apply { play() }
    private var active: ExoPlayer = first

    /** Every volume the timer set, in order. */
    private val volumes = mutableListOf<Float>()
    private val states = mutableListOf<SleepState>()

    private fun TestScope.timer() = SleepTimer(backgroundScope, { active }, { volumes += it }, { states += it })

    /** Moves the clock on by [ms] and runs what's due then. */
    private fun TestScope.wait(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @After fun release() {
        first.release()
        second.release()
    }

    @Test fun `after the minutes it fades out over five seconds, pauses, and is off`() = runTest {
        val timer = timer()
        timer.startMinutes(1)
        wait(60_000 + 4_999)
        assertTrue(first.playWhenReady)
        wait(1)
        assertFalse(first.playWhenReady)
        assertEquals(SleepState.Off, timer.state)
    }

    @Test fun `nothing happens before the time is up`() = runTest {
        val timer = timer()
        timer.startMinutes(30)
        assertEquals(listOf(1f), volumes) // starting clears any earlier fade
        wait(30 * 60_000L - 1)
        assertEquals(listOf(1f), volumes)
        assertTrue(first.playWhenReady)
        assertTrue(timer.state is SleepState.At)
    }

    @Test fun `the fade steps down from full in 25 even steps, then the volume is put back`() = runTest {
        timer().startMinutes(1)
        volumes.clear()
        wait(65_000)
        val fade = volumes.dropLast(1)
        assertEquals(25, fade.size)
        assertEquals(1f, fade.first(), 0.0001f)
        assertEquals(1f / 25, fade.last(), 0.0001f)
        fade.zipWithNext().forEach { (a, b) -> assertEquals(1f / 25, a - b, 0.0001f) }
        // Full again once paused, ready for the next play.
        assertEquals(1f, volumes.last(), 0f)
    }

    @Test fun `the end time is the minutes from now`() = runTest {
        val before = System.currentTimeMillis()
        val timer = timer()
        timer.startMinutes(15)
        val after = System.currentTimeMillis()
        val endsAt = (timer.state as SleepState.At).endsAtMs
        assertTrue(endsAt in before + 15 * 60_000..after + 15 * 60_000)
        assertEquals(listOf(timer.state), states)
    }

    @Test fun `cancelled mid-fade, the volume goes back to full and it plays on`() = runTest {
        val timer = timer()
        timer.startMinutes(1)
        wait(62_000)
        assertTrue(volumes.last() < 1f)
        timer.cancel()
        assertEquals(1f, volumes.last(), 0f)
        assertEquals(SleepState.Off, timer.state)
        val count = volumes.size
        wait(60_000)
        assertEquals(count, volumes.size) // the fade went no further
        assertTrue(first.playWhenReady)
    }

    @Test fun `cancelled before the time is up, it never fires`() = runTest {
        val timer = timer()
        timer.startMinutes(1)
        wait(30_000)
        timer.cancel()
        wait(10 * 60_000)
        assertTrue(first.playWhenReady)
        assertEquals(listOf(1f, 1f), volumes) // only the start's and the cancel's resets
        assertEquals(SleepState.Off, timer.state)
    }

    @Test fun `starting again counts from the new start`() = runTest {
        val timer = timer()
        timer.startMinutes(10)
        wait(5 * 60_000)
        timer.startMinutes(10)
        wait(5 * 60_000 + 5_000) // when the first would have paused
        assertTrue(first.playWhenReady)
        wait(5 * 60_000)
        assertFalse(first.playWhenReady)
        assertEquals(SleepState.Off, timer.state)
    }

    @Test fun `zero minutes fades out at once`() = runTest {
        val timer = timer()
        timer.startMinutes(0)
        wait(5_000)
        assertFalse(first.playWhenReady)
        assertEquals(SleepState.Off, timer.state)
    }

    @Test fun `the fade and the pause follow the player that is active, as a crossfade changes it`() = runTest {
        timer().startMinutes(1)
        wait(62_000)
        active = second
        wait(3_000)
        assertFalse(second.playWhenReady)
        assertTrue(first.playWhenReady)
    }

    @Test fun `end of song arms the player's pause at the end of the song`() = runTest {
        val timer = timer()
        timer.startEndOfSong()
        assertTrue(first.pauseAtEndOfMediaItems)
        assertEquals(SleepState.EndOfSong, timer.state)
        assertEquals(listOf<SleepState>(SleepState.EndOfSong), states)
    }

    @Test fun `the end-of-song pause turns the timer off and disarms it`() = runTest {
        val timer = timer()
        timer.startEndOfSong()
        timer.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        assertEquals(SleepState.Off, timer.state)
        assertFalse(first.pauseAtEndOfMediaItems)
        assertEquals(listOf(SleepState.EndOfSong, SleepState.Off), states)
    }

    @Test fun `a pause for any other reason keeps end of song set`() = runTest {
        val timer = timer()
        timer.startEndOfSong()
        timer.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        timer.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
        timer.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
        timer.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(SleepState.EndOfSong, timer.state)
        assertTrue(first.pauseAtEndOfMediaItems)
    }

    @Test fun `a song's end means nothing to a timer counting minutes, or to one that is off`() = runTest {
        val timer = timer()
        timer.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        assertEquals(emptyList<SleepState>(), states)
        timer.startMinutes(5)
        timer.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        assertTrue(timer.state is SleepState.At)
        wait(5 * 60_000 + 5_000)
        assertFalse(first.playWhenReady) // still fired
    }

    @Test fun `cancelling end of song disarms it`() = runTest {
        val timer = timer()
        timer.startEndOfSong()
        timer.cancel()
        assertFalse(first.pauseAtEndOfMediaItems)
        assertEquals(SleepState.Off, timer.state)
    }

    @Test fun `end of song after minutes stops the countdown`() = runTest {
        val timer = timer()
        timer.startMinutes(1)
        timer.startEndOfSong()
        wait(10 * 60_000)
        assertTrue(first.playWhenReady)
        assertEquals(SleepState.EndOfSong, timer.state)
        assertTrue(first.pauseAtEndOfMediaItems)
    }

    @Test fun `minutes after end of song disarms the end-of-song pause`() = runTest {
        val timer = timer()
        timer.startEndOfSong()
        timer.startMinutes(1)
        assertFalse(first.pauseAtEndOfMediaItems)
        assertTrue(timer.state is SleepState.At)
    }

    @Test fun `cancelling when off resets the volume but reports nothing`() = runTest {
        val timer = timer()
        timer.cancel()
        assertEquals(listOf(1f), volumes)
        assertEquals(emptyList<SleepState>(), states)
    }

    @Test fun `each change of state is reported`() = runTest {
        val timer = timer()
        timer.startMinutes(1)
        val at = timer.state
        wait(65_000)
        timer.startEndOfSong()
        timer.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        assertEquals(listOf(at, SleepState.Off, SleepState.EndOfSong, SleepState.Off), states)
    }
}

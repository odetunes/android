package com.example.audioplay.widget

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** What the widget is told to show, kept for it in a file: the song, and where it is. */
@RunWith(AndroidJUnit4::class)
class WidgetStateTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun song(
        key: String = "a",
        title: String = "Halo",
        artist: String? = "Beyoncé",
        playing: Boolean = true,
        time: WidgetTime = WidgetTime(position = 30_000, readAt = SystemClock.elapsedRealtime(), duration = 200_000, speed = 1f),
    ) = WidgetSong(key, title, artist, "content://media/external/audio/media/7".toUri(), playing, shuffle = true, Player.REPEAT_MODE_ALL, time)

    /** Runs [change] with a scope of its own, and waits for what it started. */
    private fun waitFor(change: (CoroutineScope) -> Unit) = runBlocking {
        val scope = CoroutineScope(Job())
        change(scope)
        withTimeout(10_000) { scope.coroutineContext.job.children.forEach { it.join() } }
    }

    @Test fun `nothing shown yet reads as nothing loaded`() {
        assertNull(WidgetState.read(context))
    }

    @Test fun `a song shown is read back as it was`() {
        val song = song()
        waitFor { WidgetState.show(context, song, it) }
        assertEquals(song, WidgetState.read(context))
    }

    @Test fun `a song with no artist and no cover is read back with none`() {
        val song = song(artist = null).copy(uri = null, repeatMode = Player.REPEAT_MODE_ONE, shuffle = false)
        waitFor { WidgetState.show(context, song, it) }
        assertEquals(song, WidgetState.read(context))
    }

    @Test fun `a song of unknown length is read back so`() {
        val song = song(time = WidgetTime(0, 0, C.TIME_UNSET, 0f))
        waitFor { WidgetState.show(context, song, it) }
        assertEquals(C.TIME_UNSET, WidgetState.read(context)!!.time.duration)
    }

    @Test fun `a new song replaces the last one entirely`() {
        waitFor { WidgetState.show(context, song(), it) }
        val next = song(key = "b", title = "Next", artist = null, playing = false)
        waitFor { WidgetState.show(context, next, it) }
        assertEquals(next, WidgetState.read(context))
    }

    @Test fun `nothing loaded clears what was shown`() {
        waitFor { WidgetState.show(context, song(), it) }
        waitFor { WidgetState.show(context, null, it) }
        assertNull(WidgetState.read(context))
    }

    @Test fun `changes asked one after another end with the last one asked`() {
        val songs = (1..20).map { song(key = "k$it", title = "Song $it") }
        waitFor { scope -> songs.forEach { WidgetState.show(context, it, scope) } }
        assertEquals(songs.last(), WidgetState.read(context))
    }

    @Test fun `the player gone shows the song stopped where it had got to`() {
        val start = SystemClock.elapsedRealtime()
        waitFor { WidgetState.show(context, song(time = WidgetTime(30_000, start, 200_000, 1f)), it) }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        waitFor { WidgetState.showStopped(context, it) }
        val stopped = WidgetState.read(context)!!
        assertEquals(false, stopped.playing)
        assertEquals(35_000, stopped.time.position)
        assertEquals(0f, stopped.time.speed)
        assertEquals(200_000, stopped.time.duration)
        // And stays there.
        ShadowSystemClock.advanceBy(Duration.ofSeconds(60))
        assertEquals(35_000, stopped.time.positionAt(SystemClock.elapsedRealtime()))
        assertEquals("a", stopped.key)
    }

    @Test fun `stopping with nothing shown shows nothing`() {
        waitFor { WidgetState.showStopped(context, it) }
        assertNull(WidgetState.read(context))
    }

    @Test fun `stopping a paused song leaves its time as it was`() {
        val paused = song(playing = false, time = WidgetTime(12_000, 0, 200_000, 0f))
        waitFor { WidgetState.show(context, paused, it) }
        waitFor { WidgetState.showStopped(context, it) }
        assertEquals(paused, WidgetState.read(context))
    }

    @Test fun `the widget is told each change once, and not a change that changes nothing`() = runBlocking {
        val seen = mutableListOf<WidgetSong?>()
        val first = song()
        val second = first.copy(playing = false)
        val watching = launch { WidgetState.updates(context).toList(seen) }
        // The file's change listener is called on the main thread: run what it was sent.
        suspend fun until(count: Int) = withTimeout(10_000) {
            while (seen.size < count) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(5)
            }
        }
        until(1)
        waitFor { WidgetState.show(context, first, it) }
        until(2)
        waitFor { WidgetState.show(context, first, it) } // the same: no change
        waitFor { WidgetState.show(context, second, it) }
        until(3)
        repeat(5) { shadowOf(Looper.getMainLooper()).idle(); delay(5) }
        watching.cancel()
        assertEquals(listOf(null, first, second), seen)
    }

    @Test fun `the widget watching sees what is there when it starts`() = runBlocking {
        val song = song()
        waitFor { WidgetState.show(context, song, it) }
        assertEquals(song, WidgetState.updates(context).first())
    }

    // How each widget looks (its own settings)

    @Test fun `a widget never set up is solid, square-cornered, without live playback`() {
        val look = WidgetLook.from(mutablePreferencesOf())
        assertEquals(WidgetLook(opacity = 100, round = false, livePlayback = false), look)
        assertEquals(WidgetLook(), look)
    }

    @Test fun `a widget's look is kept as it was set`() {
        for (look in listOf(WidgetLook(0, true, true), WidgetLook(55, false, true), WidgetLook(100, true, false))) {
            val prefs = mutablePreferencesOf()
            look.writeTo(prefs)
            assertEquals(look, WidgetLook.from(prefs))
        }
    }

    @Test fun `a look written over another replaces every part of it`() {
        val prefs = mutablePreferencesOf()
        WidgetLook(10, true, true).writeTo(prefs)
        WidgetLook().writeTo(prefs)
        assertEquals(WidgetLook(), WidgetLook.from(prefs))
    }

    @Test fun `round shapes are drawn where Android allows them (12 and later)`() {
        assertTrue(WidgetLook.canBeRound)
        assertTrue(WidgetLook(round = true).isRound)
        assertEquals(false, WidgetLook(round = false).isRound)
    }

    @Test fun `stopped time with no change stays the same object`() {
        val still = WidgetTime(5_000, 0, 10_000, 0f)
        assertTrue(still.stopped() === still)
    }
}

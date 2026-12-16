package com.example.audioplay.widget

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.compose
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The home-screen widget as drawn for each size and shape: which buttons
 * and lines it has (a launcher draws it from these views), and that it
 * shows the song it was told of.
 *
 * Where the text fits is measured from the font (as on a phone); the test
 * font draws every line 41 dp tall, about twice a phone's, so the sizes
 * where text appears are larger here than on a phone.
 */
@OptIn(ExperimentalGlanceApi::class)
@RunWith(AndroidJUnit4::class)
class PlayerWidgetLayoutTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val playing = WidgetSong(
        key = "halo", title = "Halo", artist = "Beyoncé", uri = null, playing = true, shuffle = false,
        repeatMode = Player.REPEAT_MODE_OFF, time = WidgetTime(30_000, 0, 200_000, 0f),
    )

    private fun show(song: WidgetSong?) = runBlocking {
        val scope = CoroutineScope(Job())
        WidgetState.show(context, song, scope)
        withTimeout(10_000) { scope.coroutineContext.job.children.forEach { it.join() } }
    }

    /** What the widget draws at [width] x [height] dp, as views. */
    private fun draw(width: Int, height: Int, look: WidgetLook = WidgetLook()): Drawn = runBlocking {
        val state = mutablePreferencesOf().also(look::writeTo)
        val views = PlayerWidget().compose(context, size = DpSize(width.dp, height.dp), state = state)
        Drawn(views.apply(context, FrameLayout(context)))
    }

    class Drawn(root: View) {
        private val all = buildList { fun walk(v: View) { add(v); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }; walk(root) }
        val buttons = all.filter { it.visibility == View.VISIBLE }.mapNotNull { it.contentDescription?.toString() }.toSet()
        val texts = all.filterIsInstance<TextView>().filter { it.visibility == View.VISIBLE }.map { it.text.toString() }.filter { it.isNotEmpty() }
        val modes get() = buttons.any { it.contains("shuffle") } && buttons.any { it.contains("epeat") }
    }

    private val mainButtons = setOf("Previous", "Pause", "Next")

    @Test fun `one cell tall and wide (4 x 1), all five buttons beside the title and artist`() {
        show(playing)
        val drawn = draw(320, 80)
        assertTrue(drawn.buttons.containsAll(mainButtons))
        assertTrue(drawn.modes)
        assertEquals(listOf("Halo", "Beyoncé"), drawn.texts)
    }

    @Test fun `one cell tall, 3 x 1, previous, play and next beside the title and artist`() {
        show(playing)
        val drawn = draw(280, 80)
        assertTrue(drawn.buttons.containsAll(mainButtons))
        assertFalse(drawn.modes)
        assertEquals(listOf("Halo", "Beyoncé"), drawn.texts)
    }

    @Test fun `one cell tall and narrow (2 x 1), the buttons alone, no title cut to a letter`() {
        show(playing)
        val drawn = draw(150, 80)
        assertTrue(drawn.buttons.containsAll(mainButtons))
        assertFalse(drawn.modes)
        assertEquals(emptyList<String>(), drawn.texts)
    }

    @Test fun `narrow but taller, the title above the buttons once a line fits`() {
        show(playing)
        assertEquals(emptyList<String>(), draw(200, 110).texts)
        // Room for one line above the buttons: the title alone.
        val taller = draw(200, 125)
        assertEquals(listOf("Halo"), taller.texts)
        assertFalse(taller.modes)
        assertTrue(taller.buttons.containsAll(mainButtons))
    }

    @Test fun `two cells tall and narrow (2 x 2), shuffle and repeat in the corners, the title above the buttons`() {
        show(playing)
        val drawn = draw(150, 150)
        assertTrue(drawn.buttons.containsAll(mainButtons))
        assertTrue(drawn.modes)
        assertEquals(listOf("Halo", "Beyoncé"), drawn.texts)
    }

    @Test fun `two cells tall and wide (4 x 2), the title above all five buttons`() {
        show(playing)
        val drawn = draw(320, 150)
        assertTrue(drawn.buttons.containsAll(mainButtons))
        assertTrue(drawn.modes)
        assertEquals(listOf("Halo", "Beyoncé"), drawn.texts)
    }

    @Test fun `round at 2 x 2 is a circle, the title alone above the buttons`() {
        show(playing)
        val drawn = draw(240, 240, WidgetLook(round = true))
        assertTrue(drawn.buttons.containsAll(mainButtons))
        assertTrue(drawn.modes)
        assertEquals(listOf("Halo"), drawn.texts)
    }

    @Test fun `round but too small for the circle's title, rounded corners, as not round`() {
        show(playing)
        val drawn = draw(130, 130, WidgetLook(round = true))
        assertEquals(draw(130, 130).texts, drawn.texts)
        assertEquals(listOf("Halo", "Beyoncé"), drawn.texts)
    }

    @Test fun `round and wide is a pill, laid out as the row`() {
        show(playing)
        val pill = draw(320, 80, WidgetLook(round = true))
        assertEquals(draw(320, 80).texts, pill.texts)
        assertTrue(pill.modes)
    }

    @Test fun `round at a wide two-cell size is a pill too, not a circle`() {
        show(playing)
        val drawn = draw(320, 150, WidgetLook(round = true))
        assertEquals(listOf("Halo", "Beyoncé"), drawn.texts)
    }

    @Test fun `it shows the song it was told of, and follows a new one`() {
        show(playing)
        assertEquals("Halo", draw(320, 80).texts.first())
        show(playing.copy(key = "next", title = "Single Ladies", artist = null))
        assertEquals(listOf("Single Ladies", "Unknown artist"), draw(320, 80).texts)
    }

    @Test fun `with nothing loaded it says so and how to start`() {
        show(null)
        val drawn = draw(320, 80)
        assertEquals(listOf("Nothing playing", "Tap to open Ode Tunes"), drawn.texts)
        assertTrue(drawn.buttons.contains("Play"))
    }

    @Test fun `play or pause by what the song is doing`() {
        show(playing)
        assertTrue(draw(320, 80).buttons.contains("Pause"))
        show(playing.copy(playing = false))
        val paused = draw(320, 80)
        assertTrue(paused.buttons.contains("Play"))
        assertFalse(paused.buttons.contains("Pause"))
    }

    @Test fun `shuffle and repeat say what a press does`() {
        show(playing)
        assertTrue(draw(320, 80).buttons.containsAll(setOf("Turn shuffle on", "Repeat this song")))
        show(playing.copy(shuffle = true, repeatMode = Player.REPEAT_MODE_ONE))
        assertTrue(draw(320, 80).buttons.containsAll(setOf("Turn shuffle off", "Repeat all")))
        show(playing.copy(repeatMode = Player.REPEAT_MODE_ALL))
        assertTrue(draw(320, 80).buttons.contains("Turn repeat off"))
    }

    @Test fun `live playback shows the time in the artist's place`() {
        show(playing.copy(playing = false))
        val drawn = draw(320, 80, WidgetLook(livePlayback = true))
        assertEquals(listOf("Halo", "00:30 / 03:20"), drawn.texts)
    }

    @Test fun `live playback of a song of unknown length shows only how far in`() {
        show(playing.copy(playing = false, time = WidgetTime(65_000, 0, androidx.media3.common.C.TIME_UNSET, 0f)))
        assertEquals(listOf("Halo", "01:05"), draw(320, 80, WidgetLook(livePlayback = true)).texts)
    }

    @Test fun `the background's opacity doesn't change what's drawn on it`() {
        show(playing)
        for (opacity in listOf(0, 40, 100)) {
            assertEquals(listOf("Halo", "Beyoncé"), draw(320, 80, WidgetLook(opacity = opacity)).texts)
        }
    }
}

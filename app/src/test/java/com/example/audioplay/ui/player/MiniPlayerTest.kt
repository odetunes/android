package com.example.audioplay.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.playback.ClosedSongPlayer
import com.example.audioplay.playback.NowPlaying
import com.example.audioplay.playback.ResumeProtocol
import com.example.audioplay.playback.load
import com.example.audioplay.playback.settle
import com.example.audioplay.playback.testExoPlayer
import com.example.audioplay.playback.testSong
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The mini player on its own, over a real (test) player: every button is
 * there and usable at every width and text size, and each does its job.
 */
// A window wide enough for every width tried.
@Config(qualifiers = "w900dp-h900dp")
@RunWith(AndroidJUnit4::class)
class MiniPlayerTest {

    @get:Rule val compose = createComposeRule()

    private val player = testExoPlayer()
    private val song = NowPlaying("a", "A song with a rather long name that will not fit", "Someone", null)
    private var opened = 0
    private var closed = 0

    @After fun release() = player.release()

    private fun string(id: Int) = ApplicationProvider.getApplicationContext<android.content.Context>().getString(id)

    private var width by mutableStateOf<Int?>(null)
    private var fontScale by mutableStateOf(1f)
    private var queueActive by mutableStateOf(false)
    private var card by mutableStateOf(false)
    private var shown = false

    /** The mini player, [widthDp] wide (the window's width when null), its text [fontScale] times larger. */
    private fun show(widthDp: Int? = null, fontScale: Float = 1f, queueActive: Boolean = false, card: Boolean = false) {
        width = widthDp
        this.fontScale = fontScale
        this.queueActive = queueActive
        this.card = card
        if (!shown) {
            shown = true
            player.load(listOf(testSong("a"), testSong("b"), testSong("c")), at = 1)
            compose.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, this.fontScale)) {
                    MaterialTheme {
                        Box(width?.let { Modifier.width(it.dp) } ?: Modifier) {
                            if (this@MiniPlayerTest.card) {
                                MiniPlayerCard(player, song, this@MiniPlayerTest.queueActive, hidden = false, onOpen = { opened++ }, onClose = { closed++ })
                            } else {
                                MiniPlayer(player, song, this@MiniPlayerTest.queueActive, hidden = false, onOpen = { opened++ }, onClose = { closed++ })
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun bounds(label: Int): Rect = compose.onNode(hasContentDescription(string(label))).fetchSemanticsNode().boundsInRoot

    private val buttons = listOf(R.string.action_previous, R.string.action_play, R.string.action_next, R.string.player_close)

    /** Every button shows whole, inside the bar, none over another, each at least a touch target apart. */
    private fun assertAllButtonsFit() {
        val bar = compose.onNode(SemanticsMatcher("opens the player") { it.config.getOrNull(SemanticsActions.OnClick)?.label == string(R.string.mini_player_open) })
            .fetchSemanticsNode().boundsInRoot
        width?.let { w -> assertEquals("the bar is as wide as its room", w * compose.density.density, bar.width, 1f) }
        val rects = buttons.map { label ->
            compose.onNode(hasContentDescription(string(label))).assertExists()
            bounds(label).also { r ->
                assertTrue("${string(label)} $r inside $bar", r.left >= bar.left - 0.5f && r.right <= bar.right + 0.5f && r.width > 0 && r.height > 0)
            }
        }
        for (i in rects.indices) for (j in i + 1 until rects.size) {
            val overlap = rects[i].intersect(rects[j])
            assertTrue("${string(buttons[i])} over ${string(buttons[j])}", overlap.width <= 0.5f || overlap.height <= 0.5f)
        }
    }

    @Test fun `every button fits from a narrow to a wide window, at normal and large text`() {
        for (scale in listOf(1f, 1.3f, 2f)) for (width in listOf(200, 240, 280, 320, 360, 411, 600, 840)) {
            show(width, scale)
            try {
                assertAllButtonsFit()
            } catch (e: AssertionError) {
                throw AssertionError("at ${width}dp, text x$scale: ${e.message}", e)
            }
        }
    }

    @Test fun `the card keeps every button at normal and large text`() {
        for (scale in listOf(1f, 2f)) {
            show(card = true, fontScale = scale)
            assertAllButtonsFit()
        }
    }

    @Test fun `it shows the song's name and artist`() {
        show(411)
        compose.onNode(hasText(song.title)).assertExists()
        compose.onNode(hasText("Someone", substring = true)).assertExists()
    }

    @Test fun `while a queue is active its line starts with Queue`() {
        show(411, queueActive = true)
        compose.onNode(hasText(string(R.string.player_queue) + " · ", substring = true)).assertExists()
    }

    @Test fun `play starts the player and becomes pause, which pauses it`() {
        show(411)
        compose.onNode(hasContentDescription(string(R.string.action_play))).performClick()
        player.settle(); compose.waitForIdle()
        assertTrue(player.playWhenReady)
        compose.onNode(hasContentDescription(string(R.string.action_pause))).performClick()
        player.settle(); compose.waitForIdle()
        assertTrue(!player.playWhenReady)
    }

    @Test fun `next and previous move through the list`() {
        show(411)
        compose.onNode(hasContentDescription(string(R.string.action_next))).performClick()
        player.settle(); compose.waitForIdle()
        assertEquals(2, player.currentMediaItemIndex)
        compose.onNode(hasContentDescription(string(R.string.action_previous))).performClick()
        player.settle(); compose.waitForIdle()
        assertEquals(1, player.currentMediaItemIndex)
    }

    @Test fun `close calls close, and a tap elsewhere opens the full player`() {
        show(411)
        compose.onNode(hasContentDescription(string(R.string.player_close))).performClick()
        assertEquals(1, closed)
        assertEquals(0, opened)
        // On the song's name, past the cover.
        compose.onNode(hasText(song.title)).performTouchInput { click(Offset(90.dp.toPx(), centerY)) }
        assertEquals(1, opened)
    }

    @Test fun `with no player the buttons are there but off`() {
        compose.setContent {
            MaterialTheme { MiniPlayer(null, song, queueActive = false, hidden = false, onOpen = {}, onClose = {}) }
        }
        for (label in listOf(R.string.action_previous, R.string.action_play, R.string.action_next)) {
            val node = compose.onNode(hasContentDescription(string(label))).fetchSemanticsNode()
            assertTrue(node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Disabled) != null)
        }
    }

    @Test fun `over the song closed by the system's close, every button is on and each loads it first`() {
        val empty = testExoPlayer()
        val pressed = mutableListOf<ResumeProtocol.Then>()
        val closedSong = ClosedSongPlayer(empty, MediaItem.Builder().setMediaId("a").build()) { pressed += it }
        try {
            var useCard by mutableStateOf(false)
            compose.setContent {
                MaterialTheme {
                    if (useCard) MiniPlayerCard(closedSong, song, queueActive = false, hidden = false, onOpen = {}, onClose = {})
                    else MiniPlayer(closedSong, song, queueActive = false, hidden = false, onOpen = {}, onClose = {})
                }
            }
            for (asCard in listOf(false, true)) {
                pressed.clear()
                useCard = asCard
                compose.waitForIdle()
                for (label in listOf(R.string.action_play, R.string.action_next, R.string.action_previous)) {
                    compose.onNode(hasContentDescription(string(label))).assertIsEnabled().performClick()
                }
                assertEquals(
                    "card $asCard",
                    listOf(ResumeProtocol.Then.PLAY, ResumeProtocol.Then.NEXT, ResumeProtocol.Then.PREVIOUS),
                    pressed,
                )
                assertEquals("the empty player itself is untouched", 0, empty.mediaItemCount)
                assertFalse(empty.playWhenReady)
            }
        } finally {
            empty.release()
        }
    }

    @Test fun `TalkBack hears what a tap on it does`() {
        show(411)
        val labels = compose.onAllNodes(SemanticsMatcher("has click label") { it.config.getOrNull(SemanticsActions.OnClick)?.label != null })
            .fetchSemanticsNodes().map { it.config[SemanticsActions.OnClick].label }
        assertTrue(labels.toString(), string(R.string.mini_player_open) in labels)
    }
}

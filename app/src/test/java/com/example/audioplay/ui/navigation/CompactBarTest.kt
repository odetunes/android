package com.example.audioplay.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.sign

@RunWith(AndroidJUnit4::class)
class CompactBarTest {

    @get:Rule
    val compose = createComposeRule()

    private val tabs = NavLayout.DEFAULT.bar
    private var nameWidths = emptyMap<Tab, Float>()
    private var openExtraPx = 0f

    /** The bar, [width] wide (the device's own width when null). */
    private fun showBar(width: Dp? = null) = compose.setContent {
        var selected by remember { mutableStateOf(tabs.first()) }
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelMedium
        nameWidths = tabs.associateWith { measurer.measure(it.label, style, maxLines = 1).size.width.toFloat() }
        // Opening adds Material's 4dp before the name, and widens the pill
        // from a closed page's 12dp either side to Material's 16dp; each in
        // whole pixels, as layout takes them.
        openExtraPx = with(compose.density) { 4.dp.roundToPx() + (16.dp.roundToPx() - 12.dp.roundToPx()) * 2 }.toFloat()
        Box(if (width == null) Modifier else Modifier.width(width)) {
            AppNavigationBar(tabs, selected, onSelect = { selected = it }, compact = true)
        }
    }

    /** [tab]'s name in the device's language, as [Tab.label] gives it on screen. */
    private fun name(tab: Tab): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(tab.labelRes)

    private fun item(tab: Tab): SemanticsNodeInteraction = compose.onNode(hasContentDescription(name(tab)) and isSelectable())

    private fun iconCentres(): List<Float> = tabs.map {
        compose.onNode(hasContentDescription(name(it)), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.x
    }

    /** Opens [to], recording every icon's centre on each frame until it settles. */
    private fun switchTo(to: Tab): List<List<Float>> {
        compose.mainClock.autoAdvance = false
        item(to).performClick()
        val frames = mutableListOf(iconCentres())
        repeat(FRAMES) {
            compose.mainClock.advanceTimeByFrame()
            frames += iconCentres()
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        return frames
    }

    /** Changing page moves every icon smoothly, one way, and the name opens in full. */
    @Test fun changingPageMovesIconsSmoothlyAndOpensTheName() {
        showBar()
        checkSwitches()
    }

    /** The same on a narrow phone (360dp), where the names have the least room. */
    @Test fun onANarrowPhoneTheNameStillOpensInFull() {
        showBar(360.dp)
        checkSwitches()
    }

    private fun checkSwitches() {
        for (to in listOf(Tab.PLAYLISTS, Tab.FOLDERS, Tab.ARTISTS, Tab.LIBRARY)) {
            val frames = switchTo(to)
            assertEquals("settled", frames[frames.size - 2], frames.last())
            tabs.indices.forEach { i ->
                val path = frames.map { it[i] }
                val travel = path.last() - path.first()
                path.zipWithNext { a, b -> b - a }.forEach { step ->
                    // Never back the other way (beyond the pixel layout snaps to).
                    assertTrue("${tabs[i]} turned back by $step opening $to: $path", step * sign(travel) >= -TOLERANCE)
                    // No jump: no single frame covers most of the way.
                    assertTrue("${tabs[i]} jumped $step of $travel opening $to: $path", abs(step) <= abs(travel) / 2 + TOLERANCE)
                }
            }
            // The open page is wider than a closed one by its whole name and
            // pill (each item's edges are rounded to pixels: within 2).
            val open = item(to).fetchSemanticsNode().boundsInRoot.width
            val closed = item(tabs.first { it != to }).fetchSemanticsNode().boundsInRoot.width
            assertEquals("$to's name shown in full", nameWidths.getValue(to) + openExtraPx, open - closed, 2f)
        }
    }

    /** Each page is one tab, named once; the open one is selected. */
    @Test fun eachPageIsOneTabNamedOnce() {
        showBar()
        tabs.forEach { tab ->
            val config = item(tab).fetchSemanticsNode().config
            assertEquals(listOf(name(tab)), config.getOrNull(SemanticsProperties.ContentDescription))
            assertNull("$tab's name isn't read a second time", config.getOrNull(SemanticsProperties.Text))
        }
        item(Tab.LIBRARY).assertIsSelected()
        item(Tab.ALBUMS).performClick()
        item(Tab.ALBUMS).assertIsSelected()
        item(Tab.LIBRARY).assertIsNotSelected()
    }

    private companion object {
        /** About a second: well past the motion settling. */
        const val FRAMES = 60
        /** One pixel: layout places on whole pixels, so an ideal path lands within one. */
        const val TOLERANCE = 1f
    }
}

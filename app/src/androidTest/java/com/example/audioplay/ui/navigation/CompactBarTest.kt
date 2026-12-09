package com.example.audioplay.ui.navigation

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
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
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
    private var iconToNamePx = 0f

    private fun showBar() = compose.setContent {
        var selected by remember { mutableStateOf(tabs.first()) }
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelMedium
        nameWidths = tabs.associateWith { measurer.measure(it.label, style, maxLines = 1).size.width.toFloat() }
        iconToNamePx = with(compose.density) { 4.dp.toPx() }
        AppNavigationBar(tabs, selected, onSelect = { selected = it }, compact = true)
    }

    private fun item(tab: Tab): SemanticsNodeInteraction = compose.onNode(hasContentDescription(tab.label) and isSelectable())

    private fun iconCentres(): List<Float> = tabs.map {
        compose.onNode(hasContentDescription(it.label), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.x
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
        for (to in listOf(Tab.PLAYLISTS, Tab.FOLDERS, Tab.ARTISTS, Tab.LIBRARY)) {
            val frames = switchTo(to)
            assertEquals("settled", frames[frames.size - 2], frames.last())
            tabs.indices.forEach { i ->
                val path = frames.map { it[i] }
                val travel = path.last() - path.first()
                path.zipWithNext { a, b -> b - a }.forEach { step ->
                    // Never back the other way (a spring's last fraction of a pixel aside).
                    assertTrue("${tabs[i]} turned back by $step opening $to: $path", step * sign(travel) >= -TOLERANCE)
                    // No jump: no single frame covers most of the way.
                    assertTrue("${tabs[i]} jumped $step of $travel opening $to: $path", abs(step) <= abs(travel) / 2 + TOLERANCE)
                }
            }
            // The open page is wider than a closed one by exactly its name and Material's gap.
            val open = item(to).fetchSemanticsNode().boundsInRoot.width
            val closed = item(tabs.first { it != to }).fetchSemanticsNode().boundsInRoot.width
            assertEquals("$to's name shown in full", nameWidths.getValue(to) + iconToNamePx, open - closed, 1f)
        }
    }

    /** Each page is one tab, named once; the open one is selected. */
    @Test fun eachPageIsOneTabNamedOnce() {
        showBar()
        tabs.forEach { tab ->
            val config = item(tab).fetchSemanticsNode().config
            assertEquals(listOf(tab.label), config.getOrNull(SemanticsProperties.ContentDescription))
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
        const val TOLERANCE = 0.5f
    }
}

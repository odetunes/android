package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * DirectPageSlide on a real pager, frame by frame as on a screen: which
 * pages come into being on the way, and the order and page after.
 */
@RunWith(AndroidJUnit4::class)
class DirectPageSlideComposeTest {

    @get:Rule val compose = createComposeRule()

    private val order = listOf("A", "B", "C", "D", "E")

    /** Pages that came into being since [show] (built, measured and drawn). */
    private val built = mutableListOf<String>()
    private lateinit var pager: PagerState
    private lateinit var slide: DirectPageSlide<String>
    private lateinit var scope: CoroutineScope

    private fun show(start: String) {
        compose.setContent {
            pager = rememberPagerState(initialPage = order.indexOf(start)) { order.size }
            slide = remember(pager) { DirectPageSlide(pager) }
            scope = rememberCoroutineScope()
            val pages = slide.pages(order)
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { pages[it] }) { index ->
                val page = pages[index]
                DisposableEffect(page) {
                    built += page
                    onDispose { }
                }
                Box(Modifier.fillMaxSize()) { Text(page) }
            }
        }
        compose.waitForIdle()
        built.clear()
    }

    /** Runs [move] frame by frame until the pager settles. */
    private fun frames(move: suspend () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { scope.launch { move() } }
        repeat(90) { compose.mainClock.advanceTimeByFrame() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    private fun slideTo(page: String) = frames { slide.slideTo(order, page) }

    /** The page in view and the order laid out once settled. */
    private fun settled(): Pair<String, List<String>> = compose.runOnIdle { slide.pages(order)[pager.settledPage] to slide.pages(order) }

    @Test fun `the pager's own slide shows the page before the target, which is why this exists`() {
        show("A")
        frames { pager.animateScrollToPage(4) }
        assertEquals(listOf("D", "E"), built)
    }

    @Test fun `first to last builds only the last, and ends on it in the pages' own order`() {
        show("A")
        slideTo("E")
        assertEquals(listOf("E"), built)
        assertEquals("E" to order, settled())
        assertEquals(4, pager.settledPage)
    }

    @Test fun `last to first builds only the first, and ends on it in the pages' own order`() {
        show("E")
        slideTo("A")
        assertEquals(listOf("A"), built)
        assertEquals("A" to order, settled())
        assertEquals(0, pager.settledPage)
    }

    @Test fun `from the middle to either far end builds only the target`() {
        show("C")
        slideTo("A")
        assertEquals(listOf("A"), built)
        built.clear()
        slideTo("E")
        assertEquals(listOf("E"), built)
        assertEquals("E" to order, settled())
    }

    @Test fun `a neighbour slides as before`() {
        show("B")
        slideTo("C")
        assertEquals(listOf("C"), built)
        assertEquals("C" to order, settled())
    }

    @Test fun `after a slide, swipes move through the pages in their own order`() {
        show("A")
        slideTo("E")
        built.clear()
        compose.onRoot().performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertEquals("D" to order, settled())
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals("E" to order, settled())
    }

    @Test fun `a second tap during a slide takes it straight to the new page`() {
        show("A")
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { scope.launch { slide.slideTo(order, "E") } }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        compose.runOnIdle { scope.launch { slide.slideTo(order, "C") } }
        repeat(90) { compose.mainClock.advanceTimeByFrame() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("C" to order, settled())
        assertTrue("only the pages tapped: $built", built.all { it == "E" || it == "C" })
    }
}

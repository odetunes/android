package com.example.audioplay.ui.common

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first

/**
 * Slides a pager straight from the page in view to another, however far:
 * for the slide, that page is laid out right beside the one in view (on
 * the side it sits in their order), so nothing else passes by or gets built;
 * then the order goes back, the pager keeping the page by its key. Pager's
 * own slide to a far page shows the page before it on the way.
 *
 * Give the pager [pages] (keyed by page), and read pages through it too:
 * during a slide, an index means a place in that order. Swipes move
 * through the pages in their order as always.
 */
@Stable
class DirectPageSlide<K : Any>(private val pager: PagerState) {

    /** The order laid out during a slide; null = the pages' own. */
    private var arranged by mutableStateOf<List<K>?>(null)

    /** The pages as the pager lays them out now: [order], or [order] rearranged for a slide. */
    fun pages(order: List<K>): List<K> = arranged ?: order

    /** Back to the pages' own order at once: they changed. */
    fun reset() {
        arranged = null
    }

    /** Slides to [target]; a slide already running is redirected. */
    suspend fun slideTo(order: List<K>, target: K) {
        val shown = pages(order).getOrNull(pager.currentPage)
        val beside = if (shown == null) order else besideOrder(order, shown, target)
        arranged = beside.takeIf { it != order }
        try {
            // Redirected mid-slide, the page in view may sit elsewhere in the
            // new order: the pager finds it by key at its next layout.
            if (shown != null) snapshotFlow { pager.currentPage }.first { it == beside.indexOf(shown) }
            pager.animateScrollToPage(beside.indexOf(target))
            // The order back, and the page's place in it given with it: found
            // by its key instead, the pager builds the pages it passes looking.
            arranged = null
            pager.requestScrollToPage(order.indexOf(target))
        } finally {
            // Stopped (a swipe, or a newer slide took over): the newer one keeps its order.
            if (arranged === beside) arranged = null
        }
    }
}

/**
 * [order] with [to] moved right beside [from], on the side it sits: after
 * it when it comes later, before it when earlier. [order] itself when
 * they're already neighbours (or the same, or either is missing).
 */
internal fun <K> besideOrder(order: List<K>, from: K, to: K): List<K> {
    val i = order.indexOf(from)
    val j = order.indexOf(to)
    if (i < 0 || j < 0 || kotlin.math.abs(i - j) <= 1) return order
    val rest = order - to
    val at = rest.indexOf(from) + if (j > i) 1 else 0
    return rest.toMutableList().apply { add(at, to) }
}

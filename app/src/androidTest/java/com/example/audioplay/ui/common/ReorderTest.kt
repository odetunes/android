package com.example.audioplay.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@RunWith(AndroidJUnit4::class)
class ReorderTest {

    @get:Rule
    val compose = createComposeRule()

    private var order = listOf("A", "B", "C", "D")

    /** Rows like the queue's: tappable, with the handle at the end and the moves as actions. */
    private fun showList() = compose.setContent {
        var items by remember { mutableStateOf(order) }
        val listState = rememberLazyListState()
        val reorder = rememberReorderableLazyListState(listState) { from, to ->
            items = items.toMutableList().apply { add(to.index, removeAt(from.index)) }
        }
        LazyColumn(state = listState) {
            itemsIndexed(items, key = { _, it -> it }) { index, item ->
                ReorderableItem(reorder, key = item) {
                    Row(
                        Modifier
                            .clickable {}
                            .reorderActions(index, items.size) { from, to ->
                                items = items.toMutableList().apply { add(to, removeAt(from)) }
                                order = items
                            },
                    ) {
                        Text(item)
                        ReorderHandle()
                    }
                }
            }
        }
    }

    private fun SemanticsNodeInteraction.actionLabels() =
        fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }

    private fun SemanticsNodeInteraction.runAction(label: String) {
        val action = fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
        compose.runOnIdle { action.action() }
    }

    @Test
    fun eachRowOffersOnlyTheMovesThatMoveIt() {
        showList()
        assertEquals(listOf("Move down", "Move to bottom"), compose.onNodeWithText("A").actionLabels())
        assertEquals(listOf("Move up", "Move down", "Move to bottom"), compose.onNodeWithText("B").actionLabels())
        assertEquals(listOf("Move up", "Move down", "Move to top"), compose.onNodeWithText("C").actionLabels())
        assertEquals(listOf("Move up", "Move to top"), compose.onNodeWithText("D").actionLabels())
    }

    @Test
    fun movesReorderTheList() {
        showList()
        compose.onNodeWithText("A").runAction("Move down")
        compose.runOnIdle { assertEquals(listOf("B", "A", "C", "D"), order) }
        compose.onNodeWithText("D").runAction("Move to top")
        compose.runOnIdle { assertEquals(listOf("D", "B", "A", "C"), order) }
        // The row keeps its actions for where it is now.
        assertEquals(listOf("Move up", "Move to top"), compose.onNodeWithText("C").actionLabels())
    }

    @Test
    fun handleIsHiddenFromAccessibility() {
        showList()
        // Only the four rows can be acted on: the handles add no button
        // (TalkBack would read one that does nothing) and no label.
        compose.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(order.size)
        compose.onAllNodes(hasContentDescription("reorder", substring = true, ignoreCase = true), useUnmergedTree = true)
            .assertCountEquals(0)
    }
}

package com.example.audioplay.ui.common

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.playback.SleepState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The sleep timer's dialog: each choice says what it chose. */
@RunWith(AndroidJUnit4::class)
class SleepDialogTest {

    @get:Rule val compose = createComposeRule()

    private val chosen = mutableListOf<String>()

    private fun show(current: SleepState = SleepState.Off) = compose.setContent {
        SleepDialog(
            current = current,
            onMinutes = { chosen += "minutes $it" },
            onEndOfSong = { chosen += "end of song" },
            onCancelTimer = { chosen += "off" },
            onDismiss = { chosen += "dismiss" },
        )
    }

    @Test fun `each preset sets its minutes`() {
        show()
        for (m in listOf(15, 30, 45, 60)) compose.onNodeWithText("$m minutes").performClick()
        assertEquals(listOf("minutes 15", "minutes 30", "minutes 45", "minutes 60"), chosen)
    }

    @Test fun `end of current song and close say so`() {
        show()
        compose.onNodeWithText("End of current song").performClick()
        compose.onNodeWithText("Close").performClick()
        assertEquals(listOf("end of song", "dismiss"), chosen)
    }

    @Test fun `start is enabled only for 1 to 1440 minutes`() {
        show()
        val start = compose.onNodeWithText("Start")
        start.assertIsNotEnabled()
        compose.onNodeWithText("Minutes").performTextInput("0")
        start.assertIsNotEnabled()
        compose.onNodeWithText("Minutes").performTextReplacement("1441")
        start.assertIsNotEnabled()
        compose.onNodeWithText("Minutes").performTextReplacement("7")
        start.assertIsEnabled().performClick()
        assertEquals(listOf("minutes 7"), chosen)
    }

    @Test fun `letters are dropped from the minutes`() {
        show()
        compose.onNodeWithText("Minutes").performTextInput("1a2")
        compose.onNodeWithText("Start").performClick()
        assertEquals(listOf("minutes 12"), chosen)
    }

    @Test fun `turn off shows only while a timer is on`() {
        show()
        compose.onNodeWithText("Turn off timer").assertDoesNotExist()
    }

    @Test fun `a running timer offers turn off`() {
        show(SleepState.EndOfSong)
        compose.onNodeWithText("Turn off timer").performClick()
        assertEquals(listOf("off"), chosen)
    }
}

package com.example.audioplay.ui.library

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.AUDIO_PERMISSION
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** The no-access screen: Allow asks Android, and a refusal leads to Settings. */
@RunWith(AndroidJUnit4::class)
class PermissionPromptTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** Answers every launch with [reply] at once, and keeps each launch's input. */
    private class Answering : ActivityResultRegistry() {
        val inputs = mutableListOf<Any?>()
        var reply: Any? = null

        @Suppress("UNCHECKED_CAST")
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            inputs += input
            dispatchResult(requestCode, reply as O)
        }
    }

    private val registry = Answering()
    private val results = mutableListOf<Boolean>()

    private fun show() = compose.setContent {
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
            PermissionPrompt(onResult = { results += it })
        }
    }

    @Test fun `allow asks Android for the music permission and reports a grant`() {
        registry.reply = true
        show()
        compose.onNodeWithText("Allow access").performClick()
        assertEquals(listOf<Any?>(AUDIO_PERMISSION), registry.inputs)
        assertEquals(listOf(true), results)
        compose.onNodeWithText("Allow access").assertExists()
    }

    @Test fun `a refusal Android won't ask again turns allow into open settings`() {
        registry.reply = false
        show()
        compose.onNodeWithText("Allow access").performClick()
        assertEquals(listOf(false), results)
        compose.onNodeWithText("Allow access").assertDoesNotExist()
        compose.onNodeWithText("Access was turned off", substring = true).assertExists()
        compose.onNodeWithText("Open settings").performClick()
        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, started.action)
        assertEquals("package:${compose.activity.packageName}", started.data.toString())
    }

    @Test fun `the screen says why and that nothing leaves the phone`() {
        show()
        compose.onNodeWithText("needs access to music and audio", substring = true).assertExists()
        compose.onNodeWithText("Your music stays on your phone", substring = true).assertExists()
    }
}

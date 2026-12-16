package com.example.audioplay.ui.navigation

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.ui.theme.ThemeMode
import com.example.audioplay.ui.theme.ThemePreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric

/**
 * The choices read before the first frame (SharedPreferences "ui"): the
 * start screen, the bottom bar's pages, light or dark. Kept across launches,
 * and never failing on a damaged value.
 */
@RunWith(AndroidJUnit4::class)
class UiPreferencesTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val ui get() = context.getSharedPreferences("ui", Context.MODE_PRIVATE)

    // Start screen

    @Test fun `the app starts on Library until another is chosen`() {
        assertEquals(Tab.LIBRARY, StartScreen.get(context))
        assertEquals(Tab.LIBRARY, StartScreen.tab(context))
    }

    @Test fun `a chosen tab is kept, and opened whatever was used last`() {
        StartScreen.set(context, Tab.ALBUMS)
        StartScreen.remember(context, Tab.FOLDERS)
        assertEquals(Tab.ALBUMS, StartScreen.get(context))
        assertEquals(Tab.ALBUMS, StartScreen.tab(context))
    }

    @Test fun `last used opens the tab used last`() {
        StartScreen.set(context, null)
        assertNull(StartScreen.get(context))
        StartScreen.remember(context, Tab.QUEUE)
        assertEquals(Tab.QUEUE, StartScreen.tab(context))
        StartScreen.remember(context, Tab.ARTISTS)
        assertEquals(Tab.ARTISTS, StartScreen.tab(context))
    }

    @Test fun `last used with no tab used yet opens Library`() {
        StartScreen.set(context, null)
        assertEquals(Tab.LIBRARY, StartScreen.tab(context))
    }

    @Test fun `the last tab is remembered even while a fixed one is chosen, so Last used works at once`() {
        StartScreen.set(context, Tab.PLAYLISTS)
        StartScreen.remember(context, Tab.SEARCH)
        StartScreen.set(context, null)
        assertEquals(Tab.SEARCH, StartScreen.tab(context))
    }

    @Test fun `every tab can be the start screen`() {
        Tab.entries.forEach {
            StartScreen.set(context, it)
            assertEquals(it, StartScreen.get(context))
        }
    }

    @Test fun `a saved tab this version doesn't know opens Library`() {
        ui.edit(commit = true) { putString("startScreen", "PODCASTS") }
        assertEquals(Tab.LIBRARY, StartScreen.get(context))
        assertEquals(Tab.LIBRARY, StartScreen.tab(context))
        // A last tab it doesn't know, with Last used: Library too.
        ui.edit(commit = true) {
            putString("startScreen", "LAST_USED")
            putString("lastTab", "PODCASTS")
        }
        assertEquals(Tab.LIBRARY, StartScreen.tab(context))
    }

    // Bottom bar

    @Test fun `the bottom bar has its default pages until changed`() {
        assertEquals(NavLayout.DEFAULT, NavLayoutStore.get(context))
    }

    @Test fun `a changed bottom bar is kept as it was`() {
        val layout = NavLayout.DEFAULT.remove(Tab.FOLDERS).add(Tab.QUEUE).move(3, 0)
            .withHeader(HeaderButton.Settings).withCompactBar(true)
        NavLayoutStore.set(context, layout)
        assertEquals(layout, NavLayoutStore.get(context))
    }

    @Test fun `a damaged saved bottom bar reads as the default`() {
        ui.edit(commit = true) { putString("navLayout", ";;;") }
        assertEquals(NavLayout.DEFAULT, NavLayoutStore.get(context))
    }

    @Test fun `the start screen, the bar and the theme share a file without touching each other`() {
        StartScreen.set(context, Tab.ARTISTS)
        val layout = NavLayout.DEFAULT.remove(Tab.ALBUMS)
        NavLayoutStore.set(context, layout)
        ui.edit(commit = true) { putString("theme", "DARK") }
        assertEquals(Tab.ARTISTS, StartScreen.get(context))
        assertEquals(layout, NavLayoutStore.get(context))
        assertEquals(ThemeMode.DARK, ThemePreference.get(context))
    }

    // Theme

    @Test fun `the theme follows the phone until chosen`() {
        assertEquals(ThemeMode.SYSTEM, ThemePreference.get(context))
    }

    @Test fun `a saved theme this version doesn't know follows the phone`() {
        ui.edit(commit = true) { putString("theme", "SEPIA") }
        assertEquals(ThemeMode.SYSTEM, ThemePreference.get(context))
    }

    @Test fun `choosing a theme keeps it`() {
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        ThemePreference.set(activity, ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, ThemePreference.get(context))
        ThemePreference.set(activity, ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, ThemePreference.get(context))
        ThemePreference.set(activity, ThemeMode.SYSTEM)
        assertEquals(ThemeMode.SYSTEM, ThemePreference.get(context))
    }

    @Test fun `from Android 12 on, the system applies the theme and the context is used as it is`() {
        ui.edit(commit = true) { putString("theme", "DARK") }
        assertSame(context, ThemePreference.wrap(context))
    }

    @Test fun `the theme's night bit is left alone while following the phone`() {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        assertEquals(night, ThemePreference.wrap(context).resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
    }
}

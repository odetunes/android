package com.example.audioplay.ui.settings

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.BackupUi
import com.example.audioplay.data.Crossfade
import com.example.audioplay.data.clearSettings
import com.example.audioplay.data.db.testDatabase
import com.example.audioplay.ui.FileScreens
import com.example.audioplay.ui.TestApp
import com.example.audioplay.ui.TestFiles
import com.example.audioplay.ui.make
import com.example.audioplay.ui.navigation.HeaderButton
import com.example.audioplay.ui.navigation.NavLayout
import com.example.audioplay.ui.navigation.NavLayoutStore
import com.example.audioplay.ui.navigation.StartScreen
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.ui.theme.ThemeMode
import com.example.audioplay.ui.theme.ThemePreference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import java.io.File

/**
 * Backup to a file and restore from one, through Android's file screens:
 * what's written, what a restore puts back (the database, the settings, and
 * the start screen, bottom bar and theme kept outside it), and what each
 * failure says.
 */
@RunWith(AndroidJUnit4::class)
class BackupFilesTest {

    @get:Rule val compose = createComposeRule()

    private val db = testDatabase()
    private val app = TestApp(db)
    private val store = ViewModelStore()
    private val screens = FileScreens()
    private val told = mutableListOf<String>()
    private val startScreens = mutableListOf<Tab?>()
    private val layouts = mutableListOf<NavLayout>()
    private lateinit var files: BackupFiles

    @Before fun setUp() {
        clearSettings(app.context)
        TestFiles.dir = File(app.context.cacheDir, "docs").apply { mkdirs() }
        Robolectric.setupContentProvider(TestFiles::class.java, TestFiles.AUTHORITY)
        val library = store.make { app.library() }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides screens) {
                files = rememberBackupFiles(library, onStartScreen = { startScreens += it }, onNavLayout = { layouts += it }, tell = { told += it })
            }
        }
    }

    @After fun close() {
        store.clear()
        db.close()
    }

    private fun doc(name: String) = File(TestFiles.dir, name)

    /** Waits for the message the action ends with. */
    private fun message(): String {
        compose.waitUntil(10_000) { told.isNotEmpty() }
        return told.single()
    }

    /** A backup made the app's way, with these outside-the-database settings. */
    private fun backupText(ui: BackupUi) = runBlocking { app.backups.backup(ui) }

    // Backing up

    @Test fun `a backup is offered under a dated name, written to the file chosen, and says so`() {
        screens.answer = { TestFiles.uri("backup.json") }
        StartScreen.set(app.context, Tab.ALBUMS)
        runBlocking { app.settings.setCrossfade(Crossfade.S4) }
        compose.runOnIdle { files.backup() }
        assertEquals("Backup saved.", message())
        val name = screens.launched.single() as String
        assertTrue(name, Regex("Ode Tunes backup \\d{4}-\\d{2}-\\d{2}\\.json").matches(name))
        val text = doc("backup.json").readText()
        assertTrue(text, text.contains("ALBUMS"))
        assertTrue(text, text.contains("player.crossfade"))
    }

    @Test fun `a backup with nowhere chosen does nothing`() {
        screens.answer = { null }
        compose.runOnIdle { files.backup() }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), told)
    }

    @Test fun `a backup that can't be written says so`() {
        // A file the documents app can't open.
        screens.answer = { TestFiles.uri("no-such-folder/backup.json") }
        compose.runOnIdle { files.backup() }
        assertEquals("Couldn't save the backup.", message())
    }

    // Restoring

    @Test fun `a restore puts back the start screen, the bottom bar, the theme and the settings`() {
        val layout = NavLayout.DEFAULT.remove(Tab.FOLDERS).withHeader(HeaderButton.Settings).withCompactBar(true)
        runBlocking { app.settings.setCrossfade(Crossfade.S8) }
        doc("b.json").writeText(backupText(BackupUi(theme = "DARK", startScreen = "QUEUE", navLayout = layout.encode())))
        clearSettings(app.context)
        screens.answer = { TestFiles.uri("b.json") }

        compose.runOnIdle { files.restore() }
        assertEquals("Backup restored.", message())
        compose.waitForIdle()
        assertEquals(Tab.QUEUE, StartScreen.get(app.context))
        assertEquals(listOf<Tab?>(Tab.QUEUE), startScreens)
        assertEquals(layout, NavLayoutStore.get(app.context))
        assertEquals(listOf(layout), layouts)
        assertEquals(ThemeMode.DARK, ThemePreference.get(app.context))
        assertEquals(Crossfade.S8, runBlocking { app.settings.crossfade.first() })
    }

    @Test fun `a backup set to open where last used restores that`() {
        StartScreen.set(app.context, Tab.ARTISTS)
        doc("b.json").writeText(backupText(BackupUi(startScreen = BackupUi.LAST_USED)))
        screens.answer = { TestFiles.uri("b.json") }
        compose.runOnIdle { files.restore() }
        message()
        compose.waitForIdle()
        assertNull(StartScreen.get(app.context))
        assertEquals(listOf<Tab?>(null), startScreens)
    }

    @Test fun `a start screen this version doesn't have leaves the start screen as it is`() {
        StartScreen.set(app.context, Tab.ARTISTS)
        doc("b.json").writeText(backupText(BackupUi(startScreen = "PODCASTS")))
        screens.answer = { TestFiles.uri("b.json") }
        compose.runOnIdle { files.restore() }
        message()
        compose.waitForIdle()
        assertEquals(Tab.ARTISTS, StartScreen.get(app.context))
        assertEquals(emptyList<Tab?>(), startScreens)
    }

    @Test fun `a backup without the outside settings leaves them as they are`() {
        StartScreen.set(app.context, Tab.ARTISTS)
        val layout = NavLayout.DEFAULT.remove(Tab.ALBUMS)
        NavLayoutStore.set(app.context, layout)
        doc("b.json").writeText(backupText(BackupUi()))
        screens.answer = { TestFiles.uri("b.json") }
        compose.runOnIdle { files.restore() }
        message()
        compose.waitForIdle()
        assertEquals(Tab.ARTISTS, StartScreen.get(app.context))
        assertEquals(layout, NavLayoutStore.get(app.context))
        assertEquals(ThemeMode.SYSTEM, ThemePreference.get(app.context))
        assertEquals(emptyList<NavLayout>(), layouts)
    }

    @Test fun `a damaged bottom bar in a backup restores the default bar`() {
        NavLayoutStore.set(app.context, NavLayout.DEFAULT.remove(Tab.ALBUMS))
        doc("b.json").writeText(backupText(BackupUi(navLayout = "NOTHING;USEFUL")))
        screens.answer = { TestFiles.uri("b.json") }
        compose.runOnIdle { files.restore() }
        message()
        compose.waitForIdle()
        assertEquals(NavLayout.DEFAULT, NavLayoutStore.get(app.context))
    }

    @Test fun `a file that isn't a backup says so and changes nothing`() {
        StartScreen.set(app.context, Tab.ARTISTS)
        doc("notes.json").writeText("""{"hello": "world"}""")
        screens.answer = { TestFiles.uri("notes.json") }
        compose.runOnIdle { files.restore() }
        assertEquals("This file isn't a backup from Ode Tunes.", message())
        assertEquals(Tab.ARTISTS, StartScreen.get(app.context))
    }

    @Test fun `a backup from a newer version says to update`() {
        val text = backupText(BackupUi())
        val version = Regex("\"version\"\\s*:\\s*\\d+")
        doc("new.json").writeText(if (version.containsMatchIn(text)) text.replaceFirst(version, "\"version\":99") else text.replaceFirst("{", "{\"version\":99,"))
        screens.answer = { TestFiles.uri("new.json") }
        compose.runOnIdle { files.restore() }
        assertEquals("This backup is from a newer Ode Tunes. Update the app to restore it.", message())
    }

    @Test fun `a file that can't be read says so`() {
        screens.answer = { TestFiles.uri("missing.json") }
        compose.runOnIdle { files.restore() }
        assertEquals("Couldn't read this file.", message())
    }

    @Test fun `a restore with nothing chosen does nothing`() {
        screens.answer = { null }
        compose.runOnIdle { files.restore() }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), told)
    }

    @Test fun `the open screen offers JSON and the types file managers give it`() {
        screens.answer = { null }
        compose.runOnIdle { files.restore() }
        @Suppress("UNCHECKED_CAST")
        val types = (screens.launched.single() as Array<String>).toList()
        assertEquals(listOf("application/json", "text/plain", "application/octet-stream"), types)
    }
}

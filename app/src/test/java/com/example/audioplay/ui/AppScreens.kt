package com.example.audioplay.ui

import android.app.Application
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.annotation.StringRes
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.SemanticsMatcher
import androidx.media3.session.MediaController
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.annotation.PluralsRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasClickAction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import androidx.test.core.app.ActivityScenario
import com.example.audioplay.MainActivity
import com.example.audioplay.data.AUDIO_PERMISSION
import com.example.audioplay.data.Song
import com.example.audioplay.data.clearSettings
import com.example.audioplay.playback.ServiceHarness
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.StorageVolumeBuilder
import java.io.File

/**
 * The whole app as a listener uses it: MainActivity's screens over the real
 * PlaybackService (see ServiceHarness), with songs that really play.
 *
 * Time is moved on by hand ([step]): the compose clock does not advance by
 * itself (the playing row's bars animate for ever, so the screen is never
 * idle), and the service's players run on Robolectric's clock, moved with it.
 *
 * Test classes using it run with
 * @Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO]).
 */
class AppScreens(val compose: ComposeTestRule) {
    val h = ServiceHarness()
    private var scenario: ActivityScenario<MainActivity>? = null

    /** The app's controller, connected beside the screen's, to read and drive the player. */
    lateinit var player: MediaController
        private set

    /** Songs [keys] in the library ("Song <key>"), as ServiceHarness makes them. */
    fun songs(vararg keys: String, seconds: Int = 60, artist: String? = null): List<Song> = h.songs(*keys, seconds = seconds, artist = artist)

    init {
        // As on a phone: the settings as installed, internal storage, music access granted.
        clearSettings(h.app)
        h.resetSettings()
        shadowOf(h.app as Application).grantPermissions(AUDIO_PERMISSION)
        Robolectric.setupContentProvider(SilentMediaStore::class.java, MediaStore.AUTHORITY)
        shadowOf(h.app.getSystemService(StorageManager::class.java)).addStorageVolume(
            StorageVolumeBuilder("primary", File("/storage/emulated/0"), "Internal", Process.myUserHandle(), Environment.MEDIA_MOUNTED)
                .setIsPrimary(true).setIsEmulated(true).build(),
        )
    }

    /** Starts the service and opens the app on its first screen. */
    fun open() {
        h.startService()
        player = h.connect()
        compose.mainClock.autoAdvance = false
        scenario = ActivityScenario.launch(MainActivity::class.java)
        step(500)
    }

    fun close() {
        scenario?.close()
        scenario = null
        h.tearDown()
    }

    /** Moves time on by [ms]: the service, the players and the screen. */
    fun step(ms: Long = 100) {
        var left = ms
        while (left > 0) {
            val by = minOf(left, 50)
            // The screen first, then Android's clock: what the screen changed
            // (a dialog's window to lay out) gets its frames.
            compose.mainClock.advanceTimeBy(by)
            h.idle(by)
            layOutWindows()
            left -= by
        }
        compose.waitForIdle()
    }

    /**
     * Lays out every window's screen that is waiting for it. Robolectric's
     * windows are never drawn, and one that's waiting under another (a
     * closing menu under the dialog it opened) would wait for ever: the
     * compose test then never sees the app idle.
     */
    private fun layOutWindows() {
        val windows = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)!!
        @Suppress("UNCHECKED_CAST")
        val names = windows.javaClass.getMethod("getViewRootNames").invoke(windows) as Array<String>
        val getRootView = windows.javaClass.getMethod("getRootView", String::class.java)
        fun visit(view: View) {
            if (view is ViewRootForTest && view.hasPendingMeasureOrLayout) view.measureAndLayoutForTest()
            if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
        }
        names.forEach { visit(getRootView.invoke(windows, it) as View) }
    }

    /** Steps until [condition] holds (or fails after [timeoutMs]). */
    fun until(what: String, timeoutMs: Long = 15_000, condition: () -> Boolean) {
        var waited = 0L
        while (!condition()) {
            if (waited > timeoutMs) throw AssertionError("Timed out waiting for $what")
            step(50)
            waited += 50
        }
    }

    /** Steps until a node matching [matcher] shows. */
    fun untilShown(matcher: SemanticsMatcher, timeoutMs: Long = 15_000) =
        until("$matcher", timeoutMs) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    fun untilGone(matcher: SemanticsMatcher, timeoutMs: Long = 15_000) =
        until("no $matcher", timeoutMs) { compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }

    fun string(@StringRes id: Int, vararg args: Any): String = h.app.getString(id, *args)

    fun text(value: String): SemanticsNodeInteraction = compose.onNode(hasText(value))
    fun button(@StringRes label: Int): SemanticsNodeInteraction = compose.onNode(hasContentDescription(string(label)))

    /** The mini player's button named [label]: the first such (the full player, when up, is drawn over it, later). */
    fun mini(@StringRes label: Int): SemanticsNodeInteraction = compose.onAllNodes(hasContentDescription(string(label)))[0]

    /** The full player's button named [label]: the last such (it's drawn over the mini player). */
    fun full(@StringRes label: Int): SemanticsNodeInteraction {
        val all = compose.onAllNodes(hasContentDescription(string(label)))
        return all[all.fetchSemanticsNodes().size - 1]
    }

    /** Every playlist, by name, with its songs' keys in order. */
    fun playlists(): Map<String, List<String>> = runBlocking {
        val repo = h.app.playlistRepository
        repo.playlists().first().associate { it.playlist.name to repo.songs(it.playlist.id).first().map { item -> item.song.key } }
    }

    fun favorites(): Set<String> = runBlocking { h.app.playlistRepository.favoriteKeys().first() }

    /** The songs excluded from the library (Exclude). */
    fun excluded(): Set<String> = h.app.database.openHelper.readableDatabase.query("SELECT songKey FROM hidden_songs").use { c ->
        buildSet { while (c.moveToNext()) add(c.getString(0)) }
    }

    /** Opens [tab] from the bottom bar. */
    fun openTab(@StringRes tab: Int) {
        compose.onNode(hasText(string(tab)) and isSelectable()).performClick()
        step(800)
    }

    /** The song row [key] ("Song <key>") in a list: its ⋮ then [option] in the options. */
    fun songOption(key: String, @StringRes option: Int) = songOption(key, string(option))

    fun songOption(key: String, option: String) {
        compose.onNode(hasContentDescription(string(R.string.common_options_for, "Song $key"))).performClick()
        untilShown(hasText(option))
        step(600)
        text(option).performClick()
        step(400)
    }

    /** The item [label] of the open menu (a popup). */
    fun menuItem(label: String): SemanticsNodeInteraction = compose.onNode(hasText(label) and hasAnyAncestor(isPopup()))

    /** Types [name] in the open name dialog and confirms it with [confirm]. */
    fun nameIt(name: String, @StringRes confirm: Int) {
        untilShown(hasSetTextAction())
        step(300)
        compose.onNode(hasSetTextAction()).performTextReplacement(name)
        step(200)
        text(string(confirm)).performClick()
        step(600)
    }

    /**
     * Every control on screen that can be tapped says what it is to TalkBack:
     * by its text, or (an icon) by its description. Lists any that don't.
     */
    fun assertEveryButtonNamed() {
        val unnamed = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { node ->
            val c = node.config
            c.getOrNull(SemanticsProperties.Text).isNullOrEmpty() &&
                c.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty() &&
                c.getOrNull(SemanticsProperties.EditableText) == null
        }
        if (unnamed.isNotEmpty()) throw AssertionError("Unnamed controls:\n" + unnamed.joinToString("\n") { "${it.boundsInRoot} ${it.config}" })
    }

    /**
     * Scrolls [node] into view. Compose's scroll runs on the screen's clock,
     * so the clock runs by itself meanwhile (fine while nothing animates for
     * ever, i.e. nothing plays).
     */
    fun scrollTo(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
        compose.mainClock.autoAdvance = true
        try {
            node.performScrollTo()
        } finally {
            compose.mainClock.autoAdvance = false
        }
        step(100)
        return node
    }

    /** Taps Undo in the message shown (once a message it replaced has gone). */
    fun undo() {
        until("one Undo") { compose.onAllNodes(hasText(string(R.string.action_undo))).fetchSemanticsNodes().size == 1 }
        text(string(R.string.action_undo)).performClick()
        step(300)
    }

    /** Taps the mini player on the song's name (its middle may be a button). */
    fun openPlayerByTap() {
        compose.onNode(hasClickLabel(string(R.string.mini_player_open))).performTouchInput {
            click(Offset(100.dp.toPx(), centerY))
        }
    }

    val MediaController.keys: List<String> get() = List(mediaItemCount) { getMediaItemAt(it).mediaId }
    val MediaController.currentKey: String? get() = currentMediaItem?.mediaId
}

/** A phone's screen (Robolectric's default is a tiny 320 x 470 px one). */
const val PHONE = "w411dp-h891dp-xxhdpi"

/** A node whose tap is labelled [label] for TalkBack (e.g. the mini player's "Open player"). */
fun hasClickLabel(label: String) = SemanticsMatcher("click label $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

/** A node whose long press is labelled [label] (e.g. "Select"). */
fun hasLongClickLabel(label: String) = SemanticsMatcher("long-click label $label") { it.config.getOrNull(SemanticsActions.OnLongClick)?.label == label }

fun ComposeTestRule.res(@PluralsRes id: Int, n: Int): String =
    androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources.getQuantityString(id, n, n.toString())

fun SemanticsNodeInteraction.stateDescription(): String? = fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

fun SemanticsNodeInteraction.assertStateIs(state: String) = assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state))

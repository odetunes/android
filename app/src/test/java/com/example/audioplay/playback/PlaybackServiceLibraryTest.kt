package com.example.audioplay.playback

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Process
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.R
import com.example.audioplay.playback.library.LibraryTree
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

/**
 * PlaybackService and other apps: who may do what (SessionCallback.onConnect),
 * the library as media browsers (Android Auto) see it and play from it, and
 * "play …" spoken to the assistant.
 */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [PacedAudioTrack::class], instrumentedPackages = [MEDIA3_CLOCK, MEDIA3_AUDIO])
class PlaybackServiceLibraryTest {

    private val h = ServiceHarness()

    @Before fun setUp() = h.resetSettings()

    @After fun tearDown() {
        ShadowBinder.reset()
        h.tearDown()
    }

    private fun h(block: ServiceHarness.() -> Unit) = h.block()

    private fun ServiceHarness.settle() = idle(300)

    /**
     * Another app on the phone, under its own user id; [trusted]: one Android
     * lets control media (it holds MEDIA_CONTENT_CONTROL, as the system's
     * apps for cars and watches do). Our own app connects first, as the
     * system's media controls do (through our process) when the service starts.
     */
    private fun ServiceHarness.otherApp(trusted: Boolean): Context {
        if (service!!.get().sessions.isEmpty()) connect()
        val name = if (trusted) "com.example.car" else "com.example.other"
        val uid = if (trusted) 20_001 else 20_002
        val pm = shadowOf(app.packageManager)
        pm.installPackage(PackageInfo().apply {
            packageName = name
            applicationInfo = ApplicationInfo().apply { packageName = name; this.uid = uid }
        })
        pm.setPackagesForUid(uid, name)
        if (trusted) shadowOf(app).grantPermissions(Process.myPid(), uid, Manifest.permission.MEDIA_CONTENT_CONTROL)
        // Calls into the session now come from that app.
        ShadowBinder.setCallingUid(uid)
        return object : ContextWrapper(app) {
            override fun getPackageName() = name
            override fun getApplicationContext() = this
        }
    }

    /** A browser connected as [context]'s app; calls after connecting come from it as well. */
    private fun ServiceHarness.browserAs(context: Context) = browser(context)

    private val customCommands = listOf(
        SleepProtocol.SET, SleepProtocol.CANCEL, SourceProtocol.SET, SearchProtocol.PLAY,
    ) + MediaButtons.commands + QueueProtocol.commands + WidgetProtocol.commands + LoopProtocol.commands

    // Who may do what.

    @Test fun `our own app gets every one of the app's commands`() = h {
        val c = start()
        val available = c.availableSessionCommands
        customCommands.forEach { assertTrue(it.customAction, available.contains(it)) }
        assertTrue(c.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
    }

    @Test fun `another app gets none of the app's own commands and can't browse`() = h {
        startService()
        val c = connect(otherApp(trusted = false))
        val available = c.availableSessionCommands
        customCommands.forEach { assertFalse(it.customAction, available.contains(it)) }
        assertFalse("browse", available.contains(SessionCommand.COMMAND_CODE_LIBRARY_GET_CHILDREN))
        assertFalse("library root", available.contains(SessionCommand.COMMAND_CODE_LIBRARY_GET_LIBRARY_ROOT))
    }

    @Ignore(
        "Suspected bug: onConnect (PlaybackService.kt:1599) builds an untrusted app's result with " +
            "AcceptedResultBuilder(session, controller), which in Media3 1.11 gives it DEFAULT_UNTRUSTED_PLAYER_COMMANDS " +
            "(only reading the player): it can't play or pause, unlike the comment above it (:1585-1588) says",
    )
    @Test fun `another app may play and pause`() = h {
        val list = songs("a", "b")
        startService()
        val c = connect(otherApp(trusted = false))
        assertTrue(c.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
        c.setMediaItems(list.map { it.toMediaItem() })
        c.prepare()
        c.play()
        until("playing") { c.isPlaying }
    }

    @Test fun `another app is refused the library`() = h {
        songs("a", "b")
        startService()
        val b = browserAs(otherApp(trusted = false))
        val root = await(b.getLibraryRoot(null))
        assertTrue(root.resultCode != LibraryResult.RESULT_SUCCESS)
    }

    @Test fun `a trusted app may browse the library, but not use the app's own commands`() = h {
        songs("a", "b")
        startService()
        val b = browserAs(otherApp(trusted = true))
        assertEquals(LibraryResult.RESULT_SUCCESS, await(b.getLibraryRoot(null)).resultCode)
        customCommands.forEach { assertFalse(it.customAction, b.availableSessionCommands.contains(it)) }
    }

    // The library as a car sees it.

    @Test fun `the root holds playlists, albums, artists and songs`() = h {
        songs("a")
        startService()
        val b = browserAs(otherApp(trusted = true))
        val root = await(b.getLibraryRoot(null)).value!!
        assertEquals(LibraryTree.ROOT, root.mediaId)
        val children = await(b.getChildren(LibraryTree.ROOT, 0, 100, null)).value!!
        assertEquals(listOf(LibraryTree.PLAYLISTS, LibraryTree.ALBUMS, LibraryTree.ARTISTS, LibraryTree.SONGS), children.map { it.mediaId })
    }

    @Test fun `the songs list holds the library's songs by title, a page at a time`() = h {
        songs("c", "a", "b")
        startService()
        val b = browserAs(otherApp(trusted = true))
        val first = await(b.getChildren(LibraryTree.SONGS, 0, 2, null)).value!!
        val second = await(b.getChildren(LibraryTree.SONGS, 1, 2, null)).value!!
        assertEquals(listOf("Song a", "Song b", "Song c"), (first + second).map { it.mediaMetadata.title.toString() })
    }

    @Test fun `the car's start-up suggestions are refused`() = h {
        startService()
        val b = browserAs(otherApp(trusted = true))
        val result = await(b.getLibraryRoot(LibraryParams.Builder().setRecent(true).build()))
        assertEquals(SessionError.ERROR_NOT_SUPPORTED, result.resultCode)
    }

    @Test fun `an unknown item or list is an error`() = h {
        startService()
        val b = browserAs(otherApp(trusted = true))
        assertEquals(SessionError.ERROR_BAD_VALUE, await(b.getItem("nope")).resultCode)
        assertEquals(SessionError.ERROR_BAD_VALUE, await(b.getChildren("nope", 0, 10, null)).resultCode)
    }

    @Test fun `the car's search finds matching songs`() = h {
        songs("apple", "banana", "apricot")
        startService()
        val b = browserAs(otherApp(trusted = true))
        assertEquals(LibraryResult.RESULT_SUCCESS, await(b.search("ap", null)).resultCode)
        val found = await(b.getSearchResult("ap", 0, 10, null)).value!!
        assertEquals(setOf("Song apple", "Song apricot"), found.map { it.mediaMetadata.title.toString() }.toSet())
    }

    // Playing from the car.

    @Test fun `a song tapped in a list plays that list from it`() = h {
        songs("a", "b", "c")
        startService()
        val b = browserAs(otherApp(trusted = true))
        val tapped = await(b.getChildren(LibraryTree.SONGS, 0, 10, null)).value!![1]
        b.setMediaItem(tapped)
        b.prepare()
        b.play()
        until("playing b") { b.isPlaying && b.currentMediaItem?.mediaId == "b" }
        assertEquals(listOf("a", "b", "c"), List(b.mediaItemCount) { b.getMediaItemAt(it).mediaId })
    }

    @Test fun `a song asked for by its key alone plays by itself`() = h {
        songs("a", "b")
        startService()
        val b = browserAs(otherApp(trusted = true))
        b.setMediaItem(MediaItem.Builder().setMediaId("b").build())
        b.prepare()
        b.play()
        until("playing b") { b.isPlaying && b.currentMediaItem?.mediaId == "b" }
        assertEquals(1, b.mediaItemCount)
    }

    @Test fun `a song no longer in the library is refused and what was playing plays on`() = h {
        val list = songs("a", "b")
        val c = start()
        c.play(list)
        val b = browserAs(otherApp(trusted = true))
        b.setMediaItem(MediaItem.Builder().setMediaId("gone").build())
        idle(1_000)
        assertEquals(listOf("a", "b"), c.keys)
        assertTrue(c.isPlaying)
    }

    @Test fun `a voice request from the car plays the songs it matches`() = h {
        songs("a", "b", artist = "Nina")
        songs("c", artist = "Other")
        startService()
        val b = browserAs(otherApp(trusted = true))
        b.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("nina").build()).build())
        b.prepare()
        b.play()
        until("playing") { b.isPlaying }
        assertEquals(setOf("a", "b"), List(b.mediaItemCount) { b.getMediaItemAt(it).mediaId }.toSet())
    }

    // "Play …" to the assistant (SearchProtocol).

    /** Said to the assistant, which opens the app with the words. */
    private fun ServiceHarness.say(query: String) {
        playFromSearch(app, query)
        idle(1_000)
    }

    @Test fun `play an artist plays that artist's songs`() = h {
        songs("a", "b", artist = "Nina")
        songs("c", artist = "Other")
        val c = start()
        say("Nina")
        until("playing") { c.isPlaying }
        assertEquals(setOf("a", "b"), c.keys.toSet())
        assertFalse(c.queueActive)
    }

    @Test fun `play with no match changes nothing and says so`() = h {
        val list = songs("a", "b")
        val c = start()
        c.play(list, 1)
        c.ui().addToQueue(songs("x"))
        until("queue") { c.queueActive }
        say("zzz")
        assertEquals(listOf("b", "x"), c.keys)
        assertTrue(c.queueActive)
        assertTrue(c.isPlaying)
    }

    @Ignore(
        "Suspected gap: PlaybackService.resolve sends 'no match' only to the controller that asked " +
            "(PlaybackService.kt:891), which for the assistant is sendCommand's throwaway controller with no " +
            "listener (SendCommand.kt:435): the app on screen never shows why nothing played",
    )
    @Test fun `play with no match tells the app on screen why`() = h {
        songs("a")
        start()
        say("zzz")
        assertEquals(app.getString(R.string.playback_no_match, "zzz"), errors.lastOrNull()?.message)
    }

    @Test fun `just play music plays the whole library shuffled`() = h {
        songs("a", "b", "c")
        val c = start()
        say("")
        until("playing") { c.isPlaying }
        assertEquals(setOf("a", "b", "c"), c.keys.toSet())
        assertTrue(c.shuffleModeEnabled)
    }

    @Test fun `play from the assistant starts a new list, throwing the queue away`() = h {
        val list = songs("a", "b")
        songs("n", artist = "Nina")
        val c = start()
        c.play(list)
        c.ui().addToQueue(songs("x"))
        until("queue") { c.queueActive }
        say("Nina")
        until("Nina") { c.keys == listOf("n") }
        assertFalse(c.queueActive)
        assertEquals(null, c.source)
    }
}

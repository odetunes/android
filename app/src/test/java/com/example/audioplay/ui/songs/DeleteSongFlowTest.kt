package com.example.audioplay.ui.songs

import android.app.Activity
import android.app.PendingIntent
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.AUDIO_PERMISSION
import com.example.audioplay.data.Song
import com.example.audioplay.data.db.testDatabase
import com.example.audioplay.ui.FileScreens
import com.example.audioplay.ui.TestApp
import com.example.audioplay.ui.make
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/**
 * Deleting songs' files (Android 11+ here): which files go, through which
 * door (the system's trash for files Android lists, our own delete for a
 * picked folder's), what is asked first, and how it ends.
 */
@RunWith(AndroidJUnit4::class)
class DeleteSongFlowTest {

    @get:Rule val compose = createComposeRule()

    private val db = testDatabase()
    private val app = TestApp(db)
    private val store = ViewModelStore()
    private val screens = FileScreens()
    private val results = mutableListOf<Pair<DeleteResult, Int>>()
    private var showing by mutableStateOf<List<Song>?>(null)

    @Before fun setUp() {
        trashRequests.clear()
        deletedDocuments.clear()
        refused.clear()
        shadowOf(app.context as android.app.Application).grantPermissions(AUDIO_PERMISSION)
        Robolectric.setupContentProvider(TrashingMediaStore::class.java, MediaStore.AUTHORITY)
        Robolectric.setupContentProvider(TestDocuments::class.java, DOCS)
        val library = store.make { app.library() }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides screens) {
                showing?.let { songs ->
                    DeleteSongFlow(songs, library) { result, failed ->
                        results += result to failed
                        showing = null
                    }
                }
            }
        }
    }

    @After fun close() {
        store.clear()
        db.close()
    }

    private fun listed(id: Long, title: String = "Song $id", cueTrack: Int? = null, cueUri: String? = null) = Song(
        key = "k$id", mediaStoreId = id, title = title, artist = null, album = "The album", albumId = 1, durationMs = 1,
        dateAddedSec = 0, folder = "Music/", year = null, track = null, bitrate = null, cueTrack = cueTrack, cueUri = cueUri,
    )

    private fun fromFolder(name: String, title: String = name, cueTrack: Int? = null) = Song(
        key = "f:$name:$cueTrack", mediaStoreId = null, title = title, artist = null, album = "The album", albumId = 2,
        durationMs = 1, dateAddedSec = 0, folder = "Picked/", year = null, track = null, bitrate = null,
        documentUri = doc(name).toString(), cueTrack = cueTrack,
    )

    private fun delete(vararg songs: Song) = compose.runOnIdle { showing = songs.toList() }

    private fun finished(): Pair<DeleteResult, Int> {
        // Effects (the trash request) run once the screen is idle.
        compose.waitForIdle()
        compose.waitUntil(10_000) { results.isNotEmpty() }
        return results.single()
    }

    /** The system's trash dialog: answered [agreed] or not. */
    private fun systemAnswers(agreed: Boolean) {
        screens.answer = { input ->
            assertTrue(input is IntentSenderRequest)
            ActivityResult(if (agreed) Activity.RESULT_OK else Activity.RESULT_CANCELED, null)
        }
    }

    private fun press(label: String) {
        compose.onNodeWithText(label).performClick()
    }

    // Files Android lists: its trash, its own dialog

    @Test fun `a listed song goes to the trash, asked by the system alone`() {
        systemAnswers(agreed = true)
        delete(listed(7))
        assertEquals(DeleteResult.TRASHED to 0, finished())
        assertEquals(listOf(listOf(listed(7).uri)), trashRequests)
        assertTrue(deletedDocuments.isEmpty())
    }

    @Test fun `several listed songs go to the trash in one request, exactly those`() {
        systemAnswers(agreed = true)
        delete(listed(7), listed(9), listed(12))
        assertEquals(DeleteResult.TRASHED to 0, finished())
        assertEquals(listOf(listOf(listed(7).uri, listed(9).uri, listed(12).uri)), trashRequests)
    }

    @Test fun `declining the system's dialog deletes nothing`() {
        systemAnswers(agreed = false)
        delete(listed(7))
        assertEquals(DeleteResult.CANCELLED to 0, finished())
        assertTrue(deletedDocuments.isEmpty())
    }

    @Test fun `a track of an album file asks first, then trashes the file once, and deletes its cue sheet`() {
        systemAnswers(agreed = true)
        val cue = doc("album.cue").toString()
        delete(listed(5, title = "Track 2", cueTrack = 2, cueUri = cue))
        compose.onNodeWithText("Delete the whole album?").assertExists()
        assertTrue(trashRequests.isEmpty())
        press("Delete")
        assertEquals(DeleteResult.TRASHED to 0, finished())
        assertEquals(listOf(listOf(listed(5).uri)), trashRequests)
        assertEquals(listOf(Uri.parse(cue)), deletedDocuments)
    }

    @Test fun `two tracks of one album file ask the system for the file once`() {
        systemAnswers(agreed = true)
        delete(listed(5, cueTrack = 1), listed(5, cueTrack = 2).copy(key = "k5b"))
        press("Delete")
        finished()
        assertEquals(listOf(listOf(listed(5).uri)), trashRequests)
    }

    // A picked folder's files: our confirmation, our delete

    @Test fun `a picked folder's song asks first, then deletes exactly its file`() {
        delete(fromFolder("a.flac", title = "Alpha"))
        compose.onNodeWithText("Delete this song?").assertExists()
        compose.onNodeWithText("“Alpha” will be deleted from your device. This can't be undone.").assertExists()
        assertTrue(deletedDocuments.isEmpty())
        press("Delete")
        assertEquals(DeleteResult.DELETED to 0, finished())
        assertEquals(listOf(doc("a.flac")), deletedDocuments)
        assertTrue(trashRequests.isEmpty())
    }

    @Test fun `cancelling our confirmation deletes nothing`() {
        delete(fromFolder("a.flac"))
        press("Cancel")
        assertEquals(DeleteResult.CANCELLED to 0, finished())
        assertTrue(deletedDocuments.isEmpty())
    }

    @Test fun `several songs are named by their count`() {
        delete(fromFolder("a.flac"), fromFolder("b.flac"), fromFolder("c.flac"))
        compose.onNodeWithText("Delete 3 songs?").assertExists()
        press("Delete")
        assertEquals(DeleteResult.DELETED to 0, finished())
        assertEquals(listOf(doc("a.flac"), doc("b.flac"), doc("c.flac")), deletedDocuments)
    }

    @Test fun `two tracks of one album file in a folder delete the file once, both counted`() {
        delete(fromFolder("album.flac", cueTrack = 1), fromFolder("album.flac", cueTrack = 2))
        compose.onNodeWithText(
            "Some of them are tracks of an album kept in a single file. Deleting one deletes the whole file, with every track in it, and its cue sheet.",
        ).assertExists()
        press("Delete")
        assertEquals(DeleteResult.DELETED to 0, finished())
        assertEquals(listOf(doc("album.flac")), deletedDocuments)
    }

    @Test fun `a file the folder won't let go of is reported, with how many songs failed`() {
        refused += doc("b.flac")
        delete(fromFolder("a.flac"), fromFolder("b.flac"))
        press("Delete")
        assertEquals(DeleteResult.FAILED to 1, finished())
        assertEquals(listOf(doc("a.flac")), deletedDocuments)
    }

    // Both kinds at once

    @Test fun `listed and folder songs together, asked once by us, then the trash for the listed ones and our delete for the rest`() {
        systemAnswers(agreed = true)
        delete(listed(7), fromFolder("a.flac"))
        compose.onNodeWithText("Delete 2 songs?").assertExists()
        assertTrue(trashRequests.isEmpty())
        press("Delete")
        // Some can't be undone: deleted, not trashed.
        assertEquals(DeleteResult.DELETED to 0, finished())
        assertEquals(listOf(listOf(listed(7).uri)), trashRequests)
        assertEquals(listOf(doc("a.flac")), deletedDocuments)
    }

    @Test fun `declining the trash after our confirmation deletes none of the others`() {
        systemAnswers(agreed = false)
        delete(listed(7), fromFolder("a.flac"))
        press("Delete")
        assertEquals(DeleteResult.CANCELLED to 0, finished())
        assertTrue(deletedDocuments.isEmpty())
    }

    /** Android's music list: answers trash requests, recording which files each was for; lists nothing. */
    class TrashingMediaStore : ContentProvider() {
        override fun onCreate() = true

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            val uris = extras?.keySet().orEmpty().flatMap { key ->
                when (@Suppress("DEPRECATION") val value = extras!!.get(key)) {
                    is ArrayList<*> -> value.filterIsInstance<Uri>()
                    is ClipData -> (0 until value.itemCount).map { value.getItemAt(it).uri }
                    else -> emptyList()
                }
            }
            trashRequests += uris
            val intent = PendingIntent.getActivity(context, 0, Intent("test.TRASH"), PendingIntent.FLAG_IMMUTABLE)
            // "result": MediaStore.EXTRA_RESULT (hidden).
            return Bundle().apply { putParcelable("result", intent) }
        }

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    /** A picked folder's documents app: records each document deleted; refuses those in [refused]. */
    class TestDocuments : ContentProvider() {
        override fun onCreate() = true

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
            // DocumentsContract.METHOD_DELETE_DOCUMENT and EXTRA_URI (hidden).
            if (method == "android:deleteDocument") {
                @Suppress("DEPRECATION") val uri = extras!!.getParcelable<Uri>("uri")!!
                if (uri in refused) throw SecurityException("No access to $uri")
                deletedDocuments += uri
            }
            return null
        }

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    companion object {
        const val DOCS = "test.docs"
        val trashRequests = mutableListOf<List<Uri>>()
        val deletedDocuments = mutableListOf<Uri>()
        val refused = mutableSetOf<Uri>()

        fun doc(name: String): Uri = DocumentsContract.buildDocumentUri(DOCS, "Picked/$name")
    }
}

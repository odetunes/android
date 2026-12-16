package com.example.audioplay.playback.library

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.data.db.putSongs
import com.example.audioplay.data.db.song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import java.io.FileNotFoundException
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class ArtProviderTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val provider = Robolectric.buildContentProvider(ArtProvider::class.java).create().get()

    /** Opens [uri] as a reader's request arrives: off the main thread (the database refuses it there). */
    private fun open(uri: Uri): Throwable? {
        var thrown: Throwable? = null
        thread { try { provider.openFile(uri, "r").close() } catch (e: Throwable) { thrown = e } }.join()
        return thrown
    }

    @Test fun `a cover's address is the app's art address plus the song key`() {
        val uri = ArtProvider.uri(context, "k1")
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.art", uri.authority)
        assertEquals(listOf("k1"), uri.pathSegments)
    }

    @Test fun `a key with odd characters survives the address`() {
        val key = "a/b c?d#é🎵"
        val uri = ArtProvider.uri(context, key)
        assertEquals(key, uri.lastPathSegment)
        assertEquals(key, Uri.parse(uri.toString()).lastPathSegment)
    }

    @Test fun `every cover is a JPEG`() {
        assertEquals("image/jpeg", provider.getType(ArtProvider.uri(context, "k1")))
    }

    @Test fun `it is read-only`() {
        val uri = ArtProvider.uri(context, "k1")
        assertNull(provider.query(uri, null, null, null, null))
        assertNull(provider.insert(uri, null))
        assertEquals(0, provider.delete(uri, null, null))
        assertEquals(0, provider.update(uri, null, null, null))
    }

    @Test fun `an unknown song has no cover`() {
        val e = open(ArtProvider.uri(context, "nobody"))
        assertTrue("$e", e is FileNotFoundException && e.message!!.startsWith("No song"))
    }

    @Test fun `an address without a song key has no cover`() {
        assertTrue(open(Uri.parse("content://${context.packageName}.art")) is FileNotFoundException)
    }

    @Test fun `a known song whose file has no cover has none to give`() {
        (context as AudioPlayApp).database.putSongs(song("k1", mediaStoreId = 99_999))
        val e = open(ArtProvider.uri(context, "k1"))
        assertTrue("$e", e is FileNotFoundException && e.message!!.startsWith("No cover"))
    }

    @Test fun `granting read access does not fail`() {
        ArtProvider.grant(context, "com.google.android.projection.gearhead")
    }
}

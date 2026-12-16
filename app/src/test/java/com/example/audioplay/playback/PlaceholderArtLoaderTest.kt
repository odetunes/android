package com.example.audioplay.playback

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.ui.theme.appColorScheme
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // real drawing, to read the pixels back
class PlaceholderArtLoaderTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cover = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)

    /** Covers for songs that have one: "with cover" in the title. */
    private val covers = object : BitmapLoader {
        val asked = mutableListOf<String>()
        override fun supportsMimeType(mimeType: String) = mimeType == "image/png"
        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = Futures.immediateFuture(cover.also { asked += "decode" })
        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = Futures.immediateFuture(cover.also { asked += "load $uri" })
        override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap>? =
            if (metadata.title == "with cover") Futures.immediateFuture(cover) else null
    }

    private val loader = PlaceholderArtLoader(context, covers)

    private fun loaded(title: String) = loader.loadBitmapFromMetadata(MediaMetadata.Builder().setTitle(title).build()).get()

    @Test fun `a song with a cover gets its cover`() {
        assertSame(cover, loaded("with cover"))
    }

    @Test fun `a song without one gets the music note picture`() {
        val placeholder = loaded("no cover")
        assertEquals(512, placeholder.width)
        assertEquals(512, placeholder.height)
        // The corner is the dark theme's background behind the note.
        assertEquals(appColorScheme(context, darkTheme = true).surfaceVariant.toArgb(), placeholder.getPixel(0, 0))
        // And the note is drawn over it, inside the margins.
        val background = placeholder.getPixel(0, 0)
        val drawn = (0 until 512 step 4).flatMap { x -> (0 until 512 step 4).map { y -> x to y } }
            .filter { (x, y) -> placeholder.getPixel(x, y) != background }
        assertTrue(drawn.isNotEmpty())
        assertTrue(drawn.all { (x, y) -> x in 64..448 && y in 64..448 })
    }

    @Test fun `the picture is drawn once and reused`() {
        assertSame(loaded("one"), loaded("two"))
    }

    @Test fun `songs with and without covers can follow each other`() {
        val placeholder = loaded("none")
        assertSame(cover, loaded("with cover"))
        assertSame(placeholder, loaded("none again"))
    }

    @Test fun `everything else goes to the cover loader`() {
        assertTrue(loader.supportsMimeType("image/png"))
        assertFalse(loader.supportsMimeType("image/heic"))
        assertSame(cover, loader.decodeBitmap(byteArrayOf(1)).get())
        assertSame(cover, loader.loadBitmap(Uri.parse("content://x/1")).get())
        assertEquals(listOf("decode", "load content://x/1"), covers.asked)
    }
}

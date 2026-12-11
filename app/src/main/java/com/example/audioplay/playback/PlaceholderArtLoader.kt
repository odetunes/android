package com.example.audioplay.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.example.audioplay.R
import com.example.audioplay.ui.common.NOTE_ALPHA
import com.example.audioplay.ui.common.NOTE_SIZE
import com.example.audioplay.ui.theme.appColorScheme
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * The pictures the system's player shows (the lock screen, the
 * notification): the song's cover, loaded by [covers], or for a song with
 * none, the app's own stand-in: the music note, as in the app's lists.
 *
 * Without one, a song without a cover sends no picture, and some lock
 * screens keep the last song's cover then. With a picture for every song,
 * each one replaces the last.
 *
 * Drawn once, when first needed, in the app's dark colours: a lock screen
 * shows its player dark.
 */
@OptIn(UnstableApi::class)
class PlaceholderArtLoader(private val context: Context, private val covers: BitmapLoader) : BitmapLoader by covers {

    private val placeholder: Bitmap by lazy { draw() }

    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap> =
        covers.loadBitmapFromMetadata(metadata) ?: Futures.immediateFuture(placeholder)

    private fun draw(): Bitmap {
        val colors = appColorScheme(context, darkTheme = true)
        val bitmap = createBitmap(SIZE_PX, SIZE_PX)
        val canvas = Canvas(bitmap)
        canvas.drawColor(colors.surfaceVariant.toArgb())
        val note = checkNotNull(ContextCompat.getDrawable(context, R.drawable.ic_music_note)).mutate()
        val noteSize = (SIZE_PX * NOTE_SIZE).toInt()
        val inset = (SIZE_PX - noteSize) / 2
        note.setBounds(inset, inset, inset + noteSize, inset + noteSize)
        note.setTint(colors.onSurfaceVariant.copy(alpha = NOTE_ALPHA).toArgb())
        note.draw(canvas)
        return bitmap
    }

    private companion object {
        /** Sharp at a lock screen's full-width cover, small in memory (1 MB). */
        const val SIZE_PX = 512
    }
}

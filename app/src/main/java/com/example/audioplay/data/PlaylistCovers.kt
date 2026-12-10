package com.example.audioplay.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.graphics.scale
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

/**
 * The pictures users choose for their playlists, kept in the app's own
 * storage: the picture they picked may be moved or deleted later. Each is a
 * square JPEG under a new name, so a changed picture never shows a stale
 * copy from the image cache. The database holds the names (PlaylistEntity.cover).
 *
 * A picture is written before the database points at it, so a stop in
 * between, or a restore that failed, leaves an unused file: [deleteUnused]
 * clears those. Code that writes a picture and then records it runs inside
 * [recording], so the clearing never sees the file before the database does.
 */
class PlaylistCovers(private val context: Context) {

    private val dir = File(context.filesDir, "playlist_covers")
    private val lock = Mutex()

    /** Runs [block], which saves pictures and records them in the database, apart from [deleteUnused]. */
    suspend fun <T> recording(block: suspend () -> T): T = lock.withLock { block() }

    fun file(name: String) = File(dir, name)

    /**
     * Copies the picture at [picture] in as a square cover (centre-cropped,
     * EXIF rotation applied, at most [SIZE_PX] wide). @return its name, or
     * null if it can't be read as a picture or saved.
     */
    suspend fun save(picture: Uri): String? {
        val request = ImageRequest.Builder(context)
            .data(picture)
            .size(SIZE_PX)
            .scale(Scale.FILL)
            .precision(Precision.INEXACT) // decoded near the size, never blown up
            .allowHardware(false) // compress() needs the pixels in memory
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
        return withContext(Dispatchers.IO) {
            val bitmap = result.image.toBitmap().squareAtMost(SIZE_PX)
            write { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        }
    }

    /** Saves a cover from a backup ([bytes]: a picture file). @return its name, or null if it isn't a picture or can't be saved. */
    suspend fun save(bytes: ByteArray): String? = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        write { it.write(bytes) }
    }

    /** A cover's bytes, for a backup; null if its file is gone. */
    suspend fun read(name: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            file(name).readBytes()
        } catch (_: IOException) {
            null
        }
    }

    suspend fun delete(name: String) {
        withContext(Dispatchers.IO) { file(name).delete() }
    }

    /** Deletes every file that isn't one of the pictures [inUse] reads from the database. */
    suspend fun deleteUnused(inUse: suspend () -> Set<String>) = lock.withLock {
        val used = inUse()
        withContext(Dispatchers.IO) {
            dir.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
        }
    }

    /** A new file filled by [fill]. @return its name, or null if it can't be written (none is left behind). */
    private fun write(fill: (OutputStream) -> Unit): String? {
        dir.mkdirs()
        val file = File(dir, "${UUID.randomUUID()}.jpg")
        return try {
            file.outputStream().use(fill)
            file.name
        } catch (_: IOException) {
            file.delete()
            null
        }
    }

    private companion object {
        /** Sharp at the largest size a cover is shown, small enough to keep in a backup. */
        const val SIZE_PX = 800
        const val JPEG_QUALITY = 90
    }
}

/** The largest centred square of this bitmap, scaled down to [maxPx] wide if larger. */
private fun Bitmap.squareAtMost(maxPx: Int): Bitmap {
    val side = minOf(width, height)
    val square = if (width == height) this else Bitmap.createBitmap(this, (width - side) / 2, (height - side) / 2, side, side)
    return if (side > maxPx) square.scale(maxPx, maxPx) else square
}

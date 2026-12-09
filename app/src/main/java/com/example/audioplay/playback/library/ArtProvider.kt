package com.example.audioplay.playback.library

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import com.example.audioplay.data.AUDIO_COLLECTION
import com.example.audioplay.data.loadSongArt
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Song covers for other apps, read-only: Android Auto (and other media
 * browsers) can't read the music files themselves, so a song's artwork
 * address points here, and this hands back the cover as a JPEG.
 *
 *   content://<app id>.art/<MediaStore id>
 *
 * Not exported: an app may read it only once granted (see [grant]), as the
 * playback service does for each trusted media browser that connects.
 */
class ArtProvider : ContentProvider() {

    override fun onCreate() = true

    override fun getType(uri: Uri) = "image/jpeg"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException(uri.toString())
        val id = uri.lastPathSegment?.toLongOrNull() ?: throw FileNotFoundException(uri.toString())
        val cover = loadSongArt(context, ContentUris.withAppendedId(AUDIO_COLLECTION, id), SIZE_PX)
            ?: throw FileNotFoundException("No cover: $uri")
        // The reader gets one end of a pipe; a thread writes the JPEG into the other.
        val (read, write) = ParcelFileDescriptor.createPipe()
        Thread {
            try {
                // Closing the stream also closes the pipe's end, so the reader sees the end.
                ParcelFileDescriptor.AutoCloseOutputStream(write).use { cover.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            } catch (_: IOException) {
                // The reader closed its end before the whole picture was read.
            }
        }.start()
        return read
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        private const val SIZE_PX = 512
        private const val QUALITY = 90

        private fun base(context: Context): Uri = "content://${context.packageName}.art".toUri()

        /** Where a song's cover can be read, by its MediaStore id. */
        fun uri(context: Context, mediaStoreId: Long): Uri = ContentUris.withAppendedId(base(context), mediaStoreId)

        /** Lets [packageName] read every cover (until the app's process ends). */
        fun grant(context: Context, packageName: String) {
            context.grantUriPermission(
                packageName,
                base(context),
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
            )
        }
    }
}

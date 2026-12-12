package com.example.audioplay.playback.library

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import com.example.audioplay.data.loadSongArt
import com.example.audioplay.AudioPlayApp
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

/**
 * Song covers for other apps, read-only: Android Auto (and other media
 * browsers) can't read the music files themselves, so a song's artwork
 * address points here, and this hands back the cover as a JPEG.
 *
 *   content://<app id>.art/<song key>
 *
 * Not exported: an app may read it only once granted (see [grant]), as the
 * playback service does for each trusted media browser that connects.
 */
class ArtProvider : ContentProvider() {

    override fun onCreate() = true

    override fun getType(uri: Uri) = TYPE

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException(uri.toString())
        val key = uri.lastPathSegment ?: throw FileNotFoundException(uri.toString())
        // By our key, not by the file's address: a song may be one Android
        // doesn't list (see Folders), and a reader can only ask for songs.
        val song = (context.applicationContext as AudioPlayApp).database.songs().address(key)
            ?: throw FileNotFoundException("No song: $uri")
        val cover = loadSongArt(context, song.uri, SIZE_PX)
            ?: throw FileNotFoundException("No cover: $uri")
        // The reader gets one end of a pipe; the JPEG is written into the
        // other on the platform's shared pool (a car opening a grid of covers
        // asks for many at once), which closes it after.
        return openPipeHelper(uri, TYPE, null, cover, ContentProvider.PipeDataWriter<Bitmap> { output, _, _, _, _ ->
            try {
                FileOutputStream(output.fileDescriptor).use { cover.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            } catch (_: IOException) {
                // The reader closed its end before the whole picture was read.
            }
        })
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        private const val TYPE = "image/jpeg"
        private const val SIZE_PX = 512
        private const val QUALITY = 90

        private fun base(context: Context): Uri = "content://${context.packageName}.art".toUri()

        /** Where a song's cover can be read, by its [songKey]. */
        fun uri(context: Context, songKey: String): Uri = base(context).buildUpon().appendPath(songKey).build()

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

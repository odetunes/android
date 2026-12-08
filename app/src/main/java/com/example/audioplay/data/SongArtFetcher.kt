package com.example.audioplay.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.pxOrElse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Request type for a song's artwork, so Coil routes it to [SongArtFetcher].
 * Holds only what loading needs, so the library list and the player (which
 * knows a MediaItem, not a [Song]) can both ask for artwork.
 */
data class SongArt(
    /** Identifies the song for the memory cache: the song's stable key. */
    val cacheKey: String,
    val uri: Uri,
) {
    constructor(song: Song) : this(song.key, song.uri)
}

/**
 * Teaches Coil (the image loader) how to get artwork for a song.
 *
 * An audio file's content:// address is not an image, so Coil can't load it
 * directly. Android 10+ keeps a system thumbnail cache we can ask; older
 * versions need us to read the picture embedded in the file's tags.
 */
class SongArtFetcher(
    private val data: SongArt,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val px = options.size.width.pxOrElse { DEFAULT_PX }
        val bitmap = runCatching { load(px) }.getOrNull() ?: return@withContext null
        ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
    }

    private fun load(px: Int): Bitmap? {
        val context = options.context
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Throws if the file has no artwork; runCatching above turns that into null.
            return context.contentResolver.loadThumbnail(data.uri, Size(px, px), null)
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, data.uri)
            val bytes = retriever.embeddedPicture ?: return null
            // Decode at a reduced size: full-size covers can be several MB each.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } finally {
            retriever.release()
        }
    }

    class Factory : Fetcher.Factory<SongArt> {
        override fun create(data: SongArt, options: Options, imageLoader: ImageLoader): Fetcher =
            SongArtFetcher(data, options)
    }

    /** Memory-cache key. Without a key, Coil can't cache custom request types. */
    class Key : Keyer<SongArt> {
        override fun key(data: SongArt, options: Options): String = "song-art:${data.cacheKey}"
    }

    private companion object {
        const val DEFAULT_PX = 256
    }
}

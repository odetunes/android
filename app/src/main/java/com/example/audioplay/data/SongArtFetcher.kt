package com.example.audioplay.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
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
import java.io.IOException
import kotlinx.coroutines.withContext

/** A picture the app loads for a row or a screen: a song's artwork, or a playlist's cover. */
sealed interface Art

/**
 * Request type for a song's artwork, so Coil routes it to [SongArtFetcher].
 * Holds only what loading needs, so the library list and the player (which
 * knows a MediaItem, not a [Song]) can both ask for artwork.
 */
data class SongArt(
    /** Identifies the song for the memory cache: the song's stable key. */
    val cacheKey: String,
    val uri: Uri,
) : Art {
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
        val bitmap = loadSongArt(options.context, data.uri, px) ?: return@withContext null
        ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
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

/**
 * A song's cover, about [px] square, or null if it has none. Android 10+ keeps
 * a system thumbnail cache we can ask; older versions need us to read the
 * picture embedded in the file's tags. For the files found in picked folders,
 * the cache may have none (the files Android doesn't list): their picture is
 * read from the file, and from its APE tag (Monkey's Audio, WavPack), which
 * Android doesn't know. Blocking: call it off the main thread. Used for the
 * app's images ([SongArtFetcher]) and for other apps' (ArtProvider).
 */
fun loadSongArt(context: Context, uri: Uri, px: Int): Bitmap? =
    platformArt(context, uri, px)
        ?: if (DocumentsContract.isDocumentUri(context, uri)) {
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) embeddedArt(context, uri, px) else null)
                ?: readEndTagCover(context.contentResolver, uri)?.let { decodeSampled(it, px) }
        } else {
            null
        }

/** The cover as Android reads it. */
private fun platformArt(context: Context, uri: Uri, px: Int): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        return try {
            context.contentResolver.loadThumbnail(uri, Size(px, px), null)
        } catch (_: IOException) {
            null // no artwork, or the file can't be read
        }
    }
    return embeddedArt(context, uri, px)
}

/** The picture embedded in the file's tags, as Android's own reader finds it. */
private fun embeddedArt(context: Context, uri: Uri, px: Int): Bitmap? {
    val retriever = MediaMetadataRetriever()
    try {
        try {
            retriever.setDataSource(context, uri)
        } catch (_: RuntimeException) {
            // The platform's way to say the file can't be opened or parsed
            // ("setDataSource failed", or IllegalArgumentException).
            return null
        }
        return retriever.embeddedPicture?.let { decodeSampled(it, px) }
    } finally {
        retriever.release()
    }
}

/** A picture's bytes decoded at about [px] square: full-size covers can be several MB each. */
private fun decodeSampled(bytes: ByteArray, px: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

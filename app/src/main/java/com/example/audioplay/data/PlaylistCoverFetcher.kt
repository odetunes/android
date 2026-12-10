package com.example.audioplay.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.graphics.createBitmap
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
import java.io.File

/**
 * Request type for a playlist's cover, so Coil routes it to [PlaylistCoverFetcher]:
 * the picture the user chose ([custom]), or else one made from its [songs]'
 * artwork, in playlist order.
 */
data class PlaylistCover(val playlistId: Long, val custom: File?, val songs: List<SongArt>) : Art

/**
 * Draws a playlist's cover. A chosen picture is shown as it is. Otherwise the
 * covers of the first four songs that have one make a 2×2 grid; with fewer
 * than four, the first one is the cover; with none, there is no picture (the
 * row shows its icon).
 */
class PlaylistCoverFetcher(
    private val data: PlaylistCover,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val px = options.size.width.pxOrElse { DEFAULT_PX }
        val bitmap = data.custom?.let { decodeFile(it, px) } ?: songsCover(px) ?: return@withContext null
        ImageFetchResult(image = bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    private fun songsCover(px: Int): Bitmap? {
        // In order until four are found: songs without artwork are passed over.
        val covers = data.songs.asSequence()
            .mapNotNull { loadSongArt(options.context, it.uri, px) }
            .take(GRID)
            .toList()
        return when {
            covers.isEmpty() -> null
            covers.size < GRID -> covers.first()
            else -> grid(covers, px)
        }
    }

    /** [covers] (four) in a 2×2 grid [px] square, each cropped to its centred square. */
    private fun grid(covers: List<Bitmap>, px: Int): Bitmap {
        val out = createBitmap(px, px)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val half = px / 2
        covers.forEachIndexed { i, cover ->
            val side = minOf(cover.width, cover.height)
            val left = (cover.width - side) / 2
            val top = (cover.height - side) / 2
            val x = (i % 2) * half
            val y = (i / 2) * half
            // The right and bottom cells take the odd pixel, so the grid fills the square.
            canvas.drawBitmap(
                cover,
                Rect(left, top, left + side, top + side),
                Rect(x, y, if (i % 2 == 0) half else px, if (i < 2) half else px),
                paint,
            )
        }
        return out
    }

    /** The picture in [file], decoded at about [px] (a power-of-two step above it); null if unreadable. */
    private fun decodeFile(file: File, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    class Factory : Fetcher.Factory<PlaylistCover> {
        override fun create(data: PlaylistCover, options: Options, imageLoader: ImageLoader): Fetcher =
            PlaylistCoverFetcher(data, options)
    }

    /**
     * Memory-cache key: what the cover is drawn from. A chosen picture's file
     * name is new for each picture. A made cover depends on the songs in
     * order, so the key holds a hash of their keys: adding, removing or
     * moving songs gives a new one (and a new cover).
     */
    class Key : Keyer<PlaylistCover> {
        override fun key(data: PlaylistCover, options: Options): String =
            data.custom?.let { "playlist-cover:file:${it.name}" }
                ?: "playlist-cover:${data.playlistId}:${data.songs.map { it.cacheKey }.hashCode()}"
    }

    private companion object {
        const val DEFAULT_PX = 256
        const val GRID = 4
    }
}

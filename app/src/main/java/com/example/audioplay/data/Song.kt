package com.example.audioplay.data

import android.content.ContentUris
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.audioplay.data.db.SongEntity
import kotlinx.serialization.Serializable

/** MediaStore's table of audio files (all storage volumes). */
internal val AUDIO_COLLECTION: Uri =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }

/** Whether Android tells songs' bitrate: MediaStore has it from Android 11. */
val BITRATE_AVAILABLE: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

/** One song on the device, as the app uses it. */
@Serializable // saved with the screen state that holds one (an open song's options)
data class Song(
    /** Our stable identity (see LibraryMatcher). Playlists etc. point at this. */
    val key: String,
    /** MediaStore's current id for the file (changes; never stored by us). */
    val mediaStoreId: Long,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumId: Long,
    val durationMs: Long,
    /** Seconds since 1970, as MediaStore stores it. */
    val dateAddedSec: Long,
    /**
     * Folder the file is in: relative to the storage root ("Music/Live/") on
     * Android 10+, the absolute directory before that.
     */
    val folder: String,
    val year: Int?,
    /** disc * 1000 + track, so it sorts in album order across discs. */
    val track: Int?,
    /** Bits per second; null if unknown (MediaStore has it from Android 11). */
    val bitrate: Int?,
) {
    /**
     * content:// address used to play the file and load its artwork. Worked
     * out on first use, so code that never plays (sorting, search) and unit
     * tests running without Android never touch it.
     */
    val uri: Uri by lazy(LazyThreadSafetyMode.PUBLICATION) { songUri(mediaStoreId) }
}

/** The content:// address of the song MediaStore knows as [mediaStoreId]. */
fun songUri(mediaStoreId: Long): Uri = ContentUris.withAppendedId(AUDIO_COLLECTION, mediaStoreId)

fun SongEntity.toSong() = Song(
    key = key,
    mediaStoreId = mediaStoreId,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    durationMs = durationMs,
    dateAddedSec = dateAddedSec,
    folder = songFolder(folder, path),
    year = year,
    track = track,
    bitrate = bitrate,
)

/**
 * A song's folder as the app shows and filters it: MediaStore's relative
 * folder on Android 10+, else the directory of the absolute path.
 */
fun songFolder(folder: String?, path: String): String =
    folder ?: (path.substringBeforeLast('/', "") + "/")

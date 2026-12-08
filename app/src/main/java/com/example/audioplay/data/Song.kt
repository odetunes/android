package com.example.audioplay.data

import android.content.ContentUris
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.audioplay.data.db.SongEntity

/** MediaStore's table of audio files (all storage volumes). */
internal val AUDIO_COLLECTION: Uri =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }

/** One song on the device, as the app uses it. */
data class Song(
    /** Our stable identity (see LibraryMatcher). Playlists etc. point at this. */
    val key: String,
    /** content:// address used to play the file and load its artwork. */
    val uri: Uri,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumId: Long,
    val durationMs: Long,
    /** Seconds since 1970, as MediaStore stores it. */
    val dateAddedSec: Long,
    /** Folder relative to the storage root, e.g. "Music/Live/". */
    val folder: String?,
)

fun SongEntity.toSong() = Song(
    key = key,
    uri = ContentUris.withAppendedId(AUDIO_COLLECTION, mediaStoreId),
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    durationMs = durationMs,
    dateAddedSec = dateAddedSec,
    folder = folder,
)

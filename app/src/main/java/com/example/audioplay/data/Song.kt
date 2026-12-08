package com.example.audioplay.data

import android.net.Uri

/**
 * One audio file from the device's MediaStore.
 *
 * [id] is MediaStore's row id. It is fine for showing a list, but it is NOT a
 * stable identity: it can change when a file is moved or the media database is
 * rebuilt. Anything we persist (playlists, play counts) will need our own key.
 */
data class Song(
    val id: Long,
    /** content:// address used to play the file and load its artwork. */
    val uri: Uri,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumId: Long,
    val durationMs: Long,
    /** Seconds since 1970, as MediaStore stores it. */
    val dateAddedSec: Long,
    /** Folder relative to the storage root, e.g. "Music/Live/". Null before Android 10. */
    val folder: String?,
)

package com.example.audioplay.data

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Reads the device's music library from MediaStore.
 *
 * Callers must already hold the audio read permission.
 */
class SongRepository(context: Context) {

    private val resolver = context.applicationContext.contentResolver

    private val collection =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

    /**
     * The library as a live stream: emits once on collection, then again
     * whenever MediaStore reports a change (files added, removed, rescanned).
     */
    fun songs(): Flow<List<Song>> =
        callbackFlow {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    trySend(Unit)
                }
            }
            resolver.registerContentObserver(collection, true, observer)
            send(Unit) // initial load
            awaitClose { resolver.unregisterContentObserver(observer) }
        }
            // A media scan fires many change notifications in a burst. While a
            // query is running, conflate keeps only the latest signal, so we
            // re-query once afterwards instead of once per notification.
            .conflate()
            .map { querySongs() }
            .flowOn(Dispatchers.IO)

    private fun querySongs(): List<Song> {
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DATE_ADDED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        // IS_MUSIC excludes ringtones, alarms and notification sounds.
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val songs = mutableListOf<Song>()
        resolver.query(collection, projection, selection, null, sortOrder)?.use { c ->
            // Look up column positions once, not once per row.
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val dateAddedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val folderCol = c.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) // -1 before Q

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                songs += Song(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    title = c.getString(titleCol) ?: "",
                    artist = c.getString(artistCol)?.takeUnless { it == MediaStore.UNKNOWN_STRING },
                    album = c.getString(albumCol),
                    albumId = c.getLong(albumIdCol),
                    durationMs = c.getLong(durationCol),
                    dateAddedSec = c.getLong(dateAddedCol),
                    folder = if (folderCol >= 0) c.getString(folderCol) else null,
                )
            }
        }
        return songs
    }
}

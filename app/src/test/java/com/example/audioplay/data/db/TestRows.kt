package com.example.audioplay.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider

/** A fresh, empty database in memory, as the app builds it. */
fun testDatabase(): AppDatabase =
    Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()

/** A song row with plain defaults; only what a test cares about needs naming. */
fun song(
    key: String,
    title: String = key,
    folder: String? = "Music/",
    path: String = "external_primary/${folder.orEmpty()}$key.mp3",
    durationMs: Long = 180_000,
    removedAtMs: Long? = null,
    mediaStoreId: Long? = 1,
    documentUri: String? = null,
    artist: String? = null,
    startMs: Long = 0,
    cueTrack: Int? = null,
) = SongEntity(
    key = key,
    mediaStoreId = mediaStoreId,
    path = path,
    title = title,
    artist = artist,
    album = null,
    albumId = 0,
    durationMs = durationMs,
    sizeBytes = 1_000,
    dateAddedSec = 0,
    folder = folder,
    year = null,
    track = null,
    bitrate = null,
    removedAtMs = removedAtMs,
    documentUri = documentUri,
    cueTrack = cueTrack,
    startMs = startMs,
)

/** Writes [rows] straight into the songs table. */
fun AppDatabase.putSongs(vararg rows: SongEntity) {
    for (s in rows) {
        openHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO songs (key, mediaStoreId, path, title, artist, album, albumId, durationMs, sizeBytes, " +
                "dateAddedSec, folder, year, track, bitrate, removedAtMs, documentUri, cueTrack, startMs, endMs, cueUri) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>(
                s.key, s.mediaStoreId, s.path, s.title, s.artist, s.album, s.albumId, s.durationMs, s.sizeBytes,
                s.dateAddedSec, s.folder, s.year, s.track, s.bitrate, s.removedAtMs, s.documentUri, s.cueTrack,
                s.startMs, s.endMs, s.cueUri,
            ),
        )
    }
}

/** Marks a song's file gone, as a scan does. */
fun AppDatabase.markRemoved(key: String, atMs: Long = 1) =
    openHelper.writableDatabase.execSQL("UPDATE songs SET removedAtMs = ? WHERE key = ?", arrayOf<Any?>(atMs, key))

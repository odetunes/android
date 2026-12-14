package com.example.audioplay.data

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.inspector.MetadataRetriever
import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.FileDetailsEntity
import com.example.audioplay.data.db.FileTagsEntity
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What Android doesn't tell of some files, read by the app instead, each file
 * once, in the background, and kept:
 *
 * - length and bitrate, for the files MediaStore gives no length: Matroska
 *   (.mka) and raw AC-3 (.ac3), and the music found in picked folders; read by
 *   Media3 (see [FileDetailsEntity]);
 * - tags, for the music found in picked folders, which Android doesn't read
 *   (see [readEndTags] and [FileTagsEntity]).
 */
class FileDetails(context: Context, db: AppDatabase) {

    private val context = context.applicationContext
    private val dao = db.fileDetails()
    private val tagsDao = db.fileTags()

    /** [files], with what was read filled in. */
    suspend fun fill(files: List<ScannedFile>): List<ScannedFile> {
        val lengths = if (files.any { it.durationMs <= 0 }) dao.all().associateBy { it.key } else emptyMap()
        val tags = if (files.any { it.fromFolder }) tagsDao.all().associateBy { it.key } else emptyMap()
        if (lengths.isEmpty() && tags.isEmpty()) return files
        return files.map { file ->
            var filled = file
            lengths[file.key]?.takeIf { file.durationMs <= 0 && it.durationMs > 0 }?.let {
                filled = filled.copy(durationMs = it.durationMs, bitrate = file.bitrate ?: it.bitrate)
            }
            if (file.fromFolder) tags[file.tagsKey]?.let {
                filled = filled.copy(
                    title = it.title ?: file.title,
                    artist = it.artist ?: file.artist,
                    album = it.album ?: file.album,
                    year = it.year ?: file.year,
                    track = it.track ?: file.track,
                )
            }
            filled
        }
    }

    /**
     * Reads the files in [files] (as scanned) that have no length and haven't
     * been read, and forgets what was read of files no longer there.
     *
     * @return whether a length or tags were found, so [fill] now gives more.
     */
    suspend fun readNew(files: List<ScannedFile>): Boolean = withContext(Dispatchers.IO) {
        val lengths = readNewLengths(files)
        val tags = readNewTags(files)
        lengths || tags
    }

    private suspend fun readNewLengths(files: List<ScannedFile>): Boolean {
        val unknown = files.filter { it.durationMs <= 0 }.distinctBy { it.key }
        val read = dao.all()
        val wanted = unknown.mapTo(HashSet()) { it.key }
        read.filter { it.key !in wanted }.takeIf { it.isNotEmpty() }?.let { dao.delete(it) }
        val done = read.mapTo(HashSet()) { it.key }
        var found = false
        for (file in unknown) {
            if (file.key in done) continue
            val durationMs = lengthMs(file)
            // From the size: Media3 gives a stream's bitrate only when the file states it.
            val bitrate = if (durationMs > 0) (file.sizeBytes * 8_000 / durationMs).toInt() else null
            dao.upsert(FileDetailsEntity(file.key.first, file.sizeBytes, durationMs, bitrate))
            if (durationMs > 0) found = true
        }
        return found
    }

    /** As [readNewLengths], for the tags of the files from picked folders. */
    private suspend fun readNewTags(files: List<ScannedFile>): Boolean {
        val wanted = files.filter { it.fromFolder }.associateBy { it.tagsKey }
        val read = tagsDao.all()
        read.filter { it.key !in wanted }.takeIf { it.isNotEmpty() }?.let { tagsDao.delete(it) }
        val done = read.mapTo(HashSet()) { it.key }
        var found = false
        for ((key, file) in wanted) {
            if (key in done) continue
            val tags = readEndTags(context.contentResolver, file.uri)
            tagsDao.upsert(
                FileTagsEntity(key.first, key.second, key.third, tags?.title, tags?.artist, tags?.album, tags?.year, tags?.track),
            )
            if (tags != null) found = true
        }
        return found
    }

    /** The file's length in ms, 0 if Media3 couldn't tell. */
    @OptIn(UnstableApi::class)
    private suspend fun lengthMs(file: ScannedFile): Long {
        val us = try {
            withTimeoutOrNull(READ_TIMEOUT_MS) {
                retriever(context, file.uri).use { it.retrieveDurationUs().await() }
            }
        } catch (e: IOException) {
            // Media3 reports an unreadable or malformed file as an IOException.
            Log.w(TAG, "Couldn't read ${file.path}", e)
            null
        }
        // Rounded, not cut: Media3 gives a 3 s MP3 a few µs short; cut, that
        // is 2,999 ms, shown as 0:02.
        return if (us == null || us == C.TIME_UNSET || us <= 0) 0 else (us + 500) / 1000
    }

    private val ScannedFile.key get() = path.substringAfterLast('/') to sizeBytes
    private val FileDetailsEntity.key get() = fileName to sizeBytes

    private val ScannedFile.fromFolder get() = documentUri != null

    /** A folder file's last change is its "added" time (see Folders.musicFiles). */
    private val ScannedFile.tagsKey get() = Triple(path.substringAfterLast('/'), sizeBytes, dateAddedSec)
    private val FileTagsEntity.key get() = Triple(fileName, sizeBytes, modifiedSec)

    private companion object {
        const val TAG = "FileDetails"
    }
}

/** A file whose reading takes longer is taken as unreadable. */
private const val READ_TIMEOUT_MS = 10_000L

/** Media3's reading of a file, the way the players read it. */
@OptIn(UnstableApi::class)
private fun retriever(context: Context, uri: Uri): MetadataRetriever =
    MetadataRetriever.Builder(context, MediaItem.fromUri(uri))
        .setMediaSourceFactory(DefaultMediaSourceFactory(context, extractorsFactory()))
        .build()

/**
 * The sample rate of the file's first audio track as Media3 reads it, for
 * where Android can't tell (a format it can't open, or before Android 12);
 * null if Media3 can't tell either.
 */
@OptIn(UnstableApi::class)
suspend fun sampleRateHz(context: Context, uri: Uri): Int? {
    val groups = try {
        withTimeoutOrNull(READ_TIMEOUT_MS) {
            retriever(context, uri).use { it.retrieveTrackGroups().await() }
        }
    } catch (_: IOException) {
        null // unreadable or malformed
    } ?: return null
    return (0 until groups.length).asSequence()
        .map { groups[it].getFormat(0) }
        .firstOrNull { it.sampleRate != Format.NO_VALUE }
        ?.sampleRate
}

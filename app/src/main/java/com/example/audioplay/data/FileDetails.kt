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
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Length and bitrate for the files MediaStore gives no length: Matroska
 * (.mka) and raw AC-3 (.ac3), which Android can't read but the app plays.
 * Media3 reads each such file once, in the background, and the result is
 * kept (see [FileDetailsEntity]).
 */
class FileDetails(context: Context, db: AppDatabase) {

    private val context = context.applicationContext
    private val dao = db.fileDetails()

    /** [files], with what was read filled in where MediaStore had no length. */
    suspend fun fill(files: List<ScannedFile>): List<ScannedFile> {
        if (files.none { it.durationMs <= 0 }) return files
        val read = dao.all().associateBy { it.fileName to it.sizeBytes }
        return files.map { file ->
            val details = read[file.key]?.takeIf { file.durationMs <= 0 && it.durationMs > 0 } ?: return@map file
            file.copy(durationMs = details.durationMs, bitrate = file.bitrate ?: details.bitrate)
        }
    }

    /**
     * Reads the files in [files] (as scanned) that have no length and haven't
     * been read, and forgets what was read of files no longer there.
     *
     * @return whether a length was found, so [fill] now gives more.
     */
    suspend fun readNew(files: List<ScannedFile>): Boolean = withContext(Dispatchers.IO) {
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
        found
    }

    /** The file's length in ms, 0 if Media3 couldn't tell. */
    @OptIn(UnstableApi::class)
    private suspend fun lengthMs(file: ScannedFile): Long {
        val us = try {
            withTimeoutOrNull(READ_TIMEOUT_MS) {
                retriever(context, songUri(file.mediaStoreId)).use { it.retrieveDurationUs().await() }
            }
        } catch (e: IOException) {
            // Media3 reports an unreadable or malformed file as an IOException.
            Log.w(TAG, "Couldn't read ${file.path}", e)
            null
        }
        return if (us == null || us == C.TIME_UNSET || us <= 0) 0 else us / 1000
    }

    private val ScannedFile.key get() = path.substringAfterLast('/') to sizeBytes
    private val FileDetailsEntity.key get() = fileName to sizeBytes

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

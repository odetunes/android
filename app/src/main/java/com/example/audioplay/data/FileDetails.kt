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
 * - length, for the files MediaStore gives no length: Matroska (.mka) and
 *   raw AC-3 (.ac3), and the music found in picked folders; read by Media3
 *   (see [FileDetailsEntity]), or, for a kind whose length Media3 knows only
 *   once it has played it through (raw AAC, AC-3 and AMR, an MP3 without a
 *   VBR header, Matroska without its length), read through here (see
 *   [scannedLengthUs]). The player is given it (see extractorsFactory);
 * - length, for an MP3 without a VBR header, whose length Android estimates
 *   from its first frame's bitrate: from every frame's header (see
 *   [mp3LengthUs]);
 * - bitrate, for every file: its audio's bytes, without its tags and cover
 *   (see audioBytes), over its length. Android's own counts the cover in
 *   FLAC, ALAC and Opus files, and is a VBR MP3's first frame's;
 * - tags, for the music found in picked folders, which Android doesn't read
 *   for the app: read by Media3 (see [tagsOf]), or from the file's end (see
 *   [readEndTags]) where Media3 finds none; kept in [FileTagsEntity]. Their
 *   album also sets the song's album id (see Folders.folderAlbumId).
 */
class FileDetails(context: Context, db: AppDatabase) {

    private val context = context.applicationContext
    private val dao = db.fileDetails()
    private val tagsDao = db.fileTags()

    /** [files], with what was read filled in. */
    suspend fun fill(files: List<ScannedFile>): List<ScannedFile> {
        val details = dao.all().associateBy { it.key }
        val tags = if (files.any { it.fromFolder }) tagsDao.all().associateBy { it.key } else emptyMap()
        if (details.isEmpty() && tags.isEmpty()) return files
        return files.map { file ->
            var filled = file
            details[file.key]?.let {
                // Ours over Android's: the same, or exact where Android's is an estimate (see the class).
                if (it.durationMs > 0) filled = filled.copy(durationMs = it.durationMs)
                // Ours over Android's (see the class).
                if (it.bitrate != null) filled = filled.copy(bitrate = it.bitrate)
            }
            if (file.fromFolder) tags[file.tagsKey]?.let {
                val album = it.album ?: file.album
                filled = filled.copy(
                    title = it.title ?: file.title,
                    artist = it.artist ?: file.artist,
                    album = album,
                    albumId = Folders.folderAlbumId(file.path.substringBeforeLast('/'), album),
                    year = it.year ?: file.year,
                    track = it.track ?: file.track,
                    genre = it.genre ?: file.genre,
                )
            }
            filled
        }
    }

    /**
     * Reads the files in [files] (as scanned) that have no length, or are from
     * a picked folder, and haven't been read; forgets what was read of files
     * no longer there. Bitrates of the others are read by [readNewBitrates].
     *
     * A first read of a large folder takes minutes: [onBatch] is called each
     * [BATCH] files whose tags were found, so the library shows them as it goes.
     *
     * @return whether a length or tags were found since the last [onBatch],
     *   so [fill] now gives more.
     */
    suspend fun readNew(files: List<ScannedFile>, onBatch: suspend () -> Unit): Boolean = withContext(Dispatchers.IO) {
        // Tags first: reading them gives a folder file's length too, so the
        // file isn't opened twice.
        val tags = readNewTags(files, onBatch)
        val lengths = readNewLengths(files)
        lengths || tags
    }

    private suspend fun readNewLengths(files: List<ScannedFile>): Boolean {
        val unknown = files.filter { it.durationMs <= 0 }.distinctBy { it.key }
        val read = dao.all()
        val wanted = files.mapTo(HashSet()) { it.key }
        read.filter { it.key !in wanted }.takeIf { it.isNotEmpty() }?.let { dao.delete(it) }
        val done = read.mapTo(HashSet()) { it.key }
        var found = false
        for (file in unknown) {
            if (file.key in done) continue
            if (keepLength(file, readWithMedia3(file))) found = true
        }
        return found
    }

    /** Keeps the length in [read] (null: the file couldn't be read) as [file]'s, with its bitrate; whether it's known. */
    private suspend fun keepLength(file: ScannedFile, read: Media3Read?): Boolean {
        val durationMs = scannedLengthMs(file) ?: read?.durationMs ?: 0
        dao.upsert(FileDetailsEntity(file.key.first, file.sizeBytes, durationMs, bitrate(file, durationMs)))
        return durationMs > 0
    }

    /**
     * Reads the bitrate of the files in [files] that have a length and haven't
     * been read (see the class): a few small reads a file, of its tags'
     * and records' sizes. Run after everything else read of new files: a
     * first run over a large library takes a while, and Android's bitrate
     * shows meanwhile.
     *
     * @return whether any was read, so [fill] now gives more.
     */
    suspend fun readNewBitrates(files: List<ScannedFile>): Boolean = withContext(Dispatchers.IO) {
        val done = dao.all().mapTo(HashSet()) { it.key }
        var found = false
        files.asSequence()
            .filter { it.durationMs > 0 && it.key !in done }
            .distinctBy { it.key }
            .map {
                val durationMs = exactMp3LengthMs(it) ?: it.durationMs
                FileDetailsEntity(it.key.first, it.sizeBytes, durationMs, bitrate(it, durationMs))
            }
            .chunked(WRITE_BATCH)
            .forEach {
                dao.upsert(it)
                found = true
            }
        found
    }

    /**
     * The exact length of [file] if it's an MP3 Android can only estimate the
     * length of (see [mp3LengthUs]); null for any other.
     */
    private fun exactMp3LengthMs(file: ScannedFile): Long? {
        if (file.path.substringAfterLast('.').lowercase() !in MPEG_AUDIO_TYPES) return null
        val us = withFile(context.contentResolver, file.uri, ::mp3LengthUs) ?: return null
        return (us + 500) / 1000
    }

    /**
     * The length of [file] read through, for a kind whose length Media3 knows
     * only once it has played it through (see the class); null for any other,
     * or one that gives its own.
     */
    private fun scannedLengthMs(file: ScannedFile): Long? {
        val extension = file.path.substringAfterLast('.').lowercase()
        if (extension in MPEG_AUDIO_TYPES) return exactMp3LengthMs(file)
        val scanner = SCANNERS[extension] ?: return null
        val us = withFile(context.contentResolver, file.uri) { scannedLengthUs(it, scanner) } ?: return null
        return (us + 500) / 1000
    }

    /** [file]'s audio's bits per second over [durationMs]; null if unknown, or the file can't be read. */
    private fun bitrate(file: ScannedFile, durationMs: Long): Int? {
        if (durationMs <= 0) return null
        val bytes = withFile(context.contentResolver, file.uri, ::audioBytes) ?: return null
        return (bytes * 8_000 / durationMs).toInt()
    }

    /** As [readNewLengths], for the tags of the files from picked folders. */
    private suspend fun readNewTags(files: List<ScannedFile>, onBatch: suspend () -> Unit): Boolean {
        val wanted = files.filter { it.fromFolder }.associateBy { it.tagsKey }
        val read = tagsDao.all()
        read.filter { it.key !in wanted }.takeIf { it.isNotEmpty() }?.let { tagsDao.delete(it) }
        val done = read.mapTo(HashSet()) { it.key }
        val lengthsKnown = dao.all().mapTo(HashSet()) { it.key }
        var found = false
        var unshown = 0
        for ((key, file) in wanted) {
            if (key in done) continue
            if (unshown >= BATCH) {
                onBatch()
                unshown = 0
                found = false
            }
            val media3 = readWithMedia3(file)
            if (file.durationMs <= 0 && file.key !in lengthsKnown && media3 != null) {
                if (keepLength(file, media3)) found = true
            }
            val tags = media3?.tags ?: readEndTags(context.contentResolver, file.uri)
            tagsDao.upsert(
                FileTagsEntity(key.first, key.second, key.third, tags?.title, tags?.artist, tags?.album, tags?.year, tags?.track, tags?.genre),
            )
            if (tags != null) found = true
            if (found) unshown++
        }
        return found
    }

    /** What Media3 read of a file: its length in ms (0 if it couldn't tell) and its tags. */
    private class Media3Read(val durationMs: Long, val tags: FileTags?)

    /** The file's length and tags, read by Media3 in one go; null if it can't read the file. */
    @OptIn(UnstableApi::class)
    private suspend fun readWithMedia3(file: ScannedFile): Media3Read? = try {
        withTimeoutOrNull(READ_TIMEOUT_MS) {
            retriever(context, file.uri).use { retriever ->
                val groups = retriever.retrieveTrackGroups().await()
                val us = retriever.retrieveDurationUs().await()
                val entries = (0 until groups.length).flatMap { g ->
                    val group = groups[g]
                    (0 until group.length).flatMap { f ->
                        val metadata = group.getFormat(f).metadata
                        if (metadata == null) emptyList() else (0 until metadata.length()).map { metadata[it] }
                    }
                }
                Media3Read(lengthMs(us), tagsOf(entries))
            }
        }
    } catch (e: IOException) {
        // Media3 reports an unreadable or malformed file as an IOException.
        Log.w(TAG, "Couldn't read ${file.path}", e)
        null
    }

    private val ScannedFile.key get() = path.substringAfterLast('/') to sizeBytes
    private val FileDetailsEntity.key get() = fileName to sizeBytes

    private val ScannedFile.fromFolder get() = documentUri != null

    /** A folder file's last change is its "added" time (see Folders.musicFiles). */
    private val ScannedFile.tagsKey get() = Triple(path.substringAfterLast('/'), sizeBytes, dateAddedSec)
    private val FileTagsEntity.key get() = Triple(fileName, sizeBytes, modifiedSec)

    private companion object {
        const val TAG = "FileDetails"
        /** How many newly read files the library waits for before showing them (see [readNew]). */
        const val BATCH = 100
        /** How many bitrates [readNewBitrates] writes at once: one write each would be slow. */
        const val WRITE_BATCH = 500

        /** MPEG audio files, by extension. */
        val MPEG_AUDIO_TYPES = setOf("mp3", "mp2", "mp1", "mpga")

        /** The other kinds read through for their length (see [scannedLengthMs]), by extension. */
        val SCANNERS: Map<String, (ByteArray) -> IndexScanner> = mapOf(
            "aac" to { _ -> FrameScanner(AdtsFrames) },
            "ac3" to { _ -> FrameScanner(Ac3Frames) },
            "eac3" to { _ -> FrameScanner(Ac3Frames) },
            "ec3" to { _ -> FrameScanner(Ac3Frames) },
            "amr" to { head -> FrameScanner(AmrFrames.of(head)) },
            "awb" to { head -> FrameScanner(AmrFrames.of(head)) },
            "mka" to { _ -> MatroskaScanner() },
            "webm" to { _ -> MatroskaScanner() },
            "weba" to { _ -> MatroskaScanner() },
        )
    }
}

/**
 * A length Media3 read, in µs, in ms; 0 if unknown. Rounded, not cut: Media3
 * gives a 3 s MP3 a few µs short: cut, that is 2,999 ms, shown as 0:02.
 */
@OptIn(UnstableApi::class)
private fun lengthMs(us: Long?): Long = if (us == null || us == C.TIME_UNSET || us <= 0) 0 else (us + 500) / 1000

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

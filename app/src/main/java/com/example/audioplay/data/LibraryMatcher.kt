package com.example.audioplay.data

import com.example.audioplay.data.db.SongEntity

/** One audio file as a MediaStore scan reports it. */
data class ScannedFile(
    /** null for a file found in a picked folder ([documentUri] then). */
    val mediaStoreId: Long?,
    /** "<volume>/<relative path><file name>"; unique per file on the device. */
    val path: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumId: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val folder: String?,
    val year: Int?,
    val track: Int?,
    /** Bits per second; null if unknown (MediaStore has it from Android 11). */
    val bitrate: Int?,
    /** The file's address through the picked folder it was found in; null for one MediaStore lists. */
    val documentUri: String? = null,
    /** When the file last changed, in seconds since 1970; 0 if unknown. Not stored: it tells when to read the file's tags again. */
    val modifiedSec: Long = 0,
    /** For one track of an album kept as one file (see CueTracks): its number in the cue sheet. */
    val cueTrack: Int? = null,
    /** Where the track starts in the file; 0 for a whole file. */
    val startMs: Long = 0,
    /** Where the track ends in the file; null = at the file's end. */
    val endMs: Long? = null,
    /** The address of the .cue file listing the track; null when the audio file holds its own cue sheet. */
    val cueUri: String? = null,
    /** For one track of an album kept as one file: the whole file's length; null for a whole file, or if unknown. */
    val fileDurationMs: Long? = null,
    /** The genre tag (see genreName); null if untagged. */
    val genre: String? = null,
) {
    /** Where the file is read from (see songUri). */
    val uri get() = songUri(mediaStoreId, documentUri)
}

/**
 * Matches a fresh MediaStore scan to the songs we already know, so each file
 * keeps its stable key, and with it its playlists, favourite and play counts.
 *
 * A file is matched by the first rule that finds a known song, each rule run
 * over ALL files before the next, so a weak rule can never take a song that a
 * stronger rule would give to another file:
 *
 *  1. same MediaStore id AND same path: nothing changed (the common case)
 *  2. same path: the media database was rebuilt and ids changed
 *  3. same fingerprint (size + duration + title/artist/album): the file was
 *     moved or renamed. Only songs whose old path is gone are left by then,
 *     which is exactly the set a moved file can belong to.
 *  4. otherwise: a new song with a new key
 *
 * Known songs no file matched are marked removed (never deleted).
 *
 * Pure: no database or Android, so it is unit-tested directly.
 */
object LibraryMatcher {

    /** @return only the rows that differ from [existing]: new, updated, or newly removed. */
    fun match(
        existing: List<SongEntity>,
        scanned: List<ScannedFile>,
        nowMs: Long,
        newKey: () -> String,
    ): List<SongEntity> {
        // Known songs not yet claimed by a file, by key (insertion-ordered).
        val unclaimed = LinkedHashMap<String, SongEntity>(existing.size * 2)
        existing.forEach { unclaimed[it.key] = it }

        // A track of an album kept as one file (see CueTracks) shares the
        // file's path with the album's other tracks: its number tells them apart.
        val byIdAndPath = existing.groupBy { Triple(it.mediaStoreId, it.path, it.cueTrack) }
        val byPath = existing.groupBy { it.path to it.cueTrack }
        val byFingerprint = existing.groupBy { fingerprint(it.sizeBytes, it.durationMs, it.title, it.artist, it.album, it.cueTrack) }

        val matched = arrayOfNulls<SongEntity>(scanned.size)

        fun claim(rule: (ScannedFile) -> List<SongEntity>?) {
            scanned.forEachIndexed { i, file ->
                if (matched[i] != null) return@forEachIndexed
                val song = rule(file)?.firstOrNull { it.key in unclaimed } ?: return@forEachIndexed
                unclaimed.remove(song.key)
                matched[i] = song
            }
        }
        claim { byIdAndPath[Triple(it.mediaStoreId, it.path, it.cueTrack)] }
        claim { byPath[it.path to it.cueTrack] }
        claim { byFingerprint[fingerprint(it.sizeBytes, it.durationMs, it.title, it.artist, it.album, it.cueTrack)] }

        val changes = mutableListOf<SongEntity>()
        scanned.forEachIndexed { i, file ->
            val known = matched[i]
            val row = file.toEntity(key = known?.key ?: newKey())
            if (row != known) changes += row // new, or something about it changed
        }
        unclaimed.values.forEach { song ->
            if (song.removedAtMs == null) changes += song.copy(removedAtMs = nowMs)
        }
        return changes
    }

    /**
     * Whether [changes] (from [match] of [scanned]) mark some song removed
     * because its file is gone: a present song no file matched, whose path
     * the scan doesn't have. A song whose file is still there was replaced,
     * not lost: the whole file of an album now split into its tracks by a
     * cue sheet (see CueTracks), or those tracks once the file is whole again.
     */
    fun removesSongs(changes: List<SongEntity>, scanned: List<ScannedFile>): Boolean {
        val removed = changes.filter { it.removedAtMs != null }
        if (removed.isEmpty()) return false
        val paths = scanned.mapTo(HashSet(scanned.size * 2)) { it.path }
        return removed.any { it.path !in paths }
    }

    /**
     * Two scans a moment apart, read as one: everything in [second], plus the
     * files only [first] saw. While Android re-reads a file that was just
     * changed (a tag editor saving it, a sync app updating it), MediaStore
     * leaves it out for a split second; a song is gone only if both scans
     * miss it.
     */
    fun confirmed(first: List<ScannedFile>, second: List<ScannedFile>): List<ScannedFile> {
        val seen = second.mapTo(HashSet(second.size * 2)) { it.path }
        return second + first.filter { it.path !in seen }
    }

    internal fun fingerprint(size: Long, durationMs: Long, title: String, artist: String?, album: String?, cueTrack: Int? = null): String =
        listOf(size, durationMs, title.norm(), artist?.norm(), album?.norm(), cueTrack).joinToString("\u0000")

    private fun String.norm() = trim().lowercase()

    private fun ScannedFile.toEntity(key: String) = SongEntity(
        key = key,
        mediaStoreId = mediaStoreId,
        path = path,
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        durationMs = durationMs,
        sizeBytes = sizeBytes,
        dateAddedSec = dateAddedSec,
        folder = folder,
        year = year,
        track = track,
        bitrate = bitrate,
        removedAtMs = null,
        documentUri = documentUri,
        cueTrack = cueTrack,
        startMs = startMs,
        endMs = endMs,
        cueUri = cueUri,
        fileDurationMs = fileDurationMs,
        genre = genre,
    )
}

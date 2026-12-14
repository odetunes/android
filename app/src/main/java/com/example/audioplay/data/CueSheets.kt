package com.example.audioplay.data

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.FileCueEntity
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Finds the library's cue sheets (see CueSheet) and splits the albums they
 * describe into their tracks (see CueTracks):
 * - .cue files in the picked folders (see Folders), read on each scan; a
 *   file is read again only when it changed;
 * - cue sheets inside FLAC, Monkey's Audio and WavPack files, each file
 *   read once, in the background, and kept (see [FileCueEntity]).
 */
class CueSheets(context: Context, db: AppDatabase) {

    private val resolver = context.applicationContext.contentResolver
    private val dao = db.fileCues()

    /** .cue files read, by path: their size and last change when read, and the sheet (null: none in it). */
    private val read = ConcurrentHashMap<String, Pair<Pair<Long, Long>, CueSheet?>>() // scans can overlap

    /** [files] with each album kept as one file split into its tracks. */
    suspend fun split(files: List<ScannedFile>, cueFiles: List<FolderFiles.Cue>): List<ScannedFile> =
        withContext(Dispatchers.IO) {
            val found = cueFiles.mapNotNull { cue -> sheet(cue)?.let { FoundCue(it, cue.path, cue.documentUri, embedded = false) } }
            val embedded = if (files.any { it.mayHoldCue }) dao.all().associateBy { it.key } else emptyMap()
            val inside = files.mapNotNull { file ->
                if (!file.mayHoldCue) return@mapNotNull null
                val text = embedded[file.cueKey]?.sheet ?: return@mapNotNull null
                CueSheet.parse(text)?.let { FoundCue(it, file.path, cueUri = null, embedded = true) }
            }
            CueTracks.expand(files, found + inside)
        }

    /**
     * Reads the cue sheets inside the files in [files] (as scanned) that
     * haven't been read, and forgets those of files no longer there.
     *
     * @return whether one was found, so [split] now gives more.
     */
    suspend fun readNew(files: List<ScannedFile>): Boolean = withContext(Dispatchers.IO) {
        val wanted = files.filter { it.mayHoldCue }.associateBy { it.cueKey }
        val known = dao.all()
        known.filter { it.key !in wanted }.takeIf { it.isNotEmpty() }?.let { dao.delete(it) }
        val done = known.mapTo(HashSet()) { it.key }
        var found = false
        for ((key, file) in wanted) {
            if (key in done) continue
            val sheet = readEmbeddedCueSheet(resolver, file.uri, key.first)?.takeIf { CueSheet.parse(it) != null }
            dao.upsert(FileCueEntity(key.first, key.second, key.third, sheet))
            if (sheet != null) found = true
        }
        found
    }

    /** The .cue file's sheet, read again only if the file changed; null if it has none or can't be read. */
    private fun sheet(cue: FolderFiles.Cue): CueSheet? {
        val version = cue.sizeBytes to cue.modifiedSec
        read[cue.path]?.let { (readVersion, sheet) -> if (readVersion == version) return sheet }
        val sheet = try {
            resolver.openInputStream(cue.documentUri.toUri())?.use { TextFiles.read(it, MAX_CUE_SHEET.toInt()) }
                ?.let(CueSheet::parse)
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't read ${cue.path}", e)
            null
        } catch (_: SecurityException) {
            null // the folder's access was revoked
        } catch (_: IllegalArgumentException) {
            null // Android's storage provider reports a missing file this way
        }
        read[cue.path] = version to sheet
        return sheet
    }

    private val ScannedFile.mayHoldCue get() = path.substringAfterLast('.', "").lowercase() in EMBEDDED_CUE_TYPES

    /** A file tagged anew is read again, even when its size stays the same. */
    private val ScannedFile.cueKey get() = Triple(path.substringAfterLast('/'), sizeBytes, modifiedSec)
    private val FileCueEntity.key get() = Triple(fileName, sizeBytes, modifiedSec)

    private companion object {
        const val TAG = "CueSheets"
    }
}

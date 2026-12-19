package com.example.audioplay.data

import java.util.Locale

/**
 * A cue sheet found for the library: in a .cue file at [path] ([cueUri] its
 * address), or held by the audio file at [path] itself ([embedded]).
 */
data class FoundCue(val sheet: CueSheet, val path: String, val cueUri: String?, val embedded: Boolean)

/**
 * Turns albums kept as one file into their tracks, as their cue sheets list
 * them: each track becomes a song of its own, a part of the file (from its
 * start to the next track's), and the whole file is no longer listed.
 *
 * Pure: no database or Android, so it is unit-tested directly.
 */
object CueTracks {

    /**
     * [files] (as scanned), with each file a cue sheet in [cues] describes
     * replaced by its tracks. A .cue file names its audio file (FILE line);
     * when no file has that name (the album was converted from WAV to FLAC
     * after the cue sheet was made), a file in the same folder with the same
     * name and another type is taken. A .cue file wins over the cue sheet
     * inside the audio file; between two .cue files, the first found.
     *
     * Only a file with two or more tracks is split: a cue sheet listing one
     * track for each of several files adds nothing to the files' own tags.
     * A file whose tracks don't fit it (a start after its end, two tracks
     * starting together) is kept whole.
     */
    fun expand(files: List<ScannedFile>, cues: List<FoundCue>): List<ScannedFile> {
        if (cues.isEmpty()) return files
        val byPath = HashMap<String, ScannedFile>(files.size * 2)
        files.forEach { byPath.putIfAbsent(it.path.lowercase(), it) }
        val byNameWithoutType = files.groupBy { it.path.substringBeforeLast('.').lowercase() }

        // The tracks of each split file, by its path.
        val split = HashMap<String, Pair<FoundCue, CueSheet.File>>()
        for (cue in cues.sortedBy { it.embedded }) {
            if (cue.embedded) {
                val file = byPath[cue.path.lowercase()] ?: continue
                val listed = cue.sheet.files.firstOrNull { it.tracks.size >= 2 } ?: continue
                split.putIfAbsent(file.path, cue to listed)
                continue
            }
            val folder = cue.path.substringBeforeLast('/', "") + "/"
            for (listed in cue.sheet.files) {
                if (listed.tracks.size < 2) continue
                // Some cue sheets name the file with a folder ("CD1\Album.flac"): the name is what counts.
                val name = listed.name.replace('\\', '/').substringAfterLast('/')
                val file = byPath[(folder + name).lowercase()]
                    ?: byNameWithoutType[(folder + name.substringBeforeLast('.')).lowercase()]?.singleOrNull()
                    ?: continue
                split.putIfAbsent(file.path, cue to listed)
            }
        }
        if (split.isEmpty()) return files

        return files.flatMap { file ->
            val (cue, listed) = split[file.path] ?: return@flatMap listOf(file)
            tracks(file, cue, listed.tracks) ?: listOf(file)
        }
    }

    /** [file]'s [tracks] as songs, or null if they don't fit it. */
    private fun tracks(file: ScannedFile, cue: FoundCue, tracks: List<CueSheet.Track>): List<ScannedFile>? {
        val sorted = tracks.sortedBy { it.startMs }
        val fileMs = file.durationMs.takeIf { it > 0 }
        for (i in sorted.indices) {
            if (i > 0 && sorted[i].startMs <= sorted[i - 1].startMs) return null
            if (fileMs != null && sorted[i].startMs >= fileMs) return null
        }
        if (sorted.distinctBy { it.number }.size != sorted.size) return null
        val sheet = cue.sheet
        // The file's disc number, when its tags have one and the cue sheet doesn't.
        val disc = sheet.disc ?: file.track?.div(1000)?.takeIf { it > 0 } ?: 0
        return sorted.mapIndexed { i, track ->
            val endMs = sorted.getOrNull(i + 1)?.startMs
            // The last track's length is known once the file's is (see FileDetails).
            val durationMs = (endMs ?: fileMs)?.minus(track.startMs) ?: 0
            file.copy(
                title = track.title ?: String.format(Locale.ROOT, "Track %02d", track.number),
                artist = track.performer ?: sheet.performer ?: file.artist,
                album = sheet.title ?: file.album,
                year = sheet.year ?: file.year,
                track = disc * 1000 + track.number,
                durationMs = durationMs,
                cueTrack = track.number,
                startMs = track.startMs,
                endMs = endMs,
                cueUri = cue.cueUri,
                fileDurationMs = fileMs,
            )
        }
    }
}

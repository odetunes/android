package com.example.audioplay.data

/**
 * A cue sheet: the track list of an album kept as one big audio file (a whole
 * CD ripped to one FLAC or APE file). It's a small text file beside the audio
 * (album.cue), or the same text inside the audio file's own tags; it says
 * where in the file each track starts, and the tracks' titles and artists.
 *
 * ```
 * PERFORMER "Artist"
 * TITLE "Album"
 * FILE "Album.flac" WAVE
 *   TRACK 01 AUDIO
 *     TITLE "First"
 *     INDEX 01 00:00:00
 *   TRACK 02 AUDIO
 *     TITLE "Second"
 *     INDEX 00 04:10:50
 *     INDEX 01 04:12:00
 * ```
 *
 * Times are minutes:seconds:frames, 75 frames a second (a CD's sectors).
 */
data class CueSheet(
    val title: String?,
    val performer: String?,
    val year: Int?,
    val disc: Int?,
    val files: List<File>,
) {
    /** One FILE line and the tracks in it. */
    data class File(val name: String, val tracks: List<Track>)

    /** One audio track: [startMs] is where it starts in its file. */
    data class Track(val number: Int, val title: String?, val performer: String?, val startMs: Long)

    companion object {
        /**
         * The cue sheet in [text], or null if it lists no audio tracks. Lines
         * it doesn't know (CATALOG, ISRC, FLAGS, most REM lines) are skipped,
         * as are data tracks (a CD's computer part).
         */
        fun parse(text: String): CueSheet? {
            var title: String? = null
            var performer: String? = null
            var year: Int? = null
            var disc: Int? = null
            val files = mutableListOf<File>()

            var fileName: String? = null
            var tracks = mutableListOf<Track>()
            // The track being read: its fields fill in as its lines come.
            var number: Int? = null
            var audio = false
            var trackTitle: String? = null
            var trackPerformer: String? = null
            var index0: Long? = null
            var index1: Long? = null

            fun endTrack() {
                val n = number
                // INDEX 01 is where the track starts; a track with only INDEX 00 starts there.
                val start = index1 ?: index0
                if (n != null && audio && start != null) tracks += Track(n, trackTitle, trackPerformer, start)
                number = null
                audio = false
                trackTitle = null
                trackPerformer = null
                index0 = null
                index1 = null
            }

            fun endFile(keepTrack: Boolean = false) {
                if (!keepTrack) endTrack()
                val name = fileName
                if (name != null && tracks.isNotEmpty()) files += File(name, tracks)
                fileName = null
                tracks = mutableListOf()
            }

            // A cue sheet kept in an audio file's tags may keep its byte-order mark.
            for (raw in text.removePrefix("\uFEFF").lineSequence()) {
                val (command, rest) = split(raw)
                val inTrack = number != null
                when (command.uppercase()) {
                    "FILE" -> {
                        // A track not started yet (no INDEX 01) starts in the
                        // new file: EAC's "files with gaps" sheets end a file
                        // with the next track's pregap (INDEX 00).
                        val carried = inTrack && index1 == null
                        endFile(keepTrack = carried)
                        if (carried) index0 = null
                        fileName = fileName(rest)
                    }
                    "TRACK" -> {
                        endTrack()
                        val parts = rest.split(WHITESPACE)
                        number = parts.firstOrNull()?.toIntOrNull()
                        audio = parts.getOrNull(1).equals("AUDIO", ignoreCase = true)
                    }
                    "INDEX" -> {
                        val parts = rest.split(WHITESPACE)
                        val time = parts.getOrNull(1)?.let(::timeMs)
                        when (parts.firstOrNull()?.toIntOrNull()) {
                            0 -> index0 = time
                            1 -> index1 = time
                        }
                    }
                    "TITLE" -> if (inTrack) trackTitle = value(rest) else title = value(rest)
                    "PERFORMER" -> if (inTrack) trackPerformer = value(rest) else performer = value(rest)
                    "REM" -> if (!inTrack) {
                        val (key, remRest) = split(rest)
                        val remValue = value(remRest)
                        when (key.uppercase()) {
                            "DATE" -> year = remValue?.take(4)?.toIntOrNull()?.takeIf { it in 1..9999 }
                            "DISCNUMBER" -> disc = remValue?.takeWhile { it.isDigit() }?.toIntOrNull()?.takeIf { it in 1..999 }
                        }
                    }
                }
            }
            endFile()
            return if (files.isEmpty()) null else CueSheet(title, performer, year, disc, files)
        }

        /** A line's first word and the rest, split at any spaces or tabs. */
        private fun split(line: String): Pair<String, String> {
            val parts = line.trim().split(WHITESPACE, limit = 2)
            return parts[0] to parts.getOrElse(1) { "" }.trim()
        }

        /** A quoted value (to the end of the line if its closing quote is missing), or a bare one; null if empty. */
        private fun value(text: String): String? {
            val t = text.trim()
            val unquoted = when {
                !t.startsWith('"') -> t
                t.lastIndexOf('"') > 0 -> t.substring(1, t.lastIndexOf('"'))
                else -> t.substring(1)
            }
            return unquoted.trim().ifEmpty { null }
        }

        /** FILE's name: quoted, or bare up to its type (WAVE, MP3…) at the end. */
        private fun fileName(rest: String): String? {
            if (rest.startsWith('"')) return value(rest)
            val typeAt = rest.indexOfLast { it.isWhitespace() }
            val bare = (if (typeAt < 0) rest else rest.substring(0, typeAt)).trim()
            return bare.ifEmpty { null }
        }

        /** "mm:ss:ff" in ms; minutes can pass 99. */
        internal fun timeMs(text: String): Long? {
            val parts = text.split(':')
            if (parts.size != 3) return null
            val (m, s, f) = parts.map { it.toLongOrNull() ?: return null }
            if (m < 0 || s !in 0..59 || f !in 0..74) return null
            // Frames to ms, rounded: the same CD sector always gives the same
            // ms, so one track's end and the next one's start always meet.
            return (m * 60 + s) * 1000 + (f * 1000 + 37) / 75
        }

        private val WHITESPACE = Regex("\\s+")
    }
}

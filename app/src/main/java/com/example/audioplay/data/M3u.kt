package com.example.audioplay.data

import java.io.ByteArrayOutputStream

/**
 * M3U playlists (.m3u / .m3u8), the plain-text format every player reads:
 * one file path per line, with optional "#EXTINF:<seconds>,<artist> - <title>"
 * lines before them. Pure text and path work, so it's tested without Android.
 */
object M3u {

    /** The largest file an import reads: far beyond a 100,000-song playlist. */
    const val MAX_FILE_BYTES = 32 shl 20

    /**
     * One song as written: its absolute path, length and label. A track of
     * an album kept as one file (see CueTracks) is written as that file:
     * other players have no way to name a part of a file.
     */
    data class Entry(val path: String, val durationSec: Long, val artist: String?, val title: String)

    /** One song line as read: its path, and its #EXTINF label ("artist - title") when it has one. */
    data class Line(val path: String, val label: String? = null)

    /**
     * A song on the device, to match against: its key and full path (see
     * StoragePaths.absolute), and what tells apart the tracks of an album
     * kept as one file, which share the path: [cueTrack], [title], [artist].
     */
    data class Known(val key: String, val path: String, val cueTrack: Int? = null, val title: String? = null, val artist: String? = null)

    /** A song to find: its path, and when known its track in its file, or its label. */
    data class Wanted(val path: String, val cueTrack: Int? = null, val label: String? = null)

    /** The playlist as an extended M3U (UTF-8, so .m3u8). */
    fun write(entries: List<Entry>): String = buildString {
        append("#EXTM3U\n")
        for (entry in entries) {
            val label = listOfNotNull(entry.artist?.takeIf { it.isNotBlank() }, entry.title).joinToString(" - ")
            append("#EXTINF:${entry.durationSec},$label\n")
            append(entry.path).append('\n')
        }
    }

    /**
     * The song lines of an M3U, as paths: comments and blank lines skipped,
     * file:// addresses and Windows backslashes turned into plain paths,
     * each with the label of the #EXTINF line before it. A line it can't
     * make sense of is kept as written (and simply matches no song), never
     * failing the rest.
     */
    fun read(text: String): List<Line> {
        val lines = mutableListOf<Line>()
        var label: String? = null
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith(EXTINF, ignoreCase = true) ->
                    label = line.substringAfter(',', "").trim().ifEmpty { null }
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    lines += Line(plainPath(line), label)
                    label = null
                }
            }
        }
        return lines
    }

    private fun plainPath(line: String): String {
        val path = if (line.startsWith("file://")) percentDecoded(line.removePrefix("file://")) else line
        return path.replace('\\', '/')
    }

    /**
     * A file:// address's path with its %XX escapes decoded (as UTF-8, as
     * addresses are written). A % that doesn't start an escape is left as
     * it is ("100%.mp3"), and unlike web-form decoding a "+" stays a plus.
     */
    private fun percentDecoded(text: String): String {
        if ('%' !in text) return text
        val bytes = ByteArrayOutputStream(text.length)
        var literalFrom = 0
        var i = 0
        while (i < text.length) {
            val high = text.getOrNull(i + 1)?.digitToIntOrNull(16)
            val low = text.getOrNull(i + 2)?.digitToIntOrNull(16)
            if (text[i] == '%' && high != null && low != null) {
                bytes.write(text.substring(literalFrom, i).toByteArray())
                bytes.write(high * 16 + low)
                i += 3
                literalFrom = i
            } else {
                i++
            }
        }
        bytes.write(text.substring(literalFrom).toByteArray())
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }

    /**
     * The library songs [lines] point at, in order, by key. Each line is
     * matched by full path first; failing that (a playlist from another
     * phone, or with paths relative to its own folder) by file name, and
     * among songs with the same name the one whose folders match the line's
     * the furthest up. Lines matching nothing are skipped.
     *
     * @param library every song on the device: (key, full path; see StoragePaths.absolute).
     */
    fun match(lines: List<Line>, library: List<Known>): List<String> {
        val find = matcher(library)
        return lines.mapNotNull { find(Wanted(it.path, label = it.label)) }
    }

    /**
     * [match] for one song at a time: the key of the song [Wanted] stands
     * for, or null. Where one file holds several songs (the tracks of an
     * album kept as one file), the one with the same track number, else the
     * same title, else the first.
     */
    fun matcher(library: List<Known>): (Wanted) -> String? {
        val byPath = library.groupBy { it.path.lowercase() }
        val byName = library.groupBy { it.path.substringAfterLast('/').lowercase() }
        return { wanted ->
            val songs = byPath[wanted.path.lowercase()] ?: run {
                val candidates = byName[wanted.path.substringAfterLast('/').lowercase()].orEmpty()
                val closest = candidates.maxOfOrNull { sharedTail(wanted.path, it.path) }
                // The closest file's songs: one, or its tracks.
                val path = candidates.firstOrNull { sharedTail(wanted.path, it.path) == closest }?.path
                candidates.filter { it.path == path }
            }
            pick(songs, wanted)
        }
    }

    private fun pick(songs: List<Known>, wanted: Wanted): String? {
        if (songs.size <= 1) return songs.firstOrNull()?.key
        val label = wanted.label
        return (
            songs.firstOrNull { wanted.cueTrack != null && it.cueTrack == wanted.cueTrack }
                ?: songs.firstOrNull { song ->
                    val title = song.title ?: return@firstOrNull false
                    label != null && (label.equals(title, ignoreCase = true) || label.equals("${song.artist} - $title", ignoreCase = true))
                }
                ?: songs.first()
            ).key
    }

    private const val EXTINF = "#EXTINF:"

    /** How many path parts, from the file name up, two paths share. */
    private fun sharedTail(a: String, b: String): Int {
        val x = a.lowercase().split('/').reversed()
        val y = b.lowercase().split('/').reversed()
        return x.zip(y).takeWhile { (p, q) -> p == q }.size
    }
}

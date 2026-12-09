package com.example.audioplay.data

import java.net.URLDecoder

/**
 * M3U playlists (.m3u / .m3u8), the plain-text format every player reads:
 * one file path per line, with optional "#EXTINF:<seconds>,<artist> - <title>"
 * lines before them. Pure text and path work, so it's tested without Android.
 */
object M3u {

    /** The largest file an import reads: far beyond a 100,000-song playlist. */
    const val MAX_FILE_BYTES = 32 shl 20

    /** One song as written: its absolute path, length and label. */
    data class Entry(val path: String, val durationSec: Long, val artist: String?, val title: String)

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
     * file:// addresses and Windows backslashes turned into plain paths.
     */
    fun read(text: String): List<String> =
        text.removePrefix("\uFEFF").lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map(::plainPath)
            .toList()

    private fun plainPath(line: String): String {
        val path = if (line.startsWith("file://")) {
            URLDecoder.decode(line.removePrefix("file://").replace("+", "%2B"), "UTF-8")
        } else {
            line
        }
        return path.replace('\\', '/')
    }

    /**
     * A stored song path ([SongEntity.path]) as a full path other players
     * understand: "external_primary/Music/a.mp3" → "/storage/emulated/0/Music/a.mp3",
     * an SD card's "1234-5678/Music/a.mp3" → "/storage/1234-5678/Music/a.mp3".
     * Paths stored before Android 10 are full paths already.
     */
    fun absolutePath(stored: String): String = when {
        stored.startsWith("/") -> stored
        stored.startsWith("external_primary/") -> "/storage/emulated/0/" + stored.removePrefix("external_primary/")
        else -> "/storage/$stored"
    }

    /**
     * The library songs [lines] point at, in order, by key. Each line is
     * matched by full path first; failing that (a playlist from another
     * phone, or with paths relative to its own folder) by file name, and
     * among songs with the same name the one whose folders match the line's
     * the furthest up. Lines matching nothing are skipped.
     *
     * @param library every song on the device: (key, stored path).
     */
    fun match(lines: List<String>, library: List<Pair<String, String>>): List<String> =
        lines.mapNotNull(matcher(library))

    /** [match] for one line at a time: the song key a line stands for, or null. */
    fun matcher(library: List<Pair<String, String>>): (String) -> String? {
        val byPath = library.associate { (key, path) -> absolutePath(path).lowercase() to key }
        val byName = library.groupBy { (_, path) -> path.substringAfterLast('/').lowercase() }
        return { line ->
            byPath[line.lowercase()] ?: run {
                val candidates = byName[line.substringAfterLast('/').lowercase()].orEmpty()
                candidates.maxByOrNull { (_, path) -> sharedTail(line, path) }?.first
            }
        }
    }

    /** How many path parts, from the file name up, two paths share. */
    private fun sharedTail(a: String, b: String): Int {
        val x = a.lowercase().split('/').reversed()
        val y = b.lowercase().split('/').reversed()
        return x.zip(y).takeWhile { (p, q) -> p == q }.size
    }
}

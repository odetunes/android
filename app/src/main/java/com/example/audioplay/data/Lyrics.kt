package com.example.audioplay.data

/**
 * A song's words: [Synced] when each line has a time (an LRC file, or LRC
 * text inside the song's tags), [Plain] text otherwise.
 */
sealed interface Lyrics {

    /** Lines in time order. A line with no words is a gap (music only). */
    data class Synced(val lines: List<Line>) : Lyrics {
        /** The line sung at [positionMs]: the last one started; -1 before the first. */
        fun lineAt(positionMs: Long): Int {
            var low = 0
            var high = lines.lastIndex
            var found = -1
            while (low <= high) {
                val mid = (low + high) ushr 1
                if (lines[mid].timeMs <= positionMs) {
                    found = mid
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            return found
        }

        /**
         * The lines from [startMs] to [endMs] (null = to the end), timed from
         * [startMs]: one track's, of lyrics timed for a whole album's file.
         * null if no words are sung then.
         */
        fun part(startMs: Long, endMs: Long?): Synced? {
            val lines = lines
                .filter { it.timeMs >= startMs && (endMs == null || it.timeMs < endMs) }
                .map { it.copy(timeMs = it.timeMs - startMs) }
            return if (lines.any { it.text.isNotBlank() }) Synced(lines) else null
        }
    }

    data class Plain(val text: String) : Lyrics

    data class Line(val timeMs: Long, val text: String)

    companion object {

        /** The largest .lrc file read: a song's words are a few KB. */
        const val MAX_FILE_BYTES = 1 shl 20

        /**
         * Lyrics from text as found in a tag or a .lrc file. Lines starting
         * with times (`[01:32.40]`, several for a repeated line) make it
         * synced; `[offset:+200]` moves them all earlier by that many ms (the
         * LRC rule). Other tags (`[ar:…]`, `[ti:…]`) are dropped. null when
         * there are no words.
         */
        fun parse(text: String): Lyrics? {
            var offsetMs = 0L
            val timed = mutableListOf<Line>()
            val plain = mutableListOf<String>()
            text.lineSequence().forEach { raw ->
                var rest = raw.trim()
                val times = mutableListOf<Long>()
                var tagOnly = false
                while (rest.startsWith("[")) {
                    val end = rest.indexOf(']')
                    if (end < 0) break
                    val tag = rest.substring(1, end)
                    val time = parseTime(tag)
                    if (time != null) {
                        times += time
                    } else {
                        // "[ar:Someone]" is metadata: the whole line goes.
                        // "[Chorus]" and "[Chorus: Someone]" are words, and stay.
                        val meta = META.matchEntire(tag)
                        if (times.isEmpty() && meta != null) {
                            tagOnly = true
                            if (meta.groupValues[1].equals("offset", ignoreCase = true)) {
                                meta.groupValues[2].trim().removePrefix("+").toLongOrNull()?.let { offsetMs = it }
                            }
                        }
                        break
                    }
                    rest = rest.substring(end + 1).trimStart()
                }
                when {
                    times.isNotEmpty() -> {
                        // Enhanced LRC times each word (<00:12.50>): the line's words are the rest.
                        val words = WORD_TIME.replace(rest, "").trim()
                        times.forEach { timed += Line(it, words) }
                    }
                    !tagOnly -> plain += raw.trimEnd()
                }
            }
            if (timed.any { it.text.isNotEmpty() }) {
                return Synced(
                    timed
                        .map { it.copy(timeMs = (it.timeMs - offsetMs).coerceAtLeast(0)) }
                        .sortedBy { it.timeMs }, // stable: same time keeps file order
                )
            }
            val words = plain.joinToString("\n").trim()
            return if (words.isEmpty()) null else Plain(words)
        }

        /** "mm:ss", "mm:ss.x", "mm:ss.xx" or "mm:ss.xxx" (also ':' before the fraction), in ms. */
        private fun parseTime(tag: String): Long? {
            val match = TIME.matchEntire(tag) ?: return null
            val (min, sec, fraction) = match.destructured
            val fractionMs = if (fraction.isEmpty()) 0 else fraction.padEnd(3, '0').take(3).toLong()
            return min.toLong() * 60_000 + sec.toLong() * 1_000 + fractionMs
        }

        private val TIME = Regex("""(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?""")
        /** LRC's ID tags ([ar:…], [offset:…]); any other "[x: y]" is a label in the words. */
        private val META = Regex("""(ar|al|ti|au|by|offset|length|re|ve|tool|la|lang|id|#):(.*)""", RegexOption.IGNORE_CASE)
        private val WORD_TIME = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

        /**
         * The text of an ID3 USLT frame (unsynced lyrics): an encoding byte,
         * a 3-letter language, a description ending in a null, then the text.
         */
        fun usltText(data: ByteArray): String? {
            if (data.size < 4) return null
            val charset = id3Charset(data[0].toInt()) ?: return null
            val wide = charset != Charsets.ISO_8859_1 && charset != Charsets.UTF_8
            // The description ends at a null: two zero bytes, on an even step, in UTF-16.
            var i = 4
            val step = if (wide) 2 else 1
            while (i + step <= data.size && !(data[i].toInt() == 0 && (!wide || data[i + 1].toInt() == 0))) i += step
            val start = i + step
            if (start > data.size) return null
            return String(data, start, data.size - start, charset).trimEnd('\u0000').ifBlank { null }
        }

        private fun id3Charset(encoding: Int) = when (encoding) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16 // with a byte-order mark
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> null
        }
    }
}

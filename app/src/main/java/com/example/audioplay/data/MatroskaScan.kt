package com.example.audioplay.data

import androidx.media3.common.C

/**
 * Reads a Matroska (.mka, .webm) file's clusters, its blocks of audio, each
 * starting with its time: where each starts is a point to seek to. Media3's
 * reader seeks only through the file's own index (its Cues), which some
 * files don't have (written as they were recorded, or by some taggers); for
 * those, this is one. A file whose index Media3 finds (listed in the file's
 * SeekHead, or before the first cluster) gives none here: Media3's is used.
 *
 * Only element headers are read, and a block's first few bytes; the rest
 * is stepped over. A cluster written without its size (a live recording's)
 * ends where the next top-level element starts.
 *
 * The length is the file's own (its Info's Duration), which Media3 gives. A
 * file written as it was recorded has none, and Media3 knows it only once
 * it has read the whole file: here it's where the last block ends (its time,
 * plus its duration, as the file gives it: the block's own, or its track's
 * default one). Such a file is read through even when Media3 has its index,
 * and this index, as exact, is used with the length.
 */
internal class MatroskaScanner : IndexScanner {

    private val buffer = ByteArray(CONTENT_LIMIT)
    override val points = PointList()
    private var started = false
    private var done = false
    private var result: FrameIndex? = null

    /** Where the segment's content ends; [Long.MAX_VALUE] for a segment written without its size. */
    private var segmentEnd = Long.MAX_VALUE

    /** The cluster being read: where it starts and ends; -1 when not in one. */
    private var clusterStart = -1L
    private var clusterEnd = Long.MAX_VALUE

    /** Nanoseconds a time unit (the Info's TimecodeScale). */
    private var timeScaleNs = 1_000_000L

    /** Whether the file has its length (null until its Info is read), and its index where Media3 finds it. */
    private var hasLength: Boolean? = null
    private var mediaIndex = false

    /** The time (in units) of the cluster being read, and where the latest block ends, in ns; -1 if none. */
    private var clusterTime = 0L
    private var endNs = -1L

    /** Each track's frame duration in ns (Tracks' DefaultDuration), by track number. */
    private val frameNs = HashMap<Long, Long>()

    override fun scan(source: ByteSource, budget: Long): ScanResult {
        val start = source.position
        while (!done && source.position - start < budget) step(source)
        return if (done) ScanResult.Done(result) else ScanResult.NotDone
    }

    private fun finish(index: Boolean) {
        done = true
        result = if (!index) null else points.index(if (hasLength == false && endNs >= 0) endNs / 1000 else C.TIME_UNSET)
    }

    /** Media3 has this file's index: its own is used, unless the file has no length, which only a read through gives. */
    private fun onMediaIndex() {
        mediaIndex = true
        if (hasLength == true) finish(index = false)
    }

    private fun step(source: ByteSource) {
        val at = source.position
        val element = readHeader(source) ?: return finish(index = true)
        if (!started) {
            when (element.id) {
                EBML -> skip(source, element) ?: return finish(index = false)
                SEGMENT -> {
                    source.skip(element.headerSize.toLong())
                    if (element.size != UNKNOWN) segmentEnd = source.position + element.size
                    started = true
                }
                else -> finish(index = false) // not Matroska
            }
            return
        }
        if (at >= segmentEnd) return finish(index = true)
        if (clusterStart >= 0) {
            val ended = at >= clusterEnd || (clusterEnd == Long.MAX_VALUE && element.id in TOP_LEVEL)
            if (ended) clusterStart = -1 else return clusterChild(source, element)
        }
        when (element.id) {
            CLUSTER -> {
                source.skip(element.headerSize.toLong())
                clusterStart = at
                clusterEnd = if (element.size == UNKNOWN) Long.MAX_VALUE else source.position + element.size
            }
            SEEK_HEAD -> {
                val content = content(source, element) ?: return finish(index = false)
                if (listsCues(content)) onMediaIndex()
            }
            INFO -> {
                val content = content(source, element) ?: return finish(index = false)
                val children = children(content)
                children.firstOrNull { it.first == TIMECODE_SCALE }?.let { timeScaleNs = uint(content, it.second, it.third) }
                hasLength = children.any { it.first == DURATION }
                if (mediaIndex) onMediaIndex()
            }
            TRACKS -> {
                // Too large (a codec's long setup data): no default durations, so a last block's own only.
                val content = content(source, element) ?: return skip(source, element) ?: finish(index = true)
                for ((id, from, length) in children(content)) {
                    if (id != TRACK_ENTRY) continue
                    val fields = children(content, from, from + length)
                    val number = fields.firstOrNull { it.first == TRACK_NUMBER } ?: continue
                    val duration = fields.firstOrNull { it.first == DEFAULT_DURATION } ?: continue
                    frameNs[uint(content, number.second, number.third)] = uint(content, duration.second, duration.third)
                }
            }
            // Before the first cluster Media3 reads it; after, it doesn't, and ours is used.
            CUES -> {
                if (points.size == 0) onMediaIndex()
                if (!done) skip(source, element) ?: finish(index = true)
            }
            // A file of more than one segment: the first is enough.
            EBML, SEGMENT -> finish(index = true)
            else -> skip(source, element) ?: finish(index = true)
        }
    }

    /** A cluster's child: its time gives the cluster's point, its blocks (for a file without its length) where the audio ends. */
    private fun clusterChild(source: ByteSource, element: Element) {
        when (element.id) {
            TIMECODE -> {
                val content = content(source, element) ?: return finish(index = true)
                clusterTime = uint(content, 0, element.size.toInt())
                points.add(clusterStart, clusterTime * timeScaleNs / 1000)
                return
            }
            SIMPLE_BLOCK -> if (hasLength == false) {
                val head = ByteArray(BLOCK_HEAD)
                val got = source.peek(head, minOf(BLOCK_HEAD.toLong(), element.headerSize + element.size).toInt())
                block(head, element.headerSize, got, durationNs = null)
            }
            BLOCK_GROUP -> if (hasLength == false) {
                // Its block's duration follows the block: the whole group is read (a group is rare in audio, and small).
                content(source, element)?.let { group ->
                    val fields = children(group)
                    val duration = fields.firstOrNull { it.first == BLOCK_DURATION }?.let { uint(group, it.second, it.third) * timeScaleNs }
                    fields.firstOrNull { it.first == BLOCK }?.let { (_, from, length) -> block(group, from, from + length, duration) }
                    return
                }
            }
        }
        skip(source, element) ?: finish(index = true)
    }

    /**
     * Notes where the block at [at] in [data] (to [end]) ends: its time,
     * plus [durationNs], or else its frames' (one, or its lacing's count) at
     * its track's default duration.
     */
    private fun block(data: ByteArray, at: Int, end: Int, durationNs: Long?) {
        val trackLength = vintLength(data, at, end) ?: return
        if (at + trackLength + 4 > end) return
        var track = (data[at].toLong() and 0xFF) and (0xFFL shr trackLength)
        for (i in 1 until trackLength) track = track shl 8 or (data[at + i].toLong() and 0xFF)
        val relative = ((data[at + trackLength].toInt() shl 8) or (data[at + trackLength + 1].toInt() and 0xFF)).toShort()
        val flags = data[at + trackLength + 2].toInt()
        val frames = if (flags and LACING != 0) (data[at + trackLength + 3].toInt() and 0xFF) + 1 else 1
        val startNs = (clusterTime + relative) * timeScaleNs
        val blockEnd = startNs + (durationNs ?: (frameNs[track]?.let { it * frames } ?: 0))
        if (blockEnd > endNs) endNs = blockEnd
    }

    private class Element(val id: Int, val headerSize: Int, val size: Long)

    /** The element header at the position, not moved past; null at the end or if it isn't one. */
    private fun readHeader(source: ByteSource): Element? {
        val head = ByteArray(12)
        val got = source.peek(head, head.size)
        val idLength = vintLength(head, 0, got) ?: return null
        if (idLength > 4) return null
        var id = 0
        for (i in 0 until idLength) id = id shl 8 or (head[i].toInt() and 0xFF)
        val sizeLength = vintLength(head, idLength, got) ?: return null
        var size = (head[idLength].toLong() and 0xFF) and (0xFFL shr sizeLength)
        var allOnes = size == (0xFFL shr sizeLength)
        for (i in 1 until sizeLength) {
            val b = head[idLength + i].toLong() and 0xFF
            size = size shl 8 or b
            allOnes = allOnes && b == 0xFFL
        }
        return Element(id, idLength + sizeLength, if (allOnes) UNKNOWN else size)
    }

    /** Steps over a whole element; null if it can't (written without its size, or cut off). */
    private fun skip(source: ByteSource, element: Element): Unit? {
        if (element.size == UNKNOWN) return null
        val length = element.headerSize + element.size
        return if (source.skip(length) == length) Unit else null
    }

    /** A small element's content, the position moved past it; null if too large, written without its size, or cut off. */
    private fun content(source: ByteSource, element: Element): ByteArray? {
        if (element.size == UNKNOWN || element.size > CONTENT_LIMIT - element.headerSize) return null
        val length = (element.headerSize + element.size).toInt()
        if (source.peek(buffer, length) < length) return null
        source.skip(length.toLong())
        return buffer.copyOfRange(element.headerSize, length)
    }

    /** Whether a SeekHead's content has a Seek whose SeekID is the Cues'. */
    private fun listsCues(content: ByteArray): Boolean = children(content).any { (id, from, length) ->
        id == SEEK && children(content, from, from + length).any { (childId, at, size) ->
            childId == SEEK_ID && size == 4 && uint(content, at, 4).toInt() == CUES
        }
    }

    /** The elements in [data] from [from] to [to]: id, content's start and length. */
    private fun children(data: ByteArray, from: Int = 0, to: Int = data.size): List<Triple<Int, Int, Int>> {
        val out = mutableListOf<Triple<Int, Int, Int>>()
        var at = from
        while (at < to) {
            val idLength = vintLength(data, at, to) ?: break
            if (idLength > 4) break
            var id = 0
            for (i in 0 until idLength) id = id shl 8 or (data[at + i].toInt() and 0xFF)
            val sizeLength = vintLength(data, at + idLength, to) ?: break
            var size = (data[at + idLength].toLong() and 0xFF) and (0xFFL shr sizeLength)
            for (i in 1 until sizeLength) size = size shl 8 or (data[at + idLength + i].toLong() and 0xFF)
            val start = at + idLength + sizeLength
            if (size > to - start) break
            out += Triple(id, start, size.toInt())
            at = start + size.toInt()
        }
        return out
    }

    private companion object {
        /** Big enough for a SeekHead or an Info. */
        const val CONTENT_LIMIT = 64 * 1024
        const val UNKNOWN = -1L

        const val EBML = 0x1A45DFA3
        const val SEGMENT = 0x18538067
        const val SEEK_HEAD = 0x114D9B74
        const val SEEK = 0x4DBB
        const val SEEK_ID = 0x53AB
        const val INFO = 0x1549A966
        const val TIMECODE_SCALE = 0x2AD7B1
        const val CUES = 0x1C53BB6B
        const val CLUSTER = 0x1F43B675
        const val TIMECODE = 0xE7
        const val DURATION = 0x4489
        const val TRACKS = 0x1654AE6B
        const val TRACK_ENTRY = 0xAE
        const val TRACK_NUMBER = 0xD7
        const val DEFAULT_DURATION = 0x23E383
        const val SIMPLE_BLOCK = 0xA3
        const val BLOCK_GROUP = 0xA0
        const val BLOCK = 0xA1
        const val BLOCK_DURATION = 0x9B

        /** A block's header: track number (up to 8 bytes), time (2), flags (1), lacing's frame count (1). */
        const val BLOCK_HEAD = 16

        /** A block's lacing bits: its frames are more than one. */
        const val LACING = 0x06

        /** The segment's children, which end a cluster written without its size. */
        val TOP_LEVEL = setOf(SEEK_HEAD, INFO, TRACKS, CUES, CLUSTER, 0x1254C367, 0x1043A770, 0x1941A469, EBML, SEGMENT)

        /** An EBML number's length in bytes, from its first byte's leading zeros; null if none fit. */
        fun vintLength(data: ByteArray, at: Int, end: Int): Int? {
            if (at >= end) return null
            val first = data[at].toInt() and 0xFF
            if (first == 0) return null
            val length = Integer.numberOfLeadingZeros(first) - 23
            return length.takeIf { at + it <= end }
        }

        /** A big-endian unsigned number of [length] bytes. */
        fun uint(data: ByteArray, at: Int, length: Int): Long {
            var value = 0L
            for (i in 0 until length) value = value shl 8 or (data[at + i].toLong() and 0xFF)
            return value
        }
    }
}

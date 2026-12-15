package com.example.audioplay.data

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * How many of the file's bytes are its audio: all but its tags and the
 * container's own records, which can hold a cover of megabytes. A song's
 * bitrate is these bytes over its length, so a cover doesn't raise it, and a
 * VBR MP3's is its average, not its first frame's.
 *
 * In a container that keeps its audio in one kind of record, those records:
 * MP4's (M4A: AAC, ALAC) media data boxes, WAV's (and RF64's) and AIFF's
 * sound chunk, Matroska's (and WebM's) clusters. In any other file, all but
 * its tags: ID3v2 tags at the start; FLAC's metadata blocks (its Vorbis
 * comment and pictures); Ogg's header pages (Opus' and Vorbis' comments, with
 * their pictures); an ID3v2 tag added at the end, an APE tag and an ID3v1 tag.
 * The whole file where its records can't be told apart (a damaged file, or a
 * Matroska recording written without sizes).
 */
internal fun audioBytes(file: FileChannel): Long {
    val size = file.size()
    containerAudio(file)?.let { if (it in 1..size) return it }
    val afterId3 = id3v2End(file)
    val start = flacBlocks(file, afterId3) ?: oggAudioStart(file, afterId3) ?: afterId3
    val endTags = endTagsStart(file)
    val end = appendedId3v2Start(file, endTags) ?: endTags
    return if (end > start) end - start else size
}

/** The bytes of the audio records of an MP4, WAV, AIFF or Matroska file; null for another file. */
private fun containerAudio(file: FileChannel): Long? {
    val head = file.read(0, 12)
    if (head.size < 12) return null
    fun ascii(from: Int) = String(head, from, 4, Charsets.US_ASCII)
    return when {
        (ascii(0) == "RIFF" || ascii(0) == "RF64") && ascii(8) == "WAVE" -> riffData(file, rf64 = ascii(0) == "RF64")
        ascii(0) == "FORM" && (ascii(8) == "AIFF" || ascii(8) == "AIFC") -> aiffSound(file)
        ascii(4) == "ftyp" -> mp4MediaData(file)
        head.copyOfRange(0, 4).contentEquals(EBML_MAGIC) -> matroskaClusters(file)
        else -> null
    }
}

/** Where the ID3v2 tags at the file's start end (some files have two); 0 if it has none. */
internal fun id3v2End(file: FileChannel): Long {
    var at = 0L
    repeat(MAX_ID3_TAGS) {
        val head = file.read(at, ID3_HEADER)
        if (head.size < ID3_HEADER || !head.copyOfRange(0, 3).contentEquals(ID3_MAGIC)) return at
        val footer = if (head[5].toInt() and 0x10 != 0) ID3_HEADER else 0
        at += ID3_HEADER + syncsafe(head) + footer
    }
    return at
}

/** Where an ID3v2 tag added before [end] (found by its footer) starts; null if there's none. */
private fun appendedId3v2Start(file: FileChannel, end: Long): Long? {
    if (end < ID3_HEADER * 2) return null
    val footer = file.read(end - ID3_HEADER, ID3_HEADER)
    if (footer.size < ID3_HEADER || !footer.copyOfRange(0, 3).contentEquals(ID3_FOOTER_MAGIC)) return null
    return (end - ID3_HEADER * 2 - syncsafe(footer)).takeIf { it >= 0 }
}

/** An ID3v2 header's or footer's tag size: 7 bits a byte ("syncsafe"). */
private fun syncsafe(head: ByteArray): Long =
    (head[6].toLong() and 0x7F shl 21) or (head[7].toLong() and 0x7F shl 14) or
        (head[8].toLong() and 0x7F shl 7) or (head[9].toLong() and 0x7F)

/**
 * Walks the metadata blocks of a FLAC stream starting at [from], calling
 * [onBlock] with each block's type and its body's position and length, until
 * it returns false. Bodies aren't read: a picture can be megabytes.
 *
 * @return where the audio frames start, after the last block; null if there's
 *   no FLAC stream at [from], the walk was stopped, or the blocks are damaged.
 */
internal fun flacBlocks(
    file: FileChannel,
    from: Long,
    onBlock: (type: Int, at: Long, length: Long) -> Boolean = { _, _, _ -> true },
): Long? {
    if (!file.read(from, 4).contentEquals(FLAC_MAGIC)) return null
    var at = from + 4
    repeat(MAX_FLAC_BLOCKS) {
        val header = file.read(at, 4)
        if (header.size < 4) return null
        val last = header[0].toInt() and 0x80 != 0
        val type = header[0].toInt() and 0x7F
        val length = (header[1].toLong() and 0xFF shl 16) or (header[2].toLong() and 0xFF shl 8) or (header[3].toLong() and 0xFF)
        at += 4
        if (!onBlock(type, at, length)) return null
        at += length
        if (last) return at.takeIf { it <= file.size() }
    }
    return null
}

/**
 * Where the audio of an Ogg stream starting at [from] starts: after its header
 * pages, the first pages, on which no audio sample ends yet (granule position
 * 0, or -1 on a page a header continues across). null if there's no Ogg
 * stream at [from], or its pages are damaged.
 */
internal fun oggAudioStart(file: FileChannel, from: Long): Long? {
    var at = from
    repeat(MAX_OGG_HEADER_PAGES) {
        val header = file.read(at, OGG_PAGE_HEADER)
        if (header.size < OGG_PAGE_HEADER || !header.copyOfRange(0, 4).contentEquals(OGG_MAGIC)) return null
        val granule = ByteBuffer.wrap(header, 6, 8).order(ByteOrder.LITTLE_ENDIAN).long
        if (granule != 0L && granule != -1L) return at
        val segments = header[26].toInt() and 0xFF
        val lacing = file.read(at + OGG_PAGE_HEADER, segments)
        if (lacing.size < segments) return null
        at += OGG_PAGE_HEADER + segments + lacing.sumOf { it.toInt() and 0xFF }
    }
    return null
}

/**
 * The size of a WAV file's data chunk. RF64 (a WAV over 4 GB) gives it in its
 * ds64 chunk; a file written while recording may give none (0 or all ones):
 * then the rest of the file is the data.
 */
private fun riffData(file: FileChannel, rf64: Boolean): Long? {
    var at = 12L
    var ds64Data: Long? = null
    repeat(MAX_CHUNKS) {
        val header = file.read(at, 16)
        if (header.size < 8) return null
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val id = String(header, 0, 4, Charsets.US_ASCII)
        val size = buffer.getInt(4).toLong() and 0xFFFFFFFFL
        val rest = file.size() - at - 8
        if (id == "ds64" && header.size == 16) ds64Data = file.read(at + 16, 8).takeIf { it.size == 8 }
            ?.let { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).long }
        if (id == "data") {
            val stated = if (rf64 && size == 0xFFFFFFFFL) ds64Data else size
            return stated?.takeIf { it in 1..rest } ?: rest
        }
        at += 8 + size + (size and 1)
    }
    return null
}

/** The sound of an AIFF file: its SSND chunk, less the chunk's offset and block size fields. */
private fun aiffSound(file: FileChannel): Long? {
    var at = 12L
    repeat(MAX_CHUNKS) {
        val header = file.read(at, 8)
        if (header.size < 8) return null
        val size = ByteBuffer.wrap(header).getInt(4).toLong() and 0xFFFFFFFFL
        if (String(header, 0, 4, Charsets.US_ASCII) == "SSND") return (size - 8).takeIf { it > 0 }
        at += 8 + size + (size and 1)
    }
    return null
}

/** The bytes in an MP4 file's media data boxes (top-level "mdat"; a fragmented file has many). */
private fun mp4MediaData(file: FileChannel): Long? {
    val size = file.size()
    var at = 0L
    var media = 0L
    repeat(MAX_BOXES) {
        if (at >= size) return media.takeIf { it > 0 }
        val header = file.read(at, 16)
        if (header.size < 8) return null
        val buffer = ByteBuffer.wrap(header)
        var boxSize = buffer.getInt(0).toLong() and 0xFFFFFFFFL
        var headerSize = 8
        when (boxSize) {
            1L -> { // a 64-bit size follows the type
                if (header.size < 16) return null
                boxSize = buffer.getLong(8)
                headerSize = 16
            }
            0L -> boxSize = size - at // to the file's end
        }
        if (boxSize < headerSize) return null
        if (String(header, 4, 4, Charsets.US_ASCII) == "mdat") media += boxSize - headerSize
        at += boxSize
    }
    return null
}

/**
 * The bytes in a Matroska (or WebM) file's clusters, which hold its audio;
 * its other records (attachments such as a cover, tags, cues) are left out.
 * null if a size isn't written (a file written while recording) or the file
 * is damaged.
 */
private fun matroskaClusters(file: FileChannel): Long? {
    val size = file.size()
    val ebml = ebmlElement(file, 0) ?: return null
    val segmentAt = ebml.headerSize + (ebml.dataSize ?: return null)
    val segment = ebmlElement(file, segmentAt)?.takeIf { it.id == SEGMENT_ID } ?: return null
    var at = segmentAt + segment.headerSize
    val end = segment.dataSize?.let { minOf(size, at + it) } ?: size
    var clusters = 0L
    repeat(MAX_ELEMENTS) {
        if (at >= end) return clusters.takeIf { it > 0 }
        val element = ebmlElement(file, at) ?: return null
        val dataSize = element.dataSize ?: return null
        if (element.id == CLUSTER_ID) clusters += element.headerSize + dataSize
        at += element.headerSize + dataSize
    }
    return null
}

/** An EBML element's header: its id, its header's size and its data's size (null: not written). */
private class EbmlElement(val id: Long, val headerSize: Int, val dataSize: Long?)

private fun ebmlElement(file: FileChannel, at: Long): EbmlElement? {
    val bytes = file.read(at, 12)
    if (bytes.isEmpty()) return null
    // Each number's length is its first byte's leading zeros, plus one.
    fun length(from: Int, max: Int): Int? =
        if (from >= bytes.size) null else (Integer.numberOfLeadingZeros(bytes[from].toInt() and 0xFF) - 23).takeIf { it in 1..max }
    val idLength = length(0, 4) ?: return null
    val sizeLength = length(idLength, 8) ?: return null
    if (bytes.size < idLength + sizeLength) return null
    var id = 0L
    for (i in 0 until idLength) id = id shl 8 or (bytes[i].toLong() and 0xFF)
    // The size without its length marker; all ones means "not written".
    var dataSize = bytes[idLength].toLong() and (0xFFL shr sizeLength)
    var unknown = dataSize == (0xFFL shr sizeLength)
    for (i in idLength + 1 until idLength + sizeLength) {
        val byte = bytes[i].toLong() and 0xFF
        dataSize = dataSize shl 8 or byte
        unknown = unknown && byte == 0xFFL
    }
    return EbmlElement(id, idLength + sizeLength, dataSize.takeUnless { unknown })
}

private val ID3_MAGIC = "ID3".toByteArray(Charsets.US_ASCII)
private val ID3_FOOTER_MAGIC = "3DI".toByteArray(Charsets.US_ASCII)
private const val ID3_HEADER = 10
private val FLAC_MAGIC = "fLaC".toByteArray(Charsets.US_ASCII)
private val OGG_MAGIC = "OggS".toByteArray(Charsets.US_ASCII)
private const val OGG_PAGE_HEADER = 27
private val EBML_MAGIC = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
private const val SEGMENT_ID = 0x18538067L
private const val CLUSTER_ID = 0x1F43B675L

// More is taken as damage, not a file's records.
private const val MAX_ID3_TAGS = 4
private const val MAX_FLAC_BLOCKS = 64
private const val MAX_CHUNKS = 1_000

/** A page holds 4 to 64 KB: this many hold a cover of 16 MB or more. */
private const val MAX_OGG_HEADER_PAGES = 4096

/** A fragmented MP4 or a Matroska file has a box or cluster every few seconds: this many last days. */
private const val MAX_BOXES = 200_000
private const val MAX_ELEMENTS = 200_000

package com.example.audioplay.data

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Ac3Util
import androidx.media3.extractor.MpegAudioUtil
import androidx.media3.extractor.SeekPoint
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * What one frame's header says: its size in bytes, how many samples it
 * holds, at what sample rate, and [stream], what stays the same in every
 * frame of one stream. A frame whose [stream] differs from the frames before
 * it is taken as stray bytes that happen to look like a header. A frame of
 * no samples (an MP3's VBR header) is stepped over, not counted.
 */
internal class FrameHeader(val size: Int, val samples: Int, val sampleRate: Int, val stream: Int)

/** A raw stream's frame layout: how a frame header is told and read. */
internal interface FrameFormat {
    /** The fewest bytes a frame can be told by. */
    val headerBytes: Int

    /** The most bytes [parse] looks at, from a frame's start. */
    val peekBytes: Int get() = headerBytes

    /**
     * The header of the frame starting at [at] in [data], where the bytes
     * before [end] are the file's ([headerBytes] at least); null if no frame
     * starts there.
     */
    fun parse(data: ByteArray, at: Int, end: Int): FrameHeader?
}

/**
 * AAC in ADTS frames (raw .aac files): a 7-byte header (9 with a checksum)
 * before each frame, which gives the frame's size, header included, and its
 * blocks of 1024 samples. HE-AAC's header gives the core's sample rate, at
 * which a frame is still 1024 samples, so the times come out right.
 */
internal object AdtsFrames : FrameFormat {
    override val headerBytes = 7

    override fun parse(data: ByteArray, at: Int, end: Int): FrameHeader? {
        fun b(i: Int) = data[at + i].toInt() and 0xFF
        // 12 sync bits, then the MPEG version bit, and the layer, always 0
        // (MP3's sync is the same but its layer isn't).
        if (b(0) != 0xFF || b(1) and 0xF6 != 0xF0) return null
        val rateIndex = b(2) shr 2 and 0xF
        if (rateIndex >= RATES.size) return null
        val header = if (b(1) and 1 == 1) 7 else 9
        val size = (b(3) and 0x03 shl 11) or (b(4) shl 3) or (b(5) shr 5)
        if (size <= header) return null
        val samples = 1024 * ((b(6) and 0x03) + 1)
        // Profile, rate and channel layout.
        val stream = (b(2) and 0xFD shl 8) or (b(3) and 0xC0)
        return FrameHeader(size, samples, RATES[rateIndex], stream)
    }

    private val RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)
}

/**
 * AC-3 and E-AC-3 sync frames (raw .ac3, .ec3 files). Every frame counts,
 * an E-AC-3 dependent substream's too, the way Media3's reader times them,
 * so a seek lands at the time the player gives that frame.
 */
@OptIn(UnstableApi::class)
internal object Ac3Frames : FrameFormat {
    override val headerBytes = 6

    override fun parse(data: ByteArray, at: Int, end: Int): FrameHeader? {
        fun b(i: Int) = data[at + i].toInt() and 0xFF
        if (b(0) != 0x0B || b(1) != 0x77) return null
        val bsid = b(5) shr 3
        if (bsid > 16) return null
        val size = Ac3Util.parseAc3SyncframeSize(data.copyOfRange(at, at + headerBytes))
        if (size <= headerBytes) return null
        val fscod = b(4) shr 6
        return if (bsid <= 10) {
            if (fscod == 3) return null
            FrameHeader(size, AC3_SAMPLES, AC3_RATES[fscod], AC3_RATES[fscod])
        } else {
            val code = b(4) shr 4 and 0x03 // numblkscod, or fscod2 when fscod is 3
            if (fscod == 3) {
                if (code == 3) return null
                FrameHeader(size, AC3_SAMPLES, HALF_RATES[code], HALF_RATES[code])
            } else {
                FrameHeader(size, 256 * BLOCKS[code], AC3_RATES[fscod], AC3_RATES[fscod])
            }
        }
    }

    private const val AC3_SAMPLES = 1536
    private val AC3_RATES = intArrayOf(48000, 44100, 32000)
    private val HALF_RATES = intArrayOf(24000, 22050, 16000)
    private val BLOCKS = intArrayOf(1, 2, 3, 6)
}

/**
 * MPEG audio frames: MP3 (and MP2, MP1) files. The header gives the frame's
 * size (bitrate and padding) and samples (1152, or 576 for MPEG-2 and 2.5
 * Layer III). A Layer III file's first frame can be a VBR header (Xing,
 * Info or VBRI) instead of sound: Media3's reader skips it, so it has no
 * samples here.
 */
@OptIn(UnstableApi::class)
internal object Mp3Frames : FrameFormat {
    override val headerBytes = 4

    // The VBRI tag's end: 4 + 32 + 4.
    override val peekBytes = 40

    override fun parse(data: ByteArray, at: Int, end: Int): FrameHeader? {
        val h = ByteBuffer.wrap(data, at, 4).int
        val size = MpegAudioUtil.getFrameSize(h)
        val samples = MpegAudioUtil.parseMpegAudioFrameSampleCount(h)
        if (size < headerBytes || samples <= 0) return null
        val version = h ushr 19 and 3 // 3 MPEG-1, 2 MPEG-2, 0 MPEG-2.5
        val rate = RATES[h ushr 10 and 3] shr (if (version == 3) 0 else if (version == 2) 1 else 2)
        // Version, layer, and rate: the bits Media3's reader holds still.
        val stream = h and STREAM_BITS
        return FrameHeader(size, if (isVbrHeader(data, at, end, h, version)) 0 else samples, rate, stream)
    }

    /** Whether a Layer III frame holds a Xing/Info tag (after its side info) or a VBRI tag. */
    private fun isVbrHeader(data: ByteArray, at: Int, end: Int, h: Int, version: Int): Boolean {
        if (h ushr 17 and 3 != 1) return false
        val mono = h ushr 6 and 3 == 3
        val sideInfo = if (version == 3) (if (mono) 17 else 32) else (if (mono) 9 else 17)
        fun tag(offset: Int, vararg names: String) = at + offset + 4 <= end &&
            names.any { name -> name.indices.all { data[at + offset + it] == name[it].code.toByte() } }
        return tag(4 + sideInfo, "Xing", "Info") || tag(4 + 32, "VBRI")
    }

    private val RATES = intArrayOf(44100, 48000, 32000, 0)
    private const val STREAM_BITS = 0xFFFE0C00.toInt()
}

/**
 * AMR frames (.amr files: narrowband, "#!AMR\n", or wideband,
 * "#!AMR-WB\n"): a 1-byte header giving the frame's type, so its size, each
 * frame 20 ms. The file's first bytes tell which kind; neither's ever reads
 * as a frame header.
 */
internal class AmrFrames private constructor(private val sizes: IntArray, private val invalid: IntRange, rate: Int) : FrameFormat {
    override val headerBytes = 1

    private val frameSamples = rate / 50
    private val sampleRate = rate

    override fun parse(data: ByteArray, at: Int, end: Int): FrameHeader? {
        val b = data[at].toInt() and 0xFF
        // The follow-on bit and the 2 padding bits are always 0.
        if (b and 0x83 != 0) return null
        val type = b shr 3 and 0x0F
        if (type in invalid) return null
        return FrameHeader(sizes[type], frameSamples, sampleRate, 0)
    }

    companion object {
        /** Sizes by frame type, header included: Media3's reader's (from RFC 4867). */
        val NARROW = AmrFrames(intArrayOf(13, 14, 16, 18, 20, 21, 27, 32, 6, 7, 6, 6, 1, 1, 1, 1), 12..14, 8000)
        val WIDE = AmrFrames(intArrayOf(18, 24, 33, 37, 41, 47, 51, 59, 61, 6, 1, 1, 1, 1, 1, 1), 10..13, 16000)

        private val WIDE_MAGIC = "#!AMR-WB\n".toByteArray(Charsets.US_ASCII)

        /** The kind the file's first bytes, [head], say. */
        fun of(head: ByteArray): AmrFrames =
            if (head.size >= WIDE_MAGIC.size && WIDE_MAGIC.indices.all { head[it] == WIDE_MAGIC[it] }) WIDE else NARROW
    }
}

/** Bytes read in order, the way an extractor reads its input. */
internal interface ByteSource {
    /** Where the next byte is, from the file's start. */
    val position: Long

    /** Copies up to [length] of the next bytes into [into] without moving on; how many there were (fewer at the end). */
    fun peek(into: ByteArray, length: Int): Int

    /** Moves on [length] bytes; how many it moved (fewer at the end). */
    fun skip(length: Long): Long
}

/** A file's bytes from [start] as a [ByteSource]. */
internal class ChannelBytes(private val file: FileChannel, start: Long) : ByteSource {
    override var position = start
        private set

    override fun peek(into: ByteArray, length: Int): Int {
        val buffer = ByteBuffer.wrap(into, 0, length)
        var at = position
        while (buffer.hasRemaining()) {
            val n = file.read(buffer, at)
            if (n <= 0) break
            at += n
        }
        return buffer.position()
    }

    override fun skip(length: Long): Long {
        val moved = minOf(length, file.size() - position).coerceAtLeast(0)
        position += moved
        return moved
    }
}

/**
 * Where to read from for each time (from the frame at or before a time, the
 * player decodes and drops what's before it, so a seek is exact), and the
 * length; [C.TIME_UNSET] if the scan doesn't tell it (Matroska's is in its
 * header, which Media3's reader gives).
 */
internal class FrameIndex(val positions: LongArray, val timesUs: LongArray, val durationUs: Long)

/** Reads a file, in steps, into a [FrameIndex]. */
internal interface IndexScanner {
    /** The points found so far; added to while reading. */
    val points: PointList

    /**
     * Reads on from [source]'s position, about [budget] bytes, so a long
     * file's reading can be stopped between calls.
     */
    fun scan(source: ByteSource, budget: Long = SCAN_BUDGET): ScanResult
}

internal sealed interface ScanResult {
    data object NotDone : ScanResult

    /** The end was reached; [index] is null when the file gives none (Media3's own reading is then used). */
    class Done(val index: FrameIndex?) : ScanResult
}

/** About how much one [IndexScanner.scan] call reads. */
internal const val SCAN_BUDGET = 1L shl 20

/**
 * Collects seek points, in order; one a second at most, for a raw stream's
 * frames. Added to on the player's reading thread while its other thread
 * looks points up.
 */
internal class PointList {
    @get:Synchronized
    var size = 0
        private set
    private var positions = LongArray(64)
    private var times = LongArray(64)

    @Synchronized
    fun add(position: Long, timeUs: Long) {
        if (size == positions.size) {
            positions = positions.copyOf(size * 2)
            times = times.copyOf(size * 2)
        }
        positions[size] = position
        times[size] = timeUs
        size++
    }

    @Synchronized
    fun index(durationUs: Long): FrameIndex? =
        if (size == 0) null else FrameIndex(positions.copyOf(size), times.copyOf(size), durationUs)

    /** The last point at or before [timeUs] (the first, for a time before it); null if there's none yet. */
    @OptIn(UnstableApi::class)
    @Synchronized
    fun pointAt(timeUs: Long): SeekPoint? {
        if (size == 0) return null
        val i = times.binarySearch(timeUs, 0, size)
        return SeekPoint(times.at(i), positions.at(i))
    }

    /** The time of the point at [position]; null if no point is there. */
    @Synchronized
    fun timeAt(position: Long): Long? {
        val i = positions.binarySearch(position, 0, size)
        return if (i >= 0) times[i] else null
    }

    /** The value at a [binarySearch] result: the found one, or the one before where it would go. */
    private fun LongArray.at(found: Int): Long = this[if (found >= 0) found else (-found - 2).coerceAtLeast(0)]
}

/**
 * Reads a raw stream's frame headers, from where [scan] is first called to
 * the end, stepping over each frame's body: the exact length (its samples
 * over its rate), and a point a second to seek to (one per frame would be
 * needed for nothing, and, an hour of AAC being 170,000 frames, large).
 *
 * The first frame, and one after bytes that aren't a frame (damage, a tag),
 * counts only if a frame of the same stream follows it: a header's few bytes
 * can turn up anywhere by chance. A frame cut off by the file's end doesn't
 * count; a player can't decode it either.
 */
internal class FrameScanner(private val format: FrameFormat) : IndexScanner {

    private val buffer = ByteArray(WINDOW)
    private var stream = 0
    private var sampleRate = 0
    private var inSync = false
    private var done = false

    private var samples = 0L
    private var pointSamples = 0L
    override val points = PointList()

    override fun scan(source: ByteSource, budget: Long): ScanResult {
        val start = source.position
        while (!done && source.position - start < budget) {
            if (inSync) nextFrame(source) else findFrame(source)
        }
        if (!done) return ScanResult.NotDone
        return ScanResult.Done(if (sampleRate == 0) null else points.index(samples * 1_000_000 / sampleRate))
    }

    /** The frame at the position, in a run of frames. */
    private fun nextFrame(source: ByteSource) {
        val got = source.peek(buffer, format.peekBytes)
        if (got < format.headerBytes) {
            done = true
            return
        }
        val frame = format.parse(buffer, 0, got)
        if (frame == null || frame.stream != stream) {
            inSync = false
            return
        }
        val at = source.position
        if (source.skip(frame.size.toLong()) < frame.size) {
            done = true
            return
        }
        add(at, frame)
    }

    /** Looks for a frame from the position on, one with another frame of its stream after it. */
    private fun findFrame(source: ByteSource) {
        val got = source.peek(buffer, buffer.size)
        val atEnd = got < buffer.size
        var i = 0
        while (i + format.headerBytes <= got) {
            val frame = format.parse(buffer, i, got)
            if (frame != null && (sampleRate == 0 || frame.stream == stream)) {
                val next = i + frame.size
                if (next + format.headerBytes > got) {
                    // Can't see the frame after it here: read from this one on.
                    if (!atEnd && i > 0) {
                        source.skip(i.toLong())
                        return
                    }
                    // At the end: a last frame needs nothing after it, if it's whole and of the stream found.
                    if (atEnd && sampleRate != 0 && next <= got) {
                        source.skip(i.toLong())
                        inSync = true
                        return
                    }
                } else if (format.parse(buffer, next, got)?.stream == frame.stream) {
                    source.skip(i.toLong())
                    stream = frame.stream
                    sampleRate = frame.sampleRate
                    inSync = true
                    return
                }
            }
            i++
        }
        if (atEnd) {
            done = true
            return
        }
        // None here; the last few bytes may start one.
        source.skip((got - format.headerBytes + 1).toLong())
    }

    private fun add(at: Long, frame: FrameHeader) {
        if (frame.samples == 0) return
        if (points.size == 0 || samples - pointSamples >= sampleRate) {
            points.add(at, samples * 1_000_000 / sampleRate)
            pointSamples = samples
        }
        samples += frame.samples
    }

    private companion object {
        /** Enough to see any frame (MPEG audio's largest is under 3 KB, ADTS' 8 KB) and the next one's header. */
        const val WINDOW = 64 * 1024
    }
}

/**
 * The exact length of an MP3 file whose length Android can only estimate,
 * from its first frame's bitrate: one without a VBR header (Xing, Info or
 * VBRI, which give the frame count); read from every frame's header. Null
 * for any other file, or one with no frames.
 */
internal fun mp3LengthUs(file: FileChannel): Long? {
    val start = id3v2End(file)
    val head = file.read(start, Mp3Frames.peekBytes)
    if (head.size < Mp3Frames.headerBytes) return null
    // A first frame that is a VBR header: Android reads the length from it.
    if (Mp3Frames.parse(head, 0, head.size)?.samples == 0) return null
    val result = FrameScanner(Mp3Frames).scan(ChannelBytes(file, start), budget = Long.MAX_VALUE)
    return (result as ScanResult.Done).index?.durationUs?.takeIf { it != C.TIME_UNSET }
}

/**
 * The length of a file read through by [newScanner] (given its first bytes),
 * past any ID3 tag: for a kind whose length Media3 knows only once it has
 * read the whole file. Null when the file gives none (a Matroska file with
 * its own length), or no frames are found.
 */
internal fun scannedLengthUs(file: FileChannel, newScanner: (head: ByteArray) -> IndexScanner): Long? {
    val start = id3v2End(file)
    val result = newScanner(file.read(start, HEAD_BYTES)).scan(ChannelBytes(file, start), budget = Long.MAX_VALUE)
    return (result as ScanResult.Done).index?.durationUs?.takeIf { it != C.TIME_UNSET }
}

/** Enough of a file's start to tell its kind by (AMR's longest mark is 9 bytes). */
internal const val HEAD_BYTES = 16

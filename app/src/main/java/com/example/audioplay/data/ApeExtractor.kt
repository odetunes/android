package com.example.audioplay.data

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.ffmpeg.FfmpegFormats
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import java.io.IOException

/**
 * Reads Monkey's Audio (.ape) files for FFmpeg's APE decoder, which Media3
 * has no reader for. It does what FFmpeg's own reader (libavformat/ape.c)
 * does: the header gives the frames' places (a seek table) and sizes, and
 * each frame goes to the decoder with its block count and bit offset in
 * front (see [FfmpegFormats.AUDIO_APE]). A seek goes to the frame holding
 * the time, through the seek table.
 */
@UnstableApi
class ApeExtractor : Extractor {

    private lateinit var output: ExtractorOutput
    private lateinit var track: TrackOutput
    private var header: Header? = null

    /** The next frame to read. */
    private var next = 0

    /** The last frame's bytes as read, for the next frame's first bytes: frames can overlap by a few. */
    private var last = ByteArray(0)
    private var lastStart = -1L

    override fun sniff(input: ExtractorInput): Boolean {
        input.advancePeekPosition(peekId3Size(input))
        val head = ParsableByteArray(6)
        if (!input.peekFully(head.data, 0, 6, /* allowEndOfInput = */ true)) return false
        return head.readLittleEndianInt() == MAGIC && head.readLittleEndianUnsignedShort() in MIN_VERSION..MAX_VERSION
    }

    override fun init(output: ExtractorOutput) {
        this.output = output
        track = output.track(0, C.TRACK_TYPE_AUDIO)
        output.endTracks()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val header = header ?: run {
            val read = readHeader(input)
            this.header = read
            track.format(read.format())
            output.seekMap(read.seekMap())
            return Extractor.RESULT_CONTINUE
        }
        if (next >= header.frames.size) return Extractor.RESULT_END_OF_INPUT
        val frame = header.frames[next]
        val position = input.position
        val data = ByteArray(PREFIX + frame.size)
        var size = PREFIX
        when {
            // A cut-off file ends here, as in FFmpeg.
            position <= frame.pos -> if (!input.skipFully((frame.pos - position).toInt(), /* allowEndOfInput = */ true)) {
                return Extractor.RESULT_END_OF_INPUT
            }
            // Frames overlap by a few bytes, which were read with the last one.
            lastStart >= 0 && frame.pos >= lastStart && position == lastStart + last.size &&
                position - frame.pos <= frame.size -> {
                val from = (frame.pos - lastStart).toInt()
                last.copyInto(data, PREFIX, from, last.size)
                size += last.size - from
            }
            else -> {
                seekPosition.position = frame.pos
                return Extractor.RESULT_SEEK
            }
        }
        // The last frame's size is a guess that can run past the file's end, and a cut-off
        // file ends inside a frame: what there is goes to the decoder, as in FFmpeg.
        while (size < data.size) {
            val n = input.read(data, size, data.size - size)
            if (n == C.RESULT_END_OF_INPUT) break
            size += n
        }
        if (size == PREFIX) return Extractor.RESULT_END_OF_INPUT
        last = data.copyOfRange(PREFIX, size)
        lastStart = frame.pos
        // Little-endian, as FFmpeg's reader writes them (its decoder byte-swaps the whole frame).
        val blocks = if (next == header.frames.lastIndex) header.finalFrameBlocks else header.blocksPerFrame
        writeIntLe(data, 0, blocks.toInt())
        writeIntLe(data, 4, frame.skip)
        track.sampleData(ParsableByteArray(data), size)
        track.sampleMetadata(header.timeUs(next), C.BUFFER_FLAG_KEY_FRAME, size, 0, null)
        next++
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) {
        val header = header
        next = when {
            header == null || position == 0L -> 0
            else -> header.frames.indexOfFirst { it.pos == position }.takeIf { it >= 0 } ?: header.frameAt(timeUs)
        }
        last = ByteArray(0)
        lastStart = -1
    }

    override fun release() = Unit

    /** The header and seek table, as FFmpeg's ape_read_header reads them. */
    private fun readHeader(input: ExtractorInput): Header {
        input.skipFully(peekId3Size(input))
        val junk = input.position
        val start = ParsableByteArray(6).also { input.readFully(it.data, 0, 6) }
        if (start.readLittleEndianInt() != MAGIC) throw malformed("not an APE file")
        val version = start.readLittleEndianUnsignedShort()
        if (version !in MIN_VERSION..MAX_VERSION) throw malformed("APE version $version")

        val compression: Int
        val flags: Int
        val blocksPerFrame: Long
        val finalFrameBlocks: Long
        val totalFrames: Long
        val bits: Int
        val channels: Int
        val sampleRate: Int
        val descriptorLength: Long
        var headerLength: Long
        var seekTableLength: Long
        val wavHeaderLength: Long
        val wavTailLength: Long
        if (version >= 3980) {
            val d = read(input, 52 - 6)
            d.skipBytes(2) // padding
            descriptorLength = d.readLittleEndianUnsignedInt()
            headerLength = d.readLittleEndianUnsignedInt()
            seekTableLength = d.readLittleEndianUnsignedInt()
            wavHeaderLength = d.readLittleEndianUnsignedInt()
            d.skipBytes(8) // audio data length (low, high)
            wavTailLength = d.readLittleEndianUnsignedInt()
            if (descriptorLength > 52) input.skipFully((descriptorLength - 52).toInt())
            val h = read(input, 24)
            compression = h.readLittleEndianUnsignedShort()
            flags = h.readLittleEndianUnsignedShort()
            blocksPerFrame = h.readLittleEndianUnsignedInt()
            finalFrameBlocks = h.readLittleEndianUnsignedInt()
            totalFrames = h.readLittleEndianUnsignedInt()
            bits = h.readLittleEndianUnsignedShort()
            channels = h.readLittleEndianUnsignedShort()
            sampleRate = h.readLittleEndianUnsignedIntToInt()
        } else {
            descriptorLength = 0
            headerLength = 32
            val h = read(input, 26)
            compression = h.readLittleEndianUnsignedShort()
            flags = h.readLittleEndianUnsignedShort()
            channels = h.readLittleEndianUnsignedShort()
            sampleRate = h.readLittleEndianUnsignedIntToInt()
            wavHeaderLength = h.readLittleEndianUnsignedInt()
            wavTailLength = h.readLittleEndianUnsignedInt()
            totalFrames = h.readLittleEndianUnsignedInt()
            finalFrameBlocks = h.readLittleEndianUnsignedInt()
            if (flags and FLAG_HAS_PEAK_LEVEL != 0) {
                input.skipFully(4)
                headerLength += 4
            }
            if (flags and FLAG_HAS_SEEK_ELEMENTS != 0) {
                seekTableLength = read(input, 4).readLittleEndianUnsignedInt() * 4
                headerLength += 4
            } else {
                seekTableLength = totalFrames * 4
            }
            bits = when {
                flags and FLAG_8_BIT != 0 -> 8
                flags and FLAG_24_BIT != 0 -> 24
                else -> 16
            }
            blocksPerFrame = when {
                version >= 3950 -> 73728L * 4
                version >= 3900 || (version >= 3800 && compression >= 4000) -> 73728L
                else -> 9216L
            }
            if (flags and FLAG_CREATE_WAV_HEADER == 0) input.skipFully(wavHeaderLength.toInt())
        }

        // What FFmpeg's decoder takes, checked here so a file it can't decode isn't offered to it.
        if (totalFrames <= 0 || totalFrames > MAX_FRAMES) throw malformed("$totalFrames frames")
        if (seekTableLength / 4 < totalFrames) throw malformed("seek table too short")
        if (channels !in 1..2 || bits !in setOf(8, 16, 24) || sampleRate <= 0 || blocksPerFrame <= 0) {
            throw malformed("$channels channels, $bits bits, $sampleRate Hz")
        }

        var firstFrame = junk + descriptorLength + headerLength + seekTableLength + wavHeaderLength
        if (version < 3810) firstFrame += totalFrames
        val count = totalFrames.toInt()
        val pos = LongArray(count)
        val size = LongArray(count)
        val skip = IntArray(count)
        val table = read(input, count * 4)
        pos[0] = firstFrame
        table.skipBytes(4)
        for (i in 1 until count) {
            pos[i] = table.readLittleEndianUnsignedInt() + junk
            size[i - 1] = pos[i] - pos[i - 1]
            skip[i] = ((pos[i] - pos[0]) and 3).toInt()
        }
        // As FFmpeg, which skips this many bytes (not entries) past the frames' entries.
        input.skipFully((seekTableLength / 4 - totalFrames).toInt())

        val fileLength = input.length
        var finalSize = if (fileLength > 0) (fileLength - pos[count - 1] - wavTailLength).let { it - (it and 3) } else 0
        if (fileLength <= 0 || finalSize <= 0) finalSize = finalFrameBlocks * 8
        size[count - 1] = finalSize
        for (i in 0 until count) {
            if (skip[i] != 0) {
                pos[i] -= skip[i]
                size[i] += skip[i]
            }
            if (size[i] <= 0 || size[i] > Int.MAX_VALUE - 3 - PREFIX) throw malformed("frame $i is ${size[i]} bytes")
            size[i] = (size[i] + 3) and 3L.inv()
        }
        if (version < 3810) {
            val bitTable = read(input, count)
            for (i in 0 until count) {
                val b = bitTable.readUnsignedByte()
                if (i > 0 && b != 0) size[i - 1] += 4
                skip[i] = (skip[i] shl 3) + b
            }
        }

        val extraData = byteArrayOf(
            version.toByte(), (version shr 8).toByte(),
            compression.toByte(), (compression shr 8).toByte(),
            flags.toByte(), (flags shr 8).toByte(),
        )
        val frames = List(count) { Frame(pos[it], size[it].toInt(), skip[it]) }
        return Header(sampleRate, channels, bits, extraData, blocksPerFrame, finalFrameBlocks, frames)
    }

    private fun writeIntLe(data: ByteArray, at: Int, value: Int) {
        for (i in 0 until 4) data[at + i] = (value shr (8 * i)).toByte()
    }

    private fun read(input: ExtractorInput, length: Int) =
        ParsableByteArray(length).also { input.readFully(it.data, 0, length) }

    private fun malformed(what: String) = IOException("Unsupported or malformed APE file: $what")

    private class Frame(val pos: Long, val size: Int, val skip: Int)

    private class Header(
        val sampleRate: Int,
        val channels: Int,
        val bits: Int,
        val extraData: ByteArray,
        val blocksPerFrame: Long,
        val finalFrameBlocks: Long,
        val frames: List<Frame>,
    ) {
        val totalBlocks = (frames.size - 1) * blocksPerFrame + finalFrameBlocks

        fun timeUs(frame: Int) = Util.sampleCountToDurationUs(frame * blocksPerFrame, sampleRate)

        /** The frame holding [timeUs]. */
        fun frameAt(timeUs: Long) =
            (Util.durationUsToSampleCount(timeUs, sampleRate) / blocksPerFrame).toInt().coerceIn(0, frames.lastIndex)

        fun format(): Format = Format.Builder()
            .setSampleMimeType(FfmpegFormats.AUDIO_APE)
            .setChannelCount(channels)
            .setSampleRate(sampleRate)
            .setInitializationData(listOf(extraData, byteArrayOf(bits.toByte())))
            .setMaxInputSize(PREFIX + frames.maxOf { it.size })
            .build()

        fun seekMap() = object : SeekMap {
            override fun isSeekable() = true

            override fun getDurationUs() = Util.sampleCountToDurationUs(totalBlocks, sampleRate)

            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
                val i = frameAt(timeUs)
                val point = SeekPoint(timeUs(i), frames[i].pos)
                return if (point.timeUs < timeUs && i < frames.lastIndex) {
                    SeekMap.SeekPoints(point, SeekPoint(timeUs(i + 1), frames[i + 1].pos))
                } else {
                    SeekMap.SeekPoints(point)
                }
            }
        }
    }

    private companion object {
        const val MAGIC = 0x2043414D // "MAC "
        const val MIN_VERSION = 3800
        const val MAX_VERSION = 3990

        /** The block count and bit offset FFmpeg's reader puts before each frame. */
        const val PREFIX = 8

        /** More frames than a real file has (days of audio): a bigger count is a broken header. */
        const val MAX_FRAMES = 1L shl 20

        const val FLAG_8_BIT = 1
        const val FLAG_HAS_PEAK_LEVEL = 4
        const val FLAG_24_BIT = 8
        const val FLAG_HAS_SEEK_ELEMENTS = 16
        const val FLAG_CREATE_WAV_HEADER = 32
    }
}

package com.example.audioplay.data

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.ParserException
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.ffmpeg.FfmpegFormats
import androidx.media3.extractor.BinarySearchSeeker
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import java.io.EOFException

/**
 * Reads WavPack (.wv) files for FFmpeg's WavPack decoder, which Media3 has no
 * reader for. As FFmpeg's own reader (libavformat/wvdec.c): the file is a run
 * of blocks, each with a 32-byte header giving its first sample's number;
 * one frame is the blocks from the one flagged initial to the one flagged
 * final (one block for mono or stereo, more for more channels), and goes to
 * the decoder whole. With no seek table, a seek searches the file for the
 * block holding the time, as Media3 does for FLAC.
 *
 * Not read: DSD audio in WavPack (rare; FFmpeg decodes it differently), and
 * the separate correction file (.wvc) of hybrid files, which play from the
 * .wv alone at its lossy quality.
 */
@UnstableApi
class WavPackExtractor : Extractor {

    private lateinit var output: ExtractorOutput
    private lateinit var track: TrackOutput
    private var stream: Stream? = null
    private var seeker: Seeker? = null
    private val head = ByteArray(HEADER_SIZE)
    private var frame = ByteArray(0)

    override fun sniff(input: ExtractorInput): Boolean {
        input.advancePeekPosition(peekId3Size(input))
        return input.peekFully(head, 0, HEADER_SIZE, /* allowEndOfInput = */ true) && Block.parse(head) != null
    }

    override fun init(output: ExtractorOutput) {
        this.output = output
        track = output.track(0, C.TRACK_TYPE_AUDIO)
        output.endTracks()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (input.position == 0L) input.skipFully(peekId3Size(input))
        val stream = stream ?: run {
            val read = readStream(input) ?: return Extractor.RESULT_END_OF_INPUT
            this.stream = read
            track.format(read.format())
            output.seekMap(read.seekMap(input.length))
            return Extractor.RESULT_CONTINUE
        }
        seeker?.takeIf { it.isSeeking }?.let { return it.handlePendingSeek(input, seekPosition) }

        // The next frame's first block, skipping blocks with no audio and the rest of a frame cut by a seek.
        val first = nextBlock(input) ?: return Extractor.RESULT_END_OF_INPUT
        if (first.samples == 0L || !first.initial) {
            return if (input.skipFully(first.size, /* allowEndOfInput = */ true)) Extractor.RESULT_CONTINUE else Extractor.RESULT_END_OF_INPUT
        }
        var size = 0
        var block = first
        while (true) {
            if (frame.size < size + block.size) frame = frame.copyOf(maxOf(size + block.size, frame.size * 2))
            // A cut-off file ends inside a block: that frame is left out, as in FFmpeg.
            if (!readFully(input, frame, size, block.size)) return Extractor.RESULT_END_OF_INPUT
            size += block.size
            if (block.final) break
            // A frame's next block follows straight on; anything else is a broken frame, left out.
            block = peekBlock(input)?.takeIf { it.blockIndex == first.blockIndex && !it.initial }
                ?: return Extractor.RESULT_CONTINUE
        }
        track.sampleData(ParsableByteArray(frame, size), size)
        track.sampleMetadata(stream.timeUs(first.blockIndex), C.BUFFER_FLAG_KEY_FRAME, size, 0, null)
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) {
        if (position != 0L) seeker?.setSeekTargetUs(timeUs)
    }

    override fun release() = Unit

    /** The first block with audio, whose flags give the format; the input is left at it. */
    private fun readStream(input: ExtractorInput): Stream? {
        while (true) {
            val block = nextBlock(input) ?: return null
            if (block.samples == 0L) {
                if (!input.skipFully(block.size, /* allowEndOfInput = */ true)) return null
                continue
            }
            if (block.flags and FLAG_DSD != 0L) throw ParserException.createForUnsupportedContainerFeature("WavPack DSD")
            var rate = RATES[((block.flags shr 23) and 0xF).toInt()]
            var channels = if (block.flags and FLAG_MONO != 0L) 1 else 2
            if (rate == CUSTOM_RATE || !(block.initial && block.final)) {
                // Custom rates and more than two channels are in the block's metadata, as FFmpeg reads them.
                val bytes = ByteArray(block.size)
                if (!peek(input, bytes)) return null
                val body = bytes.copyOfRange(HEADER_SIZE, bytes.size)
                val meta = metadata(body)
                meta.rate?.let { rate = it }
                if (!(block.initial && block.final)) channels = meta.channels ?: throw malformed("no channel count")
            }
            if (rate <= 0) throw malformed("no sample rate")
            return Stream(rate, channels, block.totalSamples, input.position, block.size)
        }
    }

    /**
     * The block at the input's position, or the next one after any bytes that
     * aren't one; the input is moved to it. Null at the end: the file's end,
     * or the APEv2 or ID3v1 tag after the audio.
     */
    private fun nextBlock(input: ExtractorInput): Block? {
        while (true) {
            if (!peek(input, head)) return null
            Block.parse(head)?.let { return it }
            if (head.startsWith(APE_TAG) || head.startsWith(ID3V1_TAG)) return null
            input.skipFully(1)
        }
    }

    /** Reads [length] bytes; false if the input ends first. */
    private fun readFully(input: ExtractorInput, into: ByteArray, offset: Int, length: Int): Boolean {
        var read = 0
        while (read < length) {
            val n = input.read(into, offset + read, length - read)
            if (n == C.RESULT_END_OF_INPUT) return false
            read += n
        }
        return true
    }

    /** The block at the input's position, if there is one there; the input isn't moved. */
    private fun peekBlock(input: ExtractorInput): Block? {
        return if (peek(input, head)) Block.parse(head) else null
    }

    /** The sample rate (sub-block 0x27) and channel count (0xD) in a block's metadata. */
    private fun metadata(body: ByteArray): Metadata {
        val data = ParsableByteArray(body)
        var rate: Int? = null
        var channels: Int? = null
        while (data.bytesLeft() >= 2) {
            val id = data.readUnsignedByte()
            var size = (if (id and 0x80 != 0) data.readLittleEndianUnsignedInt24() else data.readUnsignedByte()) shl 1
            if (id and 0x40 != 0) size--
            if (size < 0 || size > data.bytesLeft()) break
            val end = data.position + size + (if (id and 0x40 != 0) 1 else 0)
            when (id and 0x3F) {
                0x27 -> if (size >= 3) rate = data.readLittleEndianUnsignedInt24()
                0xD -> if (size >= 1) {
                    var count = data.readUnsignedByte()
                    if (size >= 6) {
                        data.skipBytes(1)
                        count = (count or ((data.readUnsignedByte() and 0xF) shl 8)) + 1
                    }
                    channels = count
                }
            }
            data.position = minOf(end, data.limit())
        }
        return Metadata(rate, channels)
    }

    private fun malformed(what: String) = ParserException.createForMalformedContainer("WavPack: $what", null)

    private class Metadata(val rate: Int?, val channels: Int?)

    /** A block's header. */
    private class Block(
        /** The block's size, header included. */
        val size: Int,
        val totalSamples: Long,
        val blockIndex: Long,
        val samples: Long,
        val flags: Long,
    ) {
        val initial get() = flags and FLAG_INITIAL != 0L
        val final get() = flags and FLAG_FINAL != 0L

        companion object {
            /** As FFmpeg's ff_wv_parse_header and its version check; null if these bytes aren't a block. */
            fun parse(bytes: ByteArray): Block? {
                val h = ParsableByteArray(bytes)
                if (h.readLittleEndianInt() != MAGIC) return null
                val chunkSize = h.readLittleEndianUnsignedInt()
                if (chunkSize < 24 || chunkSize > BLOCK_LIMIT) return null
                val version = h.readLittleEndianUnsignedShort()
                if (version !in MIN_VERSION..MAX_VERSION) return null
                h.skipBytes(2) // block index and total samples, upper bits (WavPack 5; FFmpeg ignores them too)
                val total = h.readLittleEndianUnsignedInt()
                val index = h.readLittleEndianUnsignedInt()
                val samples = h.readLittleEndianUnsignedInt()
                val flags = h.readLittleEndianUnsignedInt()
                return Block((chunkSize + 8).toInt(), total, index, samples, flags)
            }
        }
    }

    private inner class Stream(
        val sampleRate: Int,
        val channels: Int,
        /** Unknown ([UNKNOWN_TOTAL]) when the encoder couldn't tell, as when encoding from a pipe. */
        val totalSamples: Long,
        val firstBlock: Long,
        val firstBlockSize: Int,
    ) {
        fun timeUs(sample: Long) = Util.sampleCountToDurationUs(sample, sampleRate)

        fun format(): Format = Format.Builder()
            .setSampleMimeType(FfmpegFormats.AUDIO_WAVPACK)
            .setChannelCount(channels)
            .setSampleRate(sampleRate)
            .build()

        fun seekMap(length: Long): SeekMap {
            if (totalSamples == UNKNOWN_TOTAL) return SeekMap.Unseekable(C.TIME_UNSET)
            if (length == C.LENGTH_UNSET.toLong()) return SeekMap.Unseekable(timeUs(totalSamples))
            return Seeker(this, length).also { seeker = it }.seekMap
        }
    }

    /** Media3's binary search through the file, by the blocks' times. */
    private class Seeker(stream: Stream, length: Long) : BinarySearchSeeker(
        DefaultSeekTimestampConverter(),
        BlockSeeker(stream),
        stream.timeUs(stream.totalSamples),
        /* floorTimePosition = */ 0,
        /* ceilingTimePosition = */ stream.timeUs(stream.totalSamples),
        /* floorBytePosition = */ stream.firstBlock,
        /* ceilingBytePosition = */ length,
        /* approxBytesPerFrame = */ stream.firstBlockSize.toLong(),
        /* minimumSearchRange = */ HEADER_SIZE,
    ) {
        /** Finds a frame's first block at or after the input's position, and compares its time to the target. */
        private class BlockSeeker(private val stream: Stream) : TimestampSeeker {
            private val head = ByteArray(HEADER_SIZE)

            override fun searchForTimestamp(input: ExtractorInput, targetTimeUs: Long): TimestampSearchResult {
                val searchPosition = input.position
                var offset = 0
                while (true) {
                    if (!peek(input, head, offset)) return TimestampSearchResult.NO_TIMESTAMP_IN_RANGE_RESULT
                    val block = Block.parse(head)
                    if (block == null || !block.initial || block.samples == 0L) {
                        offset++
                        continue
                    }
                    val position = searchPosition + offset
                    val startUs = stream.timeUs(block.blockIndex)
                    return when {
                        targetTimeUs < startUs -> TimestampSearchResult.overestimatedResult(startUs, searchPosition)
                        targetTimeUs < stream.timeUs(block.blockIndex + block.samples) ->
                            TimestampSearchResult.targetFoundResult(position)
                        else -> TimestampSearchResult.underestimatedResult(startUs, position)
                    }
                }
            }
        }
    }

    private companion object {
        /**
         * Peeks [into]'s size in bytes, [skip] bytes on from the input's
         * position; false if the input ends first. The peek position is put back.
         */
        fun peek(input: ExtractorInput, into: ByteArray, skip: Int = 0): Boolean = try {
            input.advancePeekPosition(skip, /* allowEndOfInput = */ true) &&
                input.peekFully(into, 0, into.size, /* allowEndOfInput = */ true)
        } catch (_: EOFException) {
            false // it ended partway
        } finally {
            input.resetPeekPosition()
        }

        const val HEADER_SIZE = 32
        const val MAGIC = 0x6B707677 // "wvpk"
        const val MIN_VERSION = 0x402
        const val MAX_VERSION = 0x410
        const val BLOCK_LIMIT = 1_048_576L
        const val UNKNOWN_TOTAL = 0xFFFFFFFFL

        const val FLAG_MONO = 0x4L
        const val FLAG_INITIAL = 0x800L
        const val FLAG_FINAL = 0x1000L
        const val FLAG_DSD = 0x80000000L

        const val CUSTOM_RATE = -1
        val RATES = intArrayOf(
            6000, 8000, 9600, 11025, 12000, 16000, 22050, 24000,
            32000, 44100, 48000, 64000, 88200, 96000, 192000, CUSTOM_RATE,
        )

        val APE_TAG = "APETAGEX".toByteArray()
        val ID3V1_TAG = "TAG".toByteArray()

        fun ByteArray.startsWith(prefix: ByteArray) =
            size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
    }
}

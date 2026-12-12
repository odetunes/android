package com.example.audioplay.data

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableBitArray
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Ac3Util
import androidx.media3.extractor.ConstantBitrateSeekMap
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ForwardingExtractorOutput
import androidx.media3.extractor.ForwardingExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.ts.Ac3Extractor

/**
 * Media3's file readers, with raw AC-3 files (.ac3) made seekable, and the
 * app's own for Monkey's Audio (.ape) and WavPack (.wv). Used by the players
 * and by [FileDetails], so a song plays and measures the same way. A new one
 * each time: Media3 sets options on the factory it is given.
 */
@UnstableApi
fun extractorsFactory(): ExtractorsFactory = object : ForwardingExtractorsFactory(DefaultExtractorsFactory()) {
    override fun createExtractors(): Array<Extractor> = super.createExtractors().withOwn()

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
        super.createExtractors(uri, responseHeaders).withOwn()
}

/**
 * The app's readers first: each knows its file by its first bytes, where
 * Media3's MP3 reader, tried on any file, could take a few bytes of an APE or
 * WavPack frame for MP3.
 */
@UnstableApi
private fun Array<Extractor>.withOwn(): Array<Extractor> =
    arrayOf<Extractor>(ApeExtractor(), WavPackExtractor()) +
        map { if (it is Ac3Extractor) SeekableAc3Extractor(it) else it }

/**
 * The size of the ID3v2 tags at the input's position (as Media3's
 * readers, and FFmpeg's, skip them before a file's own start). The peek
 * position is put back to the read position.
 */
@UnstableApi
internal fun peekId3Size(input: ExtractorInput): Int {
    val header = ByteArray(ID3_HEADER)
    var size = 0
    while (input.peekFully(header, 0, ID3_HEADER, /* allowEndOfInput = */ true)) {
        val h = ParsableByteArray(header)
        if (h.readUnsignedInt24() != ID3_TAG) break
        h.skipBytes(3) // version, flags
        val tag = h.readSynchSafeInt()
        size += ID3_HEADER + tag
        if (!input.advancePeekPosition(tag, /* allowEndOfInput = */ true)) break
    }
    input.resetPeekPosition()
    return size
}

private const val ID3_HEADER = 10
private const val ID3_TAG = 0x494433 // "ID3"

/**
 * Media3 reads a raw AC-3 file as one endless stream: no length, and a seek
 * starts the song over. Its frames are all one size (a constant bitrate), so
 * a time is a byte offset, the way Media3 seeks MP3 and AAC (ADTS) files:
 * the first frame's header gives the bitrate, and with the file's size, the
 * length. Media3's reader still does the reading; this only gives it a seek
 * map and, since that reader counts time from 0 after every seek, moves its
 * samples to where the seek landed.
 */
@UnstableApi
private class SeekableAc3Extractor(private val ac3: Ac3Extractor) : Extractor {

    private lateinit var output: ExtractorOutput
    private var seekMapSent = false

    /** The time the reading started at: 0, or the last seek's. */
    private var startUs = 0L

    override fun sniff(input: ExtractorInput): Boolean = ac3.sniff(input)

    override fun init(output: ExtractorOutput) {
        this.output = output
        ac3.init(object : ForwardingExtractorOutput(output) {
            override fun track(id: Int, type: Int): TrackOutput = ShiftedTrack(super.track(id, type))

            // Media3's "unseekable" map; ours is sent on the first read, from the first frame.
            override fun seekMap(seekMap: SeekMap) = Unit
        })
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (!seekMapSent) {
            output.seekMap(seekMap(input))
            seekMapSent = true
        }
        return ac3.read(input, seekPosition)
    }

    override fun seek(position: Long, timeUs: Long) {
        startUs = timeUs
        ac3.seek(position, timeUs)
    }

    override fun release() = ac3.release()

    /** From the first frame in the file's start (after any ID3 tag); unseekable if there is none. */
    private fun seekMap(input: ExtractorInput): SeekMap {
        val length = input.length
        val id3 = peekId3Size(input)
        input.advancePeekPosition(id3)
        val start = input.position + id3
        val head = ByteArray(SEARCH_BYTES)
        var read = 0
        while (read < head.size) {
            val n = input.peek(head, read, head.size - read)
            if (n == C.RESULT_END_OF_INPUT) break
            read += n
        }
        input.resetPeekPosition()
        val frame = (0 until read - HEADER_BYTES).firstOrNull {
            head[it] == SYNC_0 && head[it + 1] == SYNC_1
        }
        if (length == C.LENGTH_UNSET.toLong() || frame == null) return SeekMap.Unseekable(C.TIME_UNSET)
        val info = Ac3Util.parseAc3SyncframeInfo(ParsableBitArray(head).apply { setPosition(frame * 8) })
        if (info.bitrate <= 0 || info.frameSize <= 0) return SeekMap.Unseekable(C.TIME_UNSET)
        return ConstantBitrateSeekMap(length, start + frame, info.bitrate, info.frameSize)
    }

    /** Media3's track, with each sample moved to after [startUs]. */
    private inner class ShiftedTrack(private val track: TrackOutput) : TrackOutput {
        override fun format(format: Format) = track.format(format)

        override fun durationUs(durationUs: Long) = track.durationUs(durationUs)

        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int =
            track.sampleData(input, length, allowEndOfInput, sampleDataPart)

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) =
            track.sampleData(data, length, sampleDataPart)

        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) =
            track.sampleMetadata(startUs + timeUs, flags, size, offset, cryptoData)
    }

    private companion object {
        /** How far into the file the first frame is looked for; Media3's own check looks as far. */
        const val SEARCH_BYTES = 8 * 1024

        /** Enough bytes after the sync word to read the header. */
        const val HEADER_BYTES = 16
        const val SYNC_0 = 0x0B.toByte()
        const val SYNC_1 = 0x77.toByte()
    }
}

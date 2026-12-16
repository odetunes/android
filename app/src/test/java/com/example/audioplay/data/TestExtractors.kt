package com.example.audioplay.data

import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.PositionHolder
import androidx.media3.test.utils.FakeExtractorInput
import androidx.media3.test.utils.FakeExtractorOutput
import androidx.media3.test.utils.FakeTrackOutput
import java.io.EOFException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** An extractor reading [bytes], as a player drives it, for the extractor tests. */
@UnstableApi
class ExtractorRun(
    val extractor: Extractor,
    bytes: ByteArray,
    unknownLength: Boolean = false,
    partialReads: Boolean = true,
) {
    val input: FakeExtractorInput = FakeExtractorInput.Builder()
        .setData(bytes)
        .setSimulateUnknownLength(unknownLength)
        .setSimulatePartialReads(partialReads)
        .build()
    val output = FakeExtractorOutput()
    private val holder = PositionHolder()

    init {
        extractor.init(output)
    }

    val track: FakeTrackOutput get() = output.trackOutputs[0]

    /** The format the extractor gave its track. */
    val format: Format get() = track.lastFormat!!

    /** Reads until the end of the input. */
    fun readAll(): ExtractorRun {
        while (readOnce() != Extractor.RESULT_END_OF_INPUT) Unit
        return this
    }

    /** Reads until the seek map is given (the extractor has read the file's header). */
    fun readHeader(): ExtractorRun {
        while (output.seekMap == null) check(readOnce() != Extractor.RESULT_END_OF_INPUT) { "ended before a seek map" }
        return this
    }

    /** Seeks to [timeUs] as a player does: to the seek map's point, then reads on from there. */
    fun seekTo(timeUs: Long): ExtractorRun {
        val point = output.seekMap!!.getSeekPoints(timeUs).first
        extractor.seek(point.position, timeUs)
        input.setPosition(point.position.toInt())
        return this
    }

    private fun readOnce(): Int {
        val result = extractor.read(input, holder)
        if (result == Extractor.RESULT_SEEK) input.setPosition(holder.position.toInt())
        return result
    }

    companion object {
        /**
         * Whether the extractor takes [bytes] for its own. A file ending
         * partway through what is looked at is not taken, as Media3's
         * sniffing takes an EOFException.
         */
        fun sniff(extractor: Extractor, bytes: ByteArray): Boolean = try {
            extractor.sniff(FakeExtractorInput.Builder().setData(bytes).build())
        } catch (_: EOFException) {
            false
        }
    }
}

/** Little-endian numbers and tags for the bytes of test files. */
object TestBytes {
    fun le16(value: Int): ByteArray = byteArrayOf(value.toByte(), (value shr 8).toByte())

    fun le32(value: Long): ByteArray = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value.toInt()).array()

    fun le32(value: Int): ByteArray = le32(value.toLong())

    /** An ID3v2 tag of [bodySize] bytes, as some tools put before a file's own start. */
    fun id3v2Tag(bodySize: Int): ByteArray =
        "ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, (bodySize shr 7).toByte(), (bodySize and 0x7F).toByte()) + ByteArray(bodySize)
}

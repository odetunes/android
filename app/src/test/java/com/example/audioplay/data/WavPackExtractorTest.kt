package com.example.audioplay.data

import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegFormats
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.TestBytes.id3v2Tag
import com.example.audioplay.data.TestBytes.le16
import com.example.audioplay.data.TestBytes.le32
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** WavPack files, made block by block: what goes to FFmpeg's decoder, and seeking. */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class WavPackExtractorTest {

    /** A block: its 32-byte header, then [body]. */
    private fun block(
        index: Long,
        samples: Long = PER_BLOCK,
        flags: Long = STEREO_44100,
        body: ByteArray = ByteArray(1000) { index.toByte() },
        total: Long = 3 * PER_BLOCK,
        version: Int = 0x410,
        size: Int = 24 + body.size,
    ): ByteArray = "wvpk".toByteArray() + le32(size) + le16(version) + byteArrayOf(0, 0) + le32(total) + le32(index) +
        le32(samples) + le32(flags) + le32(0) + body

    /** Three blocks of 0.1 s, one frame each. */
    private val blocks = List(3) { block(it * PER_BLOCK) }
    private val file = blocks.reduce(ByteArray::plus)

    private fun read(bytes: ByteArray, unknownLength: Boolean = false) = ExtractorRun(WavPackExtractor(), bytes, unknownLength).readAll()

    @Test
    fun `each block goes to the decoder whole, timed by its first sample`() {
        val run = read(file)
        assertEquals(3, run.track.sampleCount)
        blocks.forEachIndexed { i, b -> assertArrayEquals(b, run.track.getSampleData(i)) }
        assertEquals(listOf(0L, 100_000L, 200_000L), run.track.sampleTimesUs)
    }

    @Test
    fun `the format names FFmpeg's WavPack decoder with the rate and channels of the first block`() {
        val format = read(file).format
        assertEquals(FfmpegFormats.AUDIO_WAVPACK, format.sampleMimeType)
        assertEquals(44_100, format.sampleRate)
        assertEquals(2, format.channelCount)
        val mono = read(block(0, flags = STEREO_44100 or FLAG_MONO)).format
        assertEquals(1, mono.channelCount)
        val rate48 = read(block(0, flags = (10L shl 23) or INITIAL or FINAL)).format
        assertEquals(48_000, rate48.sampleRate)
    }

    @Test
    fun `a rate not in the table is read from the block's rate sub-block`() {
        // Sub-block 0x27 (odd size: flag 0x40), 2 words less one byte: the rate in 3 bytes, then padding.
        val rateBlock = byteArrayOf(0x67, 2) + byteArrayOf(0x50, 0xC3.toByte(), 0x00, 0) + ByteArray(20)
        val run = read(block(0, flags = (15L shl 23) or INITIAL or FINAL, body = rateBlock))
        assertEquals(50_000, run.format.sampleRate)
    }

    @Test
    fun `a custom rate without its sub-block is refused`() {
        assertParserException(block(0, flags = (15L shl 23) or INITIAL or FINAL))
    }

    @Test
    fun `with more than two channels, a frame is its blocks from initial to final, the count from the first`() {
        // Sub-block 0xD of 1 word: 6 channels and a channel mask.
        val channels = byteArrayOf(0x0D, 1, 6, 0x3F) + ByteArray(100)
        fun frame(index: Long) = listOf(
            block(index, flags = (9L shl 23) or INITIAL, body = channels),
            block(index, flags = 9L shl 23, body = ByteArray(100) { 1 }),
            block(index, flags = (9L shl 23) or FINAL, body = ByteArray(100) { 2 }),
        ).reduce(ByteArray::plus)
        val first = frame(0)
        val second = frame(PER_BLOCK)
        val run = read(first + second)
        assertEquals(6, run.format.channelCount)
        assertEquals(2, run.track.sampleCount)
        assertArrayEquals(first, run.track.getSampleData(0))
        assertArrayEquals(second, run.track.getSampleData(1))
        assertEquals(listOf(0L, 100_000L), run.track.sampleTimesUs)
    }

    @Test
    fun `a channel count over 256 is read from its longer sub-block`() {
        // Sub-block 0xD of 3 words: count less one in 12 bits (0x107 + 1 = 264), then a 3-byte mask.
        val channels = byteArrayOf(0x0D, 3, 0x07, 0, 0x01, 0, 0, 0) + ByteArray(20)
        val bytes = block(0, flags = (9L shl 23) or INITIAL, body = channels) + block(0, flags = (9L shl 23) or FINAL)
        assertEquals(264, read(bytes).format.channelCount)
    }

    @Test
    fun `a multi-channel first block without a channel count is refused`() {
        val bytes = block(0, flags = (9L shl 23) or INITIAL) + block(0, flags = (9L shl 23) or FINAL)
        assertParserException(bytes)
    }

    @Test
    fun `a frame missing its later blocks is left out, the frames after it kept`() {
        val broken = block(0, flags = (9L shl 23) or INITIAL, body = byteArrayOf(0x0D, 1, 6, 0x3F))
        val next = block(PER_BLOCK, flags = (9L shl 23) or INITIAL or FINAL)
        val run = read(broken + next)
        assertEquals(1, run.track.sampleCount)
        assertArrayEquals(next, run.track.getSampleData(0))
    }

    @Test
    fun `blocks with no audio, and bytes between blocks, are passed over`() {
        val metadataOnly = block(0, samples = 0, body = ByteArray(40))
        val run = read(metadataOnly + blocks[0] + "junk!".toByteArray() + blocks[1] + metadataOnly + blocks[2])
        assertEquals(3, run.track.sampleCount)
        assertArrayEquals(blocks[1], run.track.getSampleData(1))
        assertEquals(listOf(0L, 100_000L, 200_000L), run.track.sampleTimesUs)
    }

    @Test
    fun `an APE or ID3v1 tag after the audio ends it`() {
        val apeTag = "APETAGEX".toByteArray() + ByteArray(24)
        assertEquals(3, read(file + apeTag + block(9 * PER_BLOCK)).track.sampleCount)
        val id3v1 = "TAG".toByteArray() + ByteArray(125)
        assertEquals(3, read(file + id3v1).track.sampleCount)
    }

    @Test
    fun `an ID3v2 tag before the file is skipped`() {
        val bytes = id3v2Tag(20) + file
        assertTrue(ExtractorRun.sniff(WavPackExtractor(), bytes))
        assertEquals(3, read(bytes).track.sampleCount)
    }

    @Test
    fun `a file cut off inside a block plays the blocks before it`() {
        val run = read(file.copyOf(file.size - 500))
        assertEquals(2, run.track.sampleCount)
    }

    @Test
    fun `a file of only metadata blocks has no audio`() {
        val run = ExtractorRun(WavPackExtractor(), block(0, samples = 0)).readAll()
        assertEquals(null, run.output.seekMap)
    }

    @Test
    fun `the length comes from the total samples, and the file is seekable`() {
        val seekMap = ExtractorRun(WavPackExtractor(), file).readHeader().output.seekMap!!
        assertTrue(seekMap.isSeekable)
        assertEquals(300_000L, seekMap.durationUs)
    }

    @Test
    fun `an unknown total, or an unknown file size, can't be seeked`() {
        val unknownTotal = List(3) { block(it * PER_BLOCK, total = 0xFFFFFFFFL) }.reduce(ByteArray::plus)
        val noTotal = ExtractorRun(WavPackExtractor(), unknownTotal).readHeader().output.seekMap!!
        assertFalse(noTotal.isSeekable)
        assertEquals(C.TIME_UNSET, noTotal.durationUs)
        // Still plays through.
        assertEquals(3, read(unknownTotal).track.sampleCount)

        val noLength = ExtractorRun(WavPackExtractor(), file, unknownLength = true).readHeader().output.seekMap!!
        assertFalse(noLength.isSeekable)
        assertEquals(300_000L, noLength.durationUs)
    }

    @Test
    fun `a seek finds the block holding the time`() {
        val many = List(20) { block(it * PER_BLOCK, total = 20 * PER_BLOCK) }
        val run = ExtractorRun(WavPackExtractor(), many.reduce(ByteArray::plus)).readHeader()
        run.seekTo(1_250_000).readAll()
        assertEquals(1_200_000L, run.track.getSampleTimeUs(0))
        assertArrayEquals(many[12], run.track.getSampleData(0))
        assertEquals(8, run.track.sampleCount)
    }

    @Test
    fun `a seek to the start plays from the first block`() {
        val run = ExtractorRun(WavPackExtractor(), file).readAll()
        run.extractor.seek(0, 0)
        run.input.setPosition(0)
        run.readAll()
        assertEquals(6, run.track.sampleCount)
        assertEquals(0L, run.track.getSampleTimeUs(3))
    }

    @Test
    fun `DSD audio in WavPack is refused`() {
        assertParserException(block(0, flags = STEREO_44100 or 0x80000000L))
    }

    @Test
    fun `only WavPack blocks of the versions FFmpeg decodes are taken`() {
        assertTrue(ExtractorRun.sniff(WavPackExtractor(), file))
        assertTrue(ExtractorRun.sniff(WavPackExtractor(), block(0, version = 0x402)))
        assertFalse(ExtractorRun.sniff(WavPackExtractor(), block(0, version = 0x401)))
        assertFalse(ExtractorRun.sniff(WavPackExtractor(), block(0, version = 0x411)))
        assertFalse(ExtractorRun.sniff(WavPackExtractor(), block(0, size = 23)))
        assertFalse(ExtractorRun.sniff(WavPackExtractor(), block(0, size = 2_000_000)))
        assertFalse(ExtractorRun.sniff(WavPackExtractor(), "MAC ".toByteArray() + ByteArray(100)))
        assertFalse(ExtractorRun.sniff(WavPackExtractor(), "wvpk".toByteArray()))
    }

    private fun assertParserException(bytes: ByteArray) {
        try {
            read(bytes)
            fail("read a file it can't decode")
        } catch (_: ParserException) {
        }
    }

    private companion object {
        const val PER_BLOCK = 4_410L
        const val INITIAL = 0x800L
        const val FINAL = 0x1000L
        const val FLAG_MONO = 0x4L
        const val STEREO_44100 = (9L shl 23) or INITIAL or FINAL
    }
}

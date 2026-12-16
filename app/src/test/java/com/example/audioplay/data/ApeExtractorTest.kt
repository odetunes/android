package com.example.audioplay.data

import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.ffmpeg.FfmpegFormats
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.TestBytes.id3v2Tag
import com.example.audioplay.data.TestBytes.le16
import com.example.audioplay.data.TestBytes.le32
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** Monkey's Audio files, made byte by byte: what goes to FFmpeg's decoder, and seeking. */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class ApeExtractorTest {

    private val rate = 44_100

    /** Three frames of 100 bytes, each filled with its number. */
    private val frames = List(3) { i -> ByteArray(100) { (i + 1).toByte() } }

    /**
     * A Monkey's Audio file from version 3.98 on: descriptor, header, seek
     * table, then [audio], whose frames start at [starts].
     */
    private fun ape(
        audio: ByteArray = frames.reduce(ByteArray::plus),
        starts: List<Int> = frames.indices.map { it * 100 },
        version: Int = 3990,
        totalFrames: Int = starts.size,
        tableEntries: Int = starts.size,
        channels: Int = 2,
        bits: Int = 16,
        sampleRate: Int = rate,
        blocksPerFrame: Int = 4096,
        finalFrameBlocks: Int = 1000,
    ): ByteArray {
        val first = 52 + 24 + tableEntries * 4
        val descriptor = "MAC ".toByteArray() + le16(version) + le16(0) + le32(52) + le32(24) + le32(tableEntries * 4) +
            le32(0) + le32(audio.size) + le32(0) + le32(0) + ByteArray(16)
        val header = le16(COMPRESSION) + le16(0) + le32(blocksPerFrame) + le32(finalFrameBlocks) + le32(totalFrames) +
            le16(bits) + le16(channels) + le32(sampleRate)
        val table = (0 until tableEntries).map { le32(first + (starts.getOrNull(it) ?: 0)) }.fold(ByteArray(0), ByteArray::plus)
        return descriptor + header + table + audio
    }

    /** What the decoder gets for a frame: its block count and bit offset, then its bytes. */
    private fun sample(blocks: Int, skip: Int, bytes: ByteArray) = le32(blocks) + le32(skip) + bytes

    private fun timeUs(blocks: Long) = Util.sampleCountToDurationUs(blocks, rate)

    @Test
    fun `each frame goes to the decoder with its block count, the last one's its own`() {
        val run = ExtractorRun(ApeExtractor(), ape()).readAll()
        assertEquals(3, run.track.sampleCount)
        assertArrayEquals(sample(4096, 0, frames[0]), run.track.getSampleData(0))
        assertArrayEquals(sample(4096, 0, frames[1]), run.track.getSampleData(1))
        assertArrayEquals(sample(1000, 0, frames[2]), run.track.getSampleData(2))
        assertEquals(listOf(0L, timeUs(4096), timeUs(8192)), run.track.sampleTimesUs)
    }

    @Test
    fun `the format names FFmpeg's APE decoder, with the version, compression and bits it needs`() {
        val format = ExtractorRun(ApeExtractor(), ape(bits = 24, channels = 1, sampleRate = 96_000)).readHeader().format
        assertEquals(FfmpegFormats.AUDIO_APE, format.sampleMimeType)
        assertEquals(1, format.channelCount)
        assertEquals(96_000, format.sampleRate)
        assertArrayEquals(le16(3990) + le16(COMPRESSION) + le16(0), format.initializationData[0])
        assertArrayEquals(byteArrayOf(24), format.initializationData[1])
        assertEquals(8 + 100, format.maxInputSize)
    }

    @Test
    fun `the length counts every block, the last frame's fewer`() {
        val seekMap = ExtractorRun(ApeExtractor(), ape()).readHeader().output.seekMap!!
        assertTrue(seekMap.isSeekable)
        assertEquals(timeUs(2 * 4096L + 1000), seekMap.durationUs)
    }

    @Test
    fun `frames that overlap by a few bytes each get their own start, with its bit offset`() {
        // Frame 1 starts 2 bytes past a 4-byte step: it is read from the step, 2 bytes in.
        val audio = ByteArray(300) { it.toByte() }
        val run = ExtractorRun(ApeExtractor(), ape(audio = audio, starts = listOf(0, 102, 200))).readAll()
        assertEquals(3, run.track.sampleCount)
        assertArrayEquals(sample(4096, 0, audio.copyOfRange(0, 104)), run.track.getSampleData(0))
        assertArrayEquals(sample(4096, 2, audio.copyOfRange(100, 200)), run.track.getSampleData(1))
        assertArrayEquals(sample(1000, 0, audio.copyOfRange(200, 300)), run.track.getSampleData(2))
    }

    @Test
    fun `an ID3v2 tag before the file is skipped, the seek table counting from after it`() {
        val bytes = id3v2Tag(20) + ape()
        assertTrue(ExtractorRun.sniff(ApeExtractor(), bytes))
        val run = ExtractorRun(ApeExtractor(), bytes).readAll()
        assertEquals(3, run.track.sampleCount)
        assertArrayEquals(sample(4096, 0, frames[1]), run.track.getSampleData(1))
    }

    @Test
    fun `a file from before version 3_98 is read, its WAV header and peak level skipped`() {
        val wavHeader = ByteArray(44) { 0x57 }
        // 24-bit, peak level present: 3.95's header, then the peak level, the WAV header and the seek table.
        val flags = 8 or 4
        val first = 32 + 4 + 44 + 3 * 4
        val header = "MAC ".toByteArray() + le16(3950) + le16(COMPRESSION) + le16(flags) + le16(2) + le32(rate) +
            le32(44) + le32(0) + le32(3) + le32(500) + le32(0)
        val table = (0 until 3).map { le32(first + it * 100) }.reduce(ByteArray::plus)
        val bytes = header + wavHeader + table + frames.reduce(ByteArray::plus)
        val run = ExtractorRun(ApeExtractor(), bytes).readAll()
        assertArrayEquals(byteArrayOf(24), run.format.initializationData[1])
        assertEquals(3, run.track.sampleCount)
        // 3.95 frames hold 73728 * 4 blocks.
        assertArrayEquals(sample(294_912, 0, frames[0]), run.track.getSampleData(0))
        assertArrayEquals(sample(500, 0, frames[2]), run.track.getSampleData(2))
    }

    @Test
    fun `a file cut off inside a frame plays what there is, then ends`() {
        val whole = ape()
        val cut = whole.copyOf(whole.size - 160) // inside frame 1
        val run = ExtractorRun(ApeExtractor(), cut).readAll()
        assertEquals(2, run.track.sampleCount)
        assertArrayEquals(sample(4096, 0, frames[0]), run.track.getSampleData(0))
        assertArrayEquals(sample(4096, 0, frames[1].copyOf(40)), run.track.getSampleData(1))
    }

    @Test
    fun `a file with its header but no audio gives no samples`() {
        val whole = ape()
        val run = ExtractorRun(ApeExtractor(), whole.copyOf(whole.size - 300)).readAll()
        assertEquals(0, run.track.sampleCount)
    }

    @Test
    fun `a seek goes to the frame holding the time`() {
        val run = ExtractorRun(ApeExtractor(), ape()).readHeader()
        val points = run.output.seekMap!!.getSeekPoints(timeUs(5000))
        assertEquals(timeUs(4096), points.first.timeUs)
        assertEquals(timeUs(8192), points.second.timeUs)
        assertEquals(points.first.position + 100, points.second.position)
        // At the start: the first frame alone.
        val start = run.output.seekMap!!.getSeekPoints(0)
        assertEquals(start.first, start.second)

        run.seekTo(timeUs(5000)).readAll()
        assertEquals(listOf(timeUs(4096), timeUs(8192)), run.track.sampleTimesUs)
        assertArrayEquals(sample(4096, 0, frames[1]), run.track.getSampleData(0))
    }

    @Test
    fun `a seek past the end lands on the last frame, and back to the start plays from the first`() {
        val run = ExtractorRun(ApeExtractor(), ape()).readHeader()
        assertEquals(timeUs(8192), run.output.seekMap!!.getSeekPoints(60_000_000).first.timeUs)
        run.readAll()
        val before = run.track.sampleCount
        run.extractor.seek(0, 0)
        run.input.setPosition(0)
        run.readAll()
        // Back at the start, the header isn't read again: the frames follow on.
        assertEquals(before + 3, run.track.sampleCount)
        assertEquals(0L, run.track.getSampleTimeUs(before))
    }

    @Test
    fun `only Monkey's Audio files of the versions FFmpeg decodes are taken`() {
        assertTrue(ExtractorRun.sniff(ApeExtractor(), ape()))
        assertTrue(ExtractorRun.sniff(ApeExtractor(), ape(version = 3800)))
        assertFalse(ExtractorRun.sniff(ApeExtractor(), ape(version = 3790)))
        assertFalse(ExtractorRun.sniff(ApeExtractor(), ape(version = 3991)))
        assertFalse(ExtractorRun.sniff(ApeExtractor(), "fLaC".toByteArray() + ByteArray(100)))
        assertFalse(ExtractorRun.sniff(ApeExtractor(), "MAC".toByteArray()))
        assertFalse(ExtractorRun.sniff(ApeExtractor(), ByteArray(0)))
    }

    @Test
    fun `a header FFmpeg can't decode is refused, not offered to the decoder`() {
        assertMalformed(ape(totalFrames = 0, tableEntries = 0, starts = emptyList()))
        assertMalformed(ape(totalFrames = 3, tableEntries = 2, starts = listOf(0, 100)))
        assertMalformed(ape(channels = 3))
        assertMalformed(ape(channels = 0))
        assertMalformed(ape(bits = 12))
        assertMalformed(ape(sampleRate = 0))
        assertMalformed(ape(blocksPerFrame = 0))
        assertMalformed(ape(version = 3700))
        // Frames out of order: a frame of no bytes.
        assertMalformed(ape(starts = listOf(0, 200, 100)))
    }

    private fun assertMalformed(bytes: ByteArray) {
        try {
            ExtractorRun(ApeExtractor(), bytes).readAll()
            fail("read a malformed file")
        } catch (_: IOException) {
        }
    }

    private companion object {
        const val COMPRESSION = 2000
    }
}

package com.example.audioplay.data

import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.ts.Ac3Extractor
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.TestBytes.id3v2Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Which reader takes which file, and raw AC-3 files made seekable. */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class ExtractorsTest {

    /**
     * A raw AC-3 file of [count] frames: 48 kHz stereo at 64 kbit/s, so 256
     * bytes and 32 ms a frame.
     */
    private fun ac3(count: Int = 10): ByteArray {
        val frame = ByteArray(256).also {
            it[0] = 0x0B
            it[1] = 0x77
            it[4] = 0x08 // 48 kHz, frame size code 8: 64 kbit/s
            it[5] = 0x40 // bitstream id 8: AC-3
            it[6] = 0x40 // stereo
        }
        return List(count) { frame }.reduce(ByteArray::plus)
    }

    @Test
    fun `the app's own readers come first, then Media3's with AC-3 made seekable`() {
        for (extractors in listOf(extractorsFactory().createExtractors(), extractorsFactory().createExtractors(android.net.Uri.parse("file:///a.ape"), emptyMap()))) {
            assertTrue(extractors[0] is ApeExtractor)
            assertTrue(extractors[1] is WavPackExtractor)
            assertFalse(extractors.any { it is Ac3Extractor })
            assertTrue(extractors.any { it is FlacExtractor })
            assertTrue(extractors.any { it is Mp3Extractor })
        }
    }

    @Test
    fun `each factory call gives new readers`() {
        val first = extractorsFactory().createExtractors()
        val second = extractorsFactory().createExtractors()
        assertFalse(first[0] === second[0])
    }

    @Test
    fun `a raw AC-3 file is taken by the AC-3 reader alone of the app's`() {
        val extractors = extractorsFactory().createExtractors()
        assertFalse(ExtractorRun.sniff(extractors[0], ac3()))
        assertFalse(ExtractorRun.sniff(extractors[1], ac3()))
        assertEquals(1, extractors.count { it.javaClass.simpleName == "SeekableAc3Extractor" && ExtractorRun.sniff(it, ac3()) })
    }

    @Test
    fun `a raw AC-3 file has a length and seeks by its constant bitrate`() {
        val run = ExtractorRun(seekableAc3(), ac3()).readAll()
        val seekMap = run.output.seekMap!!
        assertTrue(seekMap.isSeekable)
        assertEquals(320_000L, seekMap.durationUs)
        assertEquals(10, run.track.sampleCount)
        assertEquals((0 until 10).map { it * 32_000L }, run.track.sampleTimesUs)
        val point = seekMap.getSeekPoints(160_000).first
        assertEquals(1_280L, point.position)
        assertEquals(160_000L, point.timeUs)
    }

    @Test
    fun `after a seek in a raw AC-3 file, its samples are timed from where it landed`() {
        val run = ExtractorRun(seekableAc3(), ac3()).readHeader()
        // The first read may have given a few samples already.
        val before = run.track.sampleCount
        run.seekTo(160_000).readAll()
        assertEquals((5 until 10).map { it * 32_000L }, run.track.sampleTimesUs.drop(before))
    }

    @Test
    fun `a raw AC-3 file after an ID3v2 tag is measured from its first frame`() {
        val run = ExtractorRun(seekableAc3(), id3v2Tag(20) + ac3()).readAll()
        assertEquals(320_000L, run.output.seekMap!!.durationUs)
        assertEquals(30L + 1_280L, run.output.seekMap!!.getSeekPoints(160_000).first.position)
    }

    @Test
    fun `a raw AC-3 file of unknown size plays but can't be seeked`() {
        val run = ExtractorRun(seekableAc3(), ac3(), unknownLength = true).readAll()
        assertFalse(run.output.seekMap!!.isSeekable)
        assertEquals(10, run.track.sampleCount)
    }

    private fun seekableAc3() = extractorsFactory().createExtractors().single { it.javaClass.simpleName == "SeekableAc3Extractor" }
}

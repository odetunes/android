package com.example.audioplay.data

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.amr.AmrExtractor
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.ts.Ac3Extractor
import androidx.media3.extractor.ts.AdtsExtractor
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.TestBytes.id3v2Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Which reader takes which file, and a raw AC-3 file through the whole
 * chain: Media3's AC-3 reader inside the app's IndexedExtractor, which notes
 * where frames are as it reads and seeks to them.
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class ExtractorsTest {

    /**
     * A raw AC-3 file of [count] frames: 48 kHz stereo at 64 kbit/s, so 256
     * bytes, 1,536 samples and 32 ms a frame. Points are noted at frame 0 and
     * then about once a second: frames 32, 64 and 96.
     */
    private fun ac3(count: Int = 100): ByteArray {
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
    fun `the app's own readers come first, then Media3's, with MP3, AAC, AC-3, AMR and Matroska indexed as they play`() {
        for (extractors in listOf(extractorsFactory().createExtractors(), extractorsFactory().createExtractors(android.net.Uri.parse("file:///a.ape"), emptyMap()))) {
            assertTrue(extractors[0] is ApeExtractor)
            assertTrue(extractors[1] is WavPackExtractor)
            assertFalse(extractors.any { it is Mp3Extractor || it is AdtsExtractor || it is Ac3Extractor || it is AmrExtractor || it is MatroskaExtractor })
            assertEquals(5, extractors.count { it is IndexedExtractor })
            assertTrue(extractors.any { it is FlacExtractor })
        }
    }

    @Test
    fun `each factory call gives new readers`() {
        val first = extractorsFactory().createExtractors()
        val second = extractorsFactory().createExtractors()
        assertFalse(first[0] === second[0])
    }

    @Test
    fun `a raw AC-3 file is taken by the AC-3 reader, not the app's own`() {
        val extractors = extractorsFactory().createExtractors()
        assertFalse(ExtractorRun.sniff(extractors[0], ac3()))
        assertFalse(ExtractorRun.sniff(extractors[1], ac3()))
        assertTrue(ExtractorRun.sniff(indexedAc3(), ac3()))
    }

    @Test
    fun `a raw AC-3 file has its exact length and seeks to its own frames`() {
        val run = ExtractorRun(indexedAc3(), ac3()).readAll()
        val seekMap = run.output.seekMap!!
        assertTrue(seekMap.isSeekable)
        assertEquals(3_200_000L, seekMap.durationUs)
        assertEquals(100, run.track.sampleCount)
        assertEquals((0 until 100).map { it * 32_000L }, run.track.sampleTimesUs)
        // The last point at or before the time asked for.
        val point = seekMap.getSeekPoints(1_500_000).first
        assertEquals(32 * 256L, point.position)
        assertEquals(1_024_000L, point.timeUs)
    }

    @Test
    fun `the library's length is the file's length`() {
        val run = ExtractorRun(indexedAc3(lengthUs = 3_250_000), ac3()).readAll()
        assertEquals(3_250_000L, run.output.seekMap!!.durationUs)
    }

    @Test
    fun `after a seek in a raw AC-3 file, its samples are timed from the frame it landed on`() {
        val run = ExtractorRun(indexedAc3(), ac3()).readHeader()
        // The first read may have given a few samples already.
        val before = run.track.sampleCount
        // Media3 passes the time asked for (2.5 s), not the point's (2.048 s).
        run.seekTo(2_500_000).readAll()
        assertEquals((64 until 100).map { it * 32_000L }, run.track.sampleTimesUs.drop(before))
    }

    @Test
    fun `a raw AC-3 file after an ID3v2 tag is measured from its first frame`() {
        val run = ExtractorRun(indexedAc3(), id3v2Tag(20) + ac3()).readAll()
        val seekMap = run.output.seekMap!!
        assertEquals(3_200_000L, seekMap.durationUs)
        assertEquals(30L, seekMap.getSeekPoints(0).first.position)
        assertEquals(30L + 32 * 256L, seekMap.getSeekPoints(1_500_000).first.position)
    }

    @Test
    fun `a raw AC-3 file of unknown size plays in full and seeks to the frames read`() {
        val run = ExtractorRun(indexedAc3(), ac3(), unknownLength = true).readAll()
        assertEquals(100, run.track.sampleCount)
        val seekMap = run.output.seekMap!!
        assertTrue(seekMap.isSeekable)
        assertEquals(32 * 256L, seekMap.getSeekPoints(1_500_000).first.position)
    }

    /** The factory's AC-3 reader: Media3's, in its place in the list, after the app's two. */
    private fun indexedAc3(lengthUs: Long = C.TIME_UNSET): Extractor {
        val at = DefaultExtractorsFactory().createExtractors().indexOfFirst { it is Ac3Extractor }
        return extractorsFactory(lengthUs).createExtractors()[at + 2].also { assertTrue(it is IndexedExtractor) }
    }
}

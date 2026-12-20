package com.example.audioplay.data

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexedExtractorTest {

    @Test
    fun `playing from the start opens the file once, times samples exactly, and notes a point a second`() {
        val run = Harness(frames(200))
        run.readAll()
        assertEquals(listOf(0L), run.opens)
        assertEquals((0 until 200).map(::frameUs), run.samples)
        val map = run.maps.single()
        assertTrue(map.isSeekable)
        val point = map.getSeekPoints(5_000_000).first
        assertTrue(point.timeUs in 4_000_001..5_000_000)
        assertEquals(frameAt(point.timeUs) * FRAME, point.position)
    }

    @Test
    fun `a seek to a time already read starts at the point before it, its first sample at the point's time`() {
        val run = Harness(frames(400))
        run.read(300)
        val point = run.seekTo(3_500_000)
        assertTrue(point.timeUs in 2_500_001..3_500_000)
        run.read(2)
        // The reader counts from 0 after a seek; its samples get the point's time and on.
        assertEquals(listOf(point.timeUs, point.timeUs + frameUs(1)), run.samples.takeLast(2))
    }

    @Test
    fun `a seek past the points read goes to the last one, from which the reader reads on, noting more`() {
        // 600 KB: the first points reach some 20 s, as far as they're read ahead.
        val run = Harness(frames(2000))
        run.read(10)
        val last = run.maps.single().getSeekPoints(Long.MAX_VALUE).first
        assertTrue(last.timeUs < 25_000_000)
        val point = run.seekTo(40_000_000)
        assertEquals(last, point)
        run.read(1)
        assertEquals(point.timeUs, run.samples.last())
        run.readAll()
        assertTrue(run.maps.last().getSeekPoints(40_000_000).first.timeUs in 39_000_001..40_000_000)
        assertEquals(listOf(0L, last.position), run.opens)
    }

    @Test
    fun `the length is the library's when known`() {
        val run = Harness(frames(200), lengthUs = 123_000_000)
        run.readAll()
        assertEquals(123_000_000L, run.maps.single().durationUs)
    }

    @Test
    fun `without the library's length, Media3's is used until the end is read, then the exact one`() {
        // Longer than is read ahead.
        val run = Harness(frames(2000))
        run.read(5)
        assertEquals(MEDIA3_LENGTH_US, run.maps.single().durationUs)
        run.readAll()
        assertEquals(2, run.maps.size)
        assertSame(run.maps[0], run.maps[1])
        assertEquals(frameUs(2000), run.maps[1].durationUs)
    }

    @Test
    fun `a file read to its end before the map is sent has its exact length from the start`() {
        val run = Harness(frames(200))
        run.readAll()
        assertEquals(frameUs(200), run.maps.single().durationUs)
    }

    @Test
    fun `a file with no frames of its kind gets Media3's map, with the library's length where it has none`() {
        val run = Harness(ByteArray(30_000) { 7 }, media3Map = SeekMap.Unseekable(C.TIME_UNSET), lengthUs = 5_000_000)
        run.readAll()
        val map = run.maps.single()
        assertFalse(map.isSeekable)
        assertEquals(5_000_000L, map.durationUs)
    }

    @Test
    fun `Media3's map is kept as it is for a kind whose own index is exact`() {
        val own = FakeIndex(durationUs = 9_000_000)
        val run = Harness(frames(200), media3Map = own, lengthUs = 8_999_000, ownIndexIsExact = true)
        run.readAll()
        assertSame(own, run.maps.single())
    }

    @Test
    fun `a map the reader sends before reading, as Media3's AC-3 reader does, waits for the first points`() {
        val run = Harness(frames(200), media3Map = SeekMap.Unseekable(C.TIME_UNSET), mapAtInit = true)
        assertTrue(run.maps.isEmpty())
        run.read(1)
        val map = run.maps.single()
        assertTrue(map.isSeekable)
        assertEquals(frameUs(200), map.durationUs)
        val point = run.seekTo(3_500_000)
        assertTrue(point.timeUs in 2_500_001..3_500_000)
        run.read(1)
        assertEquals(point.timeUs, run.samples.last())
    }

    @Test
    fun `a reader that reads past the points in one go stops their noting, its samples still timed exactly`() {
        val run = Harness(frames(2000), chunk = 1000 * FRAME)
        run.readAll()
        assertEquals((0 until 2000).map(::frameUs), run.samples)
        assertTrue(run.maps.single().getSeekPoints(Long.MAX_VALUE).first.timeUs < 25_000_000)
    }

    @Test
    fun `a tag at the start is stepped over for the reader, the first point after it`() {
        val tag = id3(5000)
        val run = Harness(tag + frames(200))
        run.read(1)
        assertEquals(tag.size.toLong(), run.firstReadFrom)
        assertEquals(tag.size.toLong(), run.maps.single().getSeekPoints(0).first.position)
    }

    @Test
    fun `the points start where the reader's sniff left the input, as Media3's MP3 reader steps past the tag`() {
        val tag = id3(5000)
        val run = Harness(tag + frames(200), sniffSkips = tag.size)
        run.readAll()
        assertEquals(listOf(0L), run.opens)
        assertEquals(tag.size.toLong(), run.maps.single().getSeekPoints(0).first.position)
    }

    @Test
    fun `a read started over from the start keeps the points and starts the times at the reader's own`() {
        val run = Harness(frames(200))
        run.read(3)
        run.startOver()
        run.read(2)
        assertEquals(listOf(0L, frameUs(1)), run.samples.takeLast(2))
        assertEquals(0L, run.maps.single().getSeekPoints(0).first.position)
    }

    @Test
    fun `the first bytes are the file's own even when the sniff steps past them`() {
        // As Media3's AMR reader steps past its mark.
        val mark = "#!AMR-WB\n".toByteArray()
        var head = ByteArray(0)
        Harness(mark + ByteArray(100), sniffSkips = mark.size, newScanner = { head = it; FrameScanner(AdtsFrames) }).read(1)
        assertArrayEquals(mark, head.copyOf(mark.size))
    }

    @Test
    fun `the first bytes come after any ID3 tag, sniffed or not`() {
        val mark = "#!AMR\n".toByteArray()
        for (sniff in listOf(true, false)) {
            var head = ByteArray(0)
            Harness(id3(20) + mark + ByteArray(100), sniff = sniff, newScanner = { head = it; FrameScanner(AdtsFrames) }).read(1)
            assertArrayEquals(mark, head.copyOf(mark.size))
        }
    }

    @Test
    fun `a file cut off inside its ID3 tag is read without an error`() {
        val run = Harness(id3(1000).copyOf(40), media3Map = SeekMap.Unseekable(C.TIME_UNSET))
        run.readAll()
        assertFalse(run.maps.single().isSeekable)
    }

    @Test
    fun `ID3 size counts every tag in a row, with sizes of 7-bit bytes`() {
        val file = id3(300) + id3(5) + ByteArray(50) { 7 }
        assertEquals(310 + 15, peekId3Size(input(file)))
    }

    @Test
    fun `ID3 size is 0 without a tag, and a tag running past the end counts in full`() {
        assertEquals(0, peekId3Size(input(ByteArray(50) { 7 })))
        assertEquals(1010, peekId3Size(input(id3(1000).copyOf(40))))
    }

    /**
     * Drives an [IndexedExtractor] as Media3's loader does: sniff, read,
     * reopen the file at a seek, and records what it gives.
     */
    private class Harness(
        private val file: ByteArray,
        media3Map: SeekMap = SeekMap.Unseekable(MEDIA3_LENGTH_US),
        sniffSkips: Int = 0,
        chunk: Int = FRAME,
        lengthUs: Long = C.TIME_UNSET,
        ownIndexIsExact: Boolean = false,
        sniff: Boolean = true,
        mapAtInit: Boolean = false,
        newScanner: (ByteArray) -> IndexScanner = { FrameScanner(AdtsFrames) },
    ) {
        val opens = mutableListOf<Long>()
        val maps = mutableListOf<SeekMap>()
        val samples = mutableListOf<Long>()
        var firstReadFrom = -1L
        private val reader = FakeReader(media3Map, sniffSkips, chunk, mapAtInit) { if (firstReadFrom < 0) firstReadFrom = it }
        private val extractor = IndexedExtractor(reader, lengthUs, retime = true, ownIndexIsExact, newScanner)
        private var input: ExtractorInput
        private val holder = PositionHolder()
        private var ended = false

        init {
            extractor.init(FakeOutput(maps, samples))
            input = open(0)
            if (sniff) {
                check(extractor.sniff(input))
                input.resetPeekPosition()
            }
        }

        /** Reads until [count] more samples are out, or the end. */
        fun read(count: Int) {
            val until = samples.size.toLong() + count
            while (!ended && samples.size < until) {
                when (extractor.read(input, holder)) {
                    Extractor.RESULT_SEEK -> input = open(holder.position)
                    Extractor.RESULT_END_OF_INPUT -> ended = true
                }
            }
        }

        fun readAll() = read(Int.MAX_VALUE)

        /** Seeks as Media3 does: to the map's point, with the time sought. */
        fun seekTo(timeUs: Long): SeekPoint {
            val point = maps.last().getSeekPoints(timeUs).first
            extractor.seek(point.position, timeUs)
            input = open(point.position)
            ended = false
            return point
        }

        /** As Media3 restarts a load before the player is ready. */
        fun startOver() {
            extractor.seek(0, 0)
            input = open(0)
            ended = false
        }

        private fun open(position: Long): ExtractorInput {
            opens += position
            return input(file, position)
        }
    }

    /**
     * A reader as Media3's AAC and AC-3 ones: [chunk] bytes a read, a sample
     * a frame, timed from 0 after a seek with each frame's length rounded
     * down to a µs; its map sent on its first read, or from [init] as
     * Media3's AC-3 reader does when [mapAtInit].
     */
    private class FakeReader(
        private val map: SeekMap,
        private val sniffSkips: Int,
        private val chunk: Int,
        private val mapAtInit: Boolean,
        private val onRead: (Long) -> Unit,
    ) : Extractor {
        private lateinit var output: ExtractorOutput
        private lateinit var track: TrackOutput
        private var mapSent = false
        private var frames = 0
        private val buffer = ByteArray(chunk)

        override fun sniff(input: ExtractorInput): Boolean {
            input.skipFully(sniffSkips)
            return true
        }

        override fun init(output: ExtractorOutput) {
            this.output = output
            track = output.track(0, C.TRACK_TYPE_AUDIO)
            track.format(Format.Builder().setSampleRate(44100).build())
            output.endTracks()
            if (mapAtInit) {
                output.seekMap(map)
                mapSent = true
            }
        }

        override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
            onRead(input.position)
            if (!mapSent) {
                output.seekMap(map)
                mapSent = true
            }
            var got = 0
            while (got < chunk) {
                val n = input.read(buffer, got, chunk - got)
                if (n == C.RESULT_END_OF_INPUT) break
                got += n
            }
            repeat(got / FRAME) { track.sampleMetadata(frames++ * ROUNDED_FRAME_US, C.BUFFER_FLAG_KEY_FRAME, FRAME, 0, null) }
            return if (got < chunk) Extractor.RESULT_END_OF_INPUT else Extractor.RESULT_CONTINUE
        }

        override fun seek(position: Long, timeUs: Long) {
            frames = 0
        }

        override fun release() {}
    }

    private class FakeOutput(private val maps: MutableList<SeekMap>, private val samples: MutableList<Long>) : ExtractorOutput {
        override fun track(id: Int, type: Int): TrackOutput = object : TrackOutput {
            override fun format(format: Format) {}
            override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int) = length
            override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {}
            override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
                samples += timeUs
            }
        }

        override fun endTracks() {}

        override fun seekMap(seekMap: SeekMap) {
            maps += seekMap
        }
    }

    /** A seekable map of Media3's own. */
    private class FakeIndex(private val durationUs: Long) : SeekMap {
        override fun isSeekable() = true
        override fun getDurationUs() = durationUs
        override fun getSeekPoints(timeUs: Long) = SeekMap.SeekPoints(SeekPoint.START)
    }

    private companion object {
        const val FRAME = 300
        const val MEDIA3_LENGTH_US = 77_000_000L

        /** An AAC frame's length as Media3's reader gives it: 23,219.95 µs rounded down. */
        const val ROUNDED_FRAME_US = 1024L * 1_000_000 / 44100

        fun frames(count: Int) = List(count) { adts(FRAME) }.join()

        /** The time of the frame [n], 1024 samples each at 44.1 kHz. */
        fun frameUs(n: Int): Long = n * 1024L * 1_000_000 / 44100

        /** The frame starting at [timeUs]. */
        fun frameAt(timeUs: Long): Long = (0..Int.MAX_VALUE).first { frameUs(it) == timeUs }.toLong()

        fun input(file: ByteArray, position: Long = 0): ExtractorInput {
            var at = position.toInt()
            val reader = DataReader { buffer, offset, length ->
                if (at >= file.size) return@DataReader C.RESULT_END_OF_INPUT
                val n = minOf(length, file.size - at)
                file.copyInto(buffer, offset, at, at + n)
                at += n
                n
            }
            return DefaultExtractorInput(reader, position, file.size.toLong())
        }

        /** An ID3v2 tag of [size] bytes after its 10-byte header. */
        fun id3(size: Int): ByteArray {
            val header = byteArrayOf(
                'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0,
                (size shr 21 and 0x7F).toByte(), (size shr 14 and 0x7F).toByte(),
                (size shr 7 and 0x7F).toByte(), (size and 0x7F).toByte(),
            )
            return header + ByteArray(size)
        }
    }
}

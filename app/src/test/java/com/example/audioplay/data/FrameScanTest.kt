package com.example.audioplay.data

import androidx.media3.extractor.Ac3Util
import androidx.media3.extractor.SeekPoint
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameScanTest {

    // AAC (ADTS)

    @Test
    fun `a constant AAC stream's length is its frames' samples over the rate`() {
        val frames = List(100) { adts(300) }
        val index = scan(AdtsFrames, frames.join())!!
        assertEquals(100L * 1024 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `a varying AAC stream seeks to each frame's real position and time`() {
        // Sizes vary the way a VBR encoder's do: an average would put times at the wrong bytes.
        val sizes = List(200) { 100 + (it * 37) % 600 }
        val index = scan(AdtsFrames, sizes.map { adts(it) }.join())!!
        val starts = sizes.runningFold(0L) { at, size -> at + size }
        // A point a second: 44100 / 1024 = 43.07 frames, so after frames 0, 44, 88, 132, 176.
        val pointFrames = listOf(0, 44, 88, 132, 176)
        assertArrayEquals(pointFrames.map { starts[it] }.toLongArray(), index.positions)
        assertArrayEquals(pointFrames.map { it * 1024L * 1_000_000 / 44100 }.toLongArray(), index.timesUs)
        assertEquals(200L * 1024 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `the AAC header's rate is the one timed by`() {
        val index = scan(AdtsFrames, List(48) { adts(200, rateIndex = 3) }.join())!! // 48 kHz
        assertEquals(48L * 1024 * 1_000_000 / 48000, index.durationUs)
    }

    @Test
    fun `AAC frames with a checksum and with more than one block count right`() {
        val index = scan(AdtsFrames, List(10) { adts(400, crc = true, blocks = 2) }.join())!!
        assertEquals(10L * 2048 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `bytes before the first AAC frame are skipped, even ones that look like a header`() {
        val junk = ByteArray(500) { (it * 7).toByte() } + adts(300) + ByteArray(50)
        val frames = List(20) { adts(300) }.join()
        val index = scan(AdtsFrames, junk + frames)!!
        assertEquals(junk.size.toLong(), index.positions[0])
        assertEquals(20L * 1024 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `after damage the AAC frames are found again, and only the damaged one is lost`() {
        val before = List(10) { adts(300) }.join()
        val broken = adts(300).also { it[0] = 0 }
        val after = List(10) { adts(300) }.join()
        val index = scan(AdtsFrames, before + broken + after)!!
        assertEquals(20L * 1024 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `tags at the end don't add to the AAC length`() {
        val frames = List(30) { adts(300) }.join()
        val ape = "APETAGEX".toByteArray() + ByteArray(200) { 0xFF.toByte() }
        val id3v1 = "TAG".toByteArray() + ByteArray(125) { 0xF1.toByte() }
        val index = scan(AdtsFrames, frames + ape + id3v1)!!
        assertEquals(30L * 1024 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `an AAC frame cut off by the end doesn't count`() {
        val data = List(30) { adts(300) }.join() + adts(300).copyOf(120)
        assertEquals(30L * 1024 * 1_000_000 / 44100, scan(AdtsFrames, data)!!.durationUs)
    }

    @Test
    fun `a stray header of another stream inside an AAC run isn't counted`() {
        val frames = List(10) { adts(300) }.join() + adts(300, rateIndex = 8) + List(10) { adts(300) }.join()
        assertEquals(20L * 1024 * 1_000_000 / 44100, scan(AdtsFrames, frames)!!.durationUs)
    }

    @Test
    fun `an MP3 stream is not AAC`() {
        // MPEG-1 Layer III, 128 kbps, 44.1 kHz: 417-byte frames, same sync bits, layer not 0.
        val mp3 = List(20) { ByteArray(417).also { f -> f[0] = 0xFF.toByte(); f[1] = 0xFB.toByte(); f[2] = 0x90.toByte() } }.join()
        assertNull(scan(AdtsFrames, mp3))
    }

    @Test
    fun `no frames, or one lone header, give no index`() {
        assertNull(scan(AdtsFrames, ByteArray(0)))
        assertNull(scan(AdtsFrames, ByteArray(100_000) { (it * 31 + 7).toByte() }))
        assertNull(scan(AdtsFrames, ByteArray(1000) + adts(300) + ByteArray(1000)))
    }

    @Test
    fun `junk longer than the read window, and frames across its edge, are read right`() {
        val junk = ByteArray(150_000)
        val frames = List(1000) { adts(100 + it % 300) }.join() // ~250 KB: many frames span a window's end
        val index = scan(AdtsFrames, junk + frames)!!
        assertEquals(junk.size.toLong(), index.positions[0])
        assertEquals(1000L * 1024 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `reading in small steps gives the same index as reading at once`() {
        val data = ByteArray(5000) + List(3000) { adts(80 + it % 500) }.join()
        val whole = scan(AdtsFrames, data)!!
        val source = ArraySource(data)
        val scanner = FrameScanner(AdtsFrames)
        var result: ScanResult
        var calls = 0
        do {
            result = scanner.scan(source, budget = 4096)
            calls++
        } while (result !is ScanResult.Done)
        val steps = result.index!!
        assertTrue(calls > 10)
        assertArrayEquals(whole.positions, steps.positions)
        assertArrayEquals(whole.timesUs, steps.timesUs)
        assertEquals(whole.durationUs, steps.durationUs)
    }

    @Test
    fun `a scan started past a tag, with no limit on how much it reads, reads to the end`() {
        val tag = ByteArray(266)
        val data = tag + List(30) { adts(300) }.join()
        val source = ArraySource(data).also { it.skip(tag.size.toLong()) }
        val index = (FrameScanner(AdtsFrames).scan(source, budget = Long.MAX_VALUE) as ScanResult.Done).index!!
        assertEquals(tag.size.toLong(), index.positions[0])
        assertEquals(30L * 1024 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `a point list finds the point at or before a time, and the time at a point's position`() {
        val points = PointList()
        assertNull(points.pointAt(5))
        points.add(100, 0)
        points.add(900, 1_000_000)
        points.add(2000, 2_000_000)
        assertEquals(SeekPoint(0, 100), points.pointAt(0))
        assertEquals(SeekPoint(1_000_000, 900), points.pointAt(1_999_999))
        assertEquals(SeekPoint(2_000_000, 2000), points.pointAt(2_000_000))
        assertEquals(SeekPoint(2_000_000, 2000), points.pointAt(Long.MAX_VALUE))
        assertEquals(1_000_000L, points.timeAt(900))
        assertNull(points.timeAt(901))
    }

    // AC-3 and E-AC-3

    @Test
    fun `an AC-3 stream's length is 1536 samples a frame`() {
        val frame = ac3(fscod = 0, frmsizecod = 20) // 48 kHz, 192 kbps
        assertEquals(768, frame.size)
        val index = scan(Ac3Frames, List(100) { frame }.join())!!
        assertEquals(100L * 1536 * 1_000_000 / 48000, index.durationUs)
    }

    @Test
    fun `AC-3 at 44_1 kHz, whose frames differ by a word, seeks to each frame's real position`() {
        val frames = List(120) { ac3(fscod = 1, frmsizecod = 20 + it % 2) }
        val index = scan(Ac3Frames, frames.join())!!
        val starts = frames.runningFold(0L) { at, f -> at + f.size }
        // 44100 / 1536 = 28.7 frames a second: points after frames 0, 29, 58, 87, 116.
        assertArrayEquals(listOf(0, 29, 58, 87, 116).map { starts[it] }.toLongArray(), index.positions)
        assertEquals(120L * 1536 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `E-AC-3 frames count their blocks, at half rates too, dependent frames included`() {
        val two = List(50) { eac3(frmsiz = 199, fscod = 0, code = 1) }.join() // 512 samples at 48 kHz
        assertEquals(50L * 512 * 1_000_000 / 48000, scan(Ac3Frames, two)!!.durationUs)
        val half = List(50) { eac3(frmsiz = 199, fscod = 3, code = 1) }.join() // 1536 samples at 22.05 kHz
        assertEquals(50L * 1536 * 1_000_000 / 22050, scan(Ac3Frames, half)!!.durationUs)
        val withDependent = List(50) { eac3(frmsiz = 199, fscod = 0, code = 3) + eac3(frmsiz = 99, fscod = 0, code = 3, dependent = true) }.join()
        assertEquals(100L * 1536 * 1_000_000 / 48000, scan(Ac3Frames, withDependent)!!.durationUs)
    }

    @Test
    fun `AC-3 tags at the end and a cut-off last frame don't count`() {
        val frame = ac3(fscod = 0, frmsizecod = 20)
        val data = List(40) { frame }.join() + frame.copyOf(300) + "TAG".toByteArray() + ByteArray(125)
        assertEquals(40L * 1536 * 1_000_000 / 48000, scan(Ac3Frames, data)!!.durationUs)
    }

    @Test
    fun `bad AC-3 headers aren't frames`() {
        // A reserved rate, a size code past the table, and a stream id past E-AC-3's.
        assertNull(scan(Ac3Frames, List(20) { ac3(fscod = 3, frmsizecod = 20, size = 768) }.join()))
        assertNull(scan(Ac3Frames, List(20) { ac3(fscod = 0, frmsizecod = 40, size = 768) }.join()))
        assertNull(scan(Ac3Frames, List(20) { ac3(fscod = 0, frmsizecod = 20).also { it[5] = (17 shl 3).toByte() } }.join()))
    }

    // MP3 (MPEG audio)

    @Test
    fun `an MP3 stream's frames each hold 1152 samples, padded ones too`() {
        val frames = List(100) { mpeg(bitrateIndex = 9, padding = it % 3 == 0) } // 128 kbps, 44.1 kHz
        val index = scan(Mp3Frames, frames.join())!!
        assertEquals(100L * 1152 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `a VBR MP3 seeks to each frame's real position and time`() {
        val frames = List(200) { mpeg(bitrateIndex = 5 + it % 9) } // 64 to 256 kbps
        val index = scan(Mp3Frames, frames.join())!!
        val starts = frames.runningFold(0L) { at, f -> at + f.size }
        // 44100 / 1152 = 38.3 frames a second: points after frames 0, 39, 78, 117, 156, 195.
        val pointFrames = listOf(0, 39, 78, 117, 156, 195)
        assertArrayEquals(pointFrames.map { starts[it] }.toLongArray(), index.positions)
        assertArrayEquals(pointFrames.map { it * 1152L * 1_000_000 / 44100 }.toLongArray(), index.timesUs)
        assertEquals(200L * 1152 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `an MP3's VBR header frame is neither counted nor a point`() {
        for ((tag, mono) in listOf("Xing" to false, "Info" to false, "Info" to true, "VBRI" to false)) {
            val header = mpeg(bitrateIndex = 9, mono = mono, tag = tag)
            val frames = List(50) { mpeg(bitrateIndex = 9, mono = mono) }.join()
            val index = scan(Mp3Frames, header + frames)!!
            assertEquals(tag, header.size.toLong(), index.positions[0])
            assertEquals(0L, index.timesUs[0])
            assertEquals(tag, 50L * 1152 * 1_000_000 / 44100, index.durationUs)
        }
    }

    @Test
    fun `MPEG-2 Layer III frames hold 576 samples, Layer II 1152`() {
        val mpeg2 = List(40) { mpeg(bitrateIndex = 8, version = 2) }.join() // 64 kbps, 22.05 kHz
        assertEquals(40L * 576 * 1_000_000 / 22050, scan(Mp3Frames, mpeg2)!!.durationUs)
        val layer2 = List(40) { mpeg(bitrateIndex = 10, layer = 2) }.join() // 192 kbps, 44.1 kHz
        assertEquals(40L * 1152 * 1_000_000 / 44100, scan(Mp3Frames, layer2)!!.durationUs)
    }

    @Test
    fun `MP3 tags at the end, a cut-off frame, and junk before aren't counted`() {
        val junk = ByteArray(3000) { (it * 13).toByte() }
        val frames = List(60) { mpeg(bitrateIndex = 9) }.join()
        val data = junk + frames + mpeg(bitrateIndex = 9).copyOf(100) + "TAG".toByteArray() + ByteArray(125) { 0xFF.toByte() }
        val index = scan(Mp3Frames, data)!!
        assertEquals(junk.size.toLong(), index.positions[0])
        assertEquals(60L * 1152 * 1_000_000 / 44100, index.durationUs)
    }

    @Test
    fun `AAC isn't MP3, and bad MPEG headers aren't frames`() {
        assertNull(scan(Mp3Frames, List(20) { adts(300) }.join()))
        // Free bitrate (0), a bad bitrate (15), a reserved rate (3).
        for (bad in listOf(0x00, 0xF0, 0x9C)) {
            assertNull(scan(Mp3Frames, List(20) { mpeg(bitrateIndex = 9).also { f -> f[2] = bad.toByte() } }.join()))
        }
    }

    @Test
    fun `an MP3 without a VBR header has its length read, one with it doesn't`() {
        val id3 = byteArrayOf(0x49, 0x44, 0x33, 3, 0, 0, 0, 0, 1, 0) + ByteArray(128)
        val frames = List(300) { mpeg(bitrateIndex = 5 + it % 9) }.join()
        assertEquals(300L * 1152 * 1_000_000 / 44100, withTemp(id3 + frames) { mp3LengthUs(it) })
        assertNull(withTemp(id3 + mpeg(bitrateIndex = 9, tag = "Xing") + frames) { mp3LengthUs(it) })
        assertNull(withTemp(ByteArray(5000)) { mp3LengthUs(it) })
    }

    @Test
    fun `the library's length of raw AAC is read past an ID3 tag, and junk gives none`() {
        val id3 = byteArrayOf(0x49, 0x44, 0x33, 3, 0, 0, 0, 0, 1, 0) + ByteArray(128)
        val aac = id3 + List(100) { adts(300) }.join()
        assertEquals(100L * 1024 * 1_000_000 / 44100, withTemp(aac) { scannedLengthUs(it) { FrameScanner(AdtsFrames) } })
        assertNull(withTemp(ByteArray(5000)) { scannedLengthUs(it) { FrameScanner(AdtsFrames) } })
    }

    // AMR

    @Test
    fun `AMR frames are 20 ms each, narrowband and wideband, silent ones too`() {
        val nb = "#!AMR\n".toByteArray() + List(250) { amr(if (it % 10 == 0) 15 else 7, AMR_NB) }.join()
        assertEquals(AmrFrames.NARROW, AmrFrames.of(nb.copyOf(16)))
        assertEquals(250L * 20_000, scan(AmrFrames.NARROW, nb)!!.durationUs)
        val wb = "#!AMR-WB\n".toByteArray() + List(250) { amr(8, AMR_WB) }.join()
        assertEquals(AmrFrames.WIDE, AmrFrames.of(wb.copyOf(16)))
        val index = scan(AmrFrames.WIDE, wb)!!
        assertEquals(9L, index.positions[0])
        assertEquals(250L * 20_000, index.durationUs)
    }

    @Test
    fun `the library's length of AMR-WB is read as wideband, told by its mark`() {
        val wb = "#!AMR-WB\n".toByteArray() + List(250) { amr(8, AMR_WB) }.join()
        assertEquals(250L * 20_000, withTemp(wb) { scannedLengthUs(it) { head -> FrameScanner(AmrFrames.of(head)) } })
    }

    // Helpers

    private fun scan(format: FrameFormat, data: ByteArray): FrameIndex? =
        (FrameScanner(format).scan(ArraySource(data), budget = Long.MAX_VALUE) as ScanResult.Done).index

    internal class ArraySource(private val data: ByteArray) : ByteSource {
        override var position = 0L
            private set

        override fun peek(into: ByteArray, length: Int): Int {
            val n = minOf(length.toLong(), data.size - position).toInt()
            data.copyInto(into, 0, position.toInt(), position.toInt() + n)
            return n
        }

        override fun skip(length: Long): Long {
            val n = minOf(length, data.size - position)
            position += n
            return n
        }
    }

    /** An AC-3 frame; its size from Media3's table unless given. */
    private fun ac3(fscod: Int, frmsizecod: Int, size: Int? = null): ByteArray {
        val header = byteArrayOf(0x0B, 0x77, 0, 0, (fscod shl 6 or frmsizecod).toByte(), (8 shl 3).toByte())
        val n = size ?: Ac3Util.parseAc3SyncframeSize(header)
        return ByteArray(n).also { header.copyInto(it) }
    }

    /** An E-AC-3 frame of (frmsiz + 1) 16-bit words. */
    private fun eac3(frmsiz: Int, fscod: Int, code: Int, dependent: Boolean = false): ByteArray =
        ByteArray((frmsiz + 1) * 2).also {
            it[0] = 0x0B
            it[1] = 0x77
            it[2] = ((if (dependent) 1 else 0) shl 6 or (frmsiz shr 8 and 7)).toByte()
            it[3] = (frmsiz and 0xFF).toByte()
            it[4] = (fscod shl 6 or (code shl 4) or (2 shl 1)).toByte()
            it[5] = (16 shl 3).toByte()
        }

    /**
     * An MPEG audio frame (44.1 kHz for MPEG-1, 22.05 kHz for MPEG-2), its
     * size from Media3's table; [tag] makes it a VBR header frame.
     */
    private fun mpeg(
        bitrateIndex: Int,
        padding: Boolean = false,
        mono: Boolean = false,
        version: Int = 1,
        layer: Int = 3,
        tag: String? = null,
    ): ByteArray {
        val versionBits = if (version == 1) 3 else 2
        val layerBits = 4 - layer
        val h = (0x7FF shl 21) or (versionBits shl 19) or (layerBits shl 17) or (1 shl 16) or
            (bitrateIndex shl 12) or ((if (padding) 1 else 0) shl 9) or ((if (mono) 3 else 0) shl 6)
        val size = androidx.media3.extractor.MpegAudioUtil.getFrameSize(h)
        return ByteArray(size).also {
            java.nio.ByteBuffer.wrap(it).putInt(h)
            if (tag != null) {
                val at = if (tag == "VBRI") 36 else 4 + if (mono) 17 else 32
                tag.toByteArray().copyInto(it, at)
            }
        }
    }

    /** An AMR frame of [type], with its header byte (quality bit set). */
    private fun amr(type: Int, sizes: IntArray) = ByteArray(sizes[type]).also { it[0] = (type shl 3 or 0x04).toByte() }

    private fun <T> withTemp(data: ByteArray, read: (java.nio.channels.FileChannel) -> T): T {
        val file = java.io.File.createTempFile("frames", ".mp3")
        try {
            file.writeBytes(data)
            return java.io.RandomAccessFile(file, "r").use { read(it.channel) }
        } finally {
            file.delete()
        }
    }

    private companion object {
        val AMR_NB = intArrayOf(13, 14, 16, 18, 20, 21, 27, 32, 6, 7, 6, 6, 1, 1, 1, 1)
        val AMR_WB = intArrayOf(18, 24, 33, 37, 41, 47, 51, 59, 61, 6, 1, 1, 1, 1, 1, 1)
    }
}

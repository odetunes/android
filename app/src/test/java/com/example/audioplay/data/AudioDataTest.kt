package com.example.audioplay.data

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioDataTest {

    private val audio = ByteArray(1000) { 0x55 }
    private val cover = ByteArray(50_000)

    @Test
    fun `an ID3v2 tag with a cover, and an ID3v1 tag, are not audio`() {
        assertEquals(audio.size.toLong(), audioBytes(id3v2(cover) + audio + id3v1()))
    }

    @Test
    fun `FLAC's metadata blocks are not audio, after an ID3v2 tag too`() {
        val flac = flac(6 to cover, 4 to ByteArray(200)) + audio
        assertEquals(audio.size.toLong(), audioBytes(flac))
        assertEquals(audio.size.toLong(), audioBytes(id3v2(ByteArray(300)) + flac))
    }

    @Test
    fun `Ogg's header pages are not audio, a header across pages included`() {
        val headers = oggPage(0, ByteArray(19)) + oggPage(-1, ByteArray(255 * 200)) + oggPage(0, ByteArray(500))
        val audioPages = oggPage(3840, audio) + oggPage(7680, audio)
        assertEquals(audioPages.size.toLong(), audioBytes(headers + audioPages))
    }

    @Test
    fun `an APE tag with its header, before an ID3v1 tag, is not audio`() {
        assertEquals(audio.size.toLong(), audioBytes(audio + apeTag(cover) + id3v1()))
    }

    @Test
    fun `a file without tags is all audio`() {
        assertEquals(audio.size.toLong(), audioBytes(audio))
    }

    @Test
    fun `two ID3v2 tags at the start, and one added at the end, are not audio`() {
        assertEquals(audio.size.toLong(), audioBytes(id3v2(cover) + id3v2(ByteArray(100)) + audio + appendedId3v2(cover) + id3v1()))
    }

    @Test
    fun `an MP4's media data is its audio, its cover in moov is not`() {
        val mp4 = box("ftyp", "M4A ".toByteArray() + ByteArray(4)) + box("moov", box("udta", box("covr", cover))) + box("mdat", audio)
        assertEquals(audio.size.toLong(), audioBytes(mp4))
        // Fragmented: media data in pieces, one with a 64-bit size.
        val half = audio.size / 2
        val fragmented = box("ftyp", ByteArray(8)) + box("moov", cover) + box("mdat", audio.copyOf(half)) +
            largeBox("mdat", audio.copyOfRange(half, audio.size))
        assertEquals(audio.size.toLong(), audioBytes(fragmented))
    }

    @Test
    fun `a WAV's data chunk is its audio, an id3 chunk with a cover is not`() {
        val chunks = riffChunk("fmt ", ByteArray(16)) + riffChunk("id3 ", cover) + riffChunk("data", audio)
        assertEquals(audio.size.toLong(), audioBytes("RIFF".toByteArray() + le(chunks.size + 4) + "WAVE".toByteArray() + chunks))
    }

    @Test
    fun `an RF64 WAV's data size is in its ds64 chunk`() {
        val ds64 = riffChunk("ds64", le64(0) + le64(audio.size.toLong()) + le64(0) + le(0))
        val data = "data".toByteArray() + le(-1) + audio
        assertEquals(audio.size.toLong(), audioBytes("RF64".toByteArray() + le(-1) + "WAVE".toByteArray() + ds64 + data))
    }

    @Test
    fun `an AIFF's sound chunk is its audio`() {
        val chunks = aiffChunk("COMM", ByteArray(18)) + aiffChunk("ID3 ", cover) + aiffChunk("SSND", ByteArray(8) + audio)
        assertEquals(audio.size.toLong(), audioBytes("FORM".toByteArray() + be(chunks.size + 4) + "AIFF".toByteArray() + chunks))
    }

    @Test
    fun `a Matroska file's clusters are its audio, an attached cover is not`() {
        val clusters = ebml(0x1F43B675, audio.copyOf(400)) + ebml(0x1F43B675, audio.copyOfRange(400, audio.size))
        val segment = ebml(0x1549A966, ByteArray(20)) + ebml(0x1941A469, cover) + clusters + ebml(0x1C53BB6B, ByteArray(30))
        val file = ebml(0x1A45DFA3, ByteArray(20)) + ebml(0x18538067, segment)
        assertEquals(clusters.size.toLong(), audioBytes(file))
    }

    @Test
    fun `a Matroska segment without a size still has its clusters counted`() {
        val cluster = ebml(0x1F43B675, audio)
        val file = ebml(0x1A45DFA3, ByteArray(20)) + unknownSize(0x18538067) + ebml(0x1941A469, cover) + cluster
        assertEquals(cluster.size.toLong(), audioBytes(file))
    }

    @Test
    fun `a Matroska cluster without a size counts the whole file`() {
        val file = ebml(0x1A45DFA3, ByteArray(20)) + unknownSize(0x18538067) + unknownSize(0x1F43B675) + audio
        assertEquals(file.size.toLong(), audioBytes(file))
    }

    @Test
    fun `damaged FLAC blocks count the whole file, not a crash`() {
        val flac = flac(6 to cover)
        val cut = flac.copyOf(flac.size - 10)
        assertEquals(cut.size.toLong(), audioBytes(cut))
    }

    private fun audioBytes(bytes: ByteArray): Long {
        val file = File.createTempFile("audio", ".bin")
        try {
            file.writeBytes(bytes)
            return RandomAccessFile(file, "r").use { audioBytes(it.channel as FileChannel) }
        } finally {
            file.delete()
        }
    }

    /** An ID3v2.3 tag whose frames are [body] (a cover, say). */
    private fun id3v2(body: ByteArray): ByteArray {
        val n = body.size
        val size = byteArrayOf((n shr 21 and 0x7F).toByte(), (n shr 14 and 0x7F).toByte(), (n shr 7 and 0x7F).toByte(), (n and 0x7F).toByte())
        return "ID3".toByteArray() + byteArrayOf(3, 0, 0) + size + body
    }

    private fun id3v1() = "TAG".toByteArray() + ByteArray(125)

    /** An ID3v2.4 tag added at the end: header, [body], footer ("3DI"). */
    private fun appendedId3v2(body: ByteArray): ByteArray {
        val header = id3v2(body).copyOf(10).also { it[3] = 4; it[5] = 0x10 }
        val footer = header.copyOf().also { it[0] = '3'.code.toByte(); it[1] = 'D'.code.toByte(); it[2] = 'I'.code.toByte() }
        return header + body + footer
    }

    private fun box(type: String, body: ByteArray) = be(body.size + 8) + type.toByteArray() + body

    private fun largeBox(type: String, body: ByteArray) = be(1) + type.toByteArray() + be64(body.size + 16L) + body

    private fun riffChunk(id: String, body: ByteArray) = id.toByteArray() + le(body.size) + body + ByteArray(body.size % 2)

    private fun aiffChunk(id: String, body: ByteArray) = id.toByteArray() + be(body.size) + body + ByteArray(body.size % 2)

    /** An EBML element: [id] as written (its length marker included), an 8-byte size, [body]. */
    private fun ebml(id: Long, body: ByteArray): ByteArray {
        val idBytes = ByteBuffer.allocate(4).putInt(id.toInt()).array()
        return idBytes + (byteArrayOf(0x01) + ByteBuffer.allocate(8).putLong(body.size.toLong()).array().copyOfRange(1, 8)) + body
    }

    /** An EBML element header with [id] and its size not written (8 bytes of ones). */
    private fun unknownSize(id: Long) = ByteBuffer.allocate(4).putInt(id.toInt()).array() + byteArrayOf(0x01, -1, -1, -1, -1, -1, -1, -1)

    private fun be(value: Int) = ByteBuffer.allocate(4).putInt(value).array()

    private fun be64(value: Long) = ByteBuffer.allocate(8).putLong(value).array()

    private fun le64(value: Long) = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array()

    /** "fLaC", a STREAMINFO block, then [blocks], the last one marked last. */
    private fun flac(vararg blocks: Pair<Int, ByteArray>): ByteArray {
        val all = listOf(0 to ByteArray(34)) + blocks
        var out = "fLaC".toByteArray()
        all.forEachIndexed { i, (type, body) ->
            val last = if (i == all.lastIndex) 0x80 else 0
            out += byteArrayOf((type or last).toByte(), (body.size shr 16).toByte(), (body.size shr 8).toByte(), body.size.toByte())
            out += body
        }
        return out
    }

    /** An Ogg page holding [body] (split into 255-byte segments), with [granule] as its granule position. */
    private fun oggPage(granule: Long, body: ByteArray): ByteArray {
        val lacing = List(body.size / 255) { 255.toByte() } + (body.size % 255).toByte()
        val header = ByteBuffer.allocate(27).order(ByteOrder.LITTLE_ENDIAN)
            .put("OggS".toByteArray()).put(0).put(0).putLong(granule).putInt(1).putInt(0).putInt(0).put(lacing.size.toByte())
        return header.array() + lacing.toByteArray() + body
    }

    /** An APEv2 tag holding [value] as one binary item: header, item, footer. */
    private fun apeTag(value: ByteArray): ByteArray {
        val item = le(value.size) + le(2) + "Cover Art (Front)".toByteArray() + 0.toByte() + value
        fun headerOrFooter(isHeader: Boolean) = "APETAGEX".toByteArray() + le(2000) + le(item.size + 32) + le(1) +
            le(if (isHeader) 0xA0000000.toInt() else 0x80000000.toInt()) + ByteArray(8)
        return headerOrFooter(true) + item + headerOrFooter(false)
    }

    private fun le(value: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
}

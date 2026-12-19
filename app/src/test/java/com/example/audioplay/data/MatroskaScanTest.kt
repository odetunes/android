package com.example.audioplay.data

import androidx.media3.common.C
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MatroskaScanTest {

    @Test
    fun `each cluster is a point at its start and time`() {
        val clusters = listOf(0L, 2000L, 4000L, 6000L).map { cluster(it) }
        val file = matroska(clusters)
        val index = scan(file.bytes)!!
        assertArrayEquals(file.clusterStarts, index.positions)
        assertArrayEquals(longArrayOf(0, 2_000_000, 4_000_000, 6_000_000), index.timesUs)
        assertEquals(C.TIME_UNSET, index.durationUs)
    }

    @Test
    fun `clusters and a segment written without their sizes, as recorded live, are read too`() {
        val clusters = listOf(0L, 1500L, 3000L).map { cluster(it, sized = false) }
        val file = matroska(clusters, sizedSegment = false)
        val index = scan(file.bytes)!!
        assertArrayEquals(file.clusterStarts, index.positions)
        assertArrayEquals(longArrayOf(0, 1_500_000, 3_000_000), index.timesUs)
    }

    @Test
    fun `times follow the file's own time unit`() {
        // 100 µs a unit.
        val file = matroska(listOf(0L, 10_000L).map { cluster(it) }, timeScaleNs = 100_000)
        assertArrayEquals(longArrayOf(0, 1_000_000), scan(file.bytes)!!.timesUs)
    }

    @Test
    fun `a file whose index Media3 finds gives none here`() {
        // Listed in the SeekHead.
        val listed = matroska(listOf(0L, 2000L).map { cluster(it) }, seekHeadListsCues = true)
        assertNull(scan(listed.bytes))
        // Before the first cluster.
        val before = matroska(listOf(0L, 2000L).map { cluster(it) }, cuesBeforeClusters = true)
        assertNull(scan(before.bytes))
    }

    @Test
    fun `an index after the clusters, not listed, isn't Media3's, so ours is made`() {
        val file = matroska(listOf(0L, 2000L).map { cluster(it) }, cuesAfterClusters = true)
        assertArrayEquals(longArrayOf(0, 2_000_000), scan(file.bytes)!!.timesUs)
    }

    @Test
    fun `not Matroska, or cut off before any cluster, gives none`() {
        assertNull(scan(ByteArray(1000) { it.toByte() }))
        val file = matroska(listOf(cluster(0)))
        assertNull(scan(file.bytes.copyOf(file.clusterStarts[0].toInt() + 2)))
    }

    @Test
    fun `reading in small steps gives the same index`() {
        val file = matroska(List(50) { cluster(it * 1000L, blockBytes = 3000) })
        val whole = scan(file.bytes)!!
        val scanner = MatroskaScanner()
        val source = FrameScanTest.ArraySource(file.bytes)
        var result: ScanResult
        do result = scanner.scan(source, budget = 2048) while (result !is ScanResult.Done)
        assertArrayEquals(whole.positions, result.index!!.positions)
        assertArrayEquals(whole.timesUs, result.index!!.timesUs)
    }

    @Test
    fun `a file without its length gets where its last block ends, at its track's frame duration`() {
        // Blocks every 20 ms, 20 ms each (the track's default).
        val clusters = listOf(0L, 1000L, 2000L).map { cluster(it, blocks = (0 until 50).map { b -> Block(b * 20) }) }
        val file = matroska(clusters, hasLength = false, frameNs = 20_000_000)
        val index = scan(file.bytes)!!
        assertEquals(3_000_000L, index.durationUs) // 2000 ms + 980 ms + 20 ms
        assertArrayEquals(longArrayOf(0, 1_000_000, 2_000_000), index.timesUs)
    }

    @Test
    fun `the library reads a Matroska length only for a file without one`() {
        val clusters = listOf(0L, 1000L, 2000L).map { cluster(it, blocks = (0 until 50).map { b -> Block(b * 20) }) }
        assertEquals(3_000_000L, libraryLength(matroska(clusters, hasLength = false, frameNs = 20_000_000).bytes))
        assertNull(libraryLength(matroska(clusters, frameNs = 20_000_000).bytes))
    }

    private fun libraryLength(bytes: ByteArray): Long? {
        val file = java.io.File.createTempFile("cues", ".mka")
        try {
            file.writeBytes(bytes)
            return java.io.RandomAccessFile(file, "r").use { scannedLengthUs(it.channel) { MatroskaScanner() } }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `a laced last block counts all its frames, and a block's own duration wins`() {
        val laced = cluster(0, blocks = listOf(Block(0), Block(20, frames = 3)))
        assertEquals(80_000L, scan(matroska(listOf(laced), hasLength = false, frameNs = 20_000_000).bytes)!!.durationUs)
        val group = cluster(0, blocks = listOf(Block(0), Block(20, groupDurationMs = 7)))
        assertEquals(27_000L, scan(matroska(listOf(group), hasLength = false, frameNs = 20_000_000).bytes)!!.durationUs)
    }

    @Test
    fun `a file with its length leaves the length to Media3`() {
        val file = matroska(listOf(cluster(0, blocks = listOf(Block(0)))), hasLength = true, frameNs = 20_000_000)
        assertEquals(C.TIME_UNSET, scan(file.bytes)!!.durationUs)
    }

    @Test
    fun `a file without its length is read through even when Media3 has its index`() {
        val clusters = listOf(0L, 2000L).map { cluster(it, blocks = listOf(Block(0), Block(20))) }
        val listed = matroska(clusters, seekHeadListsCues = true, hasLength = false, frameNs = 20_000_000)
        val index = scan(listed.bytes)!!
        assertArrayEquals(listed.clusterStarts, index.positions)
        assertEquals(2_040_000L, index.durationUs)
        val before = matroska(clusters, cuesBeforeClusters = true, hasLength = false, frameNs = 20_000_000)
        assertEquals(2_040_000L, scan(before.bytes)!!.durationUs)
    }

    // Helpers

    private fun scan(data: ByteArray): FrameIndex? =
        (MatroskaScanner().scan(FrameScanTest.ArraySource(data), budget = Long.MAX_VALUE) as ScanResult.Done).index

    private class Built(val bytes: ByteArray, val clusterStarts: LongArray)

    private class Cluster(val bytes: ByteArray)

    /** A block at [relativeMs] in its cluster, of [frames] (laced if more than one), in a group with its own duration if given. */
    private class Block(val relativeMs: Int, val frames: Int = 1, val groupDurationMs: Long? = null)

    private fun cluster(timecode: Long, sized: Boolean = true, blockBytes: Int = 200, blocks: List<Block> = listOf(Block(0))): Cluster {
        var content = element(0xE7, uint(timecode))
        for (b in blocks) {
            val laced = b.frames > 1
            val head = byteArrayOf(0x81.toByte(), (b.relativeMs shr 8).toByte(), b.relativeMs.toByte(), (0x80 or if (laced) 0x02 else 0).toByte()) +
                (if (laced) byteArrayOf((b.frames - 1).toByte()) else ByteArray(0))
            val data = head + ByteArray(blockBytes) { 0x55 }
            content += if (b.groupDurationMs == null) element(0xA3, data) else element(0xA0, element(0xA1, data) + element(0x9B, uint(b.groupDurationMs)))
        }
        return Cluster(if (sized) element(0x1F43B675, content) else unsized(0x1F43B675) + content)
    }

    private fun matroska(
        clusters: List<Cluster>,
        sizedSegment: Boolean = true,
        timeScaleNs: Long = 1_000_000,
        seekHeadListsCues: Boolean = false,
        cuesBeforeClusters: Boolean = false,
        cuesAfterClusters: Boolean = false,
        hasLength: Boolean = true,
        frameNs: Long? = null,
    ): Built {
        val cues = element(0x1C53BB6B, element(0xBB, element(0xB3, uint(0))))
        val seekHead = element(
            0x114D9B74,
            element(0x4DBB, element(0x53AB, id(0x1549A966)) + element(0x53AC, uint(0))) +
                (if (seekHeadListsCues) element(0x4DBB, element(0x53AB, id(0x1C53BB6B)) + element(0x53AC, uint(0))) else ByteArray(0)),
        )
        val info = element(
            0x1549A966,
            element(0x2AD7B1, uint(timeScaleNs)) + (if (hasLength) element(0x4489, byteArrayOf(0x40, 0x10, 0, 0)) else ByteArray(0)),
        )
        val entry = element(0xD7, uint(1)) + element(0x86, "A_OPUS".toByteArray()) +
            (if (frameNs != null) element(0x23E383, uint(frameNs)) else ByteArray(0))
        val tracks = element(0x1654AE6B, element(0xAE, entry))
        var content = seekHead + info + tracks + (if (cuesBeforeClusters) cues else ByteArray(0))
        val ebml = element(0x1A45DFA3, element(0x4282, "matroska".toByteArray()))
        val segmentHeader = if (sizedSegment) ByteArray(0) else unsized(0x18538067)
        val starts = mutableListOf<Long>()
        // A sized segment's header is 4 + 8 bytes (see element).
        val segmentContentStart = ebml.size + (if (sizedSegment) 12 else segmentHeader.size)
        for (c in clusters) {
            starts += (segmentContentStart + content.size).toLong()
            content += c.bytes
        }
        if (cuesAfterClusters) content += cues
        val segment = if (sizedSegment) element(0x18538067, content) else segmentHeader + content
        return Built(ebml + segment, starts.toLongArray())
    }

    /** An element: its id, an 8-byte size, its content. */
    private fun element(id: Int, content: ByteArray): ByteArray {
        val size = ByteArray(8).also {
            it[0] = 0x01
            var v = content.size.toLong()
            for (i in 7 downTo 1) {
                it[i] = (v and 0xFF).toByte()
                v = v shr 8
            }
        }
        return id(id) + size + content
    }

    /** An element header written without a size (all ones). */
    private fun unsized(id: Int) = id(id) + byteArrayOf(0x01) + ByteArray(7) { 0xFF.toByte() }

    private fun id(id: Int): ByteArray = when {
        id > 0xFFFFFF -> byteArrayOf((id ushr 24).toByte(), (id ushr 16).toByte(), (id ushr 8).toByte(), id.toByte())
        id > 0xFFFF -> byteArrayOf((id ushr 16).toByte(), (id ushr 8).toByte(), id.toByte())
        id > 0xFF -> byteArrayOf((id ushr 8).toByte(), id.toByte())
        else -> byteArrayOf(id.toByte())
    }

    private fun uint(value: Long) = ByteArray(8) { (value ushr (56 - 8 * it)).toByte() }
}

package com.example.audioplay.data

// Builders of test files, shared by the scanner and extractor tests.

internal fun List<ByteArray>.join(): ByteArray {
    val out = ByteArray(sumOf { it.size })
    var at = 0
    for (b in this) {
        b.copyInto(out, at)
        at += b.size
    }
    return out
}

/** An ADTS frame of [size] bytes, header included: AAC LC, stereo; 44.1 kHz by default. */
internal fun adts(size: Int, rateIndex: Int = 4, crc: Boolean = false, blocks: Int = 1): ByteArray =
    ByteArray(size).also {
        val channels = 2
        it[0] = 0xFF.toByte()
        it[1] = (0xF0 or if (crc) 0 else 1).toByte()
        it[2] = (1 shl 6 or (rateIndex shl 2) or (channels shr 2)).toByte()
        it[3] = ((channels and 3) shl 6 or (size shr 11 and 3)).toByte()
        it[4] = (size shr 3 and 0xFF).toByte()
        it[5] = ((size and 7) shl 5 or 0x1F).toByte()
        it[6] = (0xFC or (blocks - 1)).toByte()
    }

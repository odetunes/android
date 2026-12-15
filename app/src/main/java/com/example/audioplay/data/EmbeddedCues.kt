package com.example.audioplay.data

import android.content.ContentResolver
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * The cue sheet an audio file holds in its own tags (see CueSheet), as rippers
 * and taggers embed it: FLAC in a CUESHEET Vorbis comment, Monkey's Audio and
 * WavPack in a "Cuesheet" APE tag item. null if it has none, or for any other
 * type of file. FLAC's binary CUESHEET block (track starts without titles) is
 * not read: tools that write it write the text comment too.
 */
fun readEmbeddedCueSheet(resolver: ContentResolver, uri: Uri, fileName: String): String? =
    when (fileName.substringAfterLast('.', "").lowercase()) {
        "flac" -> withFile(resolver, uri, ::readFlacCueSheet)
        "ape", "wv" -> withFile(resolver, uri, ::readApeCueSheet)
        else -> null
    }

/** File types that can hold a cue sheet (see [readEmbeddedCueSheet]). */
val EMBEDDED_CUE_TYPES = setOf("flac", "ape", "wv")

/**
 * The CUESHEET Vorbis comment of the FLAC file, or null. Only the metadata
 * blocks at the file's start are read, and of those only lengths, until the
 * comment: a cover picture can be megabytes.
 */
internal fun readFlacCueSheet(file: FileChannel): String? {
    var sheet: String? = null
    // After the ID3v2 tag some tools put before the FLAC stream.
    flacBlocks(file, id3v2End(file)) { type, at, length ->
        if (type == VORBIS_COMMENT) sheet = cueSheetComment(file, at, at + length)
        type != VORBIS_COMMENT
    }
    return sheet
}

/** The CUESHEET comment in the Vorbis comment block from [start] to [end], or null. */
private fun cueSheetComment(file: FileChannel, start: Long, end: Long): String? {
    var at = start
    fun int(): Long? {
        val bytes = file.read(at, 4)
        if (bytes.size < 4 || at + 4 > end) return null
        at += 4
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
    }
    val vendor = int() ?: return null
    at += vendor
    val count = int() ?: return null
    for (i in 0 until minOf(count, MAX_COMMENTS)) {
        val length = int() ?: return null
        if (at + length > end) return null
        if (length in KEY.size.toLong()..MAX_CUE_SHEET) {
            val key = file.read(at, KEY.size)
            if (String(key, Charsets.US_ASCII).equals(String(KEY, Charsets.US_ASCII), ignoreCase = true)) {
                val value = file.read(at + KEY.size, (length - KEY.size).toInt())
                return String(value, Charsets.UTF_8)
            }
        }
        at += length
    }
    return null
}

private const val VORBIS_COMMENT = 4
private val KEY = "CUESHEET=".toByteArray(Charsets.US_ASCII)

/** More is taken as damage, not tags. */
private const val MAX_COMMENTS = 10_000L

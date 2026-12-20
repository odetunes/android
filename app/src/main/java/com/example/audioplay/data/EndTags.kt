package com.example.audioplay.data

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * A song's tags as read from the file itself, for the files Android doesn't
 * read: Monkey's Audio and WavPack files keep theirs at the file's end, in an
 * APEv2 tag (or the older APEv1, or an ID3v1 tag). Null fields weren't tagged.
 */
data class EndTags(
    val title: String?,
    val artist: String?,
    val album: String?,
    val year: Int?,
    /** As Android stores it: disc number × 1000 + track number. */
    val track: Int?,
    val genre: String? = null,
)

/**
 * The tags at the end of the file at [uri]: its APE tag (v2 or v1), or its
 * ID3v1 tag if it has none; null if it has neither or can't be read.
 */
fun readEndTags(resolver: ContentResolver, uri: Uri): EndTags? = withFile(resolver, uri, ::readEndTags)

/** As [readEndTags], from an open file. */
internal fun readEndTags(file: FileChannel): EndTags? {
    val ape = findApeTag(file) ?: return readId3v1(file)
    val text = HashMap<String, String>()
    ape.items(file) { key, type, size, at ->
        if (type == APE_TEXT && key.lowercase() in TEXT_KEYS && size <= MAX_TEXT) {
            // Several values are kept apart by a zero byte, as several artists.
            text[key.lowercase()] = String(file.read(at, size.toInt()), Charsets.UTF_8)
                .split('\u0000').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
        }
        true
    }
    val track = number(text["track"])
    val disc = number(text["disc"]) ?: number(text["discnumber"])
    return EndTags(
        title = text["title"]?.ifEmpty { null },
        artist = text["artist"]?.ifEmpty { null },
        album = text["album"]?.ifEmpty { null },
        // "Year" is the usual key; FFmpeg writes "date".
        year = (number(text["year"]) ?: number(text["date"]))?.takeIf { it in 1..9999 },
        track = track?.let { (disc ?: 0) * 1000 + it },
        genre = genreName(text["genre"]),
    )
}

/**
 * The front cover in the file's APE tag ("Cover Art (Front)"), or null:
 * Android's own artwork reading doesn't know APE tags. The picture's bytes,
 * as in the file (JPEG or PNG).
 */
fun readEndTagCover(resolver: ContentResolver, uri: Uri): ByteArray? = withFile(resolver, uri, ::readEndTagCover)

/** As [readEndTagCover], from an open file. */
internal fun readEndTagCover(file: FileChannel): ByteArray? {
    val ape = findApeTag(file) ?: return null
    var cover: ByteArray? = null
    ape.items(file) { key, type, size, at ->
        if (type == APE_BINARY && key.equals(COVER_KEY, ignoreCase = true) && size in 1..MAX_COVER) {
            val bytes = file.read(at, size.toInt())
            // The picture follows its file name and a zero byte.
            val start = bytes.indexOf(0.toByte()) + 1
            cover = bytes.copyOfRange(start, bytes.size)
            false
        } else {
            true
        }
    }
    return cover
}

/**
 * The cue sheet kept in the file's APE tag (its "Cuesheet" item, as
 * foobar2000 and CUETools write it), or null. See CueSheet.
 */
internal fun readApeCueSheet(file: FileChannel): String? {
    val ape = findApeTag(file) ?: return null
    var sheet: String? = null
    ape.items(file) { key, type, size, at ->
        if (type == APE_TEXT && key.equals(CUE_SHEET_KEY, ignoreCase = true) && size <= MAX_CUE_SHEET) {
            sheet = String(file.read(at, size.toInt()), Charsets.UTF_8)
            false
        } else {
            true
        }
    }
    return sheet
}

/** Where an APE tag's items are, from its footer. */
private class ApeTag(
    /** Where the tag starts, its header included. */
    val start: Long,
    val itemsStart: Long,
    val itemsEnd: Long,
    val count: Int,
) {

    /**
     * Calls [onItem] with each item's key, type, value size and value
     * position, until it returns false. Values aren't read: a cover can be
     * megabytes.
     */
    fun items(file: FileChannel, onItem: (key: String, type: Int, size: Long, at: Long) -> Boolean) {
        var at = itemsStart
        repeat(count) {
            if (at + ITEM_HEADER > itemsEnd) return
            val head = ByteBuffer.wrap(file.read(at, minOf((ITEM_HEADER + MAX_KEY + 1).toLong(), itemsEnd - at).toInt()))
                .order(ByteOrder.LITTLE_ENDIAN)
            val size = head.int.toLong() and 0xFFFFFFFFL
            val flags = head.int
            val keyEnd = (ITEM_HEADER until head.limit()).firstOrNull { head.get(it) == 0.toByte() } ?: return
            val key = String(head.array(), ITEM_HEADER, keyEnd - ITEM_HEADER, Charsets.US_ASCII)
            val value = at + keyEnd + 1
            if (value + size > itemsEnd) return
            if (!onItem(key, (flags shr 1) and 3, size, value)) return
            at = value + size
        }
    }
}

/** The APE tag before the file's end (and before an ID3v1 tag there), or null. */
private fun findApeTag(file: FileChannel): ApeTag? {
    var end = file.size()
    if (end >= ID3V1_SIZE && file.read(end - ID3V1_SIZE, 3).contentEquals(ID3V1_MAGIC)) end -= ID3V1_SIZE
    if (end < APE_FOOTER) return null
    val footer = ByteBuffer.wrap(file.read(end - APE_FOOTER, APE_FOOTER.toInt())).order(ByteOrder.LITTLE_ENDIAN)
    if (!footer.array().copyOfRange(0, 8).contentEquals(APE_MAGIC)) return null
    footer.position(12)
    // The tag's size counts its items and footer, not its header.
    val size = footer.int.toLong() and 0xFFFFFFFFL
    val count = footer.int
    val hasHeader = footer.int and APE_HAS_HEADER != 0
    if (size < APE_FOOTER || size > end || count !in 0..MAX_ITEMS) return null
    val start = (end - size - if (hasHeader) APE_FOOTER else 0).coerceAtLeast(0)
    return ApeTag(start = start, itemsStart = end - size, itemsEnd = end - APE_FOOTER, count = count)
}

/** Where the tags at the file's end start: its APE tag, else its ID3v1 tag; the file's size if it has neither. */
internal fun endTagsStart(file: FileChannel): Long {
    findApeTag(file)?.let { return it.start }
    val size = file.size()
    val id3v1 = size >= ID3V1_SIZE && file.read(size - ID3V1_SIZE, 3).contentEquals(ID3V1_MAGIC)
    return if (id3v1) size - ID3V1_SIZE else size
}

/** The ID3v1 tag in the file's last 128 bytes, or null. */
private fun readId3v1(file: FileChannel): EndTags? {
    val size = file.size()
    if (size < ID3V1_SIZE) return null
    val tag = file.read(size - ID3V1_SIZE, ID3V1_SIZE.toInt())
    if (!tag.copyOfRange(0, 3).contentEquals(ID3V1_MAGIC)) return null
    fun field(from: Int, length: Int) = String(tag, from, length, Charsets.ISO_8859_1)
        .substringBefore('\u0000').trim().ifEmpty { null }
    // ID3v1.1: a track number in the comment's last byte, after a zero.
    val track = if (tag[125] == 0.toByte() && tag[126] != 0.toByte()) tag[126].toInt() and 0xFF else null
    return EndTags(
        title = field(3, 30),
        artist = field(33, 30),
        album = field(63, 30),
        year = field(93, 4)?.toIntOrNull()?.takeIf { it in 1..9999 },
        track = track,
        // A number on the ID3v1 list, in the last byte.
        genre = id3v1Genre(tag[127].toInt() and 0xFF),
    )
}

/** The number a tag value starts with: "3/12" is 3, "2004-05-01" is 2004. */
private fun number(value: String?): Int? = value?.trim()?.takeWhile { it.isDigit() }?.take(9)?.toIntOrNull()

/** Runs [read] on the file, null if it can't be opened or read. */
internal fun <T> withFile(resolver: ContentResolver, uri: Uri, read: (FileChannel) -> T?): T? = try {
    resolver.openFileDescriptor(uri, "r")?.let { descriptor ->
        ParcelFileDescriptor.AutoCloseInputStream(descriptor).channel.use(read)
    }
} catch (e: FileNotFoundException) {
    null // gone
} catch (e: IOException) {
    Log.w(TAG, "Couldn't read the tags of $uri", e)
    null
} catch (e: SecurityException) {
    null // the folder's access was revoked
} catch (e: IllegalArgumentException) {
    null // Android's storage provider reports a missing file this way too
}

/** [length] bytes from [position]; fewer if the file ends first. */
internal fun FileChannel.read(position: Long, length: Int): ByteArray {
    val buffer = ByteBuffer.allocate(length)
    while (buffer.hasRemaining()) {
        if (read(buffer, position + buffer.position()) < 0) break
    }
    return buffer.array().copyOf(buffer.position())
}

private const val TAG = "EndTags"
private val APE_MAGIC = "APETAGEX".toByteArray(Charsets.US_ASCII)
private val ID3V1_MAGIC = "TAG".toByteArray(Charsets.US_ASCII)
private const val ID3V1_SIZE = 128L
private const val APE_FOOTER = 32L
/** The flag saying an APE tag has a header (32 bytes, as its footer) before its items. */
private const val APE_HAS_HEADER = 1 shl 31
private const val ITEM_HEADER = 8
private const val MAX_KEY = 255
private const val APE_TEXT = 0
private const val APE_BINARY = 1
private const val COVER_KEY = "Cover Art (Front)"
private const val CUE_SHEET_KEY = "Cuesheet"
private val TEXT_KEYS = setOf("title", "artist", "album", "year", "date", "track", "disc", "discnumber", "genre")

/** Larger values are taken as damage, not tags. */
private const val MAX_TEXT = 64 * 1024L
private const val MAX_COVER = 32 * 1024 * 1024L

/** A cue sheet longer than this is taken as damage: 99 tracks with long titles fit many times over. */
internal const val MAX_CUE_SHEET = 256 * 1024L
private const val MAX_ITEMS = 1000

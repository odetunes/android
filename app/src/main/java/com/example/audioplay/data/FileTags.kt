package com.example.audioplay.data

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment

/**
 * A song's tags as read from the file itself, for the files Android doesn't
 * read for the app: those found in picked folders (see Folders). Null fields
 * weren't tagged.
 */
data class FileTags(
    val title: String?,
    val artist: String?,
    val album: String?,
    val year: Int?,
    /** As Android stores it: disc number × 1000 + track number. */
    val track: Int?,
    /** See genreName. */
    val genre: String? = null,
)

/**
 * The tags in [entries], the metadata Media3 read from a file: ID3 text
 * frames (MP3, and MP4's tags, which Media3 reports the same way) and Vorbis
 * comments (FLAC, Ogg, Opus). Null if none of them is tagged.
 *
 * Read here rather than through Media3's own MediaMetadata, which leaves out
 * the year of Vorbis comments and the disc number of ID3 tags.
 */
@OptIn(UnstableApi::class)
internal fun tagsOf(entries: List<Metadata.Entry>): FileTags? {
    // Several values of one field (several artists) are joined, as Android does.
    val text = LinkedHashMap<String, MutableList<String>>()
    fun add(field: String, value: String?) {
        val trimmed = value?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val values = text.getOrPut(field) { mutableListOf() }
        if (trimmed !in values) values += trimmed
    }
    for (entry in entries) {
        when (entry) {
            is TextInformationFrame -> ID3_FIELDS[entry.id]?.let { field -> entry.values.forEach { add(field, it) } }
            is VorbisComment -> VORBIS_FIELDS[entry.key.uppercase()]?.let { add(it, entry.value) }
        }
    }
    fun get(field: String) = text[field]?.joinToString(", ")
    val track = number(get(TRACK))
    val disc = number(get(DISC))
    val tags = FileTags(
        title = get(TITLE),
        artist = get(ARTIST),
        album = get(ALBUM),
        year = number(text[YEAR]?.first())?.takeIf { it in 1..9999 },
        track = track?.let { (disc ?: 0) * 1000 + it },
        // The first: one name, as Android keeps one genre per song.
        genre = text[GENRE]?.firstNotNullOfOrNull(::genreName),
    )
    return tags.takeUnless { it == FileTags(null, null, null, null, null) }
}

/** The number a tag value starts with: "3/12" is 3, "2004-05-01" is 2004. */
internal fun number(value: String?): Int? = value?.trim()?.takeWhile { it.isDigit() }?.take(9)?.toIntOrNull()

private const val TITLE = "title"
private const val ARTIST = "artist"
private const val ALBUM = "album"
private const val YEAR = "year"
private const val TRACK = "track"
private const val DISC = "disc"
private const val GENRE = "genre"

/** ID3v2.3/2.4 frame ids, and ID3v2.2's three-letter ones; the year from the first found. */
private val ID3_FIELDS = mapOf(
    "TIT2" to TITLE, "TT2" to TITLE,
    "TPE1" to ARTIST, "TP1" to ARTIST,
    "TALB" to ALBUM, "TAL" to ALBUM,
    "TDRC" to YEAR, "TYER" to YEAR, "TYE" to YEAR, "TDRL" to YEAR,
    "TRCK" to TRACK, "TRK" to TRACK,
    "TPOS" to DISC, "TPA" to DISC,
    "TCON" to GENRE, "TCO" to GENRE,
)

/** Vorbis comment names (any case). */
private val VORBIS_FIELDS = mapOf(
    "TITLE" to TITLE,
    "ARTIST" to ARTIST,
    "ALBUM" to ALBUM,
    "DATE" to YEAR, "YEAR" to YEAR,
    "TRACKNUMBER" to TRACK,
    "DISCNUMBER" to DISC,
    "GENRE" to GENRE,
)

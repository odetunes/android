package com.example.audioplay.data

import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileTagsTest {

    private fun id3(id: String, vararg values: String) = TextInformationFrame(id, null, values.toList())

    @Test
    fun `ID3 frames give the tags, the disc number counting in the track`() {
        val tags = tagsOf(
            listOf(
                id3("TIT2", "Song"),
                id3("TPE1", "Artist A", "Artist B"),
                id3("TALB", "Record"),
                id3("TDRC", "2004-05-01"),
                id3("TRCK", "3/12"),
                id3("TPOS", "2/2"),
            ),
        )
        assertEquals(FileTags("Song", "Artist A, Artist B", "Record", 2004, 2003), tags)
    }

    @Test
    fun `ID3v2 point 2 frames are read too`() {
        assertEquals(FileTags("T", "A", "B", 1999, 7), tagsOf(listOf(id3("TT2", "T"), id3("TP1", "A"), id3("TAL", "B"), id3("TYE", "1999"), id3("TRK", "7"))))
    }

    @Test
    fun `Vorbis comments give the tags, the year from the date`() {
        val tags = tagsOf(
            listOf(
                VorbisComment("TITLE", "Song"),
                VorbisComment("artist", "Artist A"),
                VorbisComment("ARTIST", "Artist B"),
                VorbisComment("ALBUM", "Record"),
                VorbisComment("DATE", "2019"),
                VorbisComment("TRACKNUMBER", "5"),
                VorbisComment("DISCNUMBER", "1"),
            ),
        )
        assertEquals(FileTags("Song", "Artist A, Artist B", "Record", 2019, 1005), tags)
    }

    @Test
    fun `the genre from ID3 or Vorbis, an ID3v1 number named, the first of several`() {
        assertEquals("Jazz", tagsOf(listOf(id3("TCON", "Jazz")))?.genre)
        assertEquals("Rock", tagsOf(listOf(id3("TCON", "(17)")))?.genre)
        assertEquals("Ambient", tagsOf(listOf(id3("TCO", "Ambient")))?.genre)
        assertEquals("Ambient", tagsOf(listOf(VorbisComment("genre", "Ambient"), VorbisComment("GENRE", "Drone")))?.genre)
    }

    @Test
    fun `a genre alone is tags`() {
        assertEquals(FileTags(null, null, null, null, null, "Jazz"), tagsOf(listOf(id3("TCON", "Jazz"))))
    }

    @Test
    fun `no tags, or only blank ones, is null`() {
        assertNull(tagsOf(emptyList()))
        assertNull(tagsOf(listOf(id3("TIT2", "  "), VorbisComment("COMMENT", "not a tag we show"))))
    }

    @Test
    fun `an album id is one per album in a folder, and never one of Android's`() {
        val a = Folders.folderAlbumId("external_primary/Music/Mixed", "First")
        val b = Folders.folderAlbumId("external_primary/Music/Mixed", "Second")
        assertNotEquals(a, b)
        assertEquals(a, Folders.folderAlbumId("external_primary/Music/Mixed", "First"))
        assertTrue(a < 0 && b < 0)
    }
}

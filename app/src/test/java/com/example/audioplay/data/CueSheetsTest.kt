package com.example.audioplay.data

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.TestBytes.le32
import com.example.audioplay.data.db.testDatabase
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Finding the library's cue sheets, in .cue files and inside audio files, and splitting albums by them. */
@RunWith(AndroidJUnit4::class)
class CueSheetsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = testDatabase()
    private val cueSheets = CueSheets(context, db)
    private val dir = File(context.cacheDir, "cue-sheets-test").apply { mkdirs() }

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private val twoTracks = "FILE \"Album.flac\" WAVE\nTRACK 01 AUDIO\nTITLE \"One\"\nINDEX 01 00:00:00\n" +
        "TRACK 02 AUDIO\nTITLE \"Two\"\nINDEX 01 01:00:00\n"

    /** A file in the test folder with [bytes], as a folder scan finds it. */
    private fun scanned(name: String, bytes: ByteArray, durationMs: Long = 300_000): ScannedFile {
        val file = File(dir, name).apply { writeBytes(bytes) }
        return ScannedFile(
            mediaStoreId = null, path = "v/Music/$name", title = name, artist = null, album = null, albumId = 1,
            durationMs = durationMs, sizeBytes = file.length(), dateAddedSec = 0, folder = "Music/", year = null, track = null,
            bitrate = null, documentUri = Uri.fromFile(file).toString(), modifiedSec = 1,
        )
    }

    private fun cueFile(name: String, bytes: ByteArray, modifiedSec: Long = 1): FolderFiles.Cue {
        val file = File(dir, name).apply { writeBytes(bytes) }
        return FolderFiles.Cue("v/Music/$name", Uri.fromFile(file).toString(), file.length(), modifiedSec)
    }

    /** A FLAC file whose Vorbis comment holds [sheet], then some audio. */
    private fun flacWithSheet(sheet: String): ByteArray {
        val comment = "CUESHEET=$sheet".toByteArray()
        val body = le32(6) + "vendor".toByteArray() + le32(1) + le32(comment.size) + comment
        return "fLaC".toByteArray() + byteArrayOf(0, 0, 0, 34) + ByteArray(34) +
            byteArrayOf(0x84.toByte(), (body.size shr 16).toByte(), (body.size shr 8).toByte(), body.size.toByte()) + body + ByteArray(500)
    }

    @Test
    fun `a cue file beside the album splits it into its tracks`() = runBlocking {
        val album = scanned("Album.flac", ByteArray(100))
        val songs = cueSheets.split(listOf(album), listOf(cueFile("Album.cue", twoTracks.toByteArray())))
        assertEquals(listOf("One", "Two"), songs.map { it.title })
        assertEquals(listOf(0L, 60_000L), songs.map { it.startMs })
    }

    @Test
    fun `a cue file saved by an older Windows tool, or with a byte-order mark, is read`() = runBlocking {
        val album = scanned("Album.flac", ByteArray(100))
        val latin = "FILE \"Album.flac\" WAVE\nTRACK 01 AUDIO\nTITLE \"Caf".toByteArray() + 0xE9.toByte() +
            "\"\nINDEX 01 00:00:00\nTRACK 02 AUDIO\nINDEX 01 01:00:00\n".toByteArray()
        assertEquals("Café", cueSheets.split(listOf(album), listOf(cueFile("Latin.cue", latin))).first().title)
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + twoTracks.toByteArray()
        assertEquals(2, CueSheets(context, db).split(listOf(album), listOf(cueFile("Bom.cue", bom))).size)
        val utf16 = twoTracks.toByteArray(Charsets.UTF_16)
        assertEquals(2, CueSheets(context, db).split(listOf(album), listOf(cueFile("Wide.cue", utf16))).size)
    }

    @Test
    fun `a cue file that is gone or isn't one leaves the album whole`() = runBlocking {
        val album = scanned("Album.flac", ByteArray(100))
        val gone = FolderFiles.Cue("v/Music/Gone.cue", Uri.fromFile(File(dir, "Gone.cue")).toString(), 10, 1)
        val junk = cueFile("Junk.cue", ByteArray(200) { (it * 31).toByte() })
        assertEquals(listOf(album), cueSheets.split(listOf(album), listOf(gone, junk)))
    }

    @Test
    fun `a cue file is read again only when its size or last change differs`() = runBlocking {
        val album = scanned("Album.flac", ByteArray(100))
        val first = cueFile("Album.cue", twoTracks.toByteArray())
        assertEquals(2, cueSheets.split(listOf(album), listOf(first)).size)
        // Changed on disk but reported unchanged: the sheet already read is kept.
        val threeTracks = twoTracks + "TRACK 03 AUDIO\nINDEX 01 02:00:00\n"
        File(dir, "Album.cue").writeText(threeTracks)
        assertEquals(2, cueSheets.split(listOf(album), listOf(first)).size)
        // Reported changed: read again.
        val changed = FolderFiles.Cue(first.path, first.documentUri, threeTracks.length.toLong(), modifiedSec = 2)
        assertEquals(3, cueSheets.split(listOf(album), listOf(changed)).size)
    }

    @Test
    fun `a cue sheet inside a FLAC file is found once, then splits it`() = runBlocking {
        val album = scanned("Album.flac", flacWithSheet(twoTracks))
        assertEquals(listOf(album), cueSheets.split(listOf(album), emptyList()))
        assertTrue(cueSheets.readNew(listOf(album)))
        val songs = cueSheets.split(listOf(album), emptyList())
        assertEquals(listOf("One", "Two"), songs.map { it.title })
        // Embedded: no .cue file to point at.
        assertEquals(listOf(null, null), songs.map { it.cueUri })
        // Already read: nothing new.
        assertFalse(cueSheets.readNew(listOf(album)))
    }

    @Test
    fun `files that can't hold a cue sheet, or hold none, add nothing`() = runBlocking {
        val mp3 = scanned("Song.mp3", ByteArray(100))
        val plain = scanned("Plain.flac", "fLaC".toByteArray() + byteArrayOf(0x80.toByte(), 0, 0, 34) + ByteArray(34))
        assertFalse(cueSheets.readNew(listOf(mp3, plain)))
        assertEquals(listOf(mp3, plain), cueSheets.split(listOf(mp3, plain), emptyList()))
        assertEquals(listOf("Plain.flac"), db.fileCues().all().map { it.fileName })
    }

    @Test
    fun `an embedded comment that isn't a cue sheet is not kept as one`() = runBlocking {
        val album = scanned("Album.flac", flacWithSheet("not a cue sheet"))
        assertFalse(cueSheets.readNew(listOf(album)))
        assertEquals(listOf(album), cueSheets.split(listOf(album), emptyList()))
    }

    @Test
    fun `a file retagged since it was read is read again, and a file gone is forgotten`() = runBlocking {
        val album = scanned("Album.flac", flacWithSheet(twoTracks))
        assertTrue(cueSheets.readNew(listOf(album)))
        val retagged = album.copy(modifiedSec = 2)
        assertTrue(cueSheets.readNew(listOf(retagged)))
        assertEquals(listOf(2L), db.fileCues().all().map { it.modifiedSec })
        assertFalse(cueSheets.readNew(emptyList()))
        assertEquals(emptyList<Any>(), db.fileCues().all())
    }
}

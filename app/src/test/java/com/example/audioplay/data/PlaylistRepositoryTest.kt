package com.example.audioplay.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.db.HiddenSongEntity
import com.example.audioplay.data.db.markRemoved
import com.example.audioplay.data.db.putSongs
import com.example.audioplay.data.db.song
import com.example.audioplay.data.db.testDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = testDatabase().apply {
        putSongs(
            song("a", title = "Alpha", artist = "Ann", durationMs = 61_500),
            song("b", title = "Beta", folder = "Music/Live/"),
            song("c", title = "Gamma"),
        )
    }
    private val covers = PlaylistCovers(context)
    private val repo = PlaylistRepository(db, StoragePaths("/storage/emulated/0"), covers)

    @After fun close() = db.close()

    private suspend fun keys(id: Long) = repo.songs(id).first().map { it.song.key }

    /** A picture file in the covers' folder, as if chosen before. */
    private fun coverFile(name: String) = covers.file(name).apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }

    @Test fun `a new playlist's name is trimmed, and it holds its songs`() = runTest {
        val id = repo.create("  Road trip \n", listOf("b", "a"))
        assertEquals(listOf("Road trip"), repo.playlists().first().map { it.playlist.name })
        assertEquals(listOf("b", "a"), keys(id))
        assertEquals(listOf("Beta", "Alpha"), repo.songs(id).first().map { it.song.title })
    }

    @Test fun `renaming trims the name`() = runTest {
        val id = repo.create("Old")
        repo.rename(id, " New ")
        assertEquals("New", repo.playlists().first().single().playlist.name)
    }

    @Test fun `deleting a playlist deletes its picture file`() = runTest {
        val file = coverFile("pic.jpg")
        val id = repo.create("P", listOf("a"))
        db.playlists().setCover(id, "pic.jpg")
        repo.delete(id)
        assertEquals(emptyList<Any>(), repo.playlists().first())
        assertFalse(file.exists())
    }

    @Test fun `going back to the automatic cover deletes the picture`() = runTest {
        val file = coverFile("pic.jpg")
        val id = repo.create("P")
        db.playlists().setCover(id, "pic.jpg")
        repo.removeCover(id)
        assertNull(db.playlists().cover(id))
        assertFalse(file.exists())
        repo.removeCover(id) // none: nothing to do
    }

    @Test fun `a playlist's cover is its picture, else made from its songs`() = runTest {
        val id = repo.create("P")
        val playlist = db.backup().playlists().single()
        assertEquals(PlaylistCover(id, null, emptyList()), repo.cover(playlist, emptyList()))
        assertEquals(covers.file("x.jpg"), repo.cover(playlist.copy(cover = "x.jpg"), emptyList()).custom)
    }

    @Test fun `unused pictures are deleted, ones in use kept`() = runTest {
        val used = coverFile("used.jpg")
        val unused = coverFile("unused.jpg")
        db.playlists().setCover(repo.create("P"), "used.jpg")
        repo.deleteUnusedCovers()
        assertTrue(used.exists())
        assertFalse(unused.exists())
    }

    @Test fun `cover songs are each playlist's first 20 listed songs, playlists with none left out`() = runTest {
        val many = (1..30).map { "s$it" }
        db.putSongs(*many.map { song(it) }.toTypedArray())
        val p = repo.create("P", many)
        val q = repo.create("Q", listOf("c", "a"))
        repo.create("Empty")
        val r = repo.create("Gone", listOf("b"))
        db.markRemoved("b")
        val songs = repo.coverSongs().first()
        assertEquals(setOf(p, q), songs.keys)
        assertEquals(many.take(20), songs.getValue(p).map { it.cacheKey })
        assertEquals(listOf("c", "a"), songs.getValue(q).map { it.cacheKey })
        assertNull(songs[r])
    }

    @Test fun `adding appends in order`() = runTest {
        val id = repo.create("P", listOf("a"))
        repo.add(id, listOf("c", "a"))
        assertEquals(listOf("a", "c", "a"), keys(id))
    }

    @Test fun `moving and removing an entry, and undoing the removal`() = runTest {
        val id = repo.create("P", listOf("a", "b", "c"))
        val (a, b, c) = repo.songs(id).first().map { it.entryId }
        repo.move(id, c, null)
        assertEquals(listOf("c", "a", "b"), keys(id))
        val removed = repo.remove(a)!!
        assertEquals(listOf("c", "b"), keys(id))
        repo.restore(removed)
        assertEquals(listOf("c", "a", "b"), keys(id))
        assertEquals(listOf(c, a, b), repo.songs(id).first().map { it.entryId })
        assertNull(repo.remove(9999))
    }

    @Test fun `export lists the shown songs in order with their full paths`() = runTest {
        val id = repo.create("P", listOf("b", "a", "c"))
        db.markRemoved("c")
        assertEquals(
            "#EXTM3U\n" +
                "#EXTINF:180,Beta\n/storage/emulated/0/Music/Live/b.mp3\n" +
                "#EXTINF:61,Ann - Alpha\n/storage/emulated/0/Music/a.mp3\n",
            repo.exportM3u(id),
        )
    }

    @Test fun `exporting an empty playlist gives just the header`() = runTest {
        assertEquals("#EXTM3U\n", repo.exportM3u(repo.create("P")))
    }

    @Test fun `import makes a playlist of the listed songs found here`() = runTest {
        val text = "#EXTM3U\n/storage/emulated/0/Music/a.mp3\n/sdcard/Elsewhere/missing.mp3\n/storage/emulated/0/Music/Live/b.mp3\n"
        val result = repo.importM3u(" Mix ", text)!!
        assertEquals(M3uImport(result.playlistId, "Mix", found = 2, listed = 3), result)
        assertEquals(listOf("a", "b"), keys(result.playlistId!!))
        assertEquals("Mix", repo.playlists().first().single().playlist.name)
    }

    @Test fun `import makes no playlist when none of its songs are here`() = runTest {
        assertEquals(M3uImport(null, "X", found = 0, listed = 1), repo.importM3u("X", "/nowhere/z.mp3\n"))
        assertEquals(emptyList<Any>(), repo.playlists().first())
    }

    @Test fun `a file listing no songs is not a playlist`() = runTest {
        assertNull(repo.importM3u("X", "#EXTM3U\n# just comments\n\n"))
        assertNull(repo.importM3u("X", ""))
    }

    @Test fun `import does not find songs whose file is gone`() = runTest {
        db.markRemoved("a")
        assertEquals(0, repo.importM3u("X", "/storage/emulated/0/Music/a.mp3\n")!!.found)
    }

    @Test fun `an exported playlist imports back the same`() = runTest {
        val id = repo.create("P", listOf("c", "a", "b", "a"))
        val back = repo.importM3u("P2", repo.exportM3u(id))!!
        assertEquals(listOf("c", "a", "b", "a"), keys(back.playlistId!!))
    }

    @Test fun `toggling a favourite`() = runTest {
        assertTrue(repo.toggleFavorite("a"))
        assertEquals(setOf("a"), repo.favoriteKeys().first())
        assertEquals(listOf("Alpha"), repo.favoriteSongs().first().map { it.title })
        assertFalse(repo.toggleFavorite("a"))
        assertEquals(emptySet<String>(), repo.favoriteKeys().first())
    }

    @Test fun `setting favourites on keeps existing ones as they are, off removes`() = runTest {
        repo.toggleFavorite("a")
        val at = db.backup().favorites().single().addedAtMs
        repo.setFavorite(listOf("a", "b"), on = true)
        assertEquals(at, db.backup().favorites().first { it.songKey == "a" }.addedAtMs)
        assertEquals(setOf("a", "b"), repo.favoriteKeys().first())
        repo.setFavorite(listOf("a", "c"), on = false)
        assertEquals(setOf("b"), repo.favoriteKeys().first())
    }

    @Test fun `hidden favourites stay favourites but leave the list`() = runTest {
        repo.setFavorite(listOf("a", "b"), on = true)
        db.hidden().hide(listOf(HiddenSongEntity("a", 0)))
        assertEquals(setOf("a", "b"), repo.favoriteKeys().first())
        assertEquals(listOf("b"), repo.favoriteSongs().first().map { it.key })
    }

    @Test fun `recent and top come from the play counts, limited`() = runTest {
        db.history().recordPlay("a", 10)
        db.history().recordPlay("b", 20)
        db.history().recordPlay("a", 5)
        assertEquals(listOf("b", "a"), repo.recent().first().map { it.key })
        assertEquals(listOf("a", "b"), repo.top().first().map { it.key })
        assertEquals(listOf("b"), repo.recent(1).first().map { it.key })
        assertEquals(listOf("a"), repo.top(1).first().map { it.key })
    }
}

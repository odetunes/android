package com.example.audioplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {

    @Test
    fun `a backup reads back as it was written`() {
        val backup = Backup(
            createdAtMs = 5,
            songs = listOf(BackupSong("k1", "external_primary/Music/a.mp3", "A")),
            playlists = listOf(BackupPlaylist("Road", 1, listOf("k1", "k1"))),
            favorites = listOf(BackupMark("k1", 2)),
            history = listOf(BackupMark("k1", 3), BackupMark("k1", 4)),
            eqPresets = listOf(BackupEqPreset("Bass", -1f, "3,2,0,0,0", 6)),
            folderRules = listOf(BackupFolderRule("Music/", include = true)),
            lengthLimit = LengthLimit(15_000, 0),
            settings = mapOf("miniPlayer.style" to "CARD"),
            switches = mapOf("miniPlayer.blur" to false),
            ui = BackupUi(theme = "DARK", startScreen = BackupUi.LAST_USED),
        )
        assertEquals(backup, Backup.decode(Backup.encode(backup)))
    }

    @Test
    fun `fields it doesn't know are skipped, missing ones get defaults`() {
        val text = """{"format":"ode-tunes-backup","version":1,"later":[1,2],"favorites":[{"song":"k","atMs":1}]}"""
        assertEquals(Backup(favorites = listOf(BackupMark("k", 1))), Backup.decode(text))
    }

    @Test
    fun `other files aren't backups`() {
        assertNull(Backup.decode("#EXTM3U\n/sdcard/a.mp3"))
        assertNull(Backup.decode("""{"format":"something-else"}"""))
        assertNull(Backup.decode("""{"songs":"not a list"}"""))
        assertNull(Backup.decode(""))
        assertNull(Backup.decode("{}"))
        assertNull(Backup.decode("[1,2]"))
    }

    @Test
    fun `the file says what it is and which version, even with nothing in it`() {
        val text = Backup.encode(Backup())
        assertTrue(text.contains("\"format\":\"ode-tunes-backup\""))
        assertTrue(text.contains("\"version\":1"))
    }

    @Test
    fun `songs are found by id on the same phone, else by file`() {
        val songs = listOf(
            BackupSong("same", "external_primary/Music/gone.mp3"),
            BackupSong("old1", "external_primary/Music/Live/a.mp3"),
            BackupSong("old2", "external_primary/Other/b.mp3"),
            BackupSong("old3", "external_primary/Music/missing.mp3"),
        )
        val present = listOf(
            "n1" to "external_primary/Music/Live/a.mp3",
            "n2" to "1234-ABCD/Songs/Other/b.mp3",
        )
        assertEquals(
            mapOf("same" to "same", "old1" to "n1", "old2" to "n2"),
            resolveSongs(songs, known = setOf("same", "n1", "n2"), present = present),
        )
    }

    @Test
    fun `merging a playlist adds only what it doesn't hold, counted per song`() {
        assertEquals(listOf("c", "a"), playlistAdditions(listOf("a", "b", "c", "a"), listOf("b", "a")))
        assertEquals(emptyList<String>(), playlistAdditions(listOf("a", "b"), listOf("a", "b", "b")))
        assertEquals(listOf("a", "b"), playlistAdditions(listOf("a", "b"), emptyList()))
    }
}

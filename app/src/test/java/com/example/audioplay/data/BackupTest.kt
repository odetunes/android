package com.example.audioplay.data

import com.example.audioplay.data.db.SongPlaysEntity
import com.example.audioplay.data.db.SongSectionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {

    @Test
    fun `a backup reads back as it was written`() {
        val backup = Backup(
            createdAtMs = 5,
            songs = listOf(BackupSong("k1", "external_primary/Music/a.mp3", "A")),
            playlists = listOf(BackupPlaylist("Road", 1, listOf("k1", "k1"), cover = "/9j/4AAQSkZJRg=="), BackupPlaylist("Empty")),
            favorites = listOf(BackupMark("k1", 2)),
            plays = listOf(BackupPlays("k1", 2, 4)),
            eqPresets = listOf(BackupEqPreset("Bass", -1f, "3,2,0,0,0", 6)),
            sections = listOf(BackupSection("k1", "Solo", 61_000, 75_500, 7)),
            folderRules = listOf(BackupFolderRule("Music/", include = true)),
            lengthLimit = LengthLimit(15_000, 0),
            settings = mapOf("miniPlayer.style" to "CARD"),
            switches = mapOf("miniPlayer.blur" to false),
            ui = BackupUi(theme = "DARK", startScreen = BackupUi.LAST_USED),
        )
        assertEquals(BackupText.Readable(backup), Backup.read(Backup.encode(backup)))
    }

    @Test
    fun `fields it doesn't know are skipped, missing ones get defaults`() {
        val text = """{"format":"ode-tunes-backup","version":1,"later":[1,2],"favorites":[{"song":"k","atMs":1}]}"""
        assertEquals(BackupText.Readable(Backup(favorites = listOf(BackupMark("k", 1)))), Backup.read(text))
    }

    @Test
    fun `other files aren't backups`() {
        for (text in listOf("#EXTM3U\n/sdcard/a.mp3", """{"format":"something-else"}""", """{"songs":"not a list"}""", "", "{}", "[1,2]")) {
            assertEquals(text, BackupText.NotABackup, Backup.read(text))
        }
        // Ours, but damaged.
        assertEquals(BackupText.NotABackup, Backup.read("""{"format":"ode-tunes-backup","version":1,"songs":"not a list"}"""))
    }

    @Test
    fun `a newer version is told apart before its fields are read`() {
        // A later app changed what "songs" holds: still "newer", not "damaged".
        assertEquals(BackupText.TooNew, Backup.read("""{"format":"ode-tunes-backup","version":2,"songs":{"changed":true}}"""))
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
            M3u.Known("n1", "external_primary/Music/Live/a.mp3"),
            M3u.Known("n2", "1234-ABCD/Songs/Other/b.mp3"),
        )
        assertEquals(
            mapOf("same" to "same", "old1" to "n1", "old2" to "n2"),
            resolveSongs(songs, known = setOf("same", "n1", "n2"), present = present, paths = StoragePaths("/storage/emulated/0")),
        )
    }

    @Test
    fun `restored plays keep counts, count up an older backup's marks, and keep the higher count per song`() {
        val backup = Backup(
            plays = listOf(BackupPlays("x", 5, 100), BackupPlays("y", 2, 300), BackupPlays("gone", 9, 1)),
            // An older backup's one mark per play.
            history = listOf(BackupMark("z", 10), BackupMark("z", 40), BackupMark("z", 20)),
        )
        // x and y are the same song on this phone; "gone" isn't here.
        val keyOf = mapOf("x" to "p1", "y" to "p1", "z" to "p2")
        assertEquals(
            setOf(SongPlaysEntity("p1", 5, 300), SongPlaysEntity("p2", 3, 40)),
            restoredPlays(backup, keyOf).toSet(),
        )
    }

    @Test
    fun `a backup playlist merges into the phone's playlist of the same name, any case or outer spaces`() {
        assertEquals(listOf(1, null), playlistMatches(listOf("  mix ", "Road"), listOf("Chill", "Mix")))
    }

    @Test
    fun `same names pair up in order, so two playlists of one name stay two`() {
        assertEquals(listOf(0, 2), playlistMatches(listOf("Mix", "Mix"), listOf("Mix", "Chill", "Mix")))
    }

    @Test
    fun `more of a name in the backup than on the phone makes the rest anew`() {
        assertEquals(listOf(0, null, null), playlistMatches(listOf("Mix", "Mix", "Mix"), listOf("Mix")))
    }

    @Test
    fun `fewer of a name in the backup merge into the first ones on the phone`() {
        assertEquals(listOf(0), playlistMatches(listOf("Mix"), listOf("Mix", "Mix")))
    }

    @Test
    fun `restoring again pairs each backup playlist with the one the first restore made`() {
        // The first restore onto an empty phone makes both, in the backup's order.
        val backup = listOf("Mix", "Mix")
        assertEquals(listOf(null, null), playlistMatches(backup, emptyList()))
        assertEquals(listOf(0, 1), playlistMatches(backup, listOf("Mix", "Mix")))
    }

    @Test
    fun `nothing to match`() {
        assertEquals(emptyList<Int?>(), playlistMatches(emptyList(), listOf("Mix")))
    }

    @Test
    fun `merging a playlist adds only what it doesn't hold, counted per song`() {
        assertEquals(listOf("c", "a"), playlistAdditions(listOf("a", "b", "c", "a"), listOf("b", "a")))
        assertEquals(emptyList<String>(), playlistAdditions(listOf("a", "b"), listOf("a", "b", "b")))
        assertEquals(listOf("a", "b"), playlistAdditions(listOf("a", "b"), emptyList()))
    }

    @Test
    fun `sections are added to songs on this phone, once`() {
        val keyOf = mapOf("b1" to "k1", "b2" to "k2")
        val existing = listOf(SongSectionEntity(1, "k1", "Solo", 1_000, 5_000, 0))
        val backup = listOf(
            BackupSection("b1", " solo ", 1_000, 5_000, 3), // the phone has it (any case, trimmed)
            BackupSection("b1", "Solo", 1_000, 6_000, 3), // other times: another section
            BackupSection("b2", "Intro", 0, 4_000, 4),
            BackupSection("b2", "Intro", 0, 4_000, 4), // twice in the backup: once
            BackupSection("gone", "Bridge", 0, 4_000, 5), // song not on this phone
            BackupSection("b2", "  ", 0, 4_000, 5), // damaged: no name
            BackupSection("b2", "Back", 4_000, 4_000, 5), // damaged: no length
        )
        assertEquals(
            listOf(
                SongSectionEntity(songKey = "k1", name = "Solo", startMs = 1_000, endMs = 6_000, createdAtMs = 3),
                SongSectionEntity(songKey = "k2", name = "Intro", startMs = 0, endMs = 4_000, createdAtMs = 4),
            ),
            sectionAdditions(backup, existing, keyOf),
        )
    }
}

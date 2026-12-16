package com.example.audioplay.data

import com.example.audioplay.data.db.SongPlaysEntity
import com.example.audioplay.data.db.SongSectionEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Everything the user made in the app, as one JSON file: playlists (with
 * their cover pictures), favourites, hidden songs, play history, saved
 * sections of songs, equalizer presets, what the library
 * includes, and the settings. Music files aren't in it: they stay where they
 * are, and a restore finds them again by their path (see [resolveSongs]).
 *
 * Songs are listed once in [songs] and referred to by [BackupSong.id]
 * everywhere else. Every field has a default, so a later version can add
 * fields and still read older files.
 */
@Serializable
data class Backup(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val createdAtMs: Long = 0,
    val songs: List<BackupSong> = emptyList(),
    val playlists: List<BackupPlaylist> = emptyList(),
    val favorites: List<BackupMark> = emptyList(),
    val hidden: List<BackupMark> = emptyList(),
    /** How often each played song was played, and when last. */
    val plays: List<BackupPlays> = emptyList(),
    /** What backups made before [plays] held instead: one mark per counted play. Read, no longer written. */
    val history: List<BackupMark> = emptyList(),
    val eqPresets: List<BackupEqPreset> = emptyList(),
    /** Saved sections of songs (A-B repeat). */
    val sections: List<BackupSection> = emptyList(),
    val folderRules: List<BackupFolderRule> = emptyList(),
    val lengthLimit: LengthLimit? = null,
    /** The DataStore settings by key: text values... */
    val settings: Map<String, String> = emptyMap(),
    /** ...and on/off ones. */
    val switches: Map<String, Boolean> = emptyMap(),
    val ui: BackupUi = BackupUi(),
) {
    companion object {
        const val FORMAT = "ode-tunes-backup"
        const val VERSION = 1

        /** The largest file a restore reads: far beyond a library of 100,000 songs' backup. */
        const val MAX_FILE_BYTES = 64 shl 20

        // encodeDefaults: every field is written, format and version included.
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun encode(backup: Backup): String = json.encodeToString(backup)

        /**
         * What [text] holds. Ours only if its format says so (no default
         * counts). The version is checked before the rest is read: a newer
         * app may have changed what a field holds, which would otherwise
         * read as a damaged file.
         */
        fun read(text: String): BackupText = try {
            val element = json.parseToJsonElement(text).jsonObject
            when {
                element["format"]?.jsonPrimitive?.content != FORMAT -> BackupText.NotABackup
                (element["version"]?.jsonPrimitive?.intOrNull ?: VERSION) > VERSION -> BackupText.TooNew
                else -> BackupText.Readable(json.decodeFromJsonElement<Backup>(element))
            }
        } catch (_: SerializationException) {
            BackupText.NotABackup
        } catch (_: IllegalArgumentException) {
            BackupText.NotABackup
        }
    }
}

/** What a backup file's text holds (see [Backup.read]). */
sealed interface BackupText {
    data class Readable(val backup: Backup) : BackupText

    /** Made by a newer version of the app, which this one can't read safely. */
    data object TooNew : BackupText

    /** Not a backup (or damaged). */
    data object NotABackup : BackupText
}

/** A song a backup refers to: its [id] on the phone that made the backup, and where its file was. */
@Serializable
data class BackupSong(
    val id: String,
    val path: String,
    val title: String = "",
    /** For one track of an album kept as one file (see CueTracks): its number in the file's cue sheet. */
    val track: Int? = null,
)

/**
 * A playlist: its songs' ids in order (a song may appear twice), and the
 * picture chosen as its cover (the image file's bytes in Base64; null = the
 * automatic cover).
 */
@Serializable
data class BackupPlaylist(
    val name: String,
    val createdAtMs: Long = 0,
    val songs: List<String> = emptyList(),
    val cover: String? = null,
)

/** A song and a time: when it was made a favourite, hidden, or (in older backups) played. */
@Serializable
data class BackupMark(val song: String, val atMs: Long)

/** A song's [plays] and when it was last played. */
@Serializable
data class BackupPlays(val song: String, val plays: Int, val lastAtMs: Long)

/** A song's saved section: its [name], from [startMs] to [endMs]. */
@Serializable
data class BackupSection(val song: String, val name: String, val startMs: Long, val endMs: Long, val createdAtMs: Long = 0)

@Serializable
data class BackupEqPreset(val name: String, val preampDb: Float, val gainsDb: String, val createdAtMs: Long = 0)

@Serializable
data class BackupFolderRule(val folder: String, val include: Boolean, val addedAtMs: Long = 0)

/**
 * The settings read before the first frame (theme, start screen, bottom bar
 * and header button), which live outside DataStore. Names of ThemeMode and
 * Tab; startScreen [LAST_USED] = the last tab used; navLayout as
 * NavLayout.encode writes it. null = not in the backup.
 */
@Serializable
data class BackupUi(val theme: String? = null, val startScreen: String? = null, val navLayout: String? = null) {
    companion object {
        const val LAST_USED = "LAST_USED"
    }
}

/** How a restore went. */
sealed interface RestoreResult {
    /** Not a backup (or damaged). */
    data object NotABackup : RestoreResult

    /** Made by a newer version of the app, which this one can't read safely. */
    data object TooNew : RestoreResult

    /** Restored; [missingSongs] of the backup's songs aren't on this phone. [ui] is left for the caller to apply. */
    data class Done(val missingSongs: Int, val ui: BackupUi) : RestoreResult
}

/**
 * Which song on this phone each backup song is, by backup id. The same
 * phone keeps its ids, so an id it knows is that song (even while its file
 * is away). Otherwise the song is found by its file, as an M3U line is (see
 * M3u.match): same path, or same name in the most alike folders. Songs found
 * neither way are left out.
 *
 * @param known every song id this phone has.
 * @param present every song on the phone now, with its stored path.
 */
fun resolveSongs(
    songs: List<BackupSong>,
    known: Set<String>,
    present: List<M3u.Known>,
    paths: StoragePaths,
): Map<String, String> {
    val find = M3u.matcher(present.map { it.copy(path = paths.absolute(it.path)) })
    return songs.mapNotNull { song ->
        val key = if (song.id in known) song.id else find(M3u.Wanted(paths.absolute(song.path), song.track, song.title))
        key?.let { song.id to it }
    }.toMap()
}

/**
 * The play counts a backup restores, by song on this phone ([keyOf]: backup
 * id → phone key; songs not on this phone are left out). An older backup's
 * one mark per play is counted up. Where several backup songs are the same
 * song here, the higher count and the later time are kept, as the merge
 * into the phone's own counts does (HistoryDao.merge).
 */
fun restoredPlays(backup: Backup, keyOf: Map<String, String>): List<SongPlaysEntity> {
    val counted = backup.history.groupBy { it.song }.map { (song, marks) -> BackupPlays(song, marks.size, marks.maxOf { it.atMs }) }
    return (backup.plays + counted)
        .mapNotNull { p -> keyOf[p.song]?.let { SongPlaysEntity(it, p.plays, p.lastAtMs) } }
        .groupBy { it.songKey }
        .map { (key, rows) -> SongPlaysEntity(key, rows.maxOf { it.plays }, rows.maxOf { it.lastPlayedAtMs }) }
}

/**
 * Which playlist on the phone each of a backup's playlists merges into, by
 * name (any case, outer spaces aside): an index into [phone], or null to
 * make it anew. Same names pair up in order, the first of a name in the
 * backup with the first on the phone, the second with the second, so two
 * playlists of one name stay two, and restoring the same backup again
 * merges each into its own copy.
 */
fun playlistMatches(backup: List<String>, phone: List<String>): List<Int?> {
    val free = phone.indices.groupByTo(mutableMapOf(), { nameKey(phone[it]) }) { it }
    return backup.map { name -> free[nameKey(name)]?.removeFirstOrNull() }
}

private fun nameKey(name: String) = name.trim().lowercase()

/**
 * What merging a backup's playlist into one of the same name adds: its songs
 * that the playlist doesn't hold yet, in the backup's order. Counted per
 * song, so a song the backup holds twice and the playlist once is added once
 * more, and restoring the same backup again adds nothing.
 */
fun playlistAdditions(backup: List<String>, existing: List<String>): List<String> {
    val held = existing.groupingBy { it }.eachCount().toMutableMap()
    return backup.filter { key ->
        val n = held[key] ?: 0
        if (n > 0) held[key] = n - 1
        n == 0
    }
}

/**
 * The sections a backup adds, by song on this phone ([keyOf]: backup id →
 * phone key; songs not on this phone are left out): those the song doesn't
 * have yet. A section is the same when its name (any case) and both ends
 * are, so restoring the same backup again adds nothing.
 */
fun sectionAdditions(backup: List<BackupSection>, existing: List<SongSectionEntity>, keyOf: Map<String, String>): List<SongSectionEntity> {
    fun sameness(songKey: String, name: String, startMs: Long, endMs: Long) = listOf(songKey, name.trim().lowercase(), startMs, endMs)
    val held = existing.mapTo(HashSet()) { sameness(it.songKey, it.name, it.startMs, it.endMs) }
    return backup.mapNotNull { section ->
        val key = keyOf[section.song] ?: return@mapNotNull null
        val name = section.name.trim()
        if (name.isEmpty() || section.endMs <= section.startMs) return@mapNotNull null // damaged
        if (!held.add(sameness(key, name, section.startMs, section.endMs))) return@mapNotNull null
        SongSectionEntity(songKey = key, name = name, startMs = section.startMs, endMs = section.endMs, createdAtMs = section.createdAtMs)
    }
}

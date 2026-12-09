package com.example.audioplay.data

import androidx.room.withTransaction
import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.EqPresetEntity
import com.example.audioplay.data.db.FavoriteEntity
import com.example.audioplay.data.db.FolderRuleEntity
import com.example.audioplay.data.db.HiddenSongEntity
import com.example.audioplay.data.db.LibraryOptionsEntity
import com.example.audioplay.data.db.PlayEntity
import com.example.audioplay.data.db.PlaylistEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Backing up everything the user made to one file, and restoring it.
 *
 * A restore MERGES: nothing on the phone is removed. Playlists, favourites,
 * hidden songs, play history and presets are added where missing (a
 * playlist of the same name gets the songs it lacks); settings, folder rules
 * and the length limit take the backup's values.
 *
 * Main-safe: the JSON and the merge run on [Dispatchers.Default].
 */
class BackupRepository(private val db: AppDatabase, private val settings: Settings) {

    private val dao = db.backup()
    private val playlists = db.playlists()

    /** The backup file's text. [ui] = the settings kept outside DataStore. */
    suspend fun backup(ui: BackupUi, nowMs: Long = System.currentTimeMillis()): String = withContext(Dispatchers.Default) {
        val (text, switches) = settings.snapshot()
        val entries = dao.entries().groupBy { it.playlistId }
        val options = dao.options()
        Backup.encode(
            Backup(
                createdAtMs = nowMs,
                songs = dao.referencedSongs().map { BackupSong(it.key, it.path, it.title) },
                playlists = dao.playlists().map { p ->
                    BackupPlaylist(p.name, p.createdAtMs, entries[p.id].orEmpty().map { it.songKey })
                },
                favorites = dao.favorites().map { BackupMark(it.songKey, it.addedAtMs) },
                hidden = dao.hidden().map { BackupMark(it.songKey, it.hiddenAtMs) },
                history = dao.history().map { BackupMark(it.songKey, it.playedAtMs) },
                eqPresets = dao.eqPresets().map { BackupEqPreset(it.name, it.preampDb, it.gainsDb, it.createdAtMs) },
                folderRules = db.libraryFilters().rules().map { BackupFolderRule(it.folder, it.include, it.addedAtMs) },
                lengthLimit = options?.let { LengthLimit(it.minDurationMs, it.maxDurationMs) },
                settings = text,
                switches = switches,
                ui = ui,
            ),
        )
    }

    /** Merges the backup in [text] into what's on the phone (see the class). */
    suspend fun restore(text: String): RestoreResult = withContext(Dispatchers.Default) {
        val backup = Backup.decode(text) ?: return@withContext RestoreResult.NotABackup
        if (backup.version > Backup.VERSION) return@withContext RestoreResult.TooNew

        // One transaction: a failure part way leaves the database as it was.
        val missing = db.withTransaction {
            val keyOf = resolveSongs(backup.songs, dao.keys().toSet(), db.songs().presentPaths().map { it.key to it.path })

            val held = dao.entries().groupBy({ it.playlistId }, { it.songKey })
            val byName = dao.playlists().associateBy { it.name.trim().lowercase() }
            for (playlist in backup.playlists) {
                val keys = playlist.songs.mapNotNull(keyOf::get)
                val existing = byName[playlist.name.trim().lowercase()]
                if (existing != null) {
                    playlists.append(existing.id, playlistAdditions(keys, held[existing.id].orEmpty()))
                } else if (keys.isNotEmpty() || playlist.songs.isEmpty()) {
                    // Not made when it had songs but none are on this phone: it would be empty.
                    val id = playlists.insert(PlaylistEntity(name = playlist.name.trim(), createdAtMs = playlist.createdAtMs))
                    playlists.append(id, keys)
                }
            }

            dao.insertFavorites(backup.favorites.mapNotNull { m -> keyOf[m.song]?.let { FavoriteEntity(it, m.atMs) } })
            dao.insertHidden(backup.hidden.mapNotNull { m -> keyOf[m.song]?.let { HiddenSongEntity(it, m.atMs) } })

            val played = dao.history().map { it.songKey to it.playedAtMs }.toSet()
            dao.insertHistory(
                backup.history
                    .mapNotNull { m -> keyOf[m.song]?.let { it to m.atMs } }
                    .filter { it !in played }
                    .distinct()
                    .map { (key, at) -> PlayEntity(songKey = key, playedAtMs = at) },
            )

            val presetNames = dao.eqPresets().map { it.name.trim().lowercase() }.toSet()
            dao.insertEqPresets(
                backup.eqPresets
                    .filter { it.name.trim().lowercase() !in presetNames }
                    .distinctBy { it.name.trim().lowercase() }
                    .map { EqPresetEntity(name = it.name.trim(), preampDb = it.preampDb, gainsDb = it.gainsDb, createdAtMs = it.createdAtMs) },
            )

            dao.upsertFolderRules(backup.folderRules.map { FolderRuleEntity(it.folder, it.include, it.addedAtMs) })
            backup.lengthLimit?.let {
                db.libraryFilters().setOptions(LibraryOptionsEntity(minDurationMs = it.minDurationMs, maxDurationMs = it.maxDurationMs))
            }

            backup.songs.count { it.id !in keyOf }
        }
        settings.putAll(backup.settings, backup.switches)
        RestoreResult.Done(missing, backup.ui)
    }
}

package com.example.audioplay.data

import androidx.room.withTransaction
import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.EqPresetEntity
import com.example.audioplay.data.db.FavoriteEntity
import com.example.audioplay.data.db.FolderRuleEntity
import com.example.audioplay.data.db.HiddenSongEntity
import com.example.audioplay.data.db.LibraryOptionsEntity
import com.example.audioplay.data.db.PlaylistEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64

/**
 * Backing up everything the user made to one file, and restoring it.
 *
 * A restore MERGES: nothing on the phone is removed. Playlists, favourites,
 * hidden songs, sections and presets are added where missing (a playlist of the same
 * name gets the songs it lacks, and the backup's cover picture if it has none); each song's play count becomes the higher
 * of the two; settings, folder rules and the length limit take the backup's
 * values.
 *
 * Main-safe: the JSON and the merge run on [Dispatchers.Default].
 */
class BackupRepository(
    private val db: AppDatabase,
    private val settings: Settings,
    private val paths: StoragePaths,
    private val covers: PlaylistCovers,
) {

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
                songs = dao.referencedSongs().map { BackupSong(it.key, it.path, it.title, it.cueTrack) },
                playlists = dao.playlists().map { p ->
                    BackupPlaylist(
                        p.name,
                        p.createdAtMs,
                        entries[p.id].orEmpty().map { it.songKey },
                        cover = p.cover?.let { covers.read(it) }?.let { Base64.encode(it) },
                    )
                },
                favorites = dao.favorites().map { BackupMark(it.songKey, it.addedAtMs) },
                hidden = dao.hidden().map { BackupMark(it.songKey, it.hiddenAtMs) },
                plays = dao.plays().map { BackupPlays(it.songKey, it.plays, it.lastPlayedAtMs) },
                eqPresets = dao.eqPresets().map { BackupEqPreset(it.name, it.preampDb, it.gainsDb, it.createdAtMs) },
                sections = dao.sections().map { BackupSection(it.songKey, it.name, it.startMs, it.endMs, it.createdAtMs) },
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
        val backup = when (val read = Backup.read(text)) {
            is BackupText.Readable -> read.backup
            BackupText.TooNew -> return@withContext RestoreResult.TooNew
            BackupText.NotABackup -> return@withContext RestoreResult.NotABackup
        }

        // One transaction: a failure part way leaves the database as it was
        // (a picture saved by then is cleared as unused, see PlaylistCovers).
        val missing = covers.recording {
            db.withTransaction {
                val keyOf = resolveSongs(backup.songs, dao.keys().toSet(), db.songs().presentPaths().map { M3u.Known(it.key, it.path, it.cueTrack, it.title, it.artist) }, paths)

                val held = dao.entries().groupBy({ it.playlistId }, { it.songKey })
                val byName = dao.playlists().associateBy { it.name.trim().lowercase() }.toMutableMap()
                for (playlist in backup.playlists) {
                    val keys = playlist.songs.mapNotNull(keyOf::get)
                    val nameKey = playlist.name.trim().lowercase()
                    val existing = byName[nameKey]
                    if (existing != null) {
                        playlists.append(existing.id, playlistAdditions(keys, held[existing.id].orEmpty()))
                        if (existing.cover == null) {
                            restoredCover(playlist)?.let { cover ->
                                playlists.setCover(existing.id, cover)
                                byName[nameKey] = existing.copy(cover = cover) // a later same-name entry keeps it
                            }
                        }
                    } else if (keys.isNotEmpty() || playlist.songs.isEmpty()) {
                        // Not made when it had songs but none are on this phone: it would be empty.
                        playlists.create(
                            PlaylistEntity(name = playlist.name.trim(), createdAtMs = playlist.createdAtMs, cover = restoredCover(playlist)),
                            keys,
                        )
                    }
                }

                dao.insertFavorites(backup.favorites.mapNotNull { m -> keyOf[m.song]?.let { FavoriteEntity(it, m.atMs) } })
                dao.insertHidden(backup.hidden.mapNotNull { m -> keyOf[m.song]?.let { HiddenSongEntity(it, m.atMs) } })

                db.history().merge(restoredPlays(backup, keyOf))

                dao.insertSections(sectionAdditions(backup.sections, dao.sections(), keyOf))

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
        }
        settings.putAll(backup.settings, backup.switches)
        RestoreResult.Done(missing, backup.ui)
    }

    /** Saves [playlist]'s cover picture from the backup. @return its file name; null if it has none, or it isn't a picture. */
    private suspend fun restoredCover(playlist: BackupPlaylist): String? {
        val bytes = try {
            Base64.decode(playlist.cover ?: return null)
        } catch (_: IllegalArgumentException) {
            return null // not Base64: a damaged entry
        }
        return covers.save(bytes)
    }
}

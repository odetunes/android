package com.example.audioplay.data

import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.FolderRuleEntity
import com.example.audioplay.data.db.LibraryOptionsEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

/** A folder rule as the app uses it: [include] = only-these, else skip. */
data class FolderRule(val folder: String, val include: Boolean)

/**
 * Which part of the device is the library: folders to include or skip, and
 * the shortest length to list. Stored in the database because the song
 * queries apply them (see LISTED_SONG); every list follows a change at once.
 */
class LibraryFilters(db: AppDatabase) {

    private val dao = db.libraryFilters()

    val rules: Flow<List<FolderRule>> =
        dao.observeRules().map { rows -> rows.map { FolderRule(it.folder, it.include) } }

    val lengthLimit: Flow<LengthLimit> = dao.observeLengthLimit().map { it ?: LengthLimit() }.distinctUntilChanged()

    /** Every folder holding audio on the device, whatever the rules say. */
    val folderTree: Flow<FolderTree> = dao.observeSongFolders()
        .map { rows -> FolderTree(rows.map { songFolder(it.folder, it.path) }) }
        .flowOn(Dispatchers.Default)

    /** Adds or changes [folder]'s rule. */
    suspend fun setRule(folder: String, include: Boolean) =
        dao.upsert(FolderRuleEntity(folder, include, System.currentTimeMillis()))

    suspend fun removeRule(folder: String) = dao.delete(folder)

    /** Shows only [folders]: they become the only include rules; skipped folders stay skipped. */
    suspend fun includeOnly(folders: List<String>) {
        val now = System.currentTimeMillis()
        dao.includeOnly(folders.map { FolderRuleEntity(it, include = true, addedAtMs = now) })
    }

    /** Skips [folders]. */
    suspend fun exclude(folders: List<String>) {
        val now = System.currentTimeMillis()
        dao.upsertAll(folders.map { FolderRuleEntity(it, include = false, addedAtMs = now) })
    }

    /** The rules as they are now, to put back with [restore] (Undo). */
    suspend fun snapshot(): List<FolderRuleEntity> = dao.rules()

    suspend fun restore(snapshot: List<FolderRuleEntity>) = dao.replaceAll(snapshot)

    suspend fun setLengthLimit(limit: LengthLimit) =
        dao.setOptions(LibraryOptionsEntity(minDurationMs = limit.minDurationMs, maxDurationMs = limit.maxDurationMs))
}

/** The song lengths the library lists: from [minDurationMs] to [maxDurationMs]; 0 = no limit that way. */
@Serializable
data class LengthLimit(val minDurationMs: Long = 0, val maxDurationMs: Long = 0)

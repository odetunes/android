package com.example.audioplay.data

import android.net.Uri
import com.example.audioplay.data.db.AppDatabase
import com.example.audioplay.data.db.FavoriteEntity
import com.example.audioplay.data.db.PlaylistEntity
import com.example.audioplay.data.db.PlaylistEntryEntity
import com.example.audioplay.data.db.PlaylistSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** A song as a playlist holds it: [entryId] identifies this occurrence. */
data class PlaylistItem(val entryId: Long, val song: Song)

/**
 * An imported playlist: its id (null: none of its songs are here), the [name]
 * it was given, and how many of the songs its file [listed] were [found].
 */
data class M3uImport(val playlistId: Long?, val name: String, val found: Int, val listed: Int)

/**
 * Playlists (user-made, custom order), Favourites, and the automatic lists
 * built from play history: Recent and Top N.
 */
class PlaylistRepository(db: AppDatabase, private val paths: StoragePaths, private val covers: PlaylistCovers) {

    private val playlists = db.playlists()
    private val favorites = db.favorites()
    private val history = db.history()
    private val songs = db.songs()

    // Playlists

    fun playlists(): Flow<List<PlaylistSummary>> = playlists.observePlaylists()

    fun songs(playlistId: Long): Flow<List<PlaylistItem>> =
        playlists.observeSongs(playlistId).map { rows -> rows.map { PlaylistItem(it.entryId, it.song.toSong()) } }

    /** A new playlist [name], holding [songKeys] (none: empty) from the start. @return its id. */
    suspend fun create(name: String, songKeys: List<String> = emptyList()): Long =
        playlists.create(PlaylistEntity(name = name.trim(), createdAtMs = System.currentTimeMillis()), songKeys)

    suspend fun rename(playlistId: Long, name: String) = playlists.rename(playlistId, name.trim())

    suspend fun delete(playlistId: Long) {
        playlists.delete(playlistId)?.let { covers.delete(it) }
    }

    /**
     * Each playlist's first [COVER_CANDIDATES] listed songs' artwork, in
     * playlist order, by playlist id (playlists with none are left out), for
     * the automatic covers. Only that many: a cover needs four with artwork,
     * and each one tried is a file read (which songs have artwork isn't known
     * until then); a long playlist of songs without any would try them all.
     */
    fun coverSongs(): Flow<Map<Long, List<SongArt>>> = playlists.observeCoverSongs().map { rows ->
        val byPlaylist = HashMap<Long, MutableList<SongArt>>()
        for (row in rows) {
            val songs = byPlaylist.getOrPut(row.playlistId) { ArrayList(COVER_CANDIDATES) }
            if (songs.size < COVER_CANDIDATES) songs += SongArt(row.songKey, row.uri)
        }
        byPlaylist
    }
        // Every playlist's every song: too much for the main thread. Most
        // library changes leave the candidates as they were: no new covers then.
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()

    /** [playlist]'s cover: its chosen picture, else one made from [songs] (see [coverSongs]). */
    fun cover(playlist: PlaylistEntity, songs: List<SongArt>): PlaylistCover =
        PlaylistCover(playlist.id, playlist.cover?.let(covers::file), songs)

    /** Makes the picture at [picture] the playlist's cover. @return false if it can't be read as a picture. */
    suspend fun setCover(playlistId: Long, picture: Uri): Boolean = covers.recording {
        val name = covers.save(picture) ?: return@recording false
        playlists.setCover(playlistId, name)?.let { covers.delete(it) }
        true
    }

    /** Back to the automatic cover. */
    suspend fun removeCover(playlistId: Long) {
        playlists.setCover(playlistId, null)?.let { covers.delete(it) }
    }

    /** Deletes picture files no playlist uses (see [PlaylistCovers]). */
    suspend fun deleteUnusedCovers() = covers.deleteUnused { playlists.covers().toSet() }

    /** Adds songs to the end, in the given order. */
    suspend fun add(playlistId: Long, songKeys: List<String>) = playlists.append(playlistId, songKeys)

    /** The playlist as an M3U file's text (songs shown in it, in order), built on [Dispatchers.Default]. */
    suspend fun exportM3u(playlistId: Long): String = withContext(Dispatchers.Default) {
        M3u.write(
            playlists.songs(playlistId).map { row ->
                val song = row.song
                M3u.Entry(paths.absolute(song.path), song.durationMs / 1000, song.artist, song.title)
            },
        )
    }

    /**
     * A new playlist [name] from an M3U file's [text], with the songs it
     * lists that are on this device. null if the file lists no songs at all
     * (not a playlist); otherwise how many of the listed songs were found,
     * and the new playlist (none is made when none were found). Reading the
     * file and matching its songs run on [Dispatchers.Default].
     */
    suspend fun importM3u(name: String, text: String): M3uImport? = withContext(Dispatchers.Default) {
        val lines = M3u.read(text)
        if (lines.isEmpty()) return@withContext null
        val keys = M3u.match(lines, songs.presentPaths().map { M3u.Known(it.key, paths.absolute(it.path), it.cueTrack, it.title, it.artist) })
        val id = if (keys.isEmpty()) null else create(name, keys)
        M3uImport(id, name.trim(), found = keys.size, listed = lines.size)
    }

    /** Moves an entry to just after [afterEntryId] (null = to the top). */
    suspend fun move(playlistId: Long, entryId: Long, afterEntryId: Long?) =
        playlists.move(playlistId, entryId, afterEntryId)

    /** Removes one entry. @return it, so an Undo can put it back exactly where it was. */
    suspend fun remove(entryId: Long): PlaylistEntryEntity? =
        playlists.entry(entryId)?.also { playlists.deleteEntry(entryId) }

    /** Puts back an entry returned by [remove]: same id, same position. */
    suspend fun restore(entry: PlaylistEntryEntity) = playlists.insertEntries(listOf(entry))

    // Favourites

    fun favoriteKeys(): Flow<Set<String>> = favorites.observeKeys().map { it.toSet() }

    /** Newest favourite first. */
    fun favoriteSongs(): Flow<List<Song>> = favorites.observeSongs().map { rows -> rows.map { it.toSong() } }

    /** @return true if the song is now a favourite. */
    suspend fun toggleFavorite(songKey: String): Boolean = favorites.toggle(songKey, System.currentTimeMillis())

    /** Makes [songKeys] favourites ([on]) or not; ones already so are left as they are. */
    suspend fun setFavorite(songKeys: List<String>, on: Boolean) {
        if (on) favorites.add(songKeys.map { FavoriteEntity(it, System.currentTimeMillis()) }) else favorites.remove(songKeys)
    }

    // From play history

    fun recent(limit: Int = 100): Flow<List<Song>> = history.observeRecent(limit).map { rows -> rows.map { it.toSong() } }

    fun top(limit: Int = 100): Flow<List<Song>> = history.observeTop(limit).map { rows -> rows.map { it.toSong() } }

    private companion object {
        const val COVER_CANDIDATES = 20
    }
}

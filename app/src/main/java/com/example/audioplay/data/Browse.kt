package com.example.audioplay.data

/*
 * The Artist, Album, Folder and Genre tabs: the library grouped four ways. Computed
 * from the song list in memory (fast for tens of thousands of songs), so the
 * groups are always consistent with the library.
 */

data class ArtistGroup(
    /** null = songs with no artist tag ("Unknown artist"). */
    val name: String?,
    val songCount: Int,
    /** When the newest of its songs was added, for "Date Added" sorting. */
    val latestAddedSec: Long,
    /** A song whose artwork represents the group. */
    val cover: Song,
)

data class GenreGroup(
    /** null = songs with no genre tag ("Unknown genre"). */
    val name: String?,
    val songCount: Int,
    val latestAddedSec: Long,
    val cover: Song,
)

data class AlbumGroup(
    val albumId: Long,
    val title: String?,
    /** The album's artist, or null when its songs have different artists ("Various artists"). */
    val artist: String?,
    val year: Int?,
    val songCount: Int,
    val latestAddedSec: Long,
    val cover: Song,
)

data class FolderGroup(
    /** e.g. "Music/Live/" */
    val path: String,
    val songCount: Int,
    val latestAddedSec: Long,
) {
    /** The last part of the path, e.g. "Live". */
    val name: String get() = FolderTree.nameOf(path)
}

fun groupArtists(songs: List<Song>): List<ArtistGroup> =
    songs.groupBy { it.artist }.map { (name, list) ->
        ArtistGroup(name, list.size, list.maxOf { it.dateAddedSec }, list.first())
    }

fun groupGenres(songs: List<Song>): List<GenreGroup> =
    songs.groupBy { it.genre }.map { (name, list) ->
        GenreGroup(name, list.size, list.maxOf { it.dateAddedSec }, list.first())
    }

fun groupAlbums(songs: List<Song>): List<AlbumGroup> =
    songs.groupBy { it.albumId }.map { (id, list) ->
        val artists = list.mapTo(HashSet()) { it.artist }
        AlbumGroup(
            albumId = id,
            title = list.first().album,
            artist = artists.singleOrNull(),
            year = list.mapNotNull { it.year }.maxOrNull(),
            songCount = list.size,
            latestAddedSec = list.maxOf { it.dateAddedSec },
            cover = albumOrder(list).first(),
        )
    }

fun groupFolders(songs: List<Song>): List<FolderGroup> =
    songs.groupBy { it.folder }.map { (path, list) ->
        FolderGroup(path, list.size, list.maxOf { it.dateAddedSec })
    }

/** An album's songs in play order: by disc and track, untracked songs last. */
fun albumOrder(songs: List<Song>): List<Song> =
    songs.sortedWith(compareBy<Song, Int?>(nullsLast()) { it.track }.thenBy { it.title.lowercase() })

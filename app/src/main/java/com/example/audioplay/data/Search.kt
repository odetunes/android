package com.example.audioplay.data

import java.text.Normalizer

data class SearchResults(
    val songs: List<Song>,
    val albums: List<AlbumGroup>,
    val artists: List<ArtistGroup>,
) {
    val isEmpty get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty()

    companion object {
        val NONE = SearchResults(emptyList(), emptyList(), emptyList())
    }
}

/**
 * Search over the library. Built once per library change; each query then only
 * compares prepared strings.
 *
 * Matching ignores case and accents ("beyonce" finds "Beyoncé"), and every
 * word must match somewhere: "queen live" finds Queen's live albums. A song
 * matches on its title, artist or album; an album on its title or artist.
 */
class SearchIndex(songs: List<Song>, albums: List<AlbumGroup>, artists: List<ArtistGroup>) {

    private val songs = songs.map { it to fold("${it.title} ${it.artist.orEmpty()} ${it.album.orEmpty()}") }
    private val albums = albums.map { it to fold("${it.title.orEmpty()} ${it.artist.orEmpty()}") }
    private val artists = artists.map { it to fold(it.name.orEmpty()) }

    fun query(text: String): SearchResults {
        val words = fold(text).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return SearchResults.NONE
        fun <T> List<Pair<T, String>>.matching() = filter { (_, s) -> words.all { it in s } }.map { it.first }
        return SearchResults(songs.matching(), albums.matching(), artists.matching())
    }

    companion object {
        private val MARKS = Regex("\\p{M}+")

        /** Lowercase, accents removed: "Beyoncé" -> "beyonce". */
        fun fold(s: String): String =
            Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase()
    }
}

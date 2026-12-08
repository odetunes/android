package com.example.audioplay.playback

/*
 * The queue and the list behind it.
 *
 * Playback always moves through one scope: the list a song was played from
 * (an album, artist, playlist, folder, the library), or the queue once there
 * is one. The player's playlist holds exactly the current scope, so previous,
 * next, shuffle and repeat all work within it.
 *
 * The queue starts with the first Play next / Add to queue: the song playing
 * then is its first item, the new song follows. Behind it the service keeps
 * the list ([ListContext]) and where in it the queue started ([anchor]). When
 * the queue ends (or Next on its last song, or Clear), playback goes back to
 * the list, from the song after the anchor.
 *
 * Starting any list (tapping a song, Play all, Shuffle) throws the queue away.
 */

/**
 * The list behind an active queue. [songs] in list order; [anchor] = the
 * index of the song that was playing when the queue started (-1 when nothing
 * was: a queue started from an empty player has no list behind it).
 */
data class ListContext<T>(val songs: List<T>, val anchor: Int) {

    /** Where the list continues once the queue is done; null if the queue started at its last song. */
    val resumeIndex: Int? get() = (anchor + 1).takeIf { it < songs.size }

    /**
     * The list with the song still playing after a Clear placed in it:
     * [before] it and [after] it. If that song is the anchor itself it takes
     * its own place; any other song (one queued from elsewhere) slots in
     * right after the anchor. Either way Previous goes back into the list
     * and Next continues it after the anchor.
     */
    fun around(currentIsAnchor: Boolean): Pair<List<T>, List<T>> {
        val split = if (currentIsAnchor) anchor else anchor + 1
        val after = if (anchor in songs.indices) songs.subList(anchor + 1, songs.size) else songs
        val before = if (split > 0) songs.subList(0, split.coerceAtMost(songs.size)) else emptyList()
        return before to after
    }

    /**
     * Without the songs that fail [keep] (their file is gone). The anchor
     * follows its song; if the anchor itself goes, it moves to the song
     * before it, so the list still continues from the same next song.
     */
    fun filter(keep: (T) -> Boolean): ListContext<T> {
        val kept = songs.indices.filter { keep(songs[it]) }
        if (kept.size == songs.size) return this
        return ListContext(kept.map { songs[it] }, remapAnchor(kept, anchor))
    }

    fun <R> map(transform: (T) -> R): ListContext<R> = ListContext(songs.map(transform), anchor)

    companion object {
        /**
         * The anchor after some songs were dropped: [kept] = the original
         * indices still there, in order. The anchor's song keeps its place; a
         * dropped anchor becomes the song before it (-1 if none), so the song
         * after it is still the first one after the old anchor.
         */
        fun remapAnchor(kept: List<Int>, anchor: Int): Int {
            val before = kept.count { it < anchor }
            return if (anchor in kept) before else before - 1
        }
    }
}

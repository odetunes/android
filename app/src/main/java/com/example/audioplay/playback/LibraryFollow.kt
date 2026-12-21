package com.example.audioplay.playback

/**
 * How the player's songs follow the library. A song keeps its key when its
 * file moves (another SD card, another folder, MediaStore's ids rebuilt; see
 * LibraryMatcher), but its address changes, and the player still holds the
 * old one: a queue saved before the move, or reloaded before the library is
 * read again, would fail on every moved song. So each song the library no
 * longer has goes, and each one whose address changed gets the new one.
 *
 * Pure: no player or Android, so it is unit-tested directly.
 */
internal object LibraryFollow {

    sealed interface Change {
        /** The songs at [start] until [end] go: their files are gone. */
        data class Remove(val start: Int, val end: Int) : Change

        /** The songs from [start] on play from these [addresses], in order. */
        data class Readdress(val start: Int, val addresses: List<String>) : Change {
            val end get() = start + addresses.size
        }
    }

    /**
     * The changes that make [songs] (each one's key and the address it plays
     * from) match [library] (each song on the device: key to address).
     * Each run of neighbouring songs is one change: every change rebuilds
     * the player's song list, so one per song would be one rebuild per song
     * (an SD card's worth freezes the app). Last first, so applying them in
     * order keeps the earlier indices valid.
     *
     * The song at [current] (the one on) is readdressed on its own: the
     * player replaces songs by adding the new ones after them and removing
     * the old, so the song on goes to the first new one: itself only if
     * it's alone.
     */
    fun changes(songs: List<Song>, library: Map<String, String>, current: Int = -1): List<Change> {
        val changes = ArrayList<Change>()
        var end = songs.size
        while (end > 0) {
            val last = songs[end - 1]
            val address = library[last.key]
            when {
                address == null -> {
                    var start = end - 1
                    while (start > 0 && songs[start - 1].key !in library) start--
                    changes += Change.Remove(start, end)
                    end = start
                }

                address != last.address -> {
                    var start = end - 1
                    if (start != current) {
                        while (start > 0 && start - 1 != current && songs[start - 1].let { library[it.key].let { new -> new != null && new != it.address } }) start--
                    }
                    changes += Change.Readdress(start, (start until end).map { library.getValue(songs[it].key) })
                    end = start
                }

                else -> end--
            }
        }
        return changes
    }

    /** One of the player's songs: its key, and the address it plays from (null if it has none yet). */
    data class Song(val key: String, val address: String?)

    /** What to do after the song now on failed to play. */
    enum class AfterFailure {
        /** Go on to the next song, saying so. */
        SKIP,

        /** Stay on it, saying it couldn't play (nothing left to go on to). */
        STOP,

        /**
         * Stay on it and say nothing: nothing was playing (the song loaded
         * paused, as after the app opens). It loads again once the library
         * gives it a new address, or when Play is pressed; if its file is
         * gone, the library drops it.
         */
        WAIT,
    }

    /**
     * [playWhenReady]: whether the player was set to play. [failedInARow]:
     * songs that failed one after another, this one included. Skipping stops
     * once every song has failed, so a queue of missing files can't go round
     * forever.
     */
    fun afterFailure(playWhenReady: Boolean, failedInARow: Int, songCount: Int, canSkip: Boolean): AfterFailure = when {
        !playWhenReady -> AfterFailure.WAIT
        failedInARow < songCount && canSkip -> AfterFailure.SKIP
        else -> AfterFailure.STOP
    }
}

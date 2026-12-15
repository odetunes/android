package com.example.audioplay.data

/**
 * A song's path as SongRepository stores it, in the forms other places need.
 * Pure path work, so it's tested without Android.
 *
 * From Android 10 a stored path is MediaStore's volume name, then the path
 * within it: "external_primary/Music/a.mp3" for internal storage, an SD
 * card's "1a2b-3c4d/Music/a.mp3". Before, it's the file's full path.
 *
 * @param primaryRoot internal storage's folder for this user, as Android
 *   gives it ("/storage/emulated/0" for the phone's owner; another user or a
 *   work profile has its own number).
 */
class StoragePaths(private val primaryRoot: String) {

    /**
     * The full path other players understand: "/storage/emulated/0/Music/a.mp3",
     * "/storage/1A2B-3C4D/Music/a.mp3". MediaStore names an SD card in lower
     * case, but its folder under /storage is in upper case.
     */
    fun absolute(stored: String): String {
        if (stored.startsWith("/")) return stored
        val volume = stored.substringBefore('/')
        val rest = stored.substringAfter('/', "")
        return if (volume == PRIMARY_VOLUME) "$primaryRoot/$rest" else "$STORAGE/${volume.uppercase()}/$rest"
    }

    /**
     * The location as people know it: without internal storage's part
     * ("Music/a.mp3"). An SD card keeps its folder's name
     * ("1A2B-3C4D/Music/a.mp3"), so the two can be told apart.
     */
    fun location(stored: String): String = absolute(stored).removePrefix("$primaryRoot/").removePrefix("$STORAGE/")

    /**
     * The path to store for the file Android's file screens know as [documentId]
     * ("primary:Music/a.ape"), in the form MediaStore's files get: from Android
     * 10 ([modern]) MediaStore's volume name and the path within it
     * ("external_primary/Music/a.ape"), before that the full path. The
     * opposite of [documentId].
     */
    fun fromDocumentId(documentId: String, modern: Boolean): String {
        val root = documentId.substringBefore(':')
        val rest = documentId.substringAfter(':', "")
        val volume = if (root == "primary") PRIMARY_VOLUME else root.lowercase()
        val stored = "$volume/$rest"
        return if (modern) stored else absolute(stored)
    }

    /**
     * The file's id with Android's file screens (the external storage
     * documents provider): "primary:Music/a.lrc", "1A2B-3C4D:Music/a.lrc".
     * The opposite of [fromDocumentId], for a path stored on any version
     * (before Android 10 a full path, "/storage/emulated/0/Music/a.lrc").
     */
    fun documentId(stored: String): String {
        if (stored.startsWith("$primaryRoot/")) return "primary:${stored.removePrefix("$primaryRoot/")}"
        if (stored.startsWith("$STORAGE/")) {
            val onCard = stored.removePrefix("$STORAGE/")
            return "${onCard.substringBefore('/')}:${onCard.substringAfter('/', "")}"
        }
        val volume = stored.substringBefore('/')
        val root = if (volume == PRIMARY_VOLUME) "primary" else volume.uppercase()
        return "$root:${stored.substringAfter('/', "")}"
    }

    companion object {
        /** MediaStore's volume name for internal storage. */
        const val PRIMARY_VOLUME = "external_primary"
        private const val STORAGE = "/storage"
    }
}

package com.example.audioplay.data

/** One folder in the picker: its path (Song.folder's form), name and size. */
data class FolderNode(
    /** e.g. "Music/Live/". */
    val path: String,
    /** e.g. "Live". */
    val name: String,
    /** Songs in it and in all its subfolders. */
    val songCount: Int,
)

/**
 * The folders that hold audio, as a tree to browse: built from each song's
 * folder, adding every parent folder on the way ("Music/Live/" also makes
 * "Music/"), so a folder with no songs of its own but songs below it is
 * still there to choose.
 */
class FolderTree(songFolders: List<String>) {

    private val nodes: Map<String, FolderNode>
    private val children: Map<String?, List<FolderNode>>

    init {
        val counts = HashMap<String, Int>()
        for (folder in songFolders) {
            // Every prefix ending in "/" is a folder: "Music/", "Music/Live/".
            // A lone "/" (the root of an absolute path) isn't one to offer.
            var end = folder.indexOf('/')
            while (end >= 0) {
                val path = folder.substring(0, end + 1)
                if (path != "/") counts[path] = (counts[path] ?: 0) + 1
                end = folder.indexOf('/', end + 1)
            }
        }
        nodes = counts.mapValues { (path, count) -> FolderNode(path, nameOf(path), count) }
        children = nodes.values
            .groupBy { parentOf(it.path) }
            .mapValues { (_, list) -> list.sortedBy { it.name.lowercase() } }
    }

    /** The folders directly inside [path]; null = the top level. */
    fun childrenOf(path: String?): List<FolderNode> = children[path].orEmpty()

    operator fun get(path: String): FolderNode? = nodes[path]

    companion object {
        /** "Music/Live/" → "Live". */
        fun nameOf(path: String): String = path.trimEnd('/').substringAfterLast('/').ifEmpty { path }

        /**
         * The folder one level up; null = the top level. Every parent of a
         * song's folder is in the tree, so one level up is always there.
         */
        fun parentOf(path: String): String? {
            val parent = path.trimEnd('/').substringBeforeLast('/', "")
            return if (parent.isEmpty()) null else "$parent/"
        }
    }
}

package com.example.audioplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderTreeTest {

    private val tree = FolderTree(
        listOf(
            "Music/Live/",
            "Music/Live/",
            "Music/",
            "Music/Rock/Old/",
            "Recordings/",
        ),
    )

    @Test
    fun topLevelHoldsTheFirstFolderOfEachPath() {
        assertEquals(listOf("Music/", "Recordings/"), tree.childrenOf(null).map { it.path })
    }

    @Test
    fun parentFoldersAreAddedEvenWithoutSongsOfTheirOwn() {
        // "Music/Rock/" holds no song directly, only through "Old/".
        assertEquals(listOf("Live", "Rock"), tree.childrenOf("Music/").map { it.name })
        assertEquals(listOf("Music/Rock/Old/"), tree.childrenOf("Music/Rock/").map { it.path })
    }

    @Test
    fun countsIncludeSubfolders() {
        assertEquals(4, tree["Music/"]?.songCount)
        assertEquals(2, tree["Music/Live/"]?.songCount)
        assertEquals(1, tree["Music/Rock/"]?.songCount)
    }

    @Test
    fun absolutePathsBeforeAndroid10SkipTheBareRoot() {
        val old = FolderTree(listOf("/storage/emulated/0/Music/"))
        assertEquals(listOf("/storage/"), old.childrenOf(null).map { it.path })
        assertNull(old["/"])
    }

    @Test
    fun parentAndName() {
        assertEquals("Music/", FolderTree.parentOf("Music/Live/"))
        assertNull(FolderTree.parentOf("Music/"))
        assertEquals("Live", FolderTree.nameOf("Music/Live/"))
    }
}

package com.example.audioplay.data

import org.junit.Assert.assertEquals
import org.junit.Test

class StoragePathsTest {

    private val owner = StoragePaths("/storage/emulated/0")

    @Test
    fun `stored paths become full paths, an SD card's folder in upper case`() {
        assertEquals("/storage/emulated/0/Music/a.mp3", owner.absolute("external_primary/Music/a.mp3"))
        assertEquals("/storage/1A2B-3C4D/Music/a.mp3", owner.absolute("1a2b-3c4d/Music/a.mp3"))
        assertEquals("/storage/emulated/0/Music/a.mp3", owner.absolute("/storage/emulated/0/Music/a.mp3"))
    }

    @Test
    fun `internal storage is this user's folder`() {
        assertEquals("/storage/emulated/10/Music/a.mp3", StoragePaths("/storage/emulated/10").absolute("external_primary/Music/a.mp3"))
    }

    @Test
    fun `location drops internal storage's part, keeps an SD card's name`() {
        assertEquals("Music/a.mp3", owner.location("external_primary/Music/a.mp3"))
        assertEquals("Music/a.mp3", owner.location("/storage/emulated/0/Music/a.mp3"))
        assertEquals("1A2B-3C4D/Music/a.mp3", owner.location("1a2b-3c4d/Music/a.mp3"))
    }

    @Test
    fun `document ids name internal storage primary and an SD card by its upper-case id`() {
        assertEquals("primary:Music/a.lrc", StoragePaths("/storage/emulated/0").documentId("external_primary/Music/a.lrc"))
        assertEquals("1A2B-3C4D:Music/a.lrc", StoragePaths("/storage/emulated/0").documentId("1a2b-3c4d/Music/a.lrc"))
    }

    @Test
    fun `a document id becomes the path MediaStore's files get, and back`() {
        assertEquals("external_primary/Music/a.ape", owner.fromDocumentId("primary:Music/a.ape", modern = true))
        assertEquals("1a2b-3c4d/Music/a.ape", owner.fromDocumentId("1A2B-3C4D:Music/a.ape", modern = true))
        assertEquals("/storage/emulated/0/Music/a.ape", owner.fromDocumentId("primary:Music/a.ape", modern = false))
        assertEquals("/storage/1A2B-3C4D/Music/a.ape", owner.fromDocumentId("1A2B-3C4D:Music/a.ape", modern = false))
        assertEquals("1A2B-3C4D:Music/a.ape", StoragePaths("/storage/emulated/0").documentId(owner.fromDocumentId("1A2B-3C4D:Music/a.ape", modern = true)))
    }

    @Test
    fun `a full path from before Android 10 gives the same document ids`() {
        val owner = StoragePaths("/storage/emulated/0")
        assertEquals("primary:Music/a.lrc", owner.documentId("/storage/emulated/0/Music/a.lrc"))
        assertEquals("1A2B-3C4D:Music/a.lrc", owner.documentId("/storage/1A2B-3C4D/Music/a.lrc"))
        assertEquals("primary:Music/a.lrc", owner.documentId("external_primary/Music/a.lrc"))
        // And back: the path a picked folder's file gets before Android 10.
        assertEquals("1A2B-3C4D:Music/a.ape", owner.documentId(owner.fromDocumentId("1A2B-3C4D:Music/a.ape", modern = false)))
    }
}

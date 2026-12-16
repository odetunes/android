package com.example.audioplay.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.playback.QueueProtocol.addId
import com.example.audioplay.playback.QueueProtocol.inAdd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The custom commands and session extras between the UI and the playback service. */
@RunWith(AndroidJUnit4::class)
class ProtocolsTest {

    // Sleep

    private fun sleepRoundTrip(state: SleepState) = SleepProtocol.fromExtras(SleepProtocol.toExtras(state))

    @Test fun `every sleep state comes back as it was sent`() {
        assertEquals(SleepState.Off, sleepRoundTrip(SleepState.Off))
        assertEquals(SleepState.EndOfSong, sleepRoundTrip(SleepState.EndOfSong))
        assertEquals(SleepState.At(1_765_000_000_000), sleepRoundTrip(SleepState.At(1_765_000_000_000)))
        assertEquals(SleepState.At(0), sleepRoundTrip(SleepState.At(0)))
        assertEquals(SleepState.At(Long.MAX_VALUE), sleepRoundTrip(SleepState.At(Long.MAX_VALUE)))
    }

    @Test fun `no sleep timer is empty extras`() {
        assertTrue(SleepProtocol.toExtras(SleepState.Off).isEmpty)
        assertEquals(SleepState.Off, SleepProtocol.fromExtras(Bundle()))
    }

    @Test fun `sleep state reads back from extras shared with the other states`() {
        val extras = Bundle()
        extras.putAll(SleepProtocol.toExtras(SleepState.At(42)))
        QueueProtocol.putActive(extras, true)
        SourceProtocol.put(extras, "album:7")
        RestoreProtocol.putRestoring(extras, true)
        LoopProtocol.put(extras, Loop("song", 1_000, 5_000))
        assertEquals(SleepState.At(42), SleepProtocol.fromExtras(extras))
        assertTrue(QueueProtocol.isActive(extras))
        assertEquals("album:7", SourceProtocol.from(extras))
        assertTrue(RestoreProtocol.isRestoring(extras))
        assertEquals(Loop("song", 1_000, 5_000), LoopProtocol.from(extras))
    }

    @Test fun `end of song set to false is not end of song`() {
        val extras = SleepProtocol.toExtras(SleepState.EndOfSong).apply { putBoolean("sleep.endOfSong", false) }
        assertEquals(SleepState.Off, SleepProtocol.fromExtras(extras))
    }

    // Queue

    @Test fun `an undo carries its add's id`() {
        assertEquals("add-1", QueueProtocol.addId(QueueProtocol.undoArgs("add-1")))
        assertNull(QueueProtocol.addId(Bundle()))
    }

    @Test fun `a song keeps its add's mark and everything else`() {
        val uri = Uri.parse("content://media/external/audio/media/5")
        val song = MediaItem.Builder()
            .setMediaId("k1")
            .setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Song").build())
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    .setMediaUri(uri)
                    .setExtras(Bundle().apply { putString("other", "kept") })
                    .build(),
            )
            .build()
        val marked = song.inAdd("add-1")
        assertEquals("add-1", marked.addId)
        assertEquals("k1", marked.mediaId)
        assertEquals("Song", marked.mediaMetadata.title)
        assertEquals(uri, marked.requestMetadata.mediaUri)
        assertEquals(uri, marked.localConfiguration?.uri)
        assertEquals("kept", marked.requestMetadata.extras?.getString("other"))
        // The original is left as it was.
        assertNull(song.addId)
        assertNull(song.requestMetadata.extras?.getString("queue.add"))
    }

    @Test fun `a song without extras can be marked, and a new mark replaces the old`() {
        val song = MediaItem.Builder().setMediaId("k1").build()
        assertNull(song.addId)
        assertEquals("add-1", song.inAdd("add-1").addId)
        assertEquals("add-2", song.inAdd("add-1").inAdd("add-2").addId)
    }

    @Test fun `queue active is off unless set`() {
        assertFalse(QueueProtocol.isActive(Bundle()))
        val extras = Bundle()
        QueueProtocol.putActive(extras, true)
        assertTrue(QueueProtocol.isActive(extras))
        QueueProtocol.putActive(extras, false)
        assertFalse(QueueProtocol.isActive(extras))
    }

    @Test fun `the queue's commands are clear, close, and undo`() {
        assertEquals(listOf(QueueProtocol.CLEAR, QueueProtocol.CLOSE_PLAYER, QueueProtocol.UNDO_ADD), QueueProtocol.commands)
    }

    // Source, restore

    @Test fun `the source comes back as sent, null when there is none`() {
        val extras = Bundle()
        assertNull(SourceProtocol.from(extras))
        SourceProtocol.put(extras, "playlist:3 — Ünïcödé")
        assertEquals("playlist:3 — Ünïcödé", SourceProtocol.from(extras))
        SourceProtocol.put(extras, null)
        assertNull(SourceProtocol.from(extras))
    }

    @Test fun `the closed song comes back as sent, none unless set`() {
        val extras = Bundle()
        assertNull(ResumeProtocol.from(extras))
        ResumeProtocol.put(extras, null)
        assertNull(ResumeProtocol.from(extras))
        val song = ResumeProtocol.summary(
            MediaItem.Builder()
                .setMediaId("k1")
                .setMediaMetadata(
                    MediaMetadata.Builder().setTitle("Tïtle").setArtist("Artist").setAlbumTitle("Album")
                        .setArtworkData(ByteArray(500_000), MediaMetadata.PICTURE_TYPE_FRONT_COVER).build(),
                )
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse("content://x/1")).build())
                .build(),
        )
        ResumeProtocol.put(extras, song)
        val back = ResumeProtocol.from(extras)!!
        assertEquals("k1", back.mediaId)
        assertEquals("Tïtle", back.mediaMetadata.title.toString())
        assertEquals("Artist", back.mediaMetadata.artist.toString())
        assertEquals(Uri.parse("content://x/1"), back.requestMetadata.mediaUri)
        // Only what the mini player shows: no cover bytes in the extras.
        assertNull(back.mediaMetadata.artworkData)
        assertNull(back.mediaMetadata.albumTitle)
    }

    @Test fun `resume's press comes back as sent, nothing when missing or unknown`() {
        for (then in ResumeProtocol.Then.entries) assertEquals(then, ResumeProtocol.then(ResumeProtocol.args(then)))
        assertEquals(ResumeProtocol.Then.NOTHING, ResumeProtocol.then(Bundle()))
        assertEquals(ResumeProtocol.Then.NOTHING, ResumeProtocol.then(Bundle().apply { putString("then", "JUMP") }))
    }

    @Test fun `restoring is off unless set`() {
        val extras = Bundle()
        assertFalse(RestoreProtocol.isRestoring(extras))
        RestoreProtocol.putRestoring(extras, true)
        assertTrue(RestoreProtocol.isRestoring(extras))
        RestoreProtocol.putRestoring(extras, false)
        assertFalse(RestoreProtocol.isRestoring(extras))
    }

    // All commands

    @Test fun `the widget's commands are previous and next`() {
        assertEquals(listOf(WidgetProtocol.PREVIOUS, WidgetProtocol.NEXT), WidgetProtocol.commands)
    }

    @Test fun `every custom command has its own name`() {
        val all = listOf(
            SleepProtocol.SET, SleepProtocol.CANCEL, SourceProtocol.SET, SearchProtocol.PLAY,
            LoopProtocol.SET, LoopProtocol.CLEAR,
            MediaButtons.SHUFFLE_ON, MediaButtons.SHUFFLE_OFF, MediaButtons.REPEAT, MediaButtons.CLOSE,
            ResumeProtocol.RESUME,
        ) + QueueProtocol.commands + WidgetProtocol.commands
        val names = all.map { it.customAction }
        assertEquals(names.distinct(), names)
        assertTrue(names.all { it.startsWith("com.example.audioplay.") })
        assertFalse(SleepProtocol.ARG_MINUTES == SleepProtocol.ARG_END_OF_SONG)
    }
}

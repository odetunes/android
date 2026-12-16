package com.example.audioplay.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.test.utils.FakeMediaSourceFactory
import androidx.media3.test.utils.FakeTimeline.TimelineWindowDefinition
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.media3.test.utils.robolectric.TestPlayerRunHelper
import androidx.test.core.app.ApplicationProvider
import org.robolectric.shadows.ShadowLooper

/**
 * A real ExoPlayer for Robolectric tests, on a fake clock. Every song is a
 * stand-in [songMs] long, so seeks within it work as in a real song.
 */
fun testExoPlayer(songMs: Long = 200_000): ExoPlayer =
    TestExoPlayerBuilder(ApplicationProvider.getApplicationContext<Context>())
        .setMediaSourceFactory(FakeMediaSourceFactory(TimelineWindowDefinition.Builder().setDurationUs(songMs * 1_000)))
        .build()

/** Lets the player finish what it was asked and tell its listeners. */
fun ExoPlayer.settle() {
    TestPlayerRunHelper.run(this).untilPendingCommandsAreFullyHandled()
    ShadowLooper.idleMainLooper()
}

/** Loads [items] from [at] and waits until it's ready to play. */
fun ExoPlayer.load(items: List<MediaItem>, at: Int = 0) {
    setMediaItems(items, at, 0)
    prepare()
    TestPlayerRunHelper.run(this).untilState(Player.STATE_READY)
    settle()
}

fun songUriFor(id: String): Uri = Uri.parse("content://media/external/audio/media/$id")

/** A song as the app's items carry it ([toMediaItem]): key, address, title and artist. */
fun testSong(id: String, title: String? = "Title $id", artist: String? = "Artist $id") = MediaItem.Builder()
    .setMediaId(id)
    .setUri(songUriFor(id))
    .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(songUriFor(id)).build())
    .setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setArtist(artist).setDurationMs(200_000)
            .setArtworkData(byteArrayOf(1, 2, 3), MediaMetadata.PICTURE_TYPE_FRONT_COVER).build(),
    )
    .build()

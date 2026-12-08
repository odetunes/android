package com.example.audioplay.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.example.audioplay.data.Song

/**
 * A [Song] as the player sees it.
 *
 * mediaId carries the MediaStore id; requestMetadata.mediaUri carries the file
 * address to the session (see PlaybackService.onAddMediaItems). Artwork is not
 * set: ExoPlayer reads the cover embedded in the file while playing, which is
 * what the notification shows.
 */
fun Song.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder().setMediaUri(uri).build(),
        )
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build(),
        )
        .build()

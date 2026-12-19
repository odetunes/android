package com.example.audioplay.playback

import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.example.audioplay.data.Song

/**
 * A [Song] as the player sees it.
 *
 * mediaId carries the song's stable key; requestMetadata.mediaUri carries the file
 * address to the session (see PlaybackService.onAddMediaItems). Artwork is not
 * set: ExoPlayer reads the cover embedded in the file while playing, which is
 * what the notification shows.
 */
fun Song.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(key)
        .setUri(uri)
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder().setMediaUri(uri).build(),
        )
        .apply {
            // One track of an album kept as one file: only its part plays,
            // and the player's position and length are the track's own.
            // Media3 cuts to the sample, so the album's next track, its next
            // part of the same file, follows without a gap.
            if (isCueTrack) setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs ?: C.TIME_END_OF_SOURCE)
                    .build(),
            )
        }
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                // Song.track is disc * 1000 + track; crossfade skips an album's next track.
                .setTrackNumber(track?.rem(1000))
                .setDiscNumber(track?.div(1000))
                .setDurationMs(durationMs.takeIf { it > 0 })
                // A track's length is its part's; the player is given the file's too (see SongSources).
                .setExtras(fileDurationMs?.takeIf { it > 0 }?.let { Bundle().apply { putLong(EXTRA_FILE_DURATION_MS, it) } })
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build(),
        )
        .build()

/** In a cue track's metadata extras: its whole file's length, in ms. */
internal const val EXTRA_FILE_DURATION_MS = "fileDurationMs"

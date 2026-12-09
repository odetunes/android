package com.example.audioplay.playback.crossfade

import androidx.media3.common.MediaItem

/**
 * Whether a song ending by itself fades into [next]: not into the next track
 * of the same album, so live and gapless albums play on seamlessly as
 * recorded; and not when either song is too short to fade over [lengthMs]
 * at both ends.
 */
fun crossfadesInto(current: MediaItem, next: MediaItem, currentDurationMs: Long, lengthMs: Long): Boolean {
    if (currentDurationMs < lengthMs * 2) return false
    // A song too short would end before it faded in; unknown length, no guess.
    val nextDurationMs = next.mediaMetadata.durationMs ?: return false
    if (nextDurationMs < lengthMs * 2) return false
    val a = current.mediaMetadata
    val b = next.mediaMetadata
    val sameAlbum = a.albumTitle != null && a.albumTitle == b.albumTitle && a.albumArtist == b.albumArtist
    val nextTrack = a.trackNumber != null && b.trackNumber != null &&
        a.discNumber == b.discNumber && b.trackNumber == a.trackNumber!! + 1
    return !(sameAlbum && nextTrack)
}

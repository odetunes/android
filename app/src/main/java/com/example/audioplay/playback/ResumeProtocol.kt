package com.example.audioplay.playback

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.SessionCommand

/**
 * The song closed by ✕ in the system's media controls (PlaybackService.stop),
 * in the session's extras until it or something else loads. The player is
 * emptied (so the system's media card goes), but the app keeps showing that
 * song in its mini player, as Android's own resume card does; [RESUME] loads
 * the saved playback again, as at start-up, then does what was pressed.
 */
internal object ResumeProtocol {
    val RESUME = SessionCommand("com.example.audioplay.RESUME", Bundle.EMPTY)

    /** What to do once the saved playback is loaded. */
    enum class Then { NOTHING, PLAY, NEXT, PREVIOUS }

    private const val ARG_THEN = "then"
    private const val EXTRA_SONG = "resume.song"

    fun args(then: Then) = Bundle().apply { putString(ARG_THEN, then.name) }

    fun then(args: Bundle): Then = Then.entries.firstOrNull { it.name == args.getString(ARG_THEN) } ?: Then.NOTHING

    /** Only what the mini player shows: a cover read from tags would make the extras large. */
    fun summary(item: MediaItem): MediaItem = MediaItem.Builder()
        .setMediaId(item.mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(item.mediaMetadata.title)
                .setArtist(item.mediaMetadata.artist)
                .build(),
        )
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(item.requestMetadata.mediaUri).build())
        .build()

    @OptIn(UnstableApi::class) // toBundle
    fun put(extras: Bundle, song: MediaItem?) {
        if (song != null) extras.putBundle(EXTRA_SONG, song.toBundle())
    }

    @OptIn(UnstableApi::class) // fromBundle
    fun from(extras: Bundle): MediaItem? = extras.getBundle(EXTRA_SONG)?.let(MediaItem::fromBundle)
}

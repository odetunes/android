package com.example.audioplay.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.example.audioplay.data.extractorsFactory

/**
 * Media3's sources for the songs, each file's reader given the length the
 * library has for it (see extractorsFactory): a file whose points are read as
 * it plays otherwise has only Media3's estimate until it's been played through.
 */
@UnstableApi
class SongSources(private val context: Context) : MediaSource.Factory {
    private var drm: DrmSessionManagerProvider? = null
    private var loadErrors: LoadErrorHandlingPolicy? = null

    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory =
        apply { drm = provider }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory =
        apply { loadErrors = policy }

    override fun getSupportedTypes(): IntArray = DefaultMediaSourceFactory(context).supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        DefaultMediaSourceFactory(context, extractorsFactory(fileLengthUs(mediaItem)))
            .apply {
                drm?.let(::setDrmSessionManagerProvider)
                loadErrors?.let(::setLoadErrorHandlingPolicy)
            }
            .createMediaSource(mediaItem)
}

/** The length of [item]'s file, as the library has it (see [fileLengthUs]). */
internal fun fileLengthUs(item: MediaItem): Long = fileLengthUs(
    part = item.clippingConfiguration != MediaItem.ClippingConfiguration.UNSET,
    durationMs = item.mediaMetadata.durationMs,
    fileDurationMs = item.mediaMetadata.extras?.getLong(EXTRA_FILE_DURATION_MS),
)

/**
 * A file's length in µs: a whole file's is its [durationMs]; a part's (a cue
 * sheet's track, whose own length is the part's) is [fileDurationMs].
 * [C.TIME_UNSET] if unknown.
 */
internal fun fileLengthUs(part: Boolean, durationMs: Long?, fileDurationMs: Long?): Long {
    val ms = (if (part) fileDurationMs else durationMs) ?: return C.TIME_UNSET
    return if (ms > 0) ms * 1000 else C.TIME_UNSET
}

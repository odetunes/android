package com.example.audioplay.playback

import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import java.nio.ByteBuffer
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowAudioTrack

/**
 * An AudioTrack that plays in real time, by Robolectric's clock: its
 * position moves on only while it plays, at its sample rate, up to what was
 * written to it. Robolectric's own counts whatever is written as played at
 * once, so ExoPlayer races through songs, as fast as its thread happens to
 * run. (It takes any amount written, as Robolectric's does: never full, so
 * playback never stalls waiting on the player's thread.)
 */
@Implements(AudioTrack::class)
class PacedAudioTrack : ShadowAudioTrack() {

    @RealObject private lateinit var track: AudioTrack

    private var writtenBytes = 0L

    /** Frames played before [since]; [since]: when it last started playing (-1 = not playing). */
    private var playedFrames = 0L
    private var since = -1L

    private val frameBytes: Int
        get() = track.channelCount * when (track.audioFormat) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
            else -> 2
        }

    private fun headFrames(): Long {
        val running = if (since >= 0) (SystemClock.elapsedRealtime() - since) * track.sampleRate / 1000 else 0
        return minOf(writtenBytes / frameBytes, playedFrames + running)
    }

    @Implementation
    override fun getPlaybackHeadPosition(): Int = headFrames().toInt()

    @Implementation
    override fun play() {
        super.play()
        if (since < 0) since = SystemClock.elapsedRealtime()
    }

    @Implementation
    protected fun native_pause() {
        playedFrames = headFrames()
        since = -1
    }

    @Implementation
    override fun flush() {
        super.flush()
        writtenBytes = 0
        playedFrames = 0
        if (since >= 0) since = SystemClock.elapsedRealtime()
    }

    @Implementation
    override fun native_write_byte(audioData: ByteArray, offsetInBytes: Int, sizeInBytes: Int, format: Int, isBlocking: Boolean): Int =
        super.native_write_byte(audioData, offsetInBytes, sizeInBytes, format, isBlocking).also { if (it > 0) writtenBytes += it }

    @Implementation
    override fun native_write_native_bytes(audioData: ByteBuffer, positionInBytes: Int, sizeInBytes: Int, format: Int, blocking: Boolean): Int =
        super.native_write_native_bytes(audioData, positionInBytes, sizeInBytes, format, blocking).also { if (it > 0) writtenBytes += it }

    @Implementation
    override fun native_write_native_bytes(audioData: Any, positionInBytes: Int, sizeInBytes: Int, format: Int, blocking: Boolean): Int =
        super.native_write_native_bytes(audioData, positionInBytes, sizeInBytes, format, blocking).also { if (it > 0) writtenBytes += it }
}

package com.example.audioplay.playback.gain

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.audioplay.data.VolumeLevelling
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Volume levelling, as a step in ExoPlayer's audio pipeline (before the
 * equalizer): each song's samples multiplied by its ReplayGain factor.
 *
 * Which song's audio is flowing is known exactly: the audio sink calls
 * [noteStream] with each song's tags as it reads them (ahead of playback),
 * and flushes this step with that song's period when its audio starts, so
 * the change lands on the song boundary even with no gap between songs.
 *
 * [mode] changes from the main thread and is picked up at the next buffer.
 */
@OptIn(UnstableApi::class)
class LevellingAudioProcessor : BaseAudioProcessor() {

    @Volatile var mode: VolumeLevelling = VolumeLevelling.OFF

    /** Tags of the songs the sink has read, by period; only the last few are kept. */
    private val gains = object : LinkedHashMap<Any, ReplayGain?>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, ReplayGain?>) = size > KEPT
    }
    private var current: ReplayGain? = null

    /** Called by the audio sink for each song it's about to play (playback thread). */
    fun noteStream(periodUid: Any?, gain: ReplayGain?) {
        if (periodUid != null) synchronized(gains) { gains[periodUid] = gain }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    /** A new song's audio (or a seek in one): use that song's values. */
    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        current = streamMetadata.periodUid?.let { synchronized(gains) { gains[it] } }
    }

    override fun onReset() {
        current = null
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val factor = current?.factor(mode) ?: 1f
        val output = replaceOutputBuffer(bytes)
        if (factor == 1f) {
            output.put(inputBuffer) // untagged or off: a plain copy
        } else {
            val input = inputBuffer.order(ByteOrder.nativeOrder())
            while (input.remaining() >= 2) {
                // Held at the limits rather than wrapping round (see EqualizerAudioProcessor).
                output.putShort((input.getShort() * factor).coerceIn(-32768f, 32767f).toInt().toShort())
            }
        }
        output.flip()
    }

    private companion object {
        const val KEPT = 16
    }
}

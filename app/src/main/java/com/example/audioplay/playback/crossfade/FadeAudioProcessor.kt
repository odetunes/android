package com.example.audioplay.playback.crossfade

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A crossfade's fade, as a step in a player's audio pipeline. The gain
 * follows the song's own position (each stream's start position, from
 * [onFlush], plus the samples since), so the fade lands exactly on the music
 * however far ahead of the speaker the pipeline runs.
 *
 * [fade] is set from the main thread and read at each buffer.
 */
@OptIn(UnstableApi::class)
class FadeAudioProcessor : BaseAudioProcessor() {

    @Volatile var fade: Fade? = null

    /** The song position of the next sample, in µs. */
    private var positionUs = 0L
    private var frames = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        positionUs = streamMetadata.positionOffsetUs
        frames = 0
    }

    override fun onReset() {
        positionUs = 0
        frames = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val fade = fade
        val channels = inputAudioFormat.channelCount
        val rate = inputAudioFormat.sampleRate
        val frameCount = bytes / (2 * channels)
        val output = replaceOutputBuffer(bytes)
        val startUs = positionUs + frames * C.MICROS_PER_SECOND / rate
        if (fade == null || fade.isUnity(startUs, startUs + frameCount * C.MICROS_PER_SECOND / rate)) {
            output.put(inputBuffer)
        } else {
            val input = inputBuffer.order(ByteOrder.nativeOrder())
            for (f in 0 until frameCount) {
                val gain = fade.gain(startUs + f * C.MICROS_PER_SECOND / rate)
                repeat(channels) { output.putShort((input.getShort() * gain).toInt().toShort()) }
            }
        }
        frames += frameCount
        output.flip()
    }
}

package com.example.audioplay.playback.eq

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The equalizer, as a step in ExoPlayer's audio pipeline:
 *
 *   decoder → … → this → AudioTrack (the phone's audio output)
 *
 * ExoPlayer hands it raw PCM samples in buffers on its playback thread; it
 * writes the equalized samples to an output buffer. It sits before the
 * phone's audio system, so it applies to the speaker, headphones and
 * Bluetooth alike, and to this app only.
 *
 * Settings change from the main thread while audio flows on the playback
 * thread: [settings] is a @Volatile reference to an immutable value, picked
 * up at the next buffer (every few milliseconds).
 *
 * Samples arrive as 16-bit integers (ExoPlayer converts other formats
 * first). With hi-res output (float) it isn't used at all: Media3 runs no
 * audio step on float (see PlaybackService.Voice). Each is turned
 * into a double, filtered, then limited back to 16-bit: a boosted sample that
 * would overflow is held at the maximum instead of wrapping round to the
 * opposite extreme, which is the loud crackle of digital clipping.
 */
@OptIn(UnstableApi::class)
class EqualizerAudioProcessor(initial: EqSettings = EqSettings.FLAT) : BaseAudioProcessor() {

    @Volatile var settings: EqSettings = initial

    private var bank: EqFilterBank? = null
    private var applied: EqSettings? = null

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(inputAudioFormat)
        // Same format out as in: an equalizer only changes the samples' values.
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val bank = filterBank()
        val output = replaceOutputBuffer(bytes)
        if (bank.isFlat) {
            output.put(inputBuffer) // nothing to change: a plain copy
        } else {
            val channels = inputAudioFormat.channelCount
            val input = inputBuffer.order(ByteOrder.nativeOrder())
            var channel = 0
            while (input.remaining() >= 2) {
                val sample = input.getShort() / 32768.0
                val y = bank.process(sample, channel) * 32768.0
                output.putShort(y.coerceIn(-32768.0, 32767.0).toInt().toShort())
                channel = if (channel + 1 == channels) 0 else channel + 1
            }
        }
        output.flip()
    }

    /** The filter bank for the current format, updated if the settings changed. */
    private fun filterBank(): EqFilterBank {
        val current = settings
        val bank = bank ?: EqFilterBank(inputAudioFormat.sampleRate, inputAudioFormat.channelCount).also { bank = it }
        if (current != applied) {
            bank.set(current)
            applied = current
        }
        return bank
    }

    /** A seek or a new format: start with fresh filters (and the format's sample rate). */
    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        bank = null
        applied = null
    }

    override fun onReset() {
        bank = null
        applied = null
    }
}

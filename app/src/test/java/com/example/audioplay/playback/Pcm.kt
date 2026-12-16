package com.example.audioplay.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 16-bit PCM at [sampleRate] with [channels] channels, as ExoPlayer hands it to an audio step. */
fun pcm16(channels: Int = 1, sampleRate: Int = 44_100) =
    AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_16BIT)

/** Configures the step for [format] and starts a stream (period [periodUid]), as the audio sink does. */
fun AudioProcessor.start(format: AudioProcessor.AudioFormat = pcm16(), periodUid: Any? = null) {
    configure(format)
    flush(AudioProcessor.StreamMetadata.Builder().setPeriodUid(periodUid).build())
}

/** Feeds [samples] through the step as one buffer and returns what it wrote. */
fun AudioProcessor.process(samples: ShortArray): ShortArray {
    val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
    samples.forEach { input.putShort(it) }
    input.flip()
    queueInput(input)
    val output = output.order(ByteOrder.nativeOrder())
    return ShortArray(output.remaining() / 2) { output.getShort() }
}

fun AudioProcessor.process(vararg samples: Int): ShortArray = process(ShortArray(samples.size) { samples[it].toShort() })

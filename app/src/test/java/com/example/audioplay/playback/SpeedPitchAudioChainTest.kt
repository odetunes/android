package com.example.audioplay.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.example.audioplay.ui.player.PitchSteps
import com.google.common.collect.ImmutableList
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedPitchAudioChainTest {

    /** A step before speed and pitch (as levelling and the equalizer are), passing audio on as it is. */
    private class PassOn : BaseAudioProcessor() {
        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat) = inputAudioFormat
        override fun queueInput(inputBuffer: ByteBuffer) {
            val out = replaceOutputBuffer(inputBuffer.remaining())
            out.put(inputBuffer).flip()
        }
    }

    /** Plays a second of a tone through the chain, then drains it, as the sink does before a change of speed or pitch. */
    private fun drainEnds(speed: Float, pitch: Float): Boolean {
        val chain = SpeedPitchAudioChain(arrayOf(PassOn()))
        chain.applyPlaybackParameters(PlaybackParameters(speed, pitch))
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(chain.audioProcessors))
        pipeline.configure(AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        if (!pipeline.isOperational) return true
        val input = ByteBuffer.allocateDirect(44_100 * 4).order(ByteOrder.nativeOrder())
        for (n in 0 until 44_100) {
            val sample = (sin(n * 0.05) * 8_000).toInt().toShort()
            input.putShort(sample).putShort(sample)
        }
        input.flip()
        while (input.hasRemaining()) {
            pipeline.queueInput(input)
            pipeline.output.let { it.position(it.limit()) } // played
        }
        pipeline.queueEndOfStream()
        repeat(10_000) {
            if (pipeline.isEnded) return true
            pipeline.output.let { it.position(it.limit()) }
        }
        return false
    }

    @Test
    fun drainEndsAtEverySpeedAndPitch() {
        val stuck = buildList {
            for (followsSpeed in listOf(true, false)) for (speed in listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)) {
                for (semitones in -PitchSteps.MAX..PitchSteps.MAX) {
                    val pitch = PitchSteps.pitch(speed, semitones, followsSpeed)
                    if (!drainEnds(speed, pitch)) add("${speed}× $semitones${if (followsSpeed) " (follows speed)" else ""}")
                }
            }
        }
        assertTrue("Never finished draining at: $stuck", stuck.isEmpty())
    }
}

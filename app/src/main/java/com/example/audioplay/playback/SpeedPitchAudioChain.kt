package com.example.audioplay.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor

/**
 * The audio sink's processing steps: [processors], then silence skipping,
 * then speed and pitch. The same as Media3's DefaultAudioProcessorChain,
 * except that the speed and pitch step ends exactly once (see [EndsOnce]).
 *
 * Without that, a change of speed or pitch could stop all sound until the
 * app closed. Before a change the sink plays out what it has already
 * processed, and waits until the speed and pitch step has ended. Media3's
 * pipeline asks that step to end again on every pass, and at many pitches
 * each ask makes another frame of silence, so it never ends. The sink then
 * plays silence forever and the position stays put (Media3 1.11.1).
 */
@OptIn(UnstableApi::class)
class SpeedPitchAudioChain(processors: Array<AudioProcessor>) : AudioProcessorChain {
    private val silenceSkipping = SilenceSkippingAudioProcessor()
    private val sonic = SonicAudioProcessor()
    private val steps = processors + silenceSkipping + EndsOnce(sonic)

    override fun getAudioProcessors(): Array<AudioProcessor> = steps

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        sonic.setSpeed(playbackParameters.speed)
        sonic.setPitch(playbackParameters.pitch)
        return playbackParameters
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
        silenceSkipping.setEnabled(skipSilenceEnabled)
        return skipSilenceEnabled
    }

    override fun getMediaDuration(playoutDuration: Long): Long =
        if (sonic.isActive) sonic.getMediaDuration(playoutDuration) else playoutDuration

    override fun getSkippedOutputFrameCount(): Long = silenceSkipping.skippedFrames

    /** [step], told the stream has ended only once until it next starts (is flushed or reset). */
    private class EndsOnce(private val step: AudioProcessor) : AudioProcessor by step {
        private var ended = false

        // A Java default method: `by` doesn't pass it on.
        override fun getDurationAfterProcessorApplied(durationUs: Long) = step.getDurationAfterProcessorApplied(durationUs)

        override fun queueEndOfStream() {
            if (ended) return
            ended = true
            step.queueEndOfStream()
        }

        override fun flush(streamMetadata: AudioProcessor.StreamMetadata) {
            ended = false
            step.flush(streamMetadata)
        }

        @Deprecated("Use flush(StreamMetadata)", ReplaceWith("flush(AudioProcessor.StreamMetadata(C.TIME_UNSET))"))
        override fun flush() = flush(AudioProcessor.StreamMetadata(C.TIME_UNSET)) // as AudioProcessor documents it

        override fun reset() {
            ended = false
            step.reset()
        }
    }
}

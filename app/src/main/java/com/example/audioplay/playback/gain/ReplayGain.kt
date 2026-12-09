package com.example.audioplay.playback.gain

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.extractor.mp3.Mp3InfoReplayGain
import com.example.audioplay.data.VolumeLevelling
import kotlin.math.min
import kotlin.math.pow

/**
 * A song's ReplayGain values, read from its tags: how many dB to change it by
 * so it plays at a common loudness, for the song alone ([track]) and as part
 * of its album ([album], which keeps an album's quiet and loud songs apart).
 * Tagging tools (foobar2000, MusicBrainz Picard, loudgain…) write them.
 */
data class ReplayGain(val track: Gain?, val album: Gain?) {

    /** A change in dB, and the loudest sample (1.0 = full scale), when known. */
    data class Gain(val db: Float, val peak: Float?)

    /**
     * What to multiply the samples by for [mode]: its own gain, else the other
     * one. Never raised so far that the loudest sample would clip.
     */
    fun factor(mode: VolumeLevelling): Float {
        val gain = when (mode) {
            VolumeLevelling.OFF -> return 1f
            VolumeLevelling.TRACK -> track ?: album
            VolumeLevelling.ALBUM -> album ?: track
        } ?: return 1f
        val factor = 10f.pow(gain.db / 20f)
        val peak = gain.peak?.takeIf { it > 0f } ?: return factor
        return min(factor, 1f / peak)
    }

    companion object {
        /**
         * Reads the values from a song's metadata as Media3 parses it:
         * - MP3: ID3 TXXX frames, else the LAME header's own fields
         * - FLAC, Ogg, Opus: Vorbis comments; Opus's R128 values if no ReplayGain ones
         * - M4A: iTunes freeform atoms (com.apple.iTunes)
         * Null when the song has none.
         */
        @OptIn(UnstableApi::class)
        fun from(metadata: Metadata?): ReplayGain? {
            if (metadata == null) return null
            val tags = HashMap<String, String>()
            var lame: Mp3InfoReplayGain? = null
            for (i in 0 until metadata.length()) {
                when (val entry = metadata.get(i)) {
                    is TextInformationFrame -> if (entry.id == "TXXX") entry.description?.let { tags.putIfAbsent(it.uppercase(), entry.values.firstOrNull() ?: "") }
                    is InternalFrame -> tags.putIfAbsent(entry.description.uppercase(), entry.text)
                    is VorbisComment -> tags.putIfAbsent(entry.key.uppercase(), entry.value)
                    is Mp3InfoReplayGain -> lame = entry
                }
            }
            fun gain(kind: String): Gain? {
                val db = number(tags["REPLAYGAIN_${kind}_GAIN"])
                    // Opus: Q7.8 dB against EBU R128's −23 LUFS; ReplayGain aims 5 dB louder.
                    ?: tags["R128_${kind}_GAIN"]?.trim()?.toIntOrNull()?.let { it / 256f + R128_TO_REPLAYGAIN_DB }
                    ?: return null
                return Gain(db, number(tags["REPLAYGAIN_${kind}_PEAK"]))
            }
            val track = gain("TRACK") ?: lame?.field(Mp3InfoReplayGain.GainField.NAME_RADIO)
            val album = gain("ALBUM") ?: lame?.field(Mp3InfoReplayGain.GainField.NAME_AUDIOPHILE)
            return if (track == null && album == null) null else ReplayGain(track, album)
        }

        /** "-6.20 dB", "+3.1 dB", "0.988": the number in it. */
        private fun number(text: String?): Float? =
            text?.let { NUMBER.find(it.replace('−', '-'))?.value?.toFloatOrNull() }

        @OptIn(UnstableApi::class)
        private fun Mp3InfoReplayGain.field(name: Int): Gain? =
            listOfNotNull(field1, field2).firstOrNull { it.name == name }?.let { Gain(it.gain, peak.takeIf { p -> p > 0f }) }

        private val NUMBER = Regex("""[-+]?\d+(\.\d+)?""")
        private const val R128_TO_REPLAYGAIN_DB = 5f
    }
}

package com.example.audioplay.data

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ForwardingExtractorOutput
import androidx.media3.extractor.ForwardingExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.amr.AmrExtractor
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.ts.Ac3Extractor
import androidx.media3.extractor.ts.AdtsExtractor
import java.io.EOFException

/**
 * Media3's file readers, made exactly seekable where Media3's can only
 * estimate or can't seek at all (see [IndexedExtractor]), and the app's own
 * for Monkey's Audio (.ape) and WavPack (.wv). Used by the players and by
 * [FileDetails], so a song plays and measures the same way. A new one each
 * time: Media3 sets options on the factory it is given.
 *
 * @param lengthUs the file's length, where known (the library's, read
 *   exactly; see [FileDetails]): a file read as it plays has its length
 *   only once it has been read to the end.
 */
@UnstableApi
fun extractorsFactory(lengthUs: Long = C.TIME_UNSET): ExtractorsFactory =
    object : ForwardingExtractorsFactory(DefaultExtractorsFactory()) {
        override fun createExtractors(): Array<Extractor> = super.createExtractors().withOwn(lengthUs)

        override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
            super.createExtractors(uri, responseHeaders).withOwn(lengthUs)
    }

/**
 * The app's readers first: each knows its file by its first bytes, where
 * Media3's MP3 reader, tried on any file, could take a few bytes of an APE or
 * WavPack frame for MP3.
 */
@UnstableApi
private fun Array<Extractor>.withOwn(lengthUs: Long): Array<Extractor> =
    arrayOf<Extractor>(ApeExtractor(), WavPackExtractor()) +
        map {
            when (it) {
                is Mp3Extractor -> IndexedExtractor(it, lengthUs, retime = true) { FrameScanner(Mp3Frames) }
                is AdtsExtractor -> IndexedExtractor(it, lengthUs, retime = true) { FrameScanner(AdtsFrames) }
                is Ac3Extractor -> IndexedExtractor(it, lengthUs, retime = true) { FrameScanner(Ac3Frames) }
                is AmrExtractor -> IndexedExtractor(it, lengthUs, retime = true) { head -> FrameScanner(AmrFrames.of(head)) }
                // Matroska's blocks carry their own times, and its own index (Cues) is exact.
                is MatroskaExtractor -> IndexedExtractor(it, lengthUs, retime = false, ownIndexIsExact = true) { MatroskaScanner() }
                else -> it
            }
        }

/**
 * The size of the ID3v2 tags at the input's position (as Media3's
 * readers, and FFmpeg's, skip them before a file's own start). The peek
 * position is put back to the read position.
 */
@UnstableApi
internal fun peekId3Size(input: ExtractorInput): Int {
    val header = ByteArray(ID3_HEADER)
    var size = 0
    // A tag cut off by the file's end still counts in full (Media3 throws
    // on reaching the end partway).
    try {
        while (input.peekFully(header, 0, ID3_HEADER, /* allowEndOfInput = */ true)) {
            if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) break
            // Then version and flags; the size is 4 bytes of 7 bits each.
            val tag = (6..9).fold(0) { acc, i -> acc shl 7 or (header[i].toInt() and 0x7F) }
            size += ID3_HEADER + tag
            if (!input.advancePeekPosition(tag, /* allowEndOfInput = */ true)) break
        }
    } catch (_: EOFException) {
    }
    input.resetPeekPosition()
    return size
}

private const val ID3_HEADER = 10

/**
 * Media3 reads some files with no table of where each time is: a raw AAC or
 * AC-3 file it can't seek in at all, AMR neither (unless every frame is one
 * size), and Matroska only through the file's own index (Cues), which some
 * files lack. An MP3's VBR header has one of 100 points, between which a
 * seek is a guess, and one without it gets a guess from the first frame's
 * bitrate. So this makes an exact one as the file plays, the way Media3's
 * MP3 reader does for a file with no table at all, and FFmpeg and other
 * players do: [newScanner] reads ahead of [inner], Media3's reader, by up to
 * [AHEAD] bytes, of the same bytes (peeked: read from the file once), noting
 * a point a second (a frame's start, or a Matroska cluster's) with its time.
 * A seek to a time already read goes to the point at or before it; one
 * further on, to the last point, from which the player reads on, dropping
 * what's before the time (and the points get noted on the way). Playing
 * starts at once; a seek far ahead in a long file reads up to it once.
 *
 * Its seek map is sent when [inner] sends its own, if points were found
 * (else the file is taken as not of that kind after all, and Media3's map is
 * used, as it is for a Matroska file with its own index). One sent before
 * anything is read (Media3's AC-3 reader sends an unseekable one from
 * [init]) waits for the first reading ahead. Its length is
 * [lengthUs], or Media3's estimate until the end is read.
 *
 * @param retime whether samples get exact times (see [SampleRetimer]): after
 *   a seek, from the point sought to (Media3's AC-3 and AMR readers count
 *   from 0, its MP3 reader from its own estimate of the position's time),
 *   and counted in samples (Media3's AAC and AC-3 readers round each
 *   frame's length).
 * @param ownIndexIsExact whether Media3's seek map, when it can seek, is
 *   exact and kept (Matroska's, from the file's Cues).
 * @param newScanner makes the reader of the file's points, given its first
 *   bytes (after any ID3 tag).
 */
@UnstableApi
internal class IndexedExtractor(
    private val inner: Extractor,
    private val lengthUs: Long,
    private val retime: Boolean,
    private val ownIndexIsExact: Boolean = false,
    private val newScanner: (head: ByteArray) -> IndexScanner,
) : Extractor {

    private lateinit var output: ExtractorOutput

    /** The file's first bytes after any ID3 tag, for [newScanner]. */
    private var head: ByteArray? = null

    private var scanner: IndexScanner? = null

    /** Where [scanner] has read to. */
    private var scanPosition = 0L

    /** Whether points are still noted: not once the end is read, Media3's map is used, or the reading got past them. */
    private var noting = true

    /** A map [inner] sent before anything was read, held for the first reading ahead (see [read]). */
    private var early: SeekMap? = null

    /** The seek map sent, if it's this one; the length found when the end was read. */
    private var map: PointMap? = null
    private var foundLengthUs = C.TIME_UNSET

    private val times = SampleRetimer()

    // Taken before [inner]'s sniff, which may step past them (Media3's MP3
    // reader to the first frame, its AMR reader past the "#!AMR" mark).
    override fun sniff(input: ExtractorInput): Boolean {
        head = peekHead(input)
        return inner.sniff(input)
    }

    override fun init(output: ExtractorOutput) {
        this.output = output
        inner.init(object : ForwardingExtractorOutput(output) {
            override fun track(id: Int, type: Int): TrackOutput =
                super.track(id, type).let { if (retime) RetimedTrack(it) else it }

            override fun seekMap(seekMap: SeekMap) {
                when {
                    map != null -> Unit
                    scanner == null -> early = seekMap
                    else -> output.seekMap(choose(seekMap))
                }
            }
        })
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (noting) readAhead(input)
        early?.let {
            early = null
            if (map == null) output.seekMap(choose(it))
        }
        return inner.read(input, seekPosition)
    }

    /** Notes the points in the next [AHEAD] bytes, from where the last reading stopped. */
    private fun readAhead(input: ExtractorInput) {
        val scanner = scanner ?: run {
            // Past any ID3 tag ([inner] would step over it too), so [inner]
            // can't read past what's been looked at.
            if (input.position == 0L) skip(input, peekId3Size(input).toLong())
            scanPosition = input.position
            newScanner(head ?: peekHead(input)).also { scanner = it }
        }
        if (scanPosition < input.position) {
            // [inner] read past the points in one go: those after it can't be timed.
            noting = false
            return
        }
        val budget = input.position + AHEAD - scanPosition
        if (budget <= 0) return
        val source = PeekBytes(input, scanPosition)
        val result = scanner.scan(source, budget)
        scanPosition = source.position
        input.resetPeekPosition()
        if (result is ScanResult.Done) {
            noting = false
            result.index?.durationUs?.takeIf { it != C.TIME_UNSET }?.let(::onLengthFound)
        }
    }

    /**
     * This map, once points are found, with the known length (Media3's may
     * be an estimate); Media3's when it's exact or there are none (given the
     * known length if it has none).
     */
    private fun choose(media3: SeekMap): SeekMap {
        val points = scanner?.points
        if (points == null || points.size == 0 || (ownIndexIsExact && media3.isSeekable)) {
            noting = false
            return if (lengthUs > 0 && media3.durationUs == C.TIME_UNSET) WithLength(media3, lengthUs) else media3
        }
        val durationUs = when {
            lengthUs > 0 -> lengthUs
            foundLengthUs != C.TIME_UNSET -> foundLengthUs
            else -> media3.durationUs
        }
        return PointMap(points, durationUs).also { map = it }
    }

    private fun onLengthFound(durationUs: Long) {
        foundLengthUs = durationUs
        val map = map ?: return
        if (lengthUs > 0 || map.lengthUs == durationUs) return
        map.lengthUs = durationUs
        output.seekMap(map)
    }

    override fun seek(position: Long, timeUs: Long) {
        // Media3 gives the time sought, after the point's: the point's own is
        // the first sample's (one not at a point, a new read from the start,
        // keeps the reader's own).
        if (retime) times.seekTo(map?.points?.timeAt(position))
        inner.seek(position, timeUs)
    }

    override fun release() = inner.release()

    /** Media3's track, with each sample's time as [times] gives it. */
    private inner class RetimedTrack(private val track: TrackOutput) : TrackOutput {
        override fun format(format: Format) {
            times.sampleRate = format.sampleRate.coerceAtLeast(0)
            track.format(format)
        }

        override fun durationUs(durationUs: Long) = track.durationUs(durationUs)

        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int =
            track.sampleData(input, length, allowEndOfInput, sampleDataPart)

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) =
            track.sampleData(data, length, sampleDataPart)

        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) =
            track.sampleMetadata(times.timeOf(timeUs), flags, size, offset, cryptoData)
    }

    /** Seeks to the points noted so far; the player reads on from the last for a time past it. */
    private class PointMap(val points: PointList, @Volatile var lengthUs: Long) : SeekMap {
        override fun isSeekable() = true

        override fun getDurationUs() = lengthUs

        // Only the point at or before: one after the time would start past it.
        override fun getSeekPoints(timeUs: Long) = SeekMap.SeekPoints(checkNotNull(points.pointAt(timeUs)))
    }

    /** Media3's map, with the file's known length. */
    private class WithLength(private val map: SeekMap, private val lengthUs: Long) : SeekMap by map {
        override fun getDurationUs() = lengthUs
    }

    internal companion object {
        /**
         * How far the points are read ahead of [inner]: more than it reads at
         * once (a frame, or Media3's 2 KB for AAC and AC-3; a Matroska block).
         */
        const val AHEAD = 256 * 1024

        /** The first bytes after any ID3 tag at the input's position; the peek position is put back. */
        fun peekHead(input: ExtractorInput): ByteArray {
            val head = ByteArray(HEAD_BYTES)
            val got = PeekBytes(input, input.position + peekId3Size(input)).peek(head, HEAD_BYTES)
            return head.copyOf(got)
        }

        /** Skips up to [length] bytes, fewer at the end. */
        fun skip(input: ExtractorInput, length: Long) {
            var moved = 0L
            while (moved < length) {
                val n = input.skip(minOf(length - moved, Int.MAX_VALUE.toLong()).toInt())
                if (n == C.RESULT_END_OF_INPUT) break
                moved += n
            }
        }
    }
}

/**
 * An extractor's input, from [start] (at or after its position), as an
 * [IndexScanner] reads it ahead of the extractor: peeked, so the extractor
 * reads the same bytes without reading the file again. A skip only moves on
 * (the bytes stepped over aren't needed), within the file's length when it's
 * known; a scanner stops after its budget, before peeking far ahead.
 */
@UnstableApi
private class PeekBytes(private val input: ExtractorInput, start: Long) : ByteSource {
    override var position = start
        private set

    override fun peek(into: ByteArray, length: Int): Int {
        input.resetPeekPosition()
        var got = 0
        try {
            if (input.advancePeekPosition((position - input.position).toInt(), /* allowEndOfInput = */ true)) {
                while (got < length) {
                    val n = input.peek(into, got, length - got)
                    if (n == C.RESULT_END_OF_INPUT) break
                    got += n
                }
            }
        } catch (_: EOFException) {
            // The position is past the end.
        }
        input.resetPeekPosition()
        return got
    }

    override fun skip(length: Long): Long {
        val moved = if (input.length == C.LENGTH_UNSET.toLong()) length else minOf(length, input.length - position).coerceAtLeast(0)
        position += moved
        return moved
    }
}

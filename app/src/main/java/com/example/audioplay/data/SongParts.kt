package com.example.audioplay.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Codec
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.audioplay.data.db.SongDao
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How saving a part of a song went. */
enum class PartSaveResult { SAVED, UNSUPPORTED, FAILED }

/**
 * A part of a song, saved as a new file with Media3's Transformer: AAC in
 * an MP4 file (.m4a), the only audio it writes. An AAC song's part is cut
 * out as it is, nothing lost; other songs are decoded and encoded again at
 * [BITRATE]. The Transformer decodes with Android's own decoders, not
 * FFmpeg, so songs only FFmpeg plays (AC-3, DTS) can't be saved. The song's
 * own file is never changed.
 */
@OptIn(UnstableApi::class)
class SongParts(context: Context, private val songs: SongDao) {

    private val context = context.applicationContext

    /**
     * Writes [startMs]..[endMs] of the song [songKey] to [target], a file
     * Android's Save screen made, telling [onProgress] how far along it is
     * (0-100). Cancelling stops it. Unless saved, [target] is deleted
     * again, so no empty or broken file is left behind.
     */
    suspend fun save(songKey: String, startMs: Long, endMs: Long, target: Uri, onProgress: (Int) -> Unit): PartSaveResult {
        // Written whole to a file of our own first: the Transformer writes to a path, not to a document.
        val temp = File(context.cacheDir, "part-${System.nanoTime()}.m4a")
        try {
            val source = songs.source(songKey)
            // A track of an album file: its times count from the track's start, the file's from the album's.
            var result = if (source == null) PartSaveResult.FAILED else withContext(Dispatchers.Main) {
                export(source.uri, source.startMs + startMs, source.startMs + endMs, temp, onProgress)
            }
            if (result == PartSaveResult.SAVED) {
                val copied = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(target, "wt")?.use { out -> temp.inputStream().use { it.copyTo(out) } } != null
                }
                if (!copied) result = PartSaveResult.FAILED
            }
            if (result != PartSaveResult.SAVED) discard(target)
            return result
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't write the part", e)
            discard(target)
            return PartSaveResult.FAILED
        } catch (e: CancellationException) {
            discard(target)
            throw e
        } finally {
            temp.delete()
        }
    }

    /** Runs the Transformer (on the main thread, which it reports to) until it's done or cancelled. */
    private suspend fun export(source: Uri, startMs: Long, endMs: Long, out: File, onProgress: (Int) -> Unit): PartSaveResult = coroutineScope {
        val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs).setEndPositionMs(endMs).build()
        val item = EditedMediaItem.Builder(MediaItem.Builder().setUri(source).setClippingConfiguration(clip).build())
            .setRemoveVideo(true) // a song's cover in its file can come as a video track
            .build()
        val done = CompletableDeferred<PartSaveResult>()
        val transformer = Transformer.Builder(context)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(AacEncoders(context))
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    done.complete(PartSaveResult.SAVED)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    Log.w(TAG, "Couldn't save the part", exportException)
                    done.complete(if (exportException.errorCode in UNDECODABLE) PartSaveResult.UNSUPPORTED else PartSaveResult.FAILED)
                }
            })
            .build()
        transformer.start(item, out.path)
        val progress = launch {
            val holder = ProgressHolder()
            while (true) {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress)
                delay(PROGRESS_EVERY_MS)
            }
        }
        try {
            done.await()
        } finally {
            progress.cancel()
            if (!done.isCompleted) transformer.cancel()
        }
    }

    /** Deletes the file Android's Save screen made for a part that wasn't saved. */
    private suspend fun discard(target: Uri) = withContext(NonCancellable + Dispatchers.IO) {
        try {
            DocumentsContract.deleteDocument(context.contentResolver, target)
        } catch (e: Exception) {
            // Some places can't delete; an empty file is left there.
            Log.w(TAG, "Couldn't delete the unsaved part", e)
        }
    }

    /**
     * Android's encoders, at [BITRATE] for songs that are encoded anyway. A
     * set bitrate would also make Media3 encode AAC songs again; saying no
     * encoding is needed keeps those cut out as they are.
     */
    private class AacEncoders(context: Context) : Codec.EncoderFactory by DefaultEncoderFactory.Builder(context)
        .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(BITRATE).build())
        .build() {
        override fun audioNeedsEncoding() = false
    }

    private companion object {
        const val TAG = "SongParts"

        /** Bits per second for a part that's encoded again: high enough to sound the same as the song. */
        const val BITRATE = 256_000

        const val PROGRESS_EVERY_MS = 200L

        /** The song's format has no decoder on this phone (Android's, which is all the Transformer uses). */
            val UNDECODABLE = setOf(
            ExportException.ERROR_CODE_DECODER_INIT_FAILED,
            ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        )
    }
}

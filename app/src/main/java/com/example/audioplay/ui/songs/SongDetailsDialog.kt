package com.example.audioplay.ui.songs

import android.content.ClipData
import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.data.UiText
import com.example.audioplay.data.sampleRateHz
import com.example.audioplay.ui.common.AppDialog
import com.example.audioplay.ui.common.bitrateLabel
import com.example.audioplay.ui.common.formatDuration
import com.example.audioplay.ui.common.resolve
import com.example.audioplay.ui.library.LibraryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** What Details reads from the file itself when it opens: nothing of it is stored. */
private data class FileFacts(
    val location: String? = null,
    val sizeBytes: Long? = null,
    val format: String? = null,
    /** Bits per second. */
    val bitrate: Int? = null,
    val sampleRateHz: Int? = null,
)

/**
 * A song's details: its tags, length and date added (from the library), and
 * its file's location, size, format, bitrate and sample rate (read when this
 * opens). What a file doesn't have is left out, not shown as "Unknown".
 * Copy location puts the file's path on the clipboard ([onCopied]: say so,
 * where Android doesn't itself).
 */
@Composable
fun SongDetailsDialog(song: Song, library: LibraryViewModel, onDismiss: () -> Unit, onCopied: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val facts by produceState(FileFacts(), song) { value = readFacts(context, song, library) }
    val locationLabel = stringResource(R.string.song_detail_location)

    AppDialog(
        title = stringResource(R.string.song_details),
        onDismissRequest = onDismiss,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Fact(stringResource(R.string.song_detail_title), song.title)
                FactPair(stringResource(R.string.song_detail_artist) to song.artist, stringResource(R.string.song_detail_album) to song.album)
                Fact(stringResource(R.string.song_detail_genre), song.genre)
                FactPair(
                    stringResource(R.string.song_detail_year) to song.year?.toString(),
                    stringResource(R.string.song_detail_track) to song.track?.let { trackLabel(it).resolve() },
                )
                FactPair(
                    stringResource(R.string.song_detail_length) to formatDuration(song.durationMs),
                    stringResource(R.string.song_detail_size) to facts.sizeBytes?.let { Formatter.formatShortFileSize(context, it) },
                )
                FactPair(stringResource(R.string.song_detail_format) to facts.format, stringResource(R.string.song_detail_bitrate) to facts.bitrate?.let { LocalResources.current.bitrateLabel(it) })
                FactPair(
                    stringResource(R.string.song_detail_sample_rate) to facts.sampleRateHz?.let { sampleRateLabel(it).resolve() },
                    stringResource(R.string.song_detail_added) to DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(song.dateAddedSec * 1000)),
                )
                Fact(locationLabel, facts.location)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
        dismissButton = {
            facts.location?.let { location ->
                TextButton(onClick = {
                    scope.launch { clipboard.setClipEntry(ClipData.newPlainText(locationLabel, location).toClipEntry()) }
                    // Android 13+ shows its own confirmation of a copy; before, we say it.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) onCopied()
                }) { Text(stringResource(R.string.song_copy_location)) }
            }
        },
    )
}

/** Two facts side by side; one alone if the other is missing; nothing if both are. */
@Composable
private fun FactPair(first: Pair<String, String?>, second: Pair<String, String?>) {
    val shown = listOf(first, second).filter { it.second != null }
    if (shown.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        shown.forEach { (label, value) -> Fact(label, value, Modifier.weight(1f)) }
        if (shown.size == 1) Column(Modifier.weight(1f)) {}
    }
}

@Composable
private fun Fact(label: String, value: String?, modifier: Modifier = Modifier) {
    if (value.isNullOrBlank()) return
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 2.dp))
    }
}

/** disc * 1000 + track, as stored: "Disc 1 · 2", or just "2" without a disc. */
internal fun trackLabel(track: Int): UiText {
    val disc = track / 1000
    val number = track % 1000
    return if (disc > 0) UiText.Res(R.string.song_track_disc, listOf(disc, number)) else UiText.Plain("$number")
}

/** 44100 → "44.1 kHz", 48000 → "48 kHz". */
internal fun sampleRateLabel(hz: Int): UiText {
    val khz = hz / 1000.0
    return UiText.Res(R.string.song_sample_rate, listOf(if (khz % 1.0 == 0.0) "${khz.toInt()}" else "%.1f".format(khz)))
}

/** The format as a file's extension says it: "MP3", "FLAC", "M4A". */
internal fun formatLabel(path: String): String? =
    path.substringAfterLast('/').substringAfterLast('.', "").takeIf { it.isNotEmpty() }?.uppercase()

private suspend fun readFacts(context: Context, song: Song, library: LibraryViewModel): FileFacts {
    val file = library.songFile(song)
    val (bitrate, sampleRate) = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, song.uri)
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
            val sampleRate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
            } else {
                null
            }
            bitrate to sampleRate
        } catch (_: Exception) {
            null to null // unreadable (gone, or a format Android can't open): those facts are left out
        } finally {
            retriever.release()
        }
    }
    return FileFacts(
        location = file?.location,
        sizeBytes = file?.sizeBytes?.takeIf { it > 0 },
        format = file?.path?.let(::formatLabel),
        // Where Android can't tell: the library's (MediaStore's, or the app's
        // own reading of the file), and Media3's reading of it.
        bitrate = bitrate?.takeIf { it > 0 } ?: song.bitrate,
        sampleRateHz = sampleRate?.takeIf { it > 0 } ?: sampleRateHz(context, song.uri),
    )
}

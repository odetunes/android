package com.example.audioplay.ui.player

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.example.audioplay.ui.common.AppBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.C
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.R
import com.example.audioplay.data.PartSaveResult
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongParts
import com.example.audioplay.data.db.SectionDao
import com.example.audioplay.data.db.SongSectionEntity
import com.example.audioplay.playback.Loop
import com.example.audioplay.playback.PlaybackConnection
import com.example.audioplay.ui.common.AppDialog
import com.example.audioplay.ui.common.AppSnackbarHost
import com.example.audioplay.ui.common.CenteredListItem
import com.example.audioplay.ui.common.ConfirmDialog
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.SheetTitle
import com.example.audioplay.ui.common.ValueRangeSlider
import com.example.audioplay.ui.common.formatDuration
import com.example.audioplay.ui.songs.tell
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.NumberFormat

/**
 * A song's saved sections (see [SongSectionEntity]): parts of it saved under
 * a name, to repeat again later with A-B repeat.
 */
class SectionsViewModel(private val dao: SectionDao, private val parts: SongParts) : ViewModel() {

    fun sections(songKey: String): Flow<List<SongSectionEntity>> = dao.observe(songKey)

    fun add(songKey: String, name: String, startMs: Long, endMs: Long) {
        viewModelScope.launch {
            dao.insert(SongSectionEntity(songKey = songKey, name = name, startMs = startMs, endMs = endMs, createdAtMs = System.currentTimeMillis()))
        }
    }

    fun update(id: Long, name: String, startMs: Long, endMs: Long) {
        viewModelScope.launch { dao.update(id, name, startMs, endMs) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { dao.delete(id) }
    }

    private val _saving = MutableStateFlow<PartSaving?>(null)

    /** The part being saved as a file, while one is. */
    val saving: StateFlow<PartSaving?> = _saving

    private val _saved = Channel<PartSaved>(Channel.BUFFERED)

    /** How each save went, once, to tell. */
    val saved: Flow<PartSaved> = _saved.receiveAsFlow()

    private var saveJob: Job? = null

    /**
     * Saves [section] of the song [songKey] into [target] (see SongParts).
     * Here, not in the sheet, so it isn't cut off when the sheet closes
     * (another song coming on closes it). One at a time.
     */
    fun saveAsFile(songKey: String, section: SongSectionEntity, target: Uri) {
        if (saveJob?.isActive == true) return
        saveJob = viewModelScope.launch {
            _saving.value = PartSaving(section.name, percent = 0)
            try {
                val result = parts.save(songKey, section.startMs, section.endMs, target) { percent ->
                    _saving.update { it?.copy(percent = percent) }
                }
                _saved.send(PartSaved(section.name, result))
            } finally {
                _saving.value = null
            }
        }
    }

    /** Stops the save under way; nothing is left of it. */
    fun cancelSaving() {
        saveJob?.cancel()
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as AudioPlayApp
                SectionsViewModel(app.database.sections(), SongParts(app, app.database.songs()))
            }
        }
    }
}

/** A part being saved as a file: its name, and how far along it is (0-100). */
data class PartSaving(val name: String, val percent: Int)

/** A part's save, done: its name and how it went. */
data class PartSaved(val name: String, val result: PartSaveResult)

/**
 * Whose sections are open: the song [songKey], named [title]. [song] is
 * there to start it when it isn't the one playing (opened from its
 * options); null when opened from the player, where it's the song playing.
 */
@Serializable
data class SectionsRequest(val songKey: String, val title: String, val song: Song? = null) {
    companion object {
        /** Keeps the sheet open through a rotation (null: none open). */
        val Saver = Saver<SectionsRequest?, String>(
            save = { request -> request?.let { Json.encodeToString(it) } },
            restore = { Json.decodeFromString(it) },
        )
    }
}

/** A section being made or changed: [id] null for a new one. [keepsLoop]: it's the loop playing, which follows the change. */
@Serializable
private data class SectionDraft(val id: Long?, val name: String, val startMs: Long, val endMs: Long, val keepsLoop: Boolean)

private val DraftSaver = Saver<SectionDraft?, String>(
    save = { draft -> draft?.let { Json.encodeToString(it) } },
    restore = { Json.decodeFromString(it) },
)

/**
 * A song's sections, as a bottom sheet: tap one to repeat it (tap it again
 * to stop), change or delete it from its ⋯ menu, or add one. While the
 * song repeats a part that isn't saved (marked with the player's A-B
 * button), that part comes first, to save it under a name.
 *
 * Lives once in the app frame, like the song options; [playingKey] is the
 * song playing. Opened from the player, the sheet is about the song
 * playing: when another song comes on, it closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SectionsHost(
    request: SectionsRequest?,
    onDismiss: () -> Unit,
    connection: PlaybackConnection?,
    playingKey: String?,
    sections: SectionsViewModel,
    tell: (String) -> Unit,
) {
    // A save goes on with the sheet closed: its progress and outcome show
    // either way. Its outcome shows in the sheet while it's open (the app's
    // messages are under it), else in the app.
    val res = LocalResources.current
    val currentTell by rememberUpdatedState(tell)
    val sheetOpen by rememberUpdatedState(request != null)
    val sheetMessages = remember { SnackbarHostState() }
    val messageScope = rememberCoroutineScope()
    LaunchedEffect(sections) {
        sections.saved.collect { (name, result) ->
            val text = when (result) {
                PartSaveResult.SAVED -> res.getString(R.string.sections_saved, name)
                PartSaveResult.UNSUPPORTED -> res.getString(R.string.sections_save_unsupported)
                PartSaveResult.FAILED -> res.getString(R.string.sections_save_failed)
            }
            if (sheetOpen) messageScope.tell(sheetMessages, text) else currentTell(text)
        }
    }
    sections.saving.collectAsStateWithLifecycle().value?.let { SavingDialog(it, onCancel = sections::cancelSaving) }

    if (request == null) return
    val songKey = request.songKey
    // Null only while reconnecting (coming back to the app): no change of song.
    LaunchedEffect(playingKey, request) {
        if (request.song == null && playingKey != null && playingKey != songKey) onDismiss()
    }
    val saved by remember(songKey) { sections.sections(songKey) }.collectAsStateWithLifecycle(null)
    val player = connection?.controller
    val isPlaying = playingKey == songKey
    val durationMs = player?.duration?.takeIf { isPlaying && it != C.TIME_UNSET && it > 0 }
        ?: request.song?.durationMs?.takeIf { it > 0 }
    val nowMs: (() -> Long)? = if (isPlaying && player != null) ({ player.currentPosition }) else null
    val loop = connection?.loop?.takeIf { it.songKey == songKey && it.isOn }
    // As the player plays it (fitted to the song): a section ending at the very end repeats a moment before.
    fun repeats(section: SongSectionEntity) = loop != null && Loop(songKey, section.startMs, section.endMs).normalized(durationMs) == loop

    var draft by rememberSaveable(request, stateSaver = DraftSaver) { mutableStateOf(null) }
    var deleting by rememberSaveable(request) { mutableStateOf<Long?>(null) }
    val list = saved
    // The section Android's Save screen is open for (its id; kept through a rotation).
    var savingId by rememberSaveable(request) { mutableStateOf<Long?>(null) }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(PART_TYPE)) { uri ->
        val section = list?.firstOrNull { it.id == savingId }
        savingId = null
        if (uri != null && section != null) sections.saveAsFile(songKey, section, uri)
    }
    val suggestedName = stringResource(R.string.sections_default_name, (list?.size ?: 0) + 1)

    fun play(section: SongSectionEntity) {
        val c = connection ?: return
        when {
            // In place: the list playing stays.
            isPlaying -> {
                c.setLoop(Loop(songKey, section.startMs, section.endMs))
                c.controller.play()
            }
            request.song != null -> c.playSection(request.song, section.startMs, section.endMs)
        }
    }

    // Hidden or fully open, never half-open, as the song options: with a
    // half-open height, Back didn't always close it.
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    AppBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Box {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp),
            ) {
                SheetTitle(stringResource(R.string.sections_title), Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
                Text(
                    request.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(8.dp))

                val loopEnd = loop?.endMs
                if (loop != null && loopEnd != null && list != null && list.none(::repeats)) {
                    CenteredListItem(
                        leadingContent = { Icon(painterResource(R.drawable.ic_repeat), contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        supportingContent = { OneLine(rangeText(loop.startMs, loopEnd)) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { draft = SectionDraft(null, suggestedName, loop.startMs, loopEnd, keepsLoop = true) }) {
                                    Text(stringResource(R.string.action_save))
                                }
                                IconButton(onClick = { connection?.clearLoop() }) {
                                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.sections_stop))
                                }
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    ) { OneLine(stringResource(R.string.sections_current_loop), color = MaterialTheme.colorScheme.primary) }
                }

                list?.forEach { section ->
                    val active = repeats(section)
                    SectionRow(
                        section = section,
                        active = active,
                        // Another song's section, opened from the player after it changed: nothing to start.
                        canPlay = isPlaying || request.song != null,
                        onClick = { if (active) connection?.clearLoop() else play(section) },
                        onEdit = { draft = SectionDraft(section.id, section.name, section.startMs, section.endMs, keepsLoop = active) },
                        onDelete = { deleting = section.id },
                        onSaveFile = {
                            savingId = section.id
                            saveFile.launch("${request.title} - ${section.name}.m4a")
                        },
                    )
                }

                if (list != null && list.isEmpty() && loop == null) {
                    Text(
                        stringResource(R.string.sections_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }

                TextButton(
                    onClick = {
                        // From A when it's marked, else from where the song is (the start, when it isn't playing).
                        val start = connection?.loop?.takeIf { it.songKey == songKey }?.startMs ?: nowMs?.invoke() ?: 0L
                        val end = (start + NEW_SECTION_MS).let { e -> durationMs?.let { e.coerceAtMost(it) } ?: e }
                        draft = SectionDraft(null, suggestedName, start, end, keepsLoop = false)
                    },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.sections_new))
                }
            }
            AppSnackbarHost(sheetMessages, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
        }
    }

    draft?.let { d ->
        SectionDialog(
            title = stringResource(if (d.id == null) R.string.sections_new else R.string.sections_edit),
            draft = d,
            durationMs = durationMs,
            nowMs = nowMs,
            onConfirm = { name, startMs, endMs ->
                if (d.id == null) sections.add(songKey, name, startMs, endMs) else sections.update(d.id, name, startMs, endMs)
                if (d.keepsLoop) connection?.setLoop(Loop(songKey, startMs, endMs))
                draft = null
            },
            onDismiss = { draft = null },
        )
    }

    // Asked once the list is read (after a rotation it's read anew).
    if (list != null) deleting?.let { id ->
        val section = list.firstOrNull { it.id == id }
        if (section == null) {
            // Already gone: nothing to ask.
            LaunchedEffect(id) { deleting = null }
        } else {
            ConfirmDialog(
                title = stringResource(R.string.sections_delete_title),
                text = stringResource(R.string.sections_delete_text, section.name),
                confirmLabel = stringResource(R.string.action_delete),
                onConfirm = {
                    sections.delete(id)
                    deleting = null
                },
                onDismiss = { deleting = null },
            )
        }
    }
}

/** One saved section: its name over its times; lit, with "Repeating", while it repeats. */
@Composable
private fun SectionRow(
    section: SongSectionEntity,
    active: Boolean,
    canPlay: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSaveFile: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val accent = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val range = rangeText(section.startMs, section.endMs)
    CenteredListItem(
        onClick = onClick,
        enabled = canPlay || active,
        leadingContent = { Icon(painterResource(R.drawable.ic_repeat), contentDescription = null, tint = accent) },
        supportingContent = {
            OneLine(if (active) stringResource(R.string.sections_repeating, range) else range)
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.action_more_options))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sections_edit)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                        onClick = { menuOpen = false; onEdit() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sections_save_file)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_file_download), contentDescription = null) },
                        onClick = { menuOpen = false; onSaveFile() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) { OneLine(section.name, color = if (active) MaterialTheme.colorScheme.primary else Color.Unspecified) }
}

/**
 * A part being saved as a file: how far along, and Cancel. Tapping beside
 * it or Back doesn't cancel: only the button does.
 */
@Composable
private fun SavingDialog(saving: PartSaving, onCancel: () -> Unit) {
    AppDialog(
        title = stringResource(R.string.sections_saving, saving.name),
        onDismissRequest = {},
        confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        LinearProgressIndicator(progress = { saving.percent / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        // As the phone's language writes it: "45%", "45 %", "%45".
        Text(NumberFormat.getPercentInstance().format(saving.percent / 100.0), style = MaterialTheme.typography.bodyMedium)
    }
}

/** What a saved part is: an MP4 audio file (.m4a). */
private const val PART_TYPE = "audio/mp4"

/**
 * A section's name and its two ends: a slider across the song for the
 * rough place (when the song's length is known), and each end moved by a
 * tenth of a second, or set to where the song is now ([nowMs]: only for
 * the song playing). Saved only with a name, and at least
 * [Loop.MIN_LENGTH_MS] long.
 */
@Composable
private fun SectionDialog(
    title: String,
    draft: SectionDraft,
    durationMs: Long?,
    nowMs: (() -> Long)?,
    onConfirm: (name: String, startMs: Long, endMs: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    // A new section's suggested name starts focused and selected, so typing
    // replaces it. A section being changed isn't focused: the keyboard would
    // cover its times, which are more often what's changed.
    val isNew = draft.id == null
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(draft.name, if (isNew) TextRange(0, draft.name.length) else TextRange(draft.name.length)))
    }
    val focus = remember { FocusRequester() }
    if (isNew) LaunchedEffect(Unit) { focus.requestFocus() }
    var start by rememberSaveable { mutableLongStateOf(draft.startMs) }
    var end by rememberSaveable { mutableLongStateOf(draft.endMs) }
    fun fit(ms: Long) = ms.coerceAtLeast(0).let { m -> durationMs?.let { m.coerceAtMost(it) } ?: m }
    val trimmed = name.text.trim()
    val longEnough = end - start >= Loop.MIN_LENGTH_MS

    AppDialog(
        title = title,
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onConfirm(trimmed, start, end) }, enabled = trimmed.isNotEmpty() && longEnough) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.dialog_name)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.focusRequester(focus),
        )
        Spacer(Modifier.height(16.dp))
        if (durationMs != null && durationMs > 0) {
            ValueRangeSlider(
                value = start.toFloat()..end.toFloat(),
                onValueChange = { range ->
                    start = range.start.toLong()
                    end = range.endInclusive.toLong()
                },
                valueRange = 0f..durationMs.toFloat(),
            )
        }
        EndEditor(stringResource(R.string.sections_start), start, nowMs) { start = fit(it) }
        EndEditor(stringResource(R.string.sections_end), end, nowMs) { end = fit(it) }
        if (!longEnough) {
            Text(
                stringResource(R.string.sections_too_short),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** One end of a section: its name and time, a tenth of a second earlier or later, and Now (with [nowMs]). */
@Composable
private fun EndEditor(label: String, ms: Long, nowMs: (() -> Long)?, onChange: (Long) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(preciseTime(ms), style = MaterialTheme.typography.titleMedium)
        }
        IconButton(onClick = { onChange(ms - NUDGE_MS) }) {
            Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.sections_earlier, label))
        }
        IconButton(onClick = { onChange(ms + NUDGE_MS) }) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.sections_later, label))
        }
        if (nowMs != null) {
            TextButton(onClick = { onChange(nowMs()) }) { Text(stringResource(R.string.sections_now)) }
        }
    }
}

/** "1:02.4 – 1:15.0": a section's ends, to a tenth of a second. */
@Composable
private fun rangeText(startMs: Long, endMs: Long): String =
    stringResource(R.string.sections_range, preciseTime(startMs), preciseTime(endMs))

/** "1:02.4": minutes and seconds, to a tenth. */
internal fun preciseTime(ms: Long): String {
    val clamped = ms.coerceAtLeast(0)
    return "${formatDuration(clamped)}.${(clamped % 1000) / 100}"
}

/** How far each tap moves a section's end. */
private const val NUDGE_MS = 100L

/** A new section's length, from where it starts. */
private const val NEW_SECTION_MS = 10_000L

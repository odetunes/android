package com.example.audioplay.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import com.example.audioplay.ui.common.AppBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audioplay.R
import com.example.audioplay.data.FolderRule
import com.example.audioplay.data.FolderTree
import com.example.audioplay.data.LengthLimit
import com.example.audioplay.data.Song
import com.example.audioplay.data.UiText
import com.example.audioplay.ui.common.AppDialog
import com.example.audioplay.ui.common.BarScaffold
import com.example.audioplay.ui.common.CenteredListItem
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.LocalHidingLock
import com.example.audioplay.ui.common.LocalPageCover
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.SectionHeading
import com.example.audioplay.ui.common.SheetTitle
import com.example.audioplay.ui.common.SongRow
import com.example.audioplay.ui.common.pageCoverPadding
import com.example.audioplay.ui.common.resolve
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.library.LibraryViewModel
import com.example.audioplay.ui.selection.Pick
import com.example.audioplay.ui.selection.rememberSelectable
import com.example.audioplay.ui.songs.SelectIn
import com.example.audioplay.ui.songs.SongOptionsRequest
import com.example.audioplay.ui.songs.SongPlace

/** Names the excluded songs' list in a selection. */
private const val OWNER = "excluded"

/** The limits offered for the shortest and longest song listed; 0 = any. */
private val SHORTEST_CHOICES_MS = listOf(0L, 15_000L, 30_000L, 60_000L)
private val LONGEST_CHOICES_MS = listOf(0L, 10 * 60_000L, 20 * 60_000L, 30 * 60_000L, 60 * 60_000L)

/** A length as offered: "15 s", "1 min", "1 hour". */
fun lengthLabel(ms: Long): UiText = when {
    ms < 60_000 -> UiText.Res(R.string.include_length_seconds, listOf(ms / 1000))
    ms % 3_600_000 == 0L -> UiText.Count(R.plurals.include_length_hours, (ms / 3_600_000).toInt())
    else -> UiText.Res(R.string.common_length_minutes, listOf(ms / 60_000))
}

/** The range in words: "Any length", "At least 30 s", "Up to 20 min", "30 s to 20 min". */
fun lengthLimitLabel(limit: LengthLimit): UiText {
    val min = limit.minDurationMs.takeIf { it > 0 }?.let(::lengthLabel)
    val max = limit.maxDurationMs.takeIf { it > 0 }?.let(::lengthLabel)
    return when {
        min != null && max != null -> UiText.Res(R.string.include_length_range, listOf(min, max))
        min != null -> UiText.Res(R.string.include_length_at_least, listOf(min))
        max != null -> UiText.Res(R.string.include_length_up_to, listOf(max))
        else -> UiText.Res(R.string.include_length_any)
    }
}

/**
 * What the library is made of: folders to show only, what to leave out
 * (folders and single songs), and the range of lengths to list. Changes apply
 * at once to every list. Behind the hiding lock when it's on (see
 * HidingLock): locked again while open (the app left the screen), it shows
 * only a way to unlock.
 */
@Composable
fun IncludeExcludeScreen(
    library: LibraryViewModel,
    onBack: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onOptions: (SongOptionsRequest) -> Unit,
) {
    val lock = LocalHidingLock.current
    val title = stringResource(R.string.settings_include_exclude_title)
    if (!lock.isOpen) {
        BarScaffold(topBar = { DetailTopBar(title, null, onBack, look = it) }) {
            Column(
                Modifier.fillMaxSize().padding(top = LocalPageCover.current.top).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Text(stringResource(R.string.include_locked), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.include_locked_message),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { lock.guard {} }) { Text(stringResource(R.string.include_unlock)) }
            }
        }
        return
    }
    val rules by library.folderRules.collectAsStateWithLifecycle()
    val lengthLimit by library.lengthLimit.collectAsStateWithLifecycle()
    // null until first read, for the selection (see rememberSelectable).
    val hiddenRead by remember { library.hiddenSongs() }.collectAsStateWithLifecycle(null)
    val hidden = hiddenRead.orEmpty()
    val picks = remember(hiddenRead) { hiddenRead?.map { Pick.OneSong(it) } }
    val selectable = rememberSelectable(OWNER, picks, hiddenSongs = true)
    // Which list "Add folder" adds to: true = include, false = exclude, null = picker closed.
    var picking by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var durationOpen by rememberSaveable { mutableStateOf(false) }

    val includes = rules.filter { it.include }
    val excludes = rules.filterNot { it.include }
    // Read here: the list's sections are added outside composition.
    val onlyTitle = stringResource(R.string.include_only_title)
    val onlyCaption = stringResource(R.string.include_only_caption)
    val excludeTitle = stringResource(R.string.include_exclude_title)
    val excludeCaption = stringResource(R.string.include_exclude_caption)

    BarScaffold(topBar = { DetailTopBar(title, null, onBack, look = it) }) {
        LazyColumn(contentPadding = pageCoverPadding()) {
            section(
                key = "only",
                title = onlyTitle,
                caption = onlyCaption,
            )
            if (includes.isEmpty()) item(key = "all") { EmptyRow(stringResource(R.string.include_all_folders)) }
            rules(includes, library::removeFolderRule)
            item(key = "add-include") { AddFolderRow { picking = true } }

            item(key = "divider-1") { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

            section(
                key = "exclude",
                title = excludeTitle,
                caption = excludeCaption,
            )
            if (excludes.isEmpty() && hidden.isEmpty()) item(key = "none") { EmptyRow(stringResource(R.string.include_none)) }
            rules(excludes, library::removeFolderRule)
            item(key = "add-exclude") { AddFolderRow { picking = false } }
            // Single songs, excluded from a song's ⋯ menu (stored as hidden
            // songs). ⋯ here offers Include again.
            items(hidden, key = { "song:${it.key}" }) { song ->
                val pick = Pick.OneSong(song)
                SongRow(
                    song,
                    onClick = { onPlay(hidden, hidden.indexOf(song)) },
                    onOptions = { onOptions(SongOptionsRequest(song, SongPlace.Hidden, SelectIn(OWNER, pick.key))) },
                    select = selectable.row(pick),
                )
            }

            item(key = "divider-2") { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

            item(key = "duration") {
                CenteredListItem(
                    onClick = { durationOpen = true },
                    leadingContent = { Icon(painterResource(R.drawable.ic_timer), contentDescription = null) },
                    supportingContent = { Text(lengthLimitLabel(lengthLimit).resolve()) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                ) { Text(stringResource(R.string.include_song_length)) }
            }
        }
    }

    picking?.let { include ->
        val tree by library.folderTree.collectAsStateWithLifecycle()
        FolderPickerSheet(
            title = if (include) stringResource(R.string.include_pick_only) else stringResource(R.string.include_pick_exclude),
            tree = tree,
            onPick = { folder ->
                picking = null
                library.setFolderRule(folder, include)
            },
            onDismiss = { picking = null },
        )
    }

    if (durationOpen) {
        LengthLimitDialog(lengthLimit, onDone = library::setLengthLimit, onDismiss = { durationOpen = false })
    }
}

/**
 * Song length: the shortest and longest audio listed, each picked from a row
 * of choices; applied with Done.
 */
@Composable
private fun LengthLimitDialog(current: LengthLimit, onDone: (LengthLimit) -> Unit, onDismiss: () -> Unit) {
    // Kept through a rotation: the choices made so far aren't lost.
    var limit by rememberSaveable(stateSaver = LengthLimitSaver) { mutableStateOf(current) }
    AppDialog(
        title = stringResource(R.string.include_song_length),
        onDismissRequest = onDismiss,
        text = {
            Text(stringResource(R.string.include_length_message))
            LengthChoices(stringResource(R.string.include_shortest), SHORTEST_CHOICES_MS, limit.minDurationMs) { limit = limit.copy(minDurationMs = it) }
            LengthChoices(stringResource(R.string.include_longest), LONGEST_CHOICES_MS, limit.maxDurationMs) { limit = limit.copy(maxDurationMs = it) }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onDone(limit)
            }) { Text(stringResource(R.string.action_done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private val LengthLimitSaver = listSaver<LengthLimit, Long>(
    save = { listOf(it.minDurationMs, it.maxDurationMs) },
    restore = { (min, max) -> LengthLimit(min, max) },
)

/** One limit's choices, as chips; 0 reads "Any". Read by TalkBack as one choice among them. */
@Composable
private fun LengthChoices(title: String, options: List<Long>, selected: Long, onSelect: (Long) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { ms ->
            FilterChip(
                selected = ms == selected,
                onClick = { onSelect(ms) },
                label = { Text(if (ms <= 0) stringResource(R.string.include_length_any_choice) else lengthLabel(ms).resolve()) },
                modifier = Modifier.semantics { role = Role.RadioButton },
            )
        }
    }
}

private fun LazyListScope.section(key: String, title: String, caption: String) {
    item(key = "title:$key") {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            SectionHeading(title)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun LazyListScope.rules(rules: List<FolderRule>, onRemove: (String) -> Unit) {
    items(rules, key = { "rule:${it.folder}" }) { rule ->
        val name = FolderTree.nameOf(rule.folder)
        CenteredListItem(
            leadingContent = { Icon(painterResource(R.drawable.ic_folder), contentDescription = null) },
            supportingContent = { OneLine(rule.folder) },
            trailingContent = {
                IconButton(onClick = { onRemove(rule.folder) }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.include_remove_folder, name))
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        ) { OneLine(name) }
    }
}

@Composable
private fun EmptyRow(text: String) {
    CenteredListItem(
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            headlineColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) { Text(text) }
}

@Composable
private fun AddFolderRow(onClick: () -> Unit) {
    CenteredListItem(
        onClick = onClick,
        leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) { Text(stringResource(R.string.action_add_folder)) }
}

/**
 * Browse the folders that hold audio and choose one. Starts at the top
 * level; tap a folder to go into it, then choose it with the button. A
 * folder shows how many songs it holds, subfolders included.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderPickerSheet(title: String, tree: FolderTree?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var current by rememberSaveable { mutableStateOf<String?>(null) }
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    AppBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                val at = current
                if (at != null) {
                    IconButton(onClick = { current = FolderTree.parentOf(at) }) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.include_up_one_folder))
                    }
                }
                Column(Modifier.padding(start = if (at == null) 12.dp else 0.dp, top = 8.dp, bottom = 8.dp)) {
                    SheetTitle(title)
                    if (at != null) {
                        OneLine(at)
                    }
                }
            }
            HorizontalDivider()

            val children = tree?.childrenOf(current).orEmpty()
            when {
                tree == null -> Unit // first read still running
                children.isEmpty() && current == null -> EmptyRow(stringResource(R.string.include_no_folders))
                else -> LazyColumn(Modifier.weight(1f, fill = false)) {
                    if (children.isEmpty()) item { EmptyRow(stringResource(R.string.include_no_subfolders)) }
                    items(children, key = { it.path }) { node ->
                        CenteredListItem(
                            onClick = { current = node.path },
                            leadingContent = { Icon(painterResource(R.drawable.ic_folder), contentDescription = null) },
                            supportingContent = { Text(LocalResources.current.songCount(node.songCount)) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) { OneLine(node.name) }
                    }
                }
            }

            current?.let { at ->
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Button(onClick = { onPick(at) }) { OneLine(stringResource(R.string.include_choose, FolderTree.nameOf(at))) }
                }
            }
        }
    }
}

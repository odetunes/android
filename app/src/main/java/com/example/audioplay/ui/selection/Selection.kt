package com.example.audioplay.ui.selection

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.data.Song
import com.example.audioplay.playback.QueueItem
import com.example.audioplay.ui.common.OneLine
import com.example.audioplay.ui.common.TopBarLook
import com.example.audioplay.ui.common.formatCount
import com.example.audioplay.ui.common.painterResourceWithStroke

/*
 * Ticking several rows of a list to act on them together, as Gmail and
 * Google Files do: a long press on a row, or Select in its ⋮ menu, starts it
 * with that row ticked; taps then tick and untick rows; the top bar shows the
 * count, ✕ and Select all; the actions take the mini player's place (see
 * SelectionBar). Back, ✕, unticking the last row, an action, or leaving the
 * page ends it.
 *
 * One selection for the app (see AppShell), in one list at a time: its
 * owner. Each list says what it shows through [rememberSelectable]; the
 * actions work from that (SelectionActions).
 */

/** Something a row of a list stands for, that a selection can tick. */
sealed interface Pick {
    /** Unique in its list; what the selection keeps (and saves). */
    val key: String

    data class OneSong(val song: Song) : Pick {
        override val key = "song:${song.key}"
    }

    /** One entry of a playlist (a song can be in it twice). */
    data class Entry(val playlistId: Long, val playlistName: String, val entryId: Long, val song: Song) : Pick {
        override val key = "entry:$entryId"
    }

    data class Album(val albumId: Long, val title: String?) : Pick {
        override val key = "album:$albumId"
    }

    /** null: the songs with no artist tag. */
    data class Artist(val name: String?) : Pick {
        override val key = if (name == null) "artist" else "artist:$name"
    }

    /** null: the songs with no genre tag. */
    data class Genre(val name: String?) : Pick {
        override val key = if (name == null) "genre" else "genre:$name"
    }

    data class Folder(val path: String, val name: String) : Pick {
        override val key = "folder:$path"
    }

    data class Playlist(val id: Long, val name: String) : Pick {
        override val key = "playlist:$id"
    }

    /** A song in the queue (it can be there twice; [QueueItem.key] tells the copies apart). */
    data class Queued(val item: QueueItem) : Pick {
        override val key = "queue:${item.key}"
    }
}

/**
 * What [owner]'s list shows, in its order. [hiddenSongs]: the excluded songs
 * (Settings → Include & exclude), which offer Include again, not Exclude.
 */
class SelectionList(val owner: String, val picks: List<Pick>, val hiddenSongs: Boolean)

/** The app's selection: which list ([owner], null: none) and which of its rows ([keys]). */
@Stable
class Selection(owner: String? = null, keys: Set<String> = emptySet()) {
    var owner by mutableStateOf(owner)
        private set
    var keys by mutableStateOf(keys)
        private set

    /** What the owner's list shows; null until it has said (just after a rotation). */
    var list by mutableStateOf<SelectionList?>(null)
        private set

    val active: Boolean get() = owner != null

    /**
     * Whether the selection's bars show (top and bottom): once the list has
     * said what it shows, a frame after the long press. Before, the bottom
     * bar has no actions; one rule for both bars keeps them in step.
     */
    val barsShown: Boolean get() = active && list != null

    /** The ticked rows, in the list's order. */
    val picks: List<Pick> get() = list?.picks?.filter { it.key in keys }.orEmpty()

    val allTicked: Boolean get() = list?.picks?.all { it.key in keys } == true

    fun start(owner: String, key: String) {
        list = list?.takeIf { it.owner == owner }
        this.owner = owner
        keys = setOf(key)
    }

    /** Ticks or unticks; unticking the last row ends the selection. */
    fun toggle(key: String) {
        val next = if (key in keys) keys - key else keys + key
        if (next.isEmpty()) clear() else keys = next
    }

    fun selectAll() {
        list?.let { keys = it.picks.mapTo(LinkedHashSet()) { pick -> pick.key } }
    }

    fun clear() {
        owner = null
        keys = emptySet()
        list = null
    }

    /**
     * The owner's list as it is now. Rows that left it (deleted, excluded,
     * removed elsewhere) are unticked; with none left, the selection ends.
     */
    fun shows(list: SelectionList) {
        if (list.owner != owner) return
        this.list = list
        val present = list.picks.mapTo(HashSet()) { it.key }
        val kept = keys.filterTo(LinkedHashSet()) { it in present }
        if (kept.size == keys.size) return
        if (kept.isEmpty()) clear() else keys = kept
    }

    companion object {
        /** Kept through a rotation and the app being killed in the background: the owner, then the keys. */
        val Saver = listSaver<Selection, String>(
            save = { s -> s.owner?.let { listOf(it) + s.keys }.orEmpty() },
            restore = { Selection(it.firstOrNull(), it.drop(1).toSet()) },
        )
    }
}

/** The app's selection (see AppShell). Read outside it, it fails: a stand-in would tick nothing that shows. */
val LocalSelection = staticCompositionLocalOf<Selection> { error("LocalSelection read outside AppShell") }

/** One row's part in a selection: [ticked] is null while its list isn't selecting. */
@Immutable
class RowSelect(val ticked: Boolean?, val toggle: () -> Unit, val start: () -> Unit)

/** The selection as one list's rows take part in it. */
@Stable
class Selectable(private val selection: Selection, private val owner: String) {
    val selecting: Boolean get() = selection.owner == owner

    fun row(pick: Pick) = RowSelect(
        ticked = if (selecting) pick.key in selection.keys else null,
        toggle = { selection.toggle(pick.key) },
        start = { selection.start(owner, pick.key) },
    )

    fun start(pick: Pick) = selection.start(owner, pick.key)
}

/**
 * Takes a list into the selection: [owner] names it (unique among the lists
 * that can be on screen together: the tabs side by side), [picks] is what it
 * shows, in order (null: not read yet).
 */
@Composable
fun rememberSelectable(owner: String, picks: List<Pick>?, hiddenSongs: Boolean = false): Selectable {
    val selection = LocalSelection.current
    val selectable = remember(selection, owner) { Selectable(selection, owner) }
    val selecting = selection.owner == owner
    LaunchedEffect(selection, selecting, picks, hiddenSongs) {
        if (selecting && picks != null) selection.shows(SelectionList(owner, picks, hiddenSongs))
    }
    return selectable
}

/**
 * Whether an item is ticked, while selecting: an empty circle, or a filled
 * one with a tick. It takes the place of the item's ⋮ (as big as its button),
 * which is hidden while selecting; the whole item toggles it.
 */
@Composable
fun SelectionTick(ticked: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(48.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .then(
                    if (ticked) {
                        Modifier.background(colors.primary, CircleShape)
                    } else {
                        // Third-level emphasis, a step below the row's secondary text:
                        // halfway between the theme's two outlines, the same distance
                        // from the background in light and dark.
                        Modifier.border(2.dp, lerp(colors.outline, colors.outlineVariant, 0.5f), CircleShape)
                    },
                ),
        ) {
            if (ticked) {
                // The ring's 2dp line: at 16dp a 24-unit icon needs 3 units.
                Icon(painterResourceWithStroke(R.drawable.ic_check, TICK_STROKE), contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/**
 * How the selection's bars come and go: the mini player's own motion (its
 * sheet's default, tween(): 300 ms). The top bar, the bottom bar and the mini
 * player share it, so the whole selection moves as one.
 */
fun <T> selectionBarsMotion(): FiniteAnimationSpec<T> = tween()

/**
 * The page's top bar ([topBar]), or while a list on it is selecting, the
 * selection's ([SelectionTopBar]). They trade places as the bottom bars do,
 * mirrored: the incoming bar slides down from the top edge as the other slides
 * up out of it, at the same moment and speed as the selection's bottom bar.
 */
@Composable
fun SelectionOrTopBar(selection: Selection, look: TopBarLook = TopBarLook.Solid, topBar: @Composable () -> Unit) {
    AnimatedContent(
        targetState = selection.barsShown,
        transitionSpec = {
            slideInVertically(selectionBarsMotion()) { -it } togetherWith
                slideOutVertically(selectionBarsMotion()) { -it }
        },
        modifier = Modifier.clipToBounds(),
        label = "selectionTopBar",
    ) { selecting ->
        if (selecting) SelectionTopBar(selection, look) else topBar()
    }
}

/** The top bar while selecting: ✕ (ends it), the count, and Select all until all are ticked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(selection: Selection, look: TopBarLook) {
    // While it slides out after the selection ends, it keeps showing what it
    // last showed (count, Select all), so it leaves as one piece.
    var count by remember { mutableIntStateOf(selection.keys.size) }
    var selectAll by remember { mutableStateOf(false) }
    if (selection.active) {
        count = selection.keys.size
        selectAll = selection.barsShown && !selection.allTicked
    }
    TopAppBar(
        modifier = look.modifier,
        colors = if (look.seeThrough) {
            TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent)
        } else {
            TopAppBarDefaults.topAppBarColors()
        },
        navigationIcon = {
            IconButton(onClick = selection::clear) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.selection_cancel))
            }
        },
        title = {
            // Read out as it changes, so TalkBack users hear each tick.
            OneLine(
                pluralStringResource(R.plurals.selection_selected, count, formatCount(count)),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        },
        actions = {
            if (selectAll) {
                // Tonal, so it stands out on the bar as the one action there;
                // its container softened, so it doesn't outweigh the count.
                FilledTonalButton(
                    onClick = selection::selectAll,
                    modifier = Modifier.padding(end = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                    ),
                ) {
                    Text(stringResource(R.string.selection_select_all))
                }
            }
        },
    )
}

private const val TICK_STROKE = 3f

package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.data.ViewMode
import com.example.audioplay.playback.SleepState
import kotlinx.coroutines.delay

/**
 * The tabs' top bar: ☰ (opens the sidebar), the app name, Search, and the
 * ⋯ menu with Sort, List/Grid view (when the tab offers it), Refresh and Sleep. [extraActions] go before Search (e.g.
 * the Library tab's Play all / Shuffle once scrolled away).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainTopBar(
    /** The current tab's name, shown after the logo. */
    title: String,
    onOpenDrawer: () -> Unit,
    onSearch: () -> Unit,
    onSort: (() -> Unit)?,
    /** The tab's view, null when it has no choice; the item switches to the other one. */
    view: ViewMode?,
    onView: (ViewMode) -> Unit,
    onRefresh: () -> Unit,
    onSleep: () -> Unit,
    sleep: SleepState,
    extraActions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        // ☰ in the same colour as Search and ⋯ (Material gives it the brighter title colour).
        colors = TopAppBarDefaults.topAppBarColors(
            navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        navigationIcon = {
            IconButton(onClick = onOpenDrawer) {
                Icon(painterResource(R.drawable.ic_menu), contentDescription = "Open menu")
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_logo),
                    contentDescription = stringResource(R.string.app_name),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.width(12.dp))
                OneLine(title)
            }
        },
        actions = {
            extraActions()
            IconButton(onClick = onSearch) {
                Icon(painterResource(R.drawable.ic_search), contentDescription = "Search")
            }
            var menuOpen by rememberSaveable { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "More options")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (onSort != null) {
                        DropdownMenuItem(
                            text = { Text("Sort") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_sort), contentDescription = null) },
                            onClick = { menuOpen = false; onSort() },
                        )
                    }
                    if (view != null) {
                        val other = if (view == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
                        DropdownMenuItem(
                            text = { Text(if (other == ViewMode.GRID) "Grid view" else "List view") },
                            leadingIcon = {
                                Icon(
                                    painterResource(if (other == ViewMode.GRID) R.drawable.ic_grid_view else R.drawable.ic_list),
                                    contentDescription = null,
                                )
                            },
                            onClick = { menuOpen = false; onView(other) },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Refresh") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_refresh), contentDescription = null) },
                        onClick = { menuOpen = false; onRefresh() },
                    )
                    DropdownMenuItem(
                        text = { Text("Sleep") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_bedtime), contentDescription = null) },
                        trailingIcon = {
                            sleepLabel(sleep, ticking = menuOpen)?.let {
                                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        },
                        onClick = { menuOpen = false; onSleep() },
                    )
                }
            }
        },
    )
}

/**
 * "23 min left" / "End of song" / null when off. The clock is read in a
 * ticking effect, not during rendering, and only while the menu is open.
 */
@Composable
fun sleepLabel(sleep: SleepState, ticking: Boolean): String? {
    val now by produceState(System.currentTimeMillis(), sleep, ticking) {
        while (ticking) {
            value = System.currentTimeMillis()
            delay(15_000)
        }
    }
    return when (sleep) {
        SleepState.Off -> null
        SleepState.EndOfSong -> "End of song"
        is SleepState.At -> {
            val minutes = ((sleep.endsAtMs - now + 59_999) / 60_000).coerceAtLeast(1)
            "$minutes min left"
        }
    }
}

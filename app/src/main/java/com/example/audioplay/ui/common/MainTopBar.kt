package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.data.ViewMode
import com.example.audioplay.playback.SleepState
import com.example.audioplay.ui.navigation.HeaderButton
import com.example.audioplay.ui.navigation.label
import kotlinx.coroutines.delay

/**
 * The pages' top bar: ☰ (opens the sidebar), the logo and page name, the
 * header button (Search unless changed, see NavLayout), and the ⋯ menu with
 * Sort, List/Grid view (when the page offers it), Refresh and Sleep.
 * [extraActions] go before the header button (e.g. the Library page's Play
 * all / Shuffle once scrolled away). With [onBack] (a page opened on its own,
 * not in the bottom bar), Back instead of ☰ and no logo, as on other screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainTopBar(
    /** The current tab's name, shown after the logo. */
    title: String,
    /** A small line under [title] (e.g. the Library's song count); null: none. */
    subtitle: String?,
    onOpenDrawer: () -> Unit,
    /** null: none (the page is the header button's own). */
    header: HeaderButton?,
    onHeader: (HeaderButton) -> Unit,
    onSort: (() -> Unit)?,
    /** The tab's view, null when it has no choice; the item switches to the other one. */
    view: ViewMode?,
    onView: (ViewMode) -> Unit,
    onRefresh: () -> Unit,
    onSleep: () -> Unit,
    sleep: SleepState,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    /** The bar's fill: transparent when it's see-through, over a blur ([modifier]). */
    containerColor: Color = MaterialTheme.colorScheme.surface,
    extraActions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        modifier = modifier,
        // ☰ in the same colour as Search and ⋯ (Material gives it the brighter title colour).
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = containerColor,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(painterResourceWithStroke(R.drawable.ic_arrow_back, TOP_BAR_STROKE), contentDescription = stringResource(R.string.action_back))
                }
            } else {
                IconButton(onClick = onOpenDrawer) {
                    Icon(painterResourceWithStroke(R.drawable.ic_menu, TOP_BAR_STROKE), contentDescription = stringResource(R.string.top_bar_open_menu))
                }
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack == null) {
                    Icon(
                        painterResource(R.drawable.ic_logo),
                        contentDescription = stringResource(R.string.app_name),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column {
                    OneLine(title)
                    subtitle?.let {
                        OneLine(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        actions = {
            extraActions()
            if (header != null) {
                IconButton(onClick = { onHeader(header) }) {
                    Icon(painterResourceWithStroke(header.icon, TOP_BAR_STROKE), contentDescription = header.label)
                }
            }
            var menuOpen by rememberSaveable { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(painterResourceWithStroke(R.drawable.ic_more_vert, TOP_BAR_STROKE), contentDescription = stringResource(R.string.action_more_options))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (onSort != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.sort_title)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_sort), contentDescription = null) },
                            onClick = { menuOpen = false; onSort() },
                        )
                    }
                    if (view != null) {
                        val other = if (view == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
                        DropdownMenuItem(
                            text = { Text(stringResource(if (other == ViewMode.GRID) R.string.top_bar_grid_view else R.string.top_bar_list_view)) },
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
                        text = { Text(stringResource(R.string.top_bar_refresh)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_refresh), contentDescription = null) },
                        onClick = { menuOpen = false; onRefresh() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.top_bar_sleep)) },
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
        SleepState.EndOfSong -> stringResource(R.string.top_bar_sleep_end_of_song)
        is SleepState.At -> {
            val minutes = ((sleep.endsAtMs - now + 59_999) / 60_000).coerceAtLeast(1).toInt()
            pluralStringResource(R.plurals.top_bar_sleep_minutes_left, minutes, formatCount(minutes))
        }
    }
}

/**
 * The line thickness of the top bar's own buttons (☰ or ←, the header button
 * and ⋯): bolder than the 1.5 elsewhere, as the bar's only plain icons.
 */
private const val TOP_BAR_STROKE = 2f

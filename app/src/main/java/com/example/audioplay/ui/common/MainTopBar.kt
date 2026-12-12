package com.example.audioplay.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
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
    /** The tab's place in the bottom bar: says which way a new title slides in. */
    titleOrder: Int,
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
    onBack: (() -> Unit)? = null,
    /** As [BarScaffold] hands it: see-through over a blur, or solid. */
    look: TopBarLook = TopBarLook.Solid,
    extraActions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        modifier = look.modifier,
        // ☰ in the same colour as Search and ⋯ (Material gives it the brighter title colour).
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = if (look.seeThrough) Color.Transparent else MaterialTheme.colorScheme.surface,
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
                // Another tab: Material's shared axis. Both titles glide
                // sideways the way the pages slide below, through the whole
                // change; the old one fades out early, then the new one in. A new count on the same tab just shows
                // (keyed by the title). Runs only on a change; none with
                // animations off in Android.
                val nudgePx = with(LocalDensity.current) { TITLE_NUDGE.roundToPx() }
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                AnimatedContent(
                    targetState = ShownTitle(title, subtitle, titleOrder),
                    contentKey = { it.title },
                    transitionSpec = {
                        // A later tab comes in from the end side (the right, or the left right to left).
                        val fromRight = (targetState.order > initialState.order) != rtl
                        val side = if (fromRight) nudgePx else -nudgePx
                        val slide = tween<IntOffset>(TITLE_CHANGE_MS, easing = FastOutSlowInEasing)
                        (fadeIn(tween(TITLE_CHANGE_MS - TITLE_FADE_OUT_MS, delayMillis = TITLE_FADE_OUT_MS, easing = LinearOutSlowInEasing)) +
                            slideInHorizontally(slide) { side }) togetherWith
                            (fadeOut(tween(TITLE_FADE_OUT_MS, easing = FastOutLinearInEasing)) + slideOutHorizontally(slide) { -side }) using null
                    },
                    contentAlignment = Alignment.CenterStart,
                    label = "title",
                ) { (shownTitle, shownSubtitle) ->
                    Column {
                        OneLine(shownTitle)
                        shownSubtitle?.let {
                            OneLine(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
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

/** The top bar's title and count, with the tab's place (for the slide's direction). */
private data class ShownTitle(val title: String, val subtitle: String?, val order: Int)

/**
 * A change of tab's title: it all takes [TITLE_CHANGE_MS], moving this far
 * sideways; the old title is gone after its first 35% ([TITLE_FADE_OUT_MS]).
 */
private const val TITLE_CHANGE_MS = 300
private const val TITLE_FADE_OUT_MS = 105
private val TITLE_NUDGE = 16.dp

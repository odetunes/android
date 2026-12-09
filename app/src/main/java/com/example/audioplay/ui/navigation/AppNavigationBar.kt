package com.example.audioplay.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.audioplay.ui.common.OneLine

/**
 * The bottom bar: the pages in [tabs], [selected] the one open (null when
 * none is, e.g. an album opened from one).
 *
 * While every page's name fits under its icon, it's Material's navigation
 * bar as usual. Once one doesn't (large text), the open page shows its name
 * beside its icon in a wider pill, and the others only their icon (TalkBack
 * still reads every name); a name too long even for the pill is cut with "…".
 */
@Composable
fun AppNavigationBar(tabs: List<Tab>, selected: Tab?, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        if (namesFitUnderIcons(tabs, maxWidth)) {
            NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == selected,
                        onClick = { onSelect(tab) },
                        icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        } else {
            NamedPillBar(tabs, selected, onSelect, maxWidth)
        }
    }
}

/**
 * Whether every name fits under its icon on one line: each item gets an
 * equal share of the bar, less the gaps Material's bar leaves between them.
 */
@Composable
private fun namesFitUnderIcons(tabs: List<Tab>, barWidth: Dp): Boolean {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val style = MaterialTheme.typography.labelMedium // Material's navigation bar label
    val insets = NavigationBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal)
    val sides = with(density) { (insets.getLeft(this, direction) + insets.getRight(this, direction)).toDp() }
    return remember(tabs, barWidth, sides, style, density) {
        val itemWidth = (barWidth - sides - ITEM_GAP * (tabs.size - 1)) / tabs.size
        val widest = with(density) {
            tabs.maxOf { measurer.measure(it.label, style, maxLines = 1, softWrap = false).size.width }.toDp()
        }
        widest <= itemWidth
    }
}

/**
 * The bar for large text: the open page as Material's horizontal item (icon
 * and name in one pill), taking the width it needs, up to what leaves each
 * other page room for its icon (never less than an equal share, so on a bar
 * too narrow even for that it's still there); the others share the rest
 * equally. Items
 * keep the normal bar's gaps, edges included, so the pill never meets the
 * screen edge.
 */
@Composable
private fun NamedPillBar(tabs: List<Tab>, selected: Tab?, onSelect: (Tab) -> Unit, barWidth: Dp) {
    val room = barWidth - ITEM_GAP * (tabs.size + 1)
    val pillMax = (room - ICON_ONLY_MIN_WIDTH * (tabs.size - 1)).coerceAtLeast(room / tabs.size)
    Surface(color = NavigationBarDefaults.containerColor, tonalElevation = NavigationBarDefaults.Elevation) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(ITEM_GAP),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .fillMaxWidth()
                .padding(horizontal = ITEM_GAP)
                .defaultMinSize(minHeight = SHORT_BAR_HEIGHT)
                .selectableGroup(),
        ) {
            tabs.forEach { tab ->
                val open = tab == selected
                ShortNavigationBarItem(
                    selected = open,
                    onClick = { onSelect(tab) },
                    // Without its name shown, the icon names the page (TalkBack).
                    icon = { Icon(painterResource(tab.icon), contentDescription = if (open) null else tab.label) },
                    label = if (open) ({ OneLine(tab.label) }) else null,
                    iconPosition = NavigationItemIconPosition.Start,
                    modifier = if (open) Modifier.widthIn(max = pillMax) else Modifier.weight(1f),
                )
            }
        }
    }
}

/** The space Material's navigation bar leaves between its items. */
private val ITEM_GAP = 8.dp

/** A page shown as just its icon: a full touch target. */
private val ICON_ONLY_MIN_WIDTH = 48.dp

/** Material's short navigation bar height (the bar with horizontal items). */
private val SHORT_BAR_HEIGHT = 64.dp

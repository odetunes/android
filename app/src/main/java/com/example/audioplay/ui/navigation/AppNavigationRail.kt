package com.example.audioplay.ui.navigation

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.example.audioplay.ui.common.windowSizeClass

/**
 * Whether the pages go in a navigation rail down the side rather than the
 * bottom bar: when the window is at least Material's medium width (600dp),
 * e.g. a phone in landscape, a tablet, an unfolded foldable. There the
 * bottom bar would take height the page needs, and the rail takes width
 * there's plenty of.
 */
@Composable
fun usesNavigationRail(): Boolean =
    windowSizeClass().isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)

/**
 * The pages in [tabs] down the start edge, [selected] the one open (null when
 * none is): the bottom bar's job when the window is wide (see
 * [usesNavigationRail]). Material's rail, in the bottom bar's colour, its
 * items centred on the edge.
 *
 * Each page's name sits under its icon while every name fits the rail's
 * width. Once one doesn't (large text), the rail shows only the icons, as
 * the bottom bar does for the pages not open: the open one is highlighted
 * and named by the page's own title, and TalkBack still reads every name.
 */
@Composable
fun AppNavigationRail(tabs: List<Tab>, selected: Tab?, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val named = widestTabName(tabs) <= RAIL_ITEM_WIDTH
    NavigationRail(modifier, containerColor = NavigationBarDefaults.containerColor) {
        Spacer(Modifier.weight(1f))
        tabs.forEach { tab ->
            NavigationRailItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                // Without its name shown, the icon names the page (TalkBack).
                icon = { Icon(painterResource(tab.icon), contentDescription = if (named) null else tab.label) },
                label = if (named) ({ Text(tab.label) }) else null,
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

/** Material's rail item width: a wider name would widen the rail past it. */
private val RAIL_ITEM_WIDTH = 80.dp

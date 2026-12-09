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
 */
@Composable
fun AppNavigationRail(tabs: List<Tab>, selected: Tab?, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    NavigationRail(modifier, containerColor = NavigationBarDefaults.containerColor) {
        Spacer(Modifier.weight(1f))
        tabs.forEach { tab ->
            NavigationRailItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(tab.label) },
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

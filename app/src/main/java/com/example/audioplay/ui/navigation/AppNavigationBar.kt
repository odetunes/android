package com.example.audioplay.ui.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.offset
import com.example.audioplay.ui.common.OneLine
import kotlin.math.roundToInt

/**
 * The bottom bar: the pages in [tabs], [selected] the one open (null when
 * none is, e.g. an album opened from one).
 *
 * While every page's name fits under its icon, it's Material's navigation
 * bar as usual. Once one doesn't (large text), or always when [compact]
 * (the user's choice: it's shorter), the open page shows its name beside
 * its icon in a wider pill, and the others only their icon (TalkBack still
 * reads every name); a name too long even for the pill is cut with "…".
 */
@Composable
fun AppNavigationBar(
    tabs: List<Tab>,
    selected: Tab?,
    onSelect: (Tab) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
    /** The bar's fill: transparent when it's see-through, over a blur ([modifier]). */
    containerColor: Color = NavigationBarDefaults.containerColor,
) {
    BoxWithConstraints(modifier) {
        if (!compact && namesFitUnderIcons(tabs, maxWidth)) {
            NavigationBar(containerColor = containerColor) {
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
            CompactBar(tabs, selected, onSelect, containerColor)
        }
    }
}

/**
 * Whether every name fits under its icon on one line: each item gets an
 * equal share of the bar, less the gaps Material's bar leaves between them.
 */
@Composable
private fun namesFitUnderIcons(tabs: List<Tab>, barWidth: Dp): Boolean {
    val itemWidth = (barContentWidth(barWidth) - ITEM_GAP * (tabs.size - 1)) / tabs.size
    return widestTabName(tabs) <= itemWidth
}

/** The bar's width less the side insets (e.g. a landscape cutout) it keeps clear. */
@Composable
private fun barContentWidth(barWidth: Dp): Dp {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val insets = NavigationBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal)
    return barWidth - with(density) { (insets.getLeft(this, direction) + insets.getRight(this, direction)).toDp() }
}

/**
 * The widest of the pages' names on one line, at the current text size, in
 * the label style Material's navigation bar and rail both use. Each decides
 * from it whether the names fit under their icons.
 */
@Composable
internal fun widestTabName(tabs: List<Tab>): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = MaterialTheme.typography.labelMedium
    val names = tabs.map { it.label }
    return remember(names, style, density) {
        with(density) {
            names.maxOf { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width }.toDp()
        }
    }
}

/**
 * The compact bar: the open page's name opens beside its icon, in a pill,
 * and the others show only their icon (TalkBack still reads every name).
 * Changing page, the new name slides open as the old one slides shut, on
 * the same curve, and the other icons move with them (see
 * [LeftoverShareRow]). Items keep the normal bar's gaps, edges included, so
 * the pill never meets the screen edge.
 */
@Composable
private fun CompactBar(tabs: List<Tab>, selected: Tab?, onSelect: (Tab) -> Unit, containerColor: Color) {
    Surface(color = containerColor, tonalElevation = NavigationBarDefaults.Elevation) {
        LeftoverShareRow(
            gap = ITEM_GAP,
            modifier = Modifier
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .fillMaxWidth()
                .defaultMinSize(minHeight = SHORT_BAR_HEIGHT)
                .selectableGroup(),
        ) {
            tabs.forEach { tab ->
                key(tab) {
                    CompactBarItem(tab, open = tab == selected, onClick = { onSelect(tab) })
                }
            }
        }
    }
}

/**
 * One page of [CompactBar]: its icon, and while [open] its name beside it,
 * in Material's pill (the short navigation bar's horizontal item: its
 * colours, sizes, spacing and motion). Closed, the icon fills a minimum
 * touch target. The name opens and closes by width, so the item's width
 * follows it frame by frame; it's cut with "…" when the bar can't give it
 * all it needs. The icon names the page for TalkBack, so it's read the
 * same whether the name is showing or not.
 */
@Composable
private fun CompactBarItem(tab: Tab, open: Boolean, onClick: () -> Unit) {
    val colors = ShortNavigationBarItemDefaults.colors()
    // Material's spatial motion is a spring, which passes 0 and 1 slightly
    // before settling; past either end there's nothing more to show or hide.
    val reveal by animateFloatAsState(if (open) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec())
    val shown = { reveal.coerceIn(0f, 1f) }
    val interactions = remember { MutableInteractionSource() }
    val closedPadding = (LocalMinimumInteractiveComponentSize.current - ICON_SIZE) / 2
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.selectable(
            selected = open,
            onClick = onClick,
            role = Role.Tab,
            interactionSource = interactions,
            indication = null,
        ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(CircleShape)
                .drawBehind { drawRect(colors.selectedIndicatorColor, alpha = shown()) }
                .indication(interactions, ripple())
                .horizontalPadding { lerp(closedPadding, PILL_HORIZONTAL_PADDING, shown()) }
                .padding(vertical = PILL_VERTICAL_PADDING),
        ) {
            Icon(
                painterResource(tab.icon),
                contentDescription = tab.label,
                tint = colors.iconColor(selected = open, enabled = true),
            )
            OneLine(
                tab.label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.selectedTextColor,
                modifier = Modifier
                    .clipToBounds()
                    .widthFraction(shown)
                    .graphicsLayer { alpha = shown() }
                    .clearAndSetSemantics {}
                    .padding(start = ICON_TO_NAME),
            )
        }
    }
}

/**
 * Takes [fraction] of the width its content needs (the content keeps that
 * full width, from the start edge: clip what's past the end), so it matches
 * the width it reports to its row (its intrinsic width). Given less room
 * than that, its content gets as much as makes [fraction] of it fit. Read
 * at layout, so an animated fraction moves it without recomposing.
 */
private fun Modifier.widthFraction(fraction: () -> Float): Modifier = layout { measurable, constraints ->
    val f = fraction()
    val contentMax = if (constraints.hasBoundedWidth && f > 0f) (constraints.maxWidth / f).toInt() else Constraints.Infinity
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = contentMax))
    layout((placeable.width * f).roundToInt().coerceAtMost(constraints.maxWidth), placeable.height) { placeable.placeRelative(0, 0) }
}

/** Padding either side, read at layout, so an animated one moves without recomposing. */
private fun Modifier.horizontalPadding(padding: () -> Dp): Modifier = layout { measurable, constraints ->
    val side = padding().roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = -side * 2))
    layout(placeable.width + side * 2, placeable.height) { placeable.placeRelative(side, 0) }
}

/**
 * A row of items [gap] apart and from its edges, each as wide as it needs
 * plus an equal share of the room left over. As one item's need changes
 * (a name opening or closing), every position follows it on the same curve,
 * so nothing jumps or turns back. When they need more than the row has, the
 * widest gives up the difference (in the compact bar the open page, whose
 * name is cut to fit).
 */
@Composable
private fun LeftoverShareRow(gap: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val count = measurables.size
        if (count == 0) return@Layout layout(constraints.maxWidth, constraints.minHeight) {}
        val gapPx = gap.roundToPx()
        val needs = measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }.toIntArray()
        val over = gapPx * (count + 1) + needs.sum() - constraints.maxWidth
        if (over > 0) needs.indices.maxBy { needs[it] }.let { needs[it] = (needs[it] - over).coerceAtLeast(0) }
        val leftover = (constraints.maxWidth - gapPx * (count + 1) - needs.sum()).coerceAtLeast(0)
        // Each edge worked out exactly and rounded once, so as the shares
        // change every edge moves steadily, not by pixels handed between items.
        val share = leftover.toFloat() / count
        val lefts = IntArray(count)
        var edge = gapPx.toFloat()
        val placeables = measurables.mapIndexed { i, measurable ->
            lefts[i] = edge.roundToInt()
            edge += needs[i] + share
            val width = edge.roundToInt() - lefts[i]
            edge += gapPx
            measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        }
        val height = maxOf(constraints.minHeight, placeables.maxOf { it.height })
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { i, it -> it.placeRelative(lefts[i], (height - it.height) / 2) }
        }
    }
}

/** The space Material's navigation bar leaves between its items. */
private val ITEM_GAP = 8.dp

/** Material's navigation icon size. */
private val ICON_SIZE = 24.dp

/** Material's pill around a horizontal item: 40dp tall, 16dp either side. */
private val PILL_HORIZONTAL_PADDING = 16.dp
private val PILL_VERTICAL_PADDING = 8.dp

/** Material's space between a horizontal item's icon and its name. */
private val ICON_TO_NAME = 4.dp

/** Material's short navigation bar height (the bar with horizontal items). */
private val SHORT_BAR_HEIGHT = 64.dp

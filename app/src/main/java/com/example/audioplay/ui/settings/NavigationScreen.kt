package com.example.audioplay.ui.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.ui.common.BarScaffold
import com.example.audioplay.ui.common.ChoiceDialog
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.ScrollingContent
import com.example.audioplay.ui.common.SectionHeading
import com.example.audioplay.ui.common.SectionHeadingDefaults
import com.example.audioplay.ui.navigation.NavLayout
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.ui.navigation.label
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Settings → Navigation. The bottom bar is edited as itself, a row: hold an
 * item and drag it sideways to move it, × to remove it, and tap a page under
 * "More" to add it. Then the header button, edited on a copy of the header.
 * Every change applies at once (the real bottom bar follows along).
 */
@Composable
fun NavigationScreen(layout: NavLayout, onChange: (NavLayout) -> Unit, onBack: () -> Unit) {
    var headerOpen by rememberSaveable { mutableStateOf(false) }
    BarScaffold(
        topBar = { look ->
            DetailTopBar(stringResource(R.string.settings_navigation_title), null, onBack, look = look) {
                TextButton(onClick = { onChange(NavLayout.DEFAULT) }, enabled = layout != NavLayout.DEFAULT) { Text(stringResource(R.string.navigation_reset)) }
            }
        },
    ) {
        ScrollingContent(Modifier.padding(bottom = 24.dp)) {
            SectionHeading(stringResource(R.string.navigation_bottom_bar), Modifier.padding(SectionHeadingDefaults.PagePadding))
            Hint(
                if (layout.canRemove) stringResource(R.string.navigation_bar_hint)
                else stringResource(R.string.navigation_bar_hint_minimum, NavLayout.MIN),
            )
            BarEditor(layout, onChange)

            SectionHeading(stringResource(R.string.navigation_more), Modifier.padding(SectionHeadingDefaults.PagePadding))
            Hint(
                if (layout.canAdd) stringResource(R.string.navigation_more_hint)
                else stringResource(R.string.navigation_more_hint_full),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                Tab.entries.filter { it !in layout.bar }.forEach { tab ->
                    AssistChip(
                        onClick = { onChange(layout.add(tab)) },
                        enabled = layout.canAdd,
                        label = { Text(tab.label) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(18.dp)) },
                    )
                }
            }

            SectionHeading(stringResource(R.string.navigation_header_button), Modifier.padding(SectionHeadingDefaults.PagePadding))
            Hint(stringResource(R.string.navigation_header_hint))
            HeaderPreview(layout, onClick = { headerOpen = true })

            SectionHeading(stringResource(R.string.navigation_style), Modifier.padding(SectionHeadingDefaults.PagePadding))
            SwitchRow(
                title = stringResource(R.string.navigation_compact_bar_title),
                summary = stringResource(R.string.navigation_compact_bar_summary),
                icon = null,
                checked = layout.compactBar,
                onCheckedChange = { onChange(layout.withCompactBar(it)) },
            )
        }
    }

    if (headerOpen) {
        ChoiceDialog(
            title = stringResource(R.string.navigation_header_button),
            options = layout.headerChoices,
            selected = layout.header,
            label = { it.label },
            onSelect = { onChange(layout.withHeader(it)) },
            onDismiss = { headerOpen = false },
        )
    }
}

/** A copy of the bottom bar, its items in a row: long-press to drag sideways, × to remove. */
@Composable
private fun BarEditor(layout: NavLayout, onChange: (NavLayout) -> Unit) {
    // The list as it is now, not as it was when an item was last drawn.
    val latest by rememberUpdatedState(layout)
    val listState = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(listState) { from, to -> onChange(latest.move(from.index, to.index)) }
    Surface(
        color = NavigationBarDefaults.containerColor,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth(),
    ) {
        LazyRow(state = listState, userScrollEnabled = false, modifier = Modifier.height(BAR_HEIGHT)) {
            items(layout.bar, key = { it }) { tab ->
                ReorderableItem(reorder, key = tab, modifier = Modifier.fillParentMaxWidth(1f / layout.bar.size)) { dragging ->
                    val lift by animateDpAsState(if (dragging) 6.dp else 0.dp, label = "lift")
                    val index = layout.bar.indexOf(tab)
                    val name = tab.label
                    val description = stringResource(R.string.navigation_bar_item, name, index + 1, layout.bar.size)
                    val moveLeft = stringResource(R.string.navigation_move_left)
                    val moveRight = stringResource(R.string.navigation_move_right)
                    val remove = stringResource(R.string.action_remove)
                    val removeTab = stringResource(R.string.navigation_remove_tab, name)
                    Box(Modifier.fillMaxSize()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
                            shadowElevation = lift,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 6.dp, horizontal = 2.dp)
                                .longPressDraggableHandle()
                                // Dragging needs sight and a finger: moving and removing are also actions for TalkBack.
                                .semantics(mergeDescendants = true) {
                                    contentDescription = description
                                    customActions = listOfNotNull(
                                        CustomAccessibilityAction(moveLeft) {
                                            onChange(latest.move(index, index - 1)); true
                                        }.takeIf { index > 0 },
                                        CustomAccessibilityAction(moveRight) {
                                            onChange(latest.move(index, index + 1)); true
                                        }.takeIf { index < layout.bar.lastIndex },
                                        CustomAccessibilityAction(remove) {
                                            onChange(latest.remove(tab)); true
                                        }.takeIf { layout.canRemove },
                                    )
                                },
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Icon(painterResource(tab.icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp),
                                )
                            }
                        }
                        if (layout.canRemove) {
                            // In the item's corner, clear of its icon; the touch area a little larger than the ×.
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { onChange(latest.remove(tab)) }
                                    .semantics {
                                        contentDescription = removeTab
                                        role = Role.Button
                                    },
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_close),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A copy of the header: ☰, the first page's name, the header button (tap to change), ⋯. */
@Composable
private fun HeaderPreview(layout: NavLayout, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        val dim = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(painterResource(R.drawable.ic_menu), contentDescription = null, tint = dim)
        Text(
            layout.bar.first().label,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .weight(1f)
                .padding(start = 16.dp),
        )
        FilledTonalIconButton(onClick = onClick) {
            Icon(painterResource(layout.header.icon), contentDescription = stringResource(R.string.navigation_header_button_description, layout.header.label))
        }
        Icon(painterResource(R.drawable.ic_more_vert), contentDescription = null, tint = dim, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
    )
}

private val BAR_HEIGHT = 80.dp

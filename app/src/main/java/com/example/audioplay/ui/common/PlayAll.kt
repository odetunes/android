package com.example.audioplay.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.audioplay.R

/*
 * Play all / Shuffle for a list of songs. Labelled buttons head the list
 * ([PlayAllButtons], the list's first item); once they scroll out of sight
 * the same two show as icons in the top bar ([PlayAllActions]), so they can
 * always be reached. onPlayAll(shuffle) does the playing.
 */

/** True once the list's first item (the Play all / Shuffle buttons) has scrolled fully out of sight. */
@Composable
fun rememberButtonsScrolledAway(list: LazyListState): State<Boolean> =
    remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }

/**
 * The labelled buttons at the top of a list: side by side in equal halves,
 * or one above the other, full width, when either label wouldn't fit its
 * half (large text, narrow screen). A label too long even then is cut
 * with "…".
 */
@Composable
fun PlayAllButtons(onPlayAll: (shuffle: Boolean) -> Unit, modifier: Modifier = Modifier) {
    Layout(
        content = {
            Button(onClick = { onPlayAll(false) }) {
                ButtonIcon(R.drawable.ic_play)
                OneLine(stringResource(R.string.action_play_all))
            }
            FilledTonalButton(onClick = { onPlayAll(true) }) {
                ButtonIcon(R.drawable.ic_shuffle)
                OneLine(stringResource(R.string.action_shuffle))
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) { buttons, constraints ->
        val gap = BUTTON_GAP.roundToPx()
        val width = constraints.maxWidth
        val half = (width - gap) / 2
        val sideBySide = buttons.all { it.maxIntrinsicWidth(constraints.maxHeight) <= half }
        val each = if (sideBySide) half else width
        val placeables = buttons.map { it.measure(Constraints.fixedWidth(each)) }
        val height = if (sideBySide) placeables.maxOf { it.height } else placeables.sumOf { it.height } + gap
        layout(width, height) {
            var x = 0
            var y = 0
            placeables.forEach {
                it.placeRelative(x, y)
                if (sideBySide) x += each + gap else y += it.height + gap
            }
        }
    }
}

/** The space between the two buttons, across or down. */
private val BUTTON_GAP = 12.dp

@Composable
private fun ButtonIcon(icon: Int) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
}

/**
 * The same two as top-bar icons, faded in while [visible] (the buttons are
 * out of sight). A small gap after them parts them from the next icon, or
 * from the screen's edge when they come last; it goes with them when hidden.
 */
@Composable
fun RowScope.PlayAllActions(visible: Boolean, onPlayAll: (shuffle: Boolean) -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Row(Modifier.padding(end = 8.dp)) {
            FilledTonalIconButton(onClick = { onPlayAll(true) }) {
                Icon(painterResource(R.drawable.ic_shuffle), contentDescription = stringResource(R.string.action_shuffle))
            }
            FilledIconButton(onClick = { onPlayAll(false) }) {
                Icon(painterResource(R.drawable.ic_play), contentDescription = stringResource(R.string.action_play_all))
            }
        }
    }
}

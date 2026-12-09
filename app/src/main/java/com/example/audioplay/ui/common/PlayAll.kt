package com.example.audioplay.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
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

/** The labelled buttons at the top of a list. */
@Composable
fun PlayAllButtons(onPlayAll: (shuffle: Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Button(onClick = { onPlayAll(false) }, modifier = Modifier.weight(1f)) {
            ButtonIcon(R.drawable.ic_play)
            Text("Play all")
        }
        FilledTonalButton(onClick = { onPlayAll(true) }, modifier = Modifier.weight(1f)) {
            ButtonIcon(R.drawable.ic_shuffle)
            Text("Shuffle")
        }
    }
}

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
                Icon(painterResource(R.drawable.ic_shuffle), contentDescription = "Shuffle")
            }
            FilledIconButton(onClick = { onPlayAll(false) }) {
                Icon(painterResource(R.drawable.ic_play), contentDescription = "Play all")
            }
        }
    }
}

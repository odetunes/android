package com.example.audioplay.ui.common

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle

/**
 * One line of [text] (a song's name). Too long for its room, it scrolls
 * through once (so it can be read), then rests at its start with its far end
 * faded out ("…" can't end text that moves). It scrolls again only when
 * [passKey] changes (another song). Short text stands still, unfaded.
 * Nothing moves after the one pass, so a line that stays on screen never
 * keeps catching the eye or redrawing.
 */
@Composable
fun ScrollOnceText(text: String, style: TextStyle, passKey: Any, modifier: Modifier = Modifier) {
    var roomPx by remember { mutableIntStateOf(0) }
    var textPx by remember { mutableIntStateOf(0) }
    val overflows = roomPx in 1..<textPx
    key(passKey) {
        Text(
            text,
            style = style,
            maxLines = 1,
            softWrap = false,
            // Laid out at full length inside the marquee: its width says whether it fits.
            onTextLayout = { textPx = it.size.width },
            modifier = modifier
                .fillMaxWidth()
                .onSizeChanged { roomPx = it.width }
                .then(if (overflows) Modifier.fadeEdges(end = { true }) else Modifier)
                .scrollOnce(),
        )
    }
}

/** Scrolls content too wide for its room through once, after a short wait (Compose's own default). */
fun Modifier.scrollOnce() = basicMarquee(iterations = 1, initialDelayMillis = SCROLL_DELAY_MS)

private const val SCROLL_DELAY_MS = 1_200

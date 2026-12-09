package com.example.audioplay.ui.common

import com.example.audioplay.ui.navigation.isSameList
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import com.example.audioplay.ui.navigation.PlaySource
import kotlinx.coroutines.delay

/**
 * Showing the playing song in the list it plays from (the player's
 * "Playing from" header): the app asks for it as it opens the list, and the
 * list, once its songs are in, scrolls to the song and flashes its row.
 * The row already shows it's playing; the flash only draws the eye to it.
 */
@Stable
class Reveal {
    /** The song to show, and the list it's in; null once shown (or never asked). */
    var request by mutableStateOf<RevealRequest?>(null)
}

data class RevealRequest(val source: PlaySource, val songKey: String)

/** Provided once at the app's top (AppShell), like LocalPlayingSongKey. */
val LocalReveal = staticCompositionLocalOf { Reveal() }

/** A row's flash: which song's row, how strong now, and in what [color]. */
@Stable
class SongFlash internal constructor(internal val color: Color) {
    var key by mutableStateOf<String?>(null)
        internal set
    internal val strength = Animatable(0f)
}

/**
 * Shows a song in this list when the app asks (see [Reveal]). [source]: the
 * list this is (null: never asked to). [keys]: the songs' keys in list
 * order, null while not read yet; [firstSongIndex]: the list item the first
 * song is (items above it: headers). Returns the flash for the rows (see
 * [songFlash]).
 */
@Composable
fun rememberSongReveal(source: PlaySource?, state: LazyListState, keys: List<String>?, firstSongIndex: Int = 0): SongFlash {
    val reveal = LocalReveal.current
    val color = MaterialTheme.colorScheme.primary
    val flash = remember(color) { SongFlash(color) }
    // The song to show and its list item, once taken from the request.
    var target by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val request = reveal.request
    LaunchedEffect(request, keys) {
        if (request == null || source == null || !request.source.isSameList(source) || keys == null) return@LaunchedEffect
        // Taken once (clearing it ends this effect: the work is in the next
        // one), even if the song isn't here: the list changed since.
        val at = keys.indexOf(request.songKey)
        if (at >= 0) target = request.songKey to firstSongIndex + at
        reveal.request = null
    }
    LaunchedEffect(target) {
        val (key, item) = target ?: return@LaunchedEffect
        // A couple of rows above it stay in view, so it isn't stuck to the top.
        state.scrollToItem((item - ROWS_ABOVE).coerceAtLeast(0))
        flash.key = key
        flash.strength.animateTo(FLASH_ALPHA, tween(FLASH_IN_MS))
        delay(FLASH_HOLD_MS)
        flash.strength.animateTo(0f, tween(FLASH_OUT_MS))
        flash.key = null
        target = null
    }
    return flash
}

/**
 * The row of [key] tinted while [flash] is on it. Drawn over the row (its
 * own background would hide anything behind), in the draw phase only: the
 * fade redraws the row without recomposing it.
 */
fun Modifier.songFlash(flash: SongFlash, key: String): Modifier = drawWithContent {
    drawContent()
    if (flash.key == key) drawRect(flash.color, alpha = flash.strength.value)
}

private const val ROWS_ABOVE = 2
private const val FLASH_ALPHA = 0.2f
private const val FLASH_IN_MS = 150
private const val FLASH_HOLD_MS = 600L
private const val FLASH_OUT_MS = 900

package com.example.audioplay.ui.player

import androidx.annotation.OptIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import com.example.audioplay.AudioPlayApp
import com.example.audioplay.data.Lyrics
import com.example.audioplay.data.LyricsRepository
import com.example.audioplay.data.Settings
import com.example.audioplay.playback.NowPlaying
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lyrics for the player, the on/off choice, and the folders .lrc files are read from. */
class LyricsViewModel(private val repository: LyricsRepository, private val settings: Settings) : ViewModel() {

    val on: StateFlow<Boolean> = settings.lyricsOn.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setOn(on: Boolean) {
        viewModelScope.launch { settings.setLyricsOn(on) }
    }

    val folders: StateFlow<List<Uri>> = repository.folders
    val needsFolders: Boolean = repository.needsFolders

    fun addFolder(tree: Uri) = repository.addFolder(tree)
    fun removeFolder(tree: Uri) = repository.removeFolder(tree)

    suspend fun lyrics(songKey: String, uri: Uri): Lyrics? = repository.lyrics(songKey, uri)

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as AudioPlayApp
                LyricsViewModel(app.lyricsRepository, app.settings)
            }
        }
    }
}

/** The lyrics last read, and for which song (they may still be the previous song's). */
data class LoadedLyrics(val songKey: String, val lyrics: Lyrics?)

/**
 * The playing song's lyrics. Read again when the song changes or a folder is
 * added (a .lrc file may now be readable). Until the new song's are read, the
 * previous song's result stays, so the player doesn't flip to the artwork
 * and back between two songs that both have lyrics.
 */
@Composable
fun rememberLyrics(viewModel: LyricsViewModel, nowPlaying: NowPlaying): LoadedLyrics? {
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val uri = nowPlaying.art?.uri
    return produceState<LoadedLyrics?>(null, nowPlaying.key, uri, folders) {
        value = LoadedLyrics(nowPlaying.key, uri?.let { viewModel.lyrics(nowPlaying.key, it) })
    }.value
}

/** Lyrics in the artwork's place: a card the artwork's size, faded at the top and bottom. */
@Composable
fun LyricsCard(lyrics: Lyrics?, player: Player?, modifier: Modifier = Modifier) {
    // The card behind; only the words fade.
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                // Lines fade out at the edges instead of being cut.
                val fade = FADE.toPx() / size.height
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Transparent, fade to Color.Black,
                        1f - fade to Color.Black, 1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        when (lyrics) {
            is Lyrics.Synced -> SyncedLyrics(lyrics, player)
            is Lyrics.Plain -> Text(
                lyrics.text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = FADE),
            )
            null -> Unit // the new song's are still being read
        }
    }
    }
}

/**
 * Lines with times: the one being sung is bright and a little bigger, the ones sung dim, and the
 * list keeps it in view. Scrolled by hand, it stops following until
 * [RESUME_MS] after the finger lifts. A tap on a line plays from there.
 */
// Media3's progress state is @UnstableApi.
@OptIn(UnstableApi::class)
@Composable
private fun SyncedLyrics(lyrics: Lyrics.Synced, player: Player?) {
    // Without a player (not connected yet), where it was.
    var current by remember(lyrics) { mutableIntStateOf(player?.let { lyrics.lineAt(it.currentPosition) } ?: -1) }
    // Checked only while shown and playing (see TICK_MS); paused, only when
    // the position jumps (a seek, another song).
    val progress = rememberProgressStateWithTickInterval(player, tickIntervalMs = TICK_MS)
    LaunchedEffect(lyrics, player, progress) {
        if (player == null) return@LaunchedEffect
        snapshotFlow { progress.currentPositionMs }.collect { current = lyrics.lineAt(it) }
    }

    val list = rememberLazyListState(initialFirstVisibleItemIndex = current.coerceAtLeast(0))
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var following by remember { mutableStateOf(true) }
    LaunchedEffect(dragged) {
        if (dragged) following = false
        else {
            delay(RESUME_MS)
            following = true
        }
    }
    LaunchedEffect(current, following) {
        if (!following) return@LaunchedEffect
        // The current line about a third of the way down: one smooth glide
        // when it's on screen, a jump when it's far (a seek, back from a drag).
        val target = current.coerceAtLeast(0)
        val anchor = list.layoutInfo.viewportSize.height / 3
        val shown = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
        if (shown == null) list.scrollToItem(target, -anchor)
        else list.animateScrollBy((shown.offset - anchor).toFloat(), tween(SCROLL_MS, easing = FastOutSlowInEasing))
    }

    // Lines grow from their start edge: the left, or the right in right-to-left languages.
    val growOrigin = TransformOrigin(if (LocalLayoutDirection.current == LayoutDirection.Ltr) 0f else 1f, 0.5f)
    // Lines read as titles: the theme's title style, at the user's text size.
    val lineStyle = MaterialTheme.typography.titleLarge
    LazyColumn(state = list, contentPadding = PaddingValues(vertical = FADE), modifier = Modifier.fillMaxSize()) {
        itemsIndexed(lyrics.lines) { i, line ->
            // The line being sung brightens and grows a little, both eased over
            // the same time, so a change reads as one movement.
            val color by animateColorAsState(
                when {
                    i == current -> MaterialTheme.colorScheme.onSurface
                    i < current -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = PAST_ALPHA)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                tween(CHANGE_MS, easing = FastOutSlowInEasing),
                label = "lyricColor",
            )
            val grow by animateFloatAsState(
                if (i == current) CURRENT_SCALE else 1f,
                tween(CHANGE_MS, easing = FastOutSlowInEasing),
                label = "lyricGrow",
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = player != null) {
                        player?.seekTo(line.timeMs)
                        following = true
                    }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                // Grown in drawing only, from its start edge: the text isn't laid
                // out again, so it never rewraps and the rows below never move.
                // Every line wraps short of the edge by as much as it grows.
                Text(
                    line.text.ifEmpty { "♪" },
                    color = color,
                    style = lineStyle,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .fillMaxWidth(1f / CURRENT_SCALE)
                        .graphicsLayer {
                            scaleX = grow
                            scaleY = grow
                            transformOrigin = growOrigin
                        },
                )
            }
        }
    }
}

private val FADE = 32.dp
private const val PAST_ALPHA = 0.45f
private const val CURRENT_SCALE = 1.1f
// Often enough that a line lights up with its first word.
private const val TICK_MS = 50L
private const val CHANGE_MS = 300
private const val SCROLL_MS = 500
private const val RESUME_MS = 3_000L

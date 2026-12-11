package com.example.audioplay.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.scale
import com.example.audioplay.data.SongArt
import com.example.audioplay.data.loadSongArt
import com.materialkolor.dynamiccolor.DynamicColor
import com.materialkolor.dynamiccolor.MaterialDynamicColors
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.score.Score
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/** Whether the app shows its dark theme, as [AudioPlayTheme] decided. */
val LocalDarkTheme = staticCompositionLocalOf { false }

/**
 * [content] in colours made from [art]'s cover, the way Android themes itself
 * from the wallpaper: the cover's leading colour (Material's quantizer and
 * scorer) seeds a full Material scheme, so every colour keeps its contrast.
 * Without a cover, or with one that has no usable colour (greys only), the
 * app's own colours stay. A change fades over [FADE_MS]; with [fade] off it
 * is instant (for the whole app, where a fade would redraw every screen).
 *
 * Working out a cover's colour reads a small copy of it off the main thread,
 * once per song (remembered for the last [SEED_CACHE] songs).
 */
@Composable
fun ArtworkTheme(art: SongArt?, fade: Boolean = true, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    val context = LocalContext.current
    // Keeps the last song's colours until the next song's are worked out, so a change fades once.
    val seed by produceState<Int?>(null, art) { value = art?.let { artworkSeed(context, it) } }
    val goal = remember(seed, dark, base) { seed?.let { schemeFrom(it, dark) } ?: base }
    if (!fade) {
        MaterialTheme(colorScheme = goal, content = content)
        return
    }

    var from by remember { mutableStateOf(goal) }
    var to by remember { mutableStateOf(goal) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(goal) {
        if (goal == to) return@LaunchedEffect
        from = from.lerp(to, progress.value) // from where the colours are now, even mid-fade
        to = goal
        progress.snapTo(0f)
        progress.animateTo(1f, tween(FADE_MS))
    }
    // Read only while fading: settled, the colours don't recompose anything.
    val scheme = if (progress.value >= 1f) to else from.lerp(to, progress.value)
    MaterialTheme(colorScheme = scheme, content = content)
}

private const val FADE_MS = 500

/** How many songs' colours are remembered. */
private const val SEED_CACHE = 64

/** The cover is read at about this size: plenty for its colours (Android reads wallpapers at 112×112). */
private const val SEED_PX = 112

/** Material's quantizer's colour count, as Android uses for wallpapers. */
private const val QUANTIZE_COLORS = 128

/** A cover's leading colour; null = it has none worth theming with. */
private class Seed(val argb: Int?)

private val seeds = LruCache<String, Seed>(SEED_CACHE)

/**
 * [art]'s cover's leading colour (null: none worth theming with), worked out
 * once per song. Also colours the widget (PlayerWidget).
 */
internal suspend fun artworkSeed(context: Context, art: SongArt): Int? {
    seeds[art.cacheKey]?.let { return it.argb }
    val argb = withContext(Dispatchers.Default) { loadSongArt(context, art.uri, SEED_PX)?.let(::leadingColor) }
    seeds.put(art.cacheKey, Seed(argb))
    return argb
}

/** [bitmap]'s leading colour by Material's scoring (null: greys only, no fallback). */
private fun leadingColor(bitmap: Bitmap): Int? {
    val software = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
        bitmap.copy(Bitmap.Config.ARGB_8888, false)
    } else {
        bitmap
    }
    val scale = SEED_PX.toFloat() / max(software.width, software.height)
    val small = if (scale < 1f) {
        val width = (software.width * scale).roundToInt().coerceAtLeast(1)
        val height = (software.height * scale).roundToInt().coerceAtLeast(1)
        software.scale(width, height)
    } else {
        software
    }
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    return Score.score(QuantizerCelebi.quantize(pixels, QUANTIZE_COLORS), fallbackColorArgb = null).firstOrNull()
}

/** Material's tonal-spot scheme (Android's default for the wallpaper) seeded by [seed]. */
internal fun schemeFrom(seed: Int, dark: Boolean): ColorScheme {
    val scheme = SchemeTonalSpot(Hct.fromInt(seed), dark, 0.0)
    val m = MaterialDynamicColors()
    fun DynamicColor.color() = Color(getArgb(scheme))
    return ColorScheme(
        primary = m.primary.color(),
        onPrimary = m.onPrimary.color(),
        primaryContainer = m.primaryContainer.color(),
        onPrimaryContainer = m.onPrimaryContainer.color(),
        inversePrimary = m.inversePrimary.color(),
        secondary = m.secondary.color(),
        onSecondary = m.onSecondary.color(),
        secondaryContainer = m.secondaryContainer.color(),
        onSecondaryContainer = m.onSecondaryContainer.color(),
        tertiary = m.tertiary.color(),
        onTertiary = m.onTertiary.color(),
        tertiaryContainer = m.tertiaryContainer.color(),
        onTertiaryContainer = m.onTertiaryContainer.color(),
        background = m.background.color(),
        onBackground = m.onBackground.color(),
        surface = m.surface.color(),
        onSurface = m.onSurface.color(),
        surfaceVariant = m.surfaceVariant.color(),
        onSurfaceVariant = m.onSurfaceVariant.color(),
        surfaceTint = m.surfaceTint.color(),
        inverseSurface = m.inverseSurface.color(),
        inverseOnSurface = m.inverseOnSurface.color(),
        error = m.error.color(),
        onError = m.onError.color(),
        errorContainer = m.errorContainer.color(),
        onErrorContainer = m.onErrorContainer.color(),
        outline = m.outline.color(),
        outlineVariant = m.outlineVariant.color(),
        scrim = m.scrim.color(),
        surfaceBright = m.surfaceBright.color(),
        surfaceDim = m.surfaceDim.color(),
        surfaceContainer = m.surfaceContainer.color(),
        surfaceContainerHigh = m.surfaceContainerHigh.color(),
        surfaceContainerHighest = m.surfaceContainerHighest.color(),
        surfaceContainerLow = m.surfaceContainerLow.color(),
        surfaceContainerLowest = m.surfaceContainerLowest.color(),
        primaryFixed = m.primaryFixed.color(),
        primaryFixedDim = m.primaryFixedDim.color(),
        onPrimaryFixed = m.onPrimaryFixed.color(),
        onPrimaryFixedVariant = m.onPrimaryFixedVariant.color(),
        secondaryFixed = m.secondaryFixed.color(),
        secondaryFixedDim = m.secondaryFixedDim.color(),
        onSecondaryFixed = m.onSecondaryFixed.color(),
        onSecondaryFixedVariant = m.onSecondaryFixedVariant.color(),
        tertiaryFixed = m.tertiaryFixed.color(),
        tertiaryFixedDim = m.tertiaryFixedDim.color(),
        onTertiaryFixed = m.onTertiaryFixed.color(),
        onTertiaryFixedVariant = m.onTertiaryFixedVariant.color(),
    )
}

/** Every colour [fraction] of the way from this scheme to [to]. */
private fun ColorScheme.lerp(to: ColorScheme, fraction: Float): ColorScheme {
    if (fraction <= 0f) return this
    if (fraction >= 1f) return to
    fun mix(a: Color, b: Color) = lerp(a, b, fraction)
    return ColorScheme(
        primary = mix(primary, to.primary),
        onPrimary = mix(onPrimary, to.onPrimary),
        primaryContainer = mix(primaryContainer, to.primaryContainer),
        onPrimaryContainer = mix(onPrimaryContainer, to.onPrimaryContainer),
        inversePrimary = mix(inversePrimary, to.inversePrimary),
        secondary = mix(secondary, to.secondary),
        onSecondary = mix(onSecondary, to.onSecondary),
        secondaryContainer = mix(secondaryContainer, to.secondaryContainer),
        onSecondaryContainer = mix(onSecondaryContainer, to.onSecondaryContainer),
        tertiary = mix(tertiary, to.tertiary),
        onTertiary = mix(onTertiary, to.onTertiary),
        tertiaryContainer = mix(tertiaryContainer, to.tertiaryContainer),
        onTertiaryContainer = mix(onTertiaryContainer, to.onTertiaryContainer),
        background = mix(background, to.background),
        onBackground = mix(onBackground, to.onBackground),
        surface = mix(surface, to.surface),
        onSurface = mix(onSurface, to.onSurface),
        surfaceVariant = mix(surfaceVariant, to.surfaceVariant),
        onSurfaceVariant = mix(onSurfaceVariant, to.onSurfaceVariant),
        surfaceTint = mix(surfaceTint, to.surfaceTint),
        inverseSurface = mix(inverseSurface, to.inverseSurface),
        inverseOnSurface = mix(inverseOnSurface, to.inverseOnSurface),
        error = mix(error, to.error),
        onError = mix(onError, to.onError),
        errorContainer = mix(errorContainer, to.errorContainer),
        onErrorContainer = mix(onErrorContainer, to.onErrorContainer),
        outline = mix(outline, to.outline),
        outlineVariant = mix(outlineVariant, to.outlineVariant),
        scrim = mix(scrim, to.scrim),
        surfaceBright = mix(surfaceBright, to.surfaceBright),
        surfaceDim = mix(surfaceDim, to.surfaceDim),
        surfaceContainer = mix(surfaceContainer, to.surfaceContainer),
        surfaceContainerHigh = mix(surfaceContainerHigh, to.surfaceContainerHigh),
        surfaceContainerHighest = mix(surfaceContainerHighest, to.surfaceContainerHighest),
        surfaceContainerLow = mix(surfaceContainerLow, to.surfaceContainerLow),
        surfaceContainerLowest = mix(surfaceContainerLowest, to.surfaceContainerLowest),
        primaryFixed = mix(primaryFixed, to.primaryFixed),
        primaryFixedDim = mix(primaryFixedDim, to.primaryFixedDim),
        onPrimaryFixed = mix(onPrimaryFixed, to.onPrimaryFixed),
        onPrimaryFixedVariant = mix(onPrimaryFixedVariant, to.onPrimaryFixedVariant),
        secondaryFixed = mix(secondaryFixed, to.secondaryFixed),
        secondaryFixedDim = mix(secondaryFixedDim, to.secondaryFixedDim),
        onSecondaryFixed = mix(onSecondaryFixed, to.onSecondaryFixed),
        onSecondaryFixedVariant = mix(onSecondaryFixedVariant, to.onSecondaryFixedVariant),
        tertiaryFixed = mix(tertiaryFixed, to.tertiaryFixed),
        tertiaryFixedDim = mix(tertiaryFixedDim, to.tertiaryFixedDim),
        onTertiaryFixed = mix(onTertiaryFixed, to.onTertiaryFixed),
        onTertiaryFixedVariant = mix(onTertiaryFixedVariant, to.onTertiaryFixedVariant),
    )
}

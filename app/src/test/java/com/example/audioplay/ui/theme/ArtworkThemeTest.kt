package com.example.audioplay.ui.theme

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.audioplay.data.SongArt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.max
import kotlin.math.min

/** The colours made from a cover's leading colour: readable in light and dark, and following the cover. */
@RunWith(AndroidJUnit4::class)
class ArtworkThemeTest {

    private val seeds = listOf(
        0xFFE53935.toInt(), // red
        0xFF1E88E5.toInt(), // blue
        0xFF43A047.toInt(), // green
        0xFFFDD835.toInt(), // yellow: light, the hardest to read on white
        0xFF8E24AA.toInt(), // purple
        0xFF3E2723.toInt(), // near black brown
        0xFFFFF8E1.toInt(), // near white cream
    )

    /** WCAG contrast ratio between two colours: 1 (none) to 21 (black on white). */
    private fun contrast(a: Color, b: Color): Float {
        val (la, lb) = a.luminance() to b.luminance()
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    private fun ColorScheme.textPairs() = listOf(
        "onPrimary/primary" to (onPrimary to primary),
        "onPrimaryContainer/primaryContainer" to (onPrimaryContainer to primaryContainer),
        "onSecondaryContainer/secondaryContainer" to (onSecondaryContainer to secondaryContainer),
        "onSurface/surface" to (onSurface to surface),
        "onSurfaceVariant/surface" to (onSurfaceVariant to surface),
        "onBackground/background" to (onBackground to background),
        "onError/error" to (onError to error),
    )

    @Test fun `text reads on its background in every scheme from any cover, light or dark`() {
        for (seed in seeds) for (dark in listOf(false, true)) {
            val scheme = schemeFrom(seed, dark)
            scheme.textPairs().forEach { (name, pair) ->
                val ratio = contrast(pair.first, pair.second)
                assertTrue("%08x dark=$dark $name: $ratio".format(seed), ratio >= 4.5f)
            }
        }
    }

    @Test fun `a light scheme has light surfaces and dark text, a dark scheme the other way`() {
        for (seed in seeds) {
            val light = schemeFrom(seed, dark = false)
            val dark = schemeFrom(seed, dark = true)
            assertTrue(light.surface.luminance() > 0.5f)
            assertTrue(light.onSurface.luminance() < 0.2f)
            assertTrue(dark.surface.luminance() < 0.1f)
            assertTrue(dark.onSurface.luminance() > 0.5f)
        }
    }

    @Test fun `the same cover always gives the same colours`() {
        // (ColorScheme has no equals of its own: compared colour by colour.)
        fun ColorScheme.all() = listOf(primary, onPrimary, secondary, tertiary, surface, onSurface, surfaceContainer, outline, error)
        assertEquals(schemeFrom(seeds[1], dark = true).all(), schemeFrom(seeds[1], dark = true).all())
    }

    @Test fun `different covers give different colours`() {
        val primaries = seeds.take(5).map { schemeFrom(it, dark = false).primary }
        assertEquals(primaries.size, primaries.toSet().size)
        assertNotEquals(schemeFrom(seeds[0], dark = false).primary, schemeFrom(seeds[0], dark = true).primary)
    }

    @Test fun `the leading colour's hue carries into the primary`() {
        // A red cover makes a reddish primary, a blue one a bluish.
        val red = schemeFrom(seeds[0], dark = false).primary
        val blue = schemeFrom(seeds[1], dark = false).primary
        assertTrue(red.red > red.blue)
        assertTrue(blue.blue > blue.red)
    }

    @Test fun `every colour of the scheme is opaque`() {
        val scheme = schemeFrom(seeds[2], dark = true)
        listOf(scheme.primary, scheme.surface, scheme.surfaceContainerHigh, scheme.outline, scheme.tertiary, scheme.inverseSurface)
            .forEach { assertEquals(1f, it.alpha) }
    }

    @Test fun `a song whose cover can't be read has no colour, and asking again gives the same`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val art = SongArt("missing-cover", "content://media/external/audio/media/999999".toUri())
        assertNull(artworkSeed(context, art))
        assertNull(artworkSeed(context, art))
    }
}

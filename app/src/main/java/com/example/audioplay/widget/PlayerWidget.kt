package com.example.audioplay.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.text.TextPaint
import android.text.format.DateUtils
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.annotation.ColorInt
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.coerceAtLeast
import androidx.datastore.preferences.core.Preferences
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.currentState
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentHeight
import androidx.glance.text.TextAlign
import androidx.media3.common.C
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import androidx.annotation.DrawableRes
import androidx.annotation.LayoutRes
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.color.DynamicThemeColorProviders
import androidx.glance.material3.ColorProviders
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import androidx.media3.session.SessionCommand
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.toBitmap
import com.example.audioplay.MainActivity
import com.example.audioplay.R
import com.example.audioplay.data.SongArt
import com.example.audioplay.ui.theme.DarkColors
import com.example.audioplay.ui.theme.LightColors
import com.example.audioplay.ui.theme.artworkSeed
import com.example.audioplay.ui.theme.schemeFrom
import com.example.audioplay.playback.MediaButtons
import com.example.audioplay.playback.WidgetProtocol
import com.example.audioplay.playback.nextRepeatMode
import com.example.audioplay.playback.sendCommand

/**
 * The home-screen widget: the song's cover filling the background, its title
 * and artist, and the player's buttons. Tapping anywhere but a button opens
 * the app.
 *
 * One widget, several layouts by its size on the home screen ([Layout]):
 * - one cell tall and wide enough: shuffle, previous, play, next, repeat;
 * - one cell tall but narrower (2 x 1, 3 x 1): previous, play, next;
 * - two cells tall but narrow (2 x 2): shuffle and repeat in the top
 *   corners, the title above previous, play and next; with the round shape,
 *   a circle instead, play at its centre;
 * - two cells tall and wide (4 x 2): the title above all five buttons.
 *
 * Each widget has its own look ([WidgetLook], set on its settings screen):
 * how solid its background is, its shape, and live playback: the time and
 * progress (a ring on the play button, or around the circle), moving while
 * a song plays.
 *
 * Glance lets it be written like Compose, but it isn't drawn by the app: it
 * becomes RemoteViews, a description the launcher draws in its own process.
 * So it can't hold live player state; the playback service writes what to
 * show (WidgetState) and asks for a redraw when it changes.
 *
 * Play/pause sends a headset's play/pause press to Media3's
 * MediaButtonReceiver. That works with the app closed: it starts the service,
 * which resumes the saved queue (playback resumption). The receiver passes on
 * only play keys (Android 8+), so previous, next, shuffle and repeat send the
 * service commands instead ([PlayerCommand]), which it applies once the saved
 * queue has loaded.
 */
class PlayerWidget : GlanceAppWidget() {

    // Drawn for the widget's exact size, so the layout follows [Layout]'s rule
    // on every launcher. (Given a few fixed sizes instead, launchers differ in
    // which one they pick: some take the closest, not the largest that fits.)
    override val sizeMode = SizeMode.Exact

    // The widget list's picture: one per layout; the launcher shows the one
    // for the size it previews (the default 4 x 1).
    override val previewSizeMode = SizeMode.Responsive(Layout.entries.map { it.example }.toSet())

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // The first drawing has its cover from the start: loaded before it,
        // for the size the launcher last gave this widget.
        val first = WidgetState.read(context)
        val firstCut = GlanceAppWidgetManager(context).getAppWidgetSizes(id).firstOrNull()?.let(::cutOf) ?: Cut.SQUARE
        val firstCover = loadCover(context, first, firstCut)
        provideContent {
            val look = WidgetLook.from(currentState<Preferences>())
            val song by remember { WidgetState.updates(context) }.collectAsState(first)
            // Only a widget showing live playback redraws at each step.
            val now = if (look.livePlayback) remember { WidgetClock.now }.collectAsState().value else 0L
            val cut = cutOf(LocalSize.current)
            var cover by remember { mutableStateOf(firstCover) }
            LaunchedEffect(song?.key, cut) {
                val now = song
                if (now?.key != cover.key || cut != cover.cut) cover = loadCover(context, now, cut)
            }
            // Another song's cover is never shown: none until this one's has loaded.
            val current = cover.takeIf { it.key == song?.key }
            val accent = remember(current?.seed) { current?.seed?.let { CoverAccent.from(it) } }
            GlanceTheme(WidgetColors) { Content(context, song, current?.art, accent, look, now) }
        }
    }

    /** A loaded cover, its leading colour (see artworkSeed), the song they're for and the [cut] it has. */
    private class Cover(val key: String?, val art: Bitmap?, val seed: Int?, val cut: Cut)

    private suspend fun loadCover(context: Context, song: WidgetSong?, cut: Cut): Cover {
        val art = song?.uri?.let { SongArt(song.key, it) }
        return Cover(song?.key, art?.let { loadArt(context, it, cut) }, art?.let { artworkSeed(context, it) }, cut)
    }

    /**
     * How the cover is cut to fill the widget: its [shape] (width to height),
     * and before Android 12, its rounded corners ([corner]: the radius, to
     * the width), which the widget can't clip there (see CORNER_RADIUS; the
     * fill and shades have theirs in their drawables). Android 12+ clips the
     * corners itself: the shape is to two places there, so small size
     * changes don't reload the cover. Before, both are exact, to the size the
     * launcher reports: the cover's corners must lie on the shade's.
     */
    private data class Cut(val shape: Float, val corner: Float) {
        companion object {
            val SQUARE = Cut(1f, 0f)
        }
    }

    private fun cutOf(size: DpSize): Cut {
        if (size.width.value <= 0f || size.height.value <= 0f) return Cut.SQUARE
        val shape = size.width.value / size.height.value
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Cut(shape = (shape * 100).roundToInt() / 100f, corner = 0f)
        } else {
            Cut(shape = shape, corner = CORNER_RADIUS.value / size.width.value)
        }
    }

    /**
     * The play button's and the on shuffle and repeat's colours from the
     * cover, as the app's player takes its colours from it: the cover's dark
     * scheme, whose light accents read on the cover under its dark shade.
     */
    private class CoverAccent(val button: Color, val onButton: Color) {
        companion object {
            fun from(seed: Int) = schemeFrom(seed, dark = true).let { CoverAccent(it.primary, it.onPrimary) }
        }
    }

    /**
     * The widget's picture in the launcher's widget list (Android 15+; sent by
     * WidgetPreview): the widget itself, as it looks with nothing playing.
     */
    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideContent {
            GlanceTheme(WidgetColors) { Content(context, song = null, art = null, accent = null, look = WidgetLook(), now = 0L) }
        }
    }

    @Composable
    /** [now]: when to show the song's place at, for live playback (WidgetClock). */
    private fun Content(context: Context, song: WidgetSong?, art: Bitmap?, accent: CoverAccent?, look: WidgetLook, now: Long) {
        val size = LocalSize.current
        val layout = Layout.of(size)
        // The circle: the largest the widget's cell holds, in its middle.
        val diameter = min(size.width, size.height)
        // Round: a pill when the widget is wide, else the circle, if it has
        // room for its parts (else rounded corners, as not round).
        val pill = look.isRound && size.width >= size.height * PILL_MIN_RATIO
        val circle = look.isRound && !pill && CircleText(context, diameter).fits
        val frame = if (circle) DpSize(diameter, diameter) else size
        val outline = Outline(
            height = frame.height,
            radius = when {
                circle -> diameter / 2
                pill -> size.height / 2
                else -> CORNER_RADIUS
            },
        )
        val ink = if (art != null) Ink.onCover(accent) else Ink.onTheme()
        val time = song?.time?.takeIf { look.livePlayback }?.let { ShownTime(it, now) }
        val narrow = if (layout == Layout.NARROW && !circle) NarrowFit(context, size.width, time, outline) else null
        Box(contentAlignment = Alignment.Center, modifier = GlanceModifier.fillMaxSize()) {
            Box(
                modifier = GlanceModifier
                    .run { if (circle) size(diameter) else fillMaxSize() }
                    // Android 12+: the launcher opens the app from it, and fits its corners.
                    .appWidgetBackground()
                    .cornerRadius(outline.radius)
                    .clickable(actionStartActivity<MainActivity>()),
            ) {
                Background(
                    art = art,
                    alpha = look.opacity / 100f,
                    shade = when {
                        circle -> R.drawable.widget_shade_flat
                        layout.tall -> R.drawable.widget_shade_square
                        else -> R.drawable.widget_shade_row
                    },
                    // With nothing loaded, the app's logo in the note's place.
                    mark = if (song == null) R.drawable.ic_logo else R.drawable.ic_music_note,
                    note = when {
                        circle -> NotePlace(Alignment.Center, diameter * 0.6f, 0.dp)
                        layout.tall -> NotePlace(Alignment.TopEnd, 130.dp, 0.dp)
                        // Behind the buttons, as in the circle: the text is above them or gone.
                        narrow != null && !narrow.beside -> NotePlace(Alignment.Center, min(96.dp, outline.height), 0.dp)
                        // In the row, between the title and the buttons.
                        else -> NotePlace(Alignment.CenterEnd, 96.dp, 120.dp)
                    },
                )
                // The other shapes have it on the play button.
                if (circle) time?.fraction?.let { ProgressRing(context, R.layout.widget_ring_edge, it, ink.edgeRingColor) }
                when {
                    circle -> CircleLayout(context, song, ink, outline)
                    layout == Layout.SQUARE -> StackLayout(context, song, time, ink, outline, withModes = true, play = LARGE_PLAY, playIcon = LARGE_PLAY_ICON)
                    layout == Layout.LARGE -> LargeLayout(context, song, time, ink, outline)
                    narrow != null -> NarrowLayout(context, song, time, ink, outline, narrow)
                    else -> RowLayout(context, song, time, ink, outline, withModes = true)
                }
            }
        }
    }

    /** Where the faint music note (or the logo) goes when there's no cover. */
    private class NotePlace(val alignment: Alignment, val size: Dp, val endPadding: Dp)

    /**
     * The cover under its shade, or with no cover the theme's colour and a
     * large, faint [mark] (a music note, or with nothing loaded the app's
     * logo); all faded to [alpha], the widget's opacity setting (the text
     * and buttons stay solid).
     */
    @Composable
    private fun Background(art: Bitmap?, alpha: Float, @DrawableRes shade: Int, @DrawableRes mark: Int, note: NotePlace) {
        if (alpha == 0f) return
        if (art != null) {
            Image(
                provider = ImageProvider(art),
                contentDescription = null,
                // Before Android 12 the cover has its corners drawn in (see Cut),
                // for the size the launcher reports, which is near the widget's
                // but not exact there: cropped to fill, the cover would lose part
                // of its corners; stretched the little it's off, they stay on the
                // shade's.
                contentScale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ContentScale.Crop else ContentScale.FillBounds,
                alpha = alpha,
                modifier = GlanceModifier.fillMaxSize(),
            )
            // Darkens the cover so the white text and buttons read on any cover.
            Image(
                provider = ImageProvider(shade),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                alpha = alpha,
                modifier = GlanceModifier.fillMaxSize(),
            )
        } else {
            Image(
                provider = ImageProvider(R.drawable.widget_fill),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                alpha = alpha,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.widgetBackground),
                modifier = GlanceModifier.fillMaxSize(),
            )
            Box(
                contentAlignment = note.alignment,
                modifier = GlanceModifier.fillMaxSize().padding(end = note.endPadding),
            ) {
                Image(
                    provider = ImageProvider(mark),
                    contentDescription = null,
                    alpha = 0.1f * alpha,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface),
                    modifier = GlanceModifier.size(note.size),
                )
            }
        }
    }

    /**
     * One row; [withModes]: shuffle and repeat around the main buttons. With
     * live playback on, the time takes the artist's line. [withText] false:
     * the buttons alone, in the middle (see [NarrowLayout]).
     */
    @Composable
    private fun RowLayout(context: Context, song: WidgetSong?, time: ShownTime?, ink: Ink, outline: Outline, withModes: Boolean, withText: Boolean = true) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = if (withText) Alignment.Start else Alignment.CenterHorizontally,
            modifier = GlanceModifier.fillMaxSize().padding(start = if (withText) rowTextStart(context, time, outline) else ROW_END, end = ROW_END),
        ) {
            if (withText) {
                Column(GlanceModifier.defaultWeight()) {
                    SongText(context, song, time, ink)
                }
            }
            if (withModes) ShuffleButton(context, song, ink)
            SkipButton(context, R.drawable.ic_skip_previous, R.string.action_previous, WidgetProtocol.PREVIOUS, ink, enabled = song != null)
            PlayButton(context, song, ink, size = ROW_PLAY, iconSize = ROW_PLAY_ICON, progress = time?.fraction)
            SkipButton(context, R.drawable.ic_skip_next, R.string.action_next, WidgetProtocol.NEXT, ink, enabled = song != null)
            if (withModes) RepeatButton(context, song, ink)
        }
    }

    /**
     * Where the row's text starts: in the middle of the height, it moves in
     * from a rounded outline. (The buttons' icons sit well inside their touch
     * areas, so the outline never reaches them.)
     */
    private fun rowTextStart(context: Context, time: ShownTime?, outline: Outline): Dp {
        val textHeight = textHeight(context, time)
        val textTop = (outline.height - textHeight) / 2
        return ROW_START + outline.cutInto(textTop, textTop + textHeight)
    }

    /**
     * Where the one-cell layout without room for shuffle and repeat (2 x 1,
     * 3 x 1) puts its text: [beside] the buttons when it has the room the
     * 4 x 1 row gives it; else above them, as in the square, [stackedLines]
     * of it as the height holds; else (0) none, the buttons alone (a title
     * cut to a letter or two says nothing). The buttons always stay.
     */
    private inner class NarrowFit(context: Context, width: Dp, time: ShownTime?, outline: Outline) {
        val beside = width - rowTextStart(context, time, outline) - ROW_END - ROW_KEYS >= ROW_MIN_TEXT
        val stackedLines = if (beside) 0 else (2 downTo 1).firstOrNull { lines ->
            STACK_TOP + textHeight(context, time, lines) + STACK_TEXT_GAP + ROW_PLAY + STACK_BOTTOM <= outline.height
        } ?: 0
    }

    /** The one-cell layout without room for shuffle and repeat, as [fit] places it. */
    @Composable
    private fun NarrowLayout(context: Context, song: WidgetSong?, time: ShownTime?, ink: Ink, outline: Outline, fit: NarrowFit) {
        when {
            fit.beside -> RowLayout(context, song, time, ink, outline, withModes = false)
            fit.stackedLines > 0 -> StackLayout(context, song, time, ink, outline, withModes = false, play = ROW_PLAY, playIcon = ROW_PLAY_ICON, lines = fit.stackedLines)
            else -> RowLayout(context, song, time, ink, outline, withModes = false, withText = false)
        }
    }

    /**
     * The text above previous, play and next; [withModes]: shuffle and repeat
     * in the top corners (the square). [lines]: the title, and the artist or
     * time under it (2) or not (1).
     */
    @Composable
    private fun StackLayout(
        context: Context, song: WidgetSong?, time: ShownTime?, ink: Ink, outline: Outline,
        withModes: Boolean, play: Dp, playIcon: Dp, lines: Int = 2,
    ) {
        val textBottom = outline.height - STACK_BOTTOM - play - STACK_TEXT_GAP
        val cut = outline.cutInto(textBottom - textHeight(context, time, lines), textBottom)
        Column(GlanceModifier.fillMaxSize().padding(start = 10.dp, top = STACK_TOP, end = 10.dp, bottom = STACK_BOTTOM)) {
            if (withModes) {
                Row(GlanceModifier.fillMaxWidth()) {
                    ShuffleButton(context, song, ink)
                    Spacer(GlanceModifier.defaultWeight())
                    RepeatButton(context, song, ink)
                }
            }
            Column(
                verticalAlignment = Alignment.Bottom,
                modifier = GlanceModifier.defaultWeight().fillMaxWidth().padding(start = 6.dp + cut, end = 6.dp + cut, bottom = STACK_TEXT_GAP),
            ) {
                SongText(context, song, time, ink, lines)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
                SkipButton(context, R.drawable.ic_skip_previous, R.string.action_previous, WidgetProtocol.PREVIOUS, ink, enabled = song != null)
                Spacer(GlanceModifier.defaultWeight())
                PlayButton(context, song, ink, size = play, iconSize = playIcon, progress = time?.fraction)
                Spacer(GlanceModifier.defaultWeight())
                SkipButton(context, R.drawable.ic_skip_next, R.string.action_next, WidgetProtocol.NEXT, ink, enabled = song != null)
            }
        }
    }

    /** The title above all five buttons, in one row around play. */
    @Composable
    private fun LargeLayout(context: Context, song: WidgetSong?, time: ShownTime?, ink: Ink, outline: Outline) {
        val bottomPadding = 14.dp
        val textGap = 10.dp
        val textBottom = outline.height - bottomPadding - LARGE_PLAY - textGap
        val cut = outline.cutInto(textBottom - textHeight(context, time), textBottom)
        Column(GlanceModifier.fillMaxSize().padding(start = 18.dp + cut, top = 16.dp, end = 14.dp + cut, bottom = bottomPadding)) {
            Column(
                verticalAlignment = Alignment.Bottom,
                modifier = GlanceModifier.defaultWeight().fillMaxWidth().padding(bottom = textGap),
            ) {
                SongText(context, song, time, ink)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = GlanceModifier.fillMaxWidth(),
            ) {
                val gap = GlanceModifier.width(10.dp)
                ShuffleButton(context, song, ink)
                Spacer(gap)
                SkipButton(context, R.drawable.ic_skip_previous, R.string.action_previous, WidgetProtocol.PREVIOUS, ink, enabled = song != null)
                Spacer(gap)
                PlayButton(context, song, ink, size = LARGE_PLAY, iconSize = LARGE_PLAY_ICON, progress = time?.fraction)
                Spacer(gap)
                SkipButton(context, R.drawable.ic_skip_next, R.string.action_next, WidgetProtocol.NEXT, ink, enabled = song != null)
                Spacer(gap)
                RepeatButton(context, song, ink)
            }
        }
    }

    /**
     * The circle: previous, play and next across the middle, play at the
     * exact centre; the title above it and shuffle and repeat below. Live
     * playback shows as the progress ring around it (there's no room for a
     * time line above the play button: the circle narrows too fast there).
     */
    @Composable
    private fun CircleLayout(context: Context, song: WidgetSong?, ink: Ink, outline: Outline) {
        val text = CircleText(context, outline.height)
        Column(GlanceModifier.fillMaxSize()) {
            // The two halves around the middle row take equal shares of the
            // rest, so the middle row sits at the centre.
            Column(
                verticalAlignment = Alignment.Bottom,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = GlanceModifier.defaultWeight().fillMaxWidth().padding(bottom = CIRCLE_TITLE_GAP),
            ) {
                // As wide as the circle is at its height.
                Title(context, song, ink, centred = true, modifier = GlanceModifier.padding(horizontal = text.titleInset))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = GlanceModifier.fillMaxWidth().height(LARGE_PLAY),
            ) {
                SkipButton(context, R.drawable.ic_skip_previous, R.string.action_previous, WidgetProtocol.PREVIOUS, ink, enabled = song != null)
                Spacer(GlanceModifier.width(CIRCLE_KEYS_GAP))
                PlayButton(context, song, ink, size = LARGE_PLAY, iconSize = LARGE_PLAY_ICON)
                Spacer(GlanceModifier.width(CIRCLE_KEYS_GAP))
                SkipButton(context, R.drawable.ic_skip_next, R.string.action_next, WidgetProtocol.NEXT, ink, enabled = song != null)
            }
            Row(
                verticalAlignment = Alignment.Top,
                horizontalAlignment = Alignment.CenterHorizontally,
                // Measured to the icons, which sit in the middle of their touch areas.
                modifier = GlanceModifier.defaultWeight().fillMaxWidth().padding(top = CIRCLE_MODES_GAP - (MODE_BUTTON - MODE_ICON) / 2),
            ) {
                ShuffleButton(context, song, ink)
                Spacer(GlanceModifier.width(16.dp))
                RepeatButton(context, song, ink)
            }
        }
    }

    /**
     * The circle's title, placed as [CircleLayout] places it: above the play
     * button at the centre, kept in from the edge as far as the circle is
     * narrower at its height.
     */
    private inner class CircleText(context: Context, private val diameter: Dp) {
        private val outline = Outline(height = diameter, radius = diameter / 2)
        private val titleBottom = diameter / 2 - LARGE_PLAY / 2 - CIRCLE_TITLE_GAP
        private val titleTop = titleBottom - lineHeight(context, TITLE_SIZE)

        val titleInset = CIRCLE_TEXT_MARGIN + outline.cutInto(titleTop, titleBottom)

        /**
         * Whether the circle holds its parts: the title, the farthest from
         * the centre, still has room to be read. (Shuffle and repeat below
         * reach no farther than a title alone above.)
         */
        val fits get() = diameter - titleInset * 2 >= CIRCLE_MIN_TITLE_WIDTH
    }

    /**
     * The title, and under it the artist; with live playback on, the time
     * instead. [lines] 1: the title alone.
     */
    @Composable
    private fun SongText(context: Context, song: WidgetSong?, time: ShownTime?, ink: Ink, lines: Int = 2) {
        Title(context, song, ink)
        if (lines < 2) return
        if (time != null) TimeText(context, time, ink) else Artist(context, song, ink)
    }

    /** How tall [SongText] is. */
    private fun textHeight(context: Context, time: ShownTime?, lines: Int = 2) =
        lineHeight(context, TITLE_SIZE) + if (lines < 2) 0.dp else lineHeight(context, if (time != null) TIME_SIZE else ARTIST_SIZE)

    /** The song's title; with nothing loaded, says so. */
    @Composable
    private fun Title(context: Context, song: WidgetSong?, ink: Ink, centred: Boolean = false, modifier: GlanceModifier = GlanceModifier) {
        Text(
            song?.title?.ifEmpty { null } ?: context.getString(R.string.widget_nothing_playing),
            maxLines = 1,
            style = TextStyle(
                color = ink.text,
                fontSize = TITLE_SIZE.sp,
                fontWeight = FontWeight.Medium,
                textAlign = if (centred) TextAlign.Center else TextAlign.Start,
            ),
            modifier = modifier.fillMaxWidth(),
        )
    }

    /** The song's artist; with nothing loaded, how to start. */
    @Composable
    private fun Artist(context: Context, song: WidgetSong?, ink: Ink) {
        Text(
            song?.artist ?: if (song == null) context.getString(R.string.widget_tap_to_open, context.getString(R.string.app_name)) else context.getString(R.string.unknown_artist),
            maxLines = 1,
            style = TextStyle(color = ink.secondary, fontSize = ARTIST_SIZE.sp),
        )
    }

    /**
     * How far into the song, and its length ("01:23 / 03:45"). While it plays
     * at normal speed, a Chronometer (layout/widget_time) counts on by itself;
     * otherwise (paused, another speed) the time is written as it is at the
     * clock's step, and moves with each step (WidgetClock).
     */
    @Composable
    private fun TimeText(context: Context, shown: ShownTime, ink: Ink) {
        val time = shown.time
        // The same format both ways: the Chronometer's count is its "%s".
        val format = if (time.duration == C.TIME_UNSET) "%s" else "%s / ${DateUtils.formatElapsedTime(time.duration / 1000)}"
        if (time.counting) {
            val views = RemoteViews(context.packageName, R.layout.widget_time).apply {
                // It shows the time since its base: the moment the song was at 0.
                setChronometer(R.id.widget_time, time.readAt - time.position, format, true)
                setTextViewTextSize(R.id.widget_time, TypedValue.COMPLEX_UNIT_SP, TIME_SIZE)
                ink.timeColor?.let { setTextColor(R.id.widget_time, it) }
            }
            // Its own height, as a Text has (a plain view here fills the height it's given).
            AndroidRemoteViews(views, GlanceModifier.fillMaxWidth().wrapContentHeight())
        } else {
            Text(
                format.format(DateUtils.formatElapsedTime(shown.position / 1000)),
                maxLines = 1,
                style = TextStyle(color = ink.secondary, fontSize = TIME_SIZE.sp),
                modifier = GlanceModifier.fillMaxWidth(),
            )
        }
    }

    /**
     * How far into the song, as a ring ([ring]: layout/widget_ring_edge or
     * layout/widget_ring_button) filling the space it's given: the played
     * part from the top, clockwise, over a faint full ring. [color]: its
     * colour when it isn't the theme's (null: the layout's).
     */
    @Composable
    private fun ProgressRing(context: Context, @LayoutRes ring: Int, fraction: Float, @ColorInt color: Int?) {
        val views = RemoteViews(context.packageName, ring).apply {
            // Its image draws as much of the ring as its level says, out of 10000.
            setInt(R.id.widget_ring, "setImageLevel", (fraction * MAX_LEVEL).toInt())
            color?.let { setInt(R.id.widget_ring, "setColorFilter", it) }
        }
        AndroidRemoteViews(views, GlanceModifier.fillMaxSize())
    }

    /** The song's place to show, at [now] (WidgetClock's step). */
    private class ShownTime(val time: WidgetTime, now: Long) {
        val position = time.positionAt(now)

        /** How much of the song has played, 0-1; null while its length is unknown. */
        val fraction = time.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.let { (position.toFloat() / it).coerceIn(0f, 1f) }
    }

    /** [progress]: how far into the song, as a ring on the button's rim (live playback), or null. */
    @Composable
    private fun PlayButton(context: Context, song: WidgetSong?, ink: Ink, size: Dp, iconSize: Dp, progress: Float? = null) {
        val playing = song?.playing == true
        Box(
            contentAlignment = Alignment.Center,
            modifier = GlanceModifier
                .size(size)
                .background(ImageProvider(R.drawable.widget_circle), colorFilter = ColorFilter.tint(ink.button))
                // The player's own play/pause, not the one drawn: a drawing
                // that is behind never sends the wrong one.
                .clickable(mediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)),
        ) {
            progress?.let { ProgressRing(context, R.layout.widget_ring_button, it, ink.onButtonColor) }
            Image(
                provider = ImageProvider(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                contentDescription = context.getString(if (playing) R.string.action_pause else R.string.action_play),
                colorFilter = ColorFilter.tint(ink.onButton),
                modifier = GlanceModifier.size(iconSize),
            )
        }
    }

    /**
     * Previous or next; [enabled] false (nothing loaded, so no list to move
     * through): dimmed, and a press opens the app as the widget does.
     */
    @Composable
    private fun SkipButton(context: Context, @DrawableRes icon: Int, label: Int, command: SessionCommand, ink: Ink, enabled: Boolean) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = GlanceModifier.size(SKIP_BUTTON).run { if (enabled) clickable(playerCommand(command)) else this },
        ) {
            Image(
                provider = ImageProvider(icon),
                contentDescription = context.getString(label),
                colorFilter = ColorFilter.tint(ink.text),
                alpha = if (enabled) 1f else DISABLED_ALPHA,
                modifier = GlanceModifier.size(24.dp),
            )
        }
    }

    @Composable
    private fun ShuffleButton(context: Context, song: WidgetSong?, ink: Ink) {
        val on = song?.shuffle == true
        ModeButton(
            icon = R.drawable.ic_shuffle,
            label = context.getString(if (on) R.string.playback_shuffle_turn_off else R.string.playback_shuffle_turn_on),
            command = if (on) MediaButtons.SHUFFLE_OFF else MediaButtons.SHUFFLE_ON,
            on = on,
            ink = ink,
        )
    }

    @Composable
    private fun RepeatButton(context: Context, song: WidgetSong?, ink: Ink) {
        val mode = song?.repeatMode ?: Player.REPEAT_MODE_OFF
        ModeButton(
            icon = if (mode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
            // Says what a press does, as the lock screen's button does.
            label = context.getString(
                when (nextRepeatMode(mode)) {
                    Player.REPEAT_MODE_ONE -> R.string.playback_repeat_this_song
                    Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
                    else -> R.string.playback_repeat_turn_off
                },
            ),
            command = MediaButtons.REPEAT,
            on = mode != Player.REPEAT_MODE_OFF,
            ink = ink,
        )
    }

    /**
     * Shuffle or repeat: smaller than the main buttons, with a dot under it
     * while on. The icon is centred like the other buttons' icons; the dot
     * sits over the button's lower edge, so it never moves the icon.
     */
    @Composable
    private fun ModeButton(@DrawableRes icon: Int, label: String, command: SessionCommand, on: Boolean, ink: Ink) {
        val color = if (on) ink.active else ink.inactive
        Box(
            contentAlignment = Alignment.Center,
            modifier = GlanceModifier
                .size(MODE_BUTTON)
                .clickable(playerCommand(command)),
        ) {
            Image(
                provider = ImageProvider(icon),
                contentDescription = label,
                colorFilter = ColorFilter.tint(color),
                modifier = GlanceModifier.size(MODE_ICON),
            )
            if (on) {
                Box(contentAlignment = Alignment.BottomCenter, modifier = GlanceModifier.fillMaxSize().padding(bottom = 3.dp)) {
                    Image(
                        provider = ImageProvider(R.drawable.widget_circle),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(color),
                        modifier = GlanceModifier.size(4.dp),
                    )
                }
            }
        }
    }

    /** A press sending the service [command], through [PlayerCommand]. */
    private fun playerCommand(command: SessionCommand): Action =
        actionRunCallback<PlayerCommand>(actionParametersOf(PlayerCommand.ACTION to command.customAction))

    /** A media-button press, as a headset button sends it (see [mediaButton]). */
    private fun mediaKey(context: Context, keyCode: Int): Action = actionSendBroadcast(mediaButton(context, keyCode))

    /**
     * A media-button press for Media3's receiver. The data uri differs per
     * key only so Android keeps the buttons' PendingIntents apart (it ignores
     * extras when telling them apart).
     */
    @OptIn(UnstableApi::class)
    private fun mediaButton(context: Context, keyCode: Int) =
        Intent(Intent.ACTION_MEDIA_BUTTON)
            .setComponent(ComponentName(context, MediaButtonReceiver::class.java))
            .setData("audioplay://widget/key/$keyCode".toUri())
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))

    /**
     * The cover, in normal memory (widgets can't use GPU-only bitmaps), cut
     * to the widget's [shape] (width to height) as the background shows it
     * (cropped to fill, see Background), its longer side at most
     * [ART_MAX_PX]: sharp enough to fill the widget, and only the part shown
     * is sent. The whole picture goes to the launcher at each redraw (every
     * second with live playback), so a 4 x 1 row sends a quarter of the
     * square cover instead of all of it.
     */
    private suspend fun loadArt(context: Context, art: SongArt, cut: Cut): Bitmap? {
        val shape = cut.shape
        val width = if (shape >= 1f) ART_MAX_PX else (ART_MAX_PX * shape).roundToInt().coerceAtLeast(1)
        val height = if (shape >= 1f) (ART_MAX_PX / shape).roundToInt().coerceAtLeast(1) else ART_MAX_PX
        val request = ImageRequest.Builder(context)
            .data(art)
            .size(width, height)
            .scale(Scale.FILL)
            .allowHardware(false)
            .build()
        val bitmap = SingletonImageLoader.get(context).execute(request).image?.toBitmap() ?: return null
        val cropped = cropToFill(bitmap, width, height)
        return if (cut.corner > 0f) rounded(cropped, cut.corner * cropped.width) else cropped
    }

    /** [source] with its corners rounded to [radius] pixels: outside them, see-through. */
    private fun rounded(source: Bitmap, radius: Float): Bitmap {
        val out = createBitmap(source.width, source.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        Canvas(out).drawRoundRect(0f, 0f, source.width.toFloat(), source.height.toFloat(), radius, radius, paint)
        return out
    }

    /**
     * The middle of [source] in the shape of [width] x [height], scaled down
     * to it (never up: a smaller cover keeps its own size). A new bitmap:
     * the source belongs to the image cache.
     */
    private fun cropToFill(source: Bitmap, width: Int, height: Int): Bitmap {
        val scale = max(width / source.width.toFloat(), height / source.height.toFloat())
        val cropWidth = (width / scale).roundToInt().coerceIn(1, source.width)
        val cropHeight = (height / scale).roundToInt().coerceIn(1, source.height)
        val matrix = if (scale < 1f) Matrix().apply { setScale(scale, scale) } else null
        return Bitmap.createBitmap(
            source,
            (source.width - cropWidth) / 2,
            (source.height - cropHeight) / 2,
            cropWidth,
            cropHeight,
            matrix,
            /* filter = */ true,
        )
    }

    /**
     * The colours of the text and buttons: white over a cover (always under
     * the dark shade) with the cover's accent (see [CoverAccent]; the
     * theme's when the cover has no colour of its own, greys only), the
     * theme's own colours otherwise.
     */
    private class Ink(
        /** The play button's fill, and its icon. */
        val button: ColorProvider,
        val onButton: ColorProvider,
        val text: ColorProvider,
        val secondary: ColorProvider,
        /** Shuffle or repeat while off. */
        val inactive: ColorProvider,
        /** Shuffle or repeat while on. */
        val active: ColorProvider,
        /**
         * The live time's colour when it isn't the theme's. (The counting
         * time is a plain view, not Glance's: its layout has the theme's.)
         */
        @ColorInt val timeColor: Int?,
        /** The circle's edge ring's colour when it isn't the theme's primary (a plain view too). */
        @ColorInt val edgeRingColor: Int?,
        /** [onButton] as a plain view's colour (the play button's ring), when it isn't the theme's. */
        @ColorInt val onButtonColor: Int?,
    ) {
        companion object {
            private val secondaryOnCover = Color.White.copy(alpha = 0.8f)

            @Composable
            fun onCover(accent: CoverAccent?) = Ink(
                button = accent?.let { ColorProvider(it.button) } ?: GlanceTheme.colors.primary,
                onButton = accent?.let { ColorProvider(it.onButton) } ?: GlanceTheme.colors.onPrimary,
                text = ColorProvider(Color.White),
                secondary = ColorProvider(secondaryOnCover),
                inactive = ColorProvider(Color.White.copy(alpha = 0.6f)),
                active = ColorProvider(accent?.button ?: Color.White),
                timeColor = secondaryOnCover.toArgb(),
                edgeRingColor = (accent?.button ?: Color.White).toArgb(),
                onButtonColor = accent?.onButton?.toArgb(),
            )

            @Composable
            fun onTheme() = Ink(
                button = GlanceTheme.colors.primary,
                onButton = GlanceTheme.colors.onPrimary,
                text = GlanceTheme.colors.onSurface,
                secondary = GlanceTheme.colors.onSurfaceVariant,
                inactive = GlanceTheme.colors.onSurfaceVariant,
                active = GlanceTheme.colors.primary,
                timeColor = null,
                edgeRingColor = null,
                onButtonColor = null,
            )
        }
    }

    /** The widget's layouts by its size; [example]: the smallest size each is drawn at. */
    private enum class Layout(val example: DpSize, val tall: Boolean) {
        /** One cell tall, too narrow for shuffle and repeat (2 x 1, 3 x 1). */
        NARROW(DpSize(140.dp, 40.dp), tall = false),

        /** One cell tall, wide enough for all five buttons beside the title. */
        ROW(DpSize(ROW_MIN_WIDTH, 40.dp), tall = false),

        /** Two cells tall or more, too narrow for five buttons in a row (2 x 2). */
        SQUARE(DpSize(140.dp, TALL_MIN_HEIGHT), tall = true),

        /** Two cells tall or more, and wide enough for the five buttons in a row (4 x 2). */
        LARGE(DpSize(ROW_MIN_WIDTH, TALL_MIN_HEIGHT), tall = true);

        companion object {
            fun of(size: DpSize) = when {
                size.height < TALL_MIN_HEIGHT -> if (size.width >= ROW_MIN_WIDTH) ROW else NARROW
                size.width >= ROW_MIN_WIDTH -> LARGE
                else -> SQUARE
            }
        }
    }

    /**
     * The widget's outline: [height] tall, its corners rounded by [radius]
     * (half the height for a pill or the circle).
     */
    private class Outline(val height: Dp, val radius: Dp) {
        /**
         * How far the rounded corners cut in from the sides across a band of
         * the widget, from [top] to [bottom] (from the widget's top): how far
         * text in it must move in to be whole.
         */
        fun cutInto(top: Dp, bottom: Dp): Dp {
            // The band's nearest point to the top or bottom edge.
            val fromEdge = min(top, height - bottom).coerceAtLeast(0.dp)
            if (fromEdge >= radius) return 0.dp
            val r = radius.value
            val rise = r - fromEdge.value
            return (r - sqrt(r * r - rise * rise)).dp
        }
    }

    /**
     * How tall a line of text of [sp] is, measured with the system font as a
     * widget's text draws it (TextView's line, with its font padding).
     */
    private fun lineHeight(context: Context, sp: Float): Dp {
        val metrics = context.resources.displayMetrics
        val paint = TextPaint().apply { textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics) }
        val font = paint.fontMetricsInt
        return ((font.bottom - font.top) / metrics.density).dp
    }
}

/**
 * The widget's colours, as the app's (see appColorScheme): the phone's own on
 * Android 12+, else the app's own blue. values/widget_colors has the same
 * for the widget's plain views.
 */
private val WidgetColors =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) DynamicThemeColorProviders
    else ColorProviders(light = LightColors, dark = DarkColors)

/** Room for the title beside shuffle, previous, play, next and repeat. */
private val ROW_MIN_WIDTH = 300.dp

/** Taller than one cell on any launcher: two cells tall. */
private val TALL_MIN_HEIGHT = 130.dp

/**
 * Round is a pill from this width-to-height on (4 x 1, 4 x 2), a circle
 * below it (2 x 2, 4 x 3). Halfway between a square and a pill whose ends
 * are a whole circle between them: below it, a pill's straight middle is
 * shorter than its ends and it looks like a squashed circle.
 */
private const val PILL_MIN_RATIO = 1.5f

/** The cover's longer side, in pixels (see loadArt). */
private const val ART_MAX_PX = 512

/** The least room for the title in the circle (about ten letters); smaller circles aren't drawn. */
private val CIRCLE_MIN_TITLE_WIDTH = 96.dp

/** The corners when the widget isn't round. The same in the fill and shade drawables (before Android 12). */
private val CORNER_RADIUS = 24.dp

/** The play button in the two-cell layouts, and its icon. */
private val LARGE_PLAY = 52.dp
private val LARGE_PLAY_ICON = 26.dp

/** A button that can't act now: Material's opacity for disabled content. */
private const val DISABLED_ALPHA = 0.38f

/** Shuffle's and repeat's touch area, and their icons. */
private val MODE_BUTTON = 40.dp
private val MODE_ICON = 20.dp

/** Previous's and next's touch area. */
private val SKIP_BUTTON = 40.dp

/** The play button in the one-cell layouts, and its icon. */
private val ROW_PLAY = 46.dp
private val ROW_PLAY_ICON = 24.dp

/** In the row: before its text (and the outline's cut), and after the last button. */
private val ROW_START = 18.dp
private val ROW_END = 8.dp

/** Previous, play and next side by side. */
private val ROW_KEYS = SKIP_BUTTON * 2 + ROW_PLAY

/** The room the 4 x 1 row leaves its text at its narrowest: the least that's worth showing beside the buttons. */
private val ROW_MIN_TEXT = ROW_MIN_WIDTH - ROW_START - ROW_END - ROW_KEYS - MODE_BUTTON * 2

/** The stacked layouts' (the square's) padding above and below, and from the text to the buttons. */
private val STACK_TOP = 10.dp
private val STACK_BOTTOM = 12.dp
private val STACK_TEXT_GAP = 8.dp

/**
 * In the circle, from the play button: to the title above it, to the shuffle
 * and repeat icons below it, and to previous and next beside it.
 */
private val CIRCLE_TITLE_GAP = 16.dp
private val CIRCLE_MODES_GAP = 16.dp
private val CIRCLE_KEYS_GAP = 10.dp

/** In the circle: the least room between its text and its edge. */
private val CIRCLE_TEXT_MARGIN = 8.dp

private const val TITLE_SIZE = 15f
private const val ARTIST_SIZE = 13f
private const val TIME_SIZE = 13f

/** A drawable's whole level: a progress ring drawn all the way round. */
private const val MAX_LEVEL = 10_000

/**
 * A previous, next, shuffle or repeat press: sends the service its command
 * (WidgetProtocol, MediaButtons), starting it if it isn't running. The
 * service applies it once the saved queue has loaded, then redraws the widget.
 */
class PlayerCommand : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val action = parameters[ACTION] ?: return
        sendCommand(context, SessionCommand(action, Bundle.EMPTY))
    }

    companion object {
        val ACTION = ActionParameters.Key<String>("action")
    }
}

/** Android's entry point for the widget (declared in the manifest). */
class PlayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PlayerWidget()

    // Widgets added (their first update) or removed: see WidgetClock.
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetClock.widgetsChanged()
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        WidgetClock.widgetsChanged()
    }
}

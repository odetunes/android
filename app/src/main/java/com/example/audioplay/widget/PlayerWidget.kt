package com.example.audioplay.widget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.example.audioplay.MainActivity
import com.example.audioplay.R
import com.example.audioplay.data.SongArt

/**
 * The home-screen widget: cover, title and artist, and previous /
 * play-pause / next. Tapping the cover or title opens the app.
 *
 * Glance lets it be written like Compose, but it isn't drawn by the app: it
 * becomes RemoteViews, a description the launcher draws in its own process.
 * So it can't hold live player state; the playback service writes what to
 * show (WidgetState) and asks for a redraw when it changes.
 *
 * The buttons send media-button presses to Media3's MediaButtonReceiver, the
 * same path a headset button takes. That works with the app closed: Play
 * starts the service and resumes the saved queue (playback resumption).
 */
class PlayerWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Loaded before drawing: Glance content can't wait for images.
        val song = WidgetState.read(context)
        val art = song?.uri?.let { loadArt(context, song.key, it) }
        provideContent {
            GlanceTheme { Content(context, song, art) }
        }
    }

    @Composable
    private fun Content(context: Context, song: WidgetSong?, art: Bitmap?) {
        val openApp = actionStartActivity<MainActivity>()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(16.dp)
                .padding(8.dp),
        ) {
            val cover = if (art != null) ImageProvider(art) else ImageProvider(R.drawable.ic_music_note)
            Box(
                contentAlignment = Alignment.Center,
                modifier = GlanceModifier
                    .size(48.dp)
                    .cornerRadius(8.dp)
                    .background(GlanceTheme.colors.secondaryContainer)
                    .clickable(openApp),
            ) {
                Image(
                    provider = cover,
                    contentDescription = null,
                    colorFilter = if (art == null) ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer) else null,
                    modifier = GlanceModifier.size(if (art != null) 48.dp else 28.dp),
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight().clickable(openApp)) {
                Text(
                    song?.title?.ifEmpty { null } ?: context.getString(R.string.widget_nothing_playing),
                    maxLines = 1,
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                )
                Text(
                    song?.artist ?: if (song == null) context.getString(R.string.widget_tap_to_open, context.getString(R.string.app_name)) else context.getString(R.string.unknown_artist),
                    maxLines = 1,
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                )
            }
            Control(context, R.drawable.ic_skip_previous, context.getString(R.string.action_previous), KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            if (song?.playing == true) {
                Control(context, R.drawable.ic_pause, context.getString(R.string.action_pause), KeyEvent.KEYCODE_MEDIA_PAUSE)
            } else {
                Control(context, R.drawable.ic_play, context.getString(R.string.action_play), KeyEvent.KEYCODE_MEDIA_PLAY)
            }
            Control(context, R.drawable.ic_skip_next, context.getString(R.string.action_next), KeyEvent.KEYCODE_MEDIA_NEXT)
        }
    }

    @Composable
    private fun Control(context: Context, icon: Int, label: String, keyCode: Int) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = GlanceModifier
                .size(44.dp)
                .cornerRadius(22.dp)
                .clickable(actionSendBroadcast(mediaButton(context, keyCode))),
        ) {
            Image(
                provider = ImageProvider(icon),
                contentDescription = label,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface),
                modifier = GlanceModifier.size(28.dp),
            )
        }
    }

    /**
     * A media-button press for Media3's receiver. The data uri differs per
     * key only so Android keeps the three buttons' PendingIntents apart
     * (it ignores extras when telling them apart).
     */
    @OptIn(UnstableApi::class)
    private fun mediaButton(context: Context, keyCode: Int) =
        Intent(Intent.ACTION_MEDIA_BUTTON)
            .setComponent(ComponentName(context, MediaButtonReceiver::class.java))
            .setData("audioplay://widget/key/$keyCode".toUri())
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))

    /** The cover, small and in normal memory (widgets can't use GPU-only bitmaps). */
    private suspend fun loadArt(context: Context, key: String, uri: android.net.Uri): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(SongArt(key, uri))
            .size(192)
            .allowHardware(false)
            .build()
        return SingletonImageLoader.get(context).execute(request).image?.toBitmap()
    }
}

/** Android's entry point for the widget (declared in the manifest). */
class PlayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PlayerWidget()
}

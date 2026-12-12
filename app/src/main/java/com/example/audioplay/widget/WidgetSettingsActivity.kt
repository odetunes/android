package com.example.audioplay.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.runComposition
import androidx.lifecycle.lifecycleScope
import com.example.audioplay.R
import com.example.audioplay.ui.common.CenteredListItem
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.ValueSlider
import com.example.audioplay.ui.settings.SwitchRow
import com.example.audioplay.ui.theme.AudioPlayTheme
import com.example.audioplay.ui.theme.ThemePreference
import java.text.NumberFormat
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * One widget's settings ([WidgetLook]): Android opens it when the widget is
 * added, and from the widget's long-press menu. The widget itself is drawn
 * at the top, at its size on the home screen, and follows every change.
 *
 * Done saves and redraws the widget. Leaving any other way changes nothing;
 * while adding, it cancels the add (Android's rule for a widget's settings
 * screen: the result says whether to place it).
 */
class WidgetSettingsActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ThemePreference.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_CANCELED, result(widgetId))
        // Only this app's widgets: the screen is open to other apps (launchers
        // start it), so any number may arrive, or one already removed.
        val owner = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider?.packageName
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || owner != packageName) {
            finish()
            return
        }
        val glanceId = GlanceAppWidgetManager(this).getGlanceIdBy(widgetId)
        enableEdgeToEdge()
        setContent {
            AudioPlayTheme {
                WidgetSettingsScreen(
                    widgetId = widgetId,
                    glanceId = glanceId,
                    onBack = ::finish,
                    onDone = { look -> save(widgetId, glanceId, look) },
                )
            }
        }
    }

    private fun save(widgetId: Int, glanceId: GlanceId, look: WidgetLook) {
        lifecycleScope.launch {
            WidgetLook.write(this@WidgetSettingsActivity, glanceId, look)
            PlayerWidget().update(this@WidgetSettingsActivity, glanceId)
            setResult(RESULT_OK, result(widgetId))
            finish()
        }
    }

    private fun result(widgetId: Int) = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
}

@Composable
private fun WidgetSettingsScreen(widgetId: Int, glanceId: GlanceId, onBack: () -> Unit, onDone: (WidgetLook) -> Unit) {
    val context = LocalContext.current
    // The settings being chosen: the widget's saved ones to start with, and
    // kept through a rotation.
    var look by rememberSaveable(stateSaver = LookSaver) { mutableStateOf<WidgetLook?>(null) }
    LaunchedEffect(Unit) {
        if (look == null) look = WidgetLook.read(context, glanceId)
    }
    Scaffold(
        topBar = { DetailTopBar(stringResource(R.string.widget_settings_title), null, onBack) },
        bottomBar = {
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                Button(onClick = { look?.let(onDone) }, enabled = look != null) { Text(stringResource(R.string.action_done)) }
            }
        },
    ) { padding ->
        val current = look ?: return@Scaffold
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            Preview(widgetId, glanceId, current)
            BackgroundRow(current.opacity) { look = current.copy(opacity = it) }
            if (WidgetLook.canBeRound) ShapeRow(current.round) { look = current.copy(round = it) }
            SwitchRow(
                title = stringResource(R.string.widget_settings_live_playback),
                summary = stringResource(R.string.widget_settings_live_playback_summary),
                icon = R.drawable.ic_live_playback,
                checked = current.livePlayback,
                onCheckedChange = { look = current.copy(livePlayback = it) },
            )
        }
    }
}

private val LookSaver = listSaver<WidgetLook?, Any>(
    save = { look -> look?.run { listOf(opacity, round, livePlayback) }.orEmpty() },
    restore = { saved -> WidgetLook(opacity = saved[0] as Int, round = saved[1] as Boolean, livePlayback = saved[2] as Boolean) },
)

/**
 * The widget as it will look: drawn by the widget's own code (Glance) for
 * its size on the home screen, with what's playing, over a background like a
 * wallpaper. Only a picture: its buttons don't respond here.
 */
@OptIn(ExperimentalGlanceApi::class)
@Composable
private fun Preview(widgetId: Int, glanceId: GlanceId, look: WidgetLook) {
    val context = LocalContext.current
    val manager = remember { AppWidgetManager.getInstance(context) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val size = remember(landscape) { widgetSize(context, manager, widgetId, landscape) }
    // Drawn again with each change of settings, and as the song changes.
    val views by produceState<RemoteViews?>(null, look, size) {
        val state = mutablePreferencesOf().also(look::writeTo)
        PlayerWidget()
            .runComposition(context, glanceId, options = manager.getAppWidgetOptions(widgetId), sizes = listOf(size), state = state)
            .collect { value = it }
    }
    val description = stringResource(R.string.widget_settings_preview)
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer)))
            .padding(24.dp)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        // Smaller where the widget is wider than the screen (a tablet's).
        val scale = (maxWidth / size.width).coerceAtMost(1f)
        Box(Modifier.size(size.width * scale, size.height * scale), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { FrameLayout(it).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS } },
                update = { frame ->
                    frame.removeAllViews()
                    views?.let { frame.addView(it.apply(frame.context, frame)) }
                },
                modifier = Modifier
                    .requiredSize(size.width, size.height)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
            )
            // Takes every touch, so the widget's buttons don't play or open the app.
            Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
        }
    }
}

/**
 * The widget's size on the home screen, as its launcher reports it: the
 * width and height it has in this orientation, or its size from the widget
 * list before the launcher has reported one.
 */
private fun widgetSize(context: Context, manager: AppWidgetManager, widgetId: Int, landscape: Boolean): DpSize {
    val options = manager.getAppWidgetOptions(widgetId)
    // Launchers report the narrowest and tallest (portrait) and widest and
    // shortest (landscape) of the sizes the widget takes.
    val width = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
    val height = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
    if (width > 0 && height > 0) return DpSize(width.dp, height.dp)
    // The widget's own size as declared; removed while this screen is open,
    // the app's widget's (the same declaration).
    val info = manager.getAppWidgetInfo(widgetId)
        ?: manager.installedProviders.first { it.provider.packageName == context.packageName }
    val density = context.resources.displayMetrics.density
    return DpSize((info.minWidth / density).dp, (info.minHeight / density).dp)
}

@Composable
private fun BackgroundRow(opacity: Int, onChange: (Int) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val percent = remember(locale) { NumberFormat.getPercentInstance(locale) }
    // The same kind of row as the switch below (SwitchRow).
    CenteredListItem(
        leadingContent = { Icon(painterResource(R.drawable.ic_opacity), contentDescription = null) },
        supportingContent = {
            Column {
                Text(stringResource(R.string.widget_settings_background_summary))
                ValueSlider(
                    value = opacity.toFloat(),
                    onValueChange = { onChange(it.roundToInt()) },
                    valueRange = 0f..100f,
                    // 10% apart: 0, 10, ... 100.
                    steps = 9,
                )
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.widget_settings_background), Modifier.weight(1f))
            Text(percent.format(opacity / 100.0), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ShapeRow(round: Boolean, onChange: (Boolean) -> Unit) {
    CenteredListItem(
        leadingContent = { Icon(painterResource(R.drawable.ic_shape), contentDescription = null) },
        supportingContent = {
            Column {
                Text(stringResource(R.string.widget_settings_shape_summary))
                SingleChoiceSegmentedButtonRow(Modifier.padding(top = 8.dp)) {
                    listOf(false to R.string.widget_shape_rounded, true to R.string.widget_shape_round).forEachIndexed { i, (value, label) ->
                        SegmentedButton(
                            selected = round == value,
                            onClick = { onChange(value) },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                        ) { Text(stringResource(label)) }
                    }
                }
            }
        },
    ) { Text(stringResource(R.string.widget_settings_shape)) }
}

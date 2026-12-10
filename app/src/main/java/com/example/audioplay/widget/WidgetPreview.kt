package com.example.audioplay.widget

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * The widget's picture in the launcher's widget list on Android 15+, drawn
 * from the widget itself (PlayerWidget.providePreview). Android 12-14 use
 * the previewLayout in player_widget_info instead.
 *
 * Android keeps the picture as it was drawn, text included, so it is sent
 * again when the app version or the app's language changes. The last one
 * sent is remembered, so nothing else sends it again.
 *
 * Android limits how often an app may send one. When it refuses, a retry
 * runs an hour later (WorkManager, so it runs even if the app is closed),
 * and again with longer waits until Android accepts.
 */
object WidgetPreview {

    private const val FILE = "widget_preview"
    private const val SENT = "sent"
    private const val RETRY = "widget_preview_retry"

    private val sends = Dispatchers.Default.limitedParallelism(1)

    /** Sends the picture if this app version and language haven't sent one yet. */
    fun refresh(context: Context, scope: CoroutineScope) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val app = context.applicationContext
        scope.launch(sends) {
            if (!send(app)) retryLater(app)
        }
    }

    /** @return false if Android refused it for now (sent too often). */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private suspend fun send(app: Context): Boolean {
        val version = app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode
        val current = "$version ${app.resources.configuration.locales.toLanguageTags()}"
        val prefs = app.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (prefs.getString(SENT, null) == current) return true
        val result = GlanceAppWidgetManager(app).setWidgetPreviews(PlayerWidgetReceiver::class)
        if (result != GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS) return false
        prefs.edit { putString(SENT, current) }
        return true
    }

    /**
     * One retry, an hour on. A retry already waiting is kept: it sends
     * whatever the version and language are when it runs.
     */
    private fun retryLater(app: Context) {
        val request = OneTimeWorkRequestBuilder<Retry>()
            .setInitialDelay(1, TimeUnit.HOURS)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(RETRY, ExistingWorkPolicy.KEEP, request)
    }

    /** The retry job. Refused again: WorkManager runs it later, waiting an hour longer each time. */
    class Retry(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return Result.success()
            val sent = withContext(sends) { send(applicationContext) }
            return if (sent) Result.success() else Result.retry()
        }
    }
}

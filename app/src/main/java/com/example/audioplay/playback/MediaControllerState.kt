package com.example.audioplay.playback

import android.content.ComponentName
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

/**
 * Connects to [PlaybackService] while the screen is started, and disconnects
 * when it stops. Returns null until connected.
 *
 * Disconnecting on stop matters: a connected controller keeps the service
 * bound, and a bound service is never stopped, even after playback ends.
 */
@Composable
fun rememberMediaController(): MediaController? {
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }

    LifecycleStartEffect(Unit) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                // The future is cancelled if we stop before it connects.
                if (!future.isCancelled) controller = runCatching { future.get() }.getOrNull()
            },
            ContextCompat.getMainExecutor(context),
        )
        onStopOrDispose {
            controller = null
            MediaController.releaseFuture(future)
        }
    }
    return controller
}

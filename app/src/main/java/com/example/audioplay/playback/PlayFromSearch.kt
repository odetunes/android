package com.example.audioplay.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

/**
 * "Play … on Ode Tunes" said to the phone's assistant: Android opens the app
 * with the words (MEDIA_PLAY_FROM_SEARCH). Handed to the playback service as
 * a search to play, the same way Android Auto's voice requests arrive (see
 * PlaybackService.resolve); the controller lets go once it's sent.
 */
fun playFromSearch(context: Context, query: String) {
    val app = context.applicationContext
    val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
    val future = MediaController.Builder(app, token).buildAsync()
    future.addListener(
        {
            val controller = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller.setMediaItem(
                MediaItem.Builder()
                    .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(query).build())
                    .build(),
            )
            controller.prepare()
            controller.play()
            MediaController.releaseFuture(future)
        },
        ContextCompat.getMainExecutor(app),
    )
}

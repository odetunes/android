package com.example.audioplay.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken

/**
 * "Play … on Ode Tunes" said to the phone's assistant: Android opens the app
 * with the words (MEDIA_PLAY_FROM_SEARCH). Handed to the playback service as
 * one request (see [SearchProtocol]); the controller lets go once it's sent.
 */
fun playFromSearch(context: Context, query: String) {
    val app = context.applicationContext
    val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
    val future = MediaController.Builder(app, token).buildAsync()
    future.addListener(
        {
            val controller = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller.sendCustomCommand(SearchProtocol.PLAY, Bundle().apply { putString(SearchProtocol.ARG_QUERY, query) })
            MediaController.releaseFuture(future)
        },
        ContextCompat.getMainExecutor(app),
    )
}

/**
 * Play a search's matches, as one request: the service loads and plays them
 * only if there are any, the way Android Auto's voice requests arrive in one
 * piece (see PlaybackService.resolve). Sent as separate set, prepare and play
 * calls instead, a search with no match would refuse the set but still play
 * whatever was there.
 */
internal object SearchProtocol {
    val PLAY = SessionCommand("com.example.audioplay.SEARCH_PLAY", Bundle.EMPTY)

    const val ARG_QUERY = "query"
}

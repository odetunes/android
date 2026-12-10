package com.example.audioplay.playback

import android.content.Context
import android.os.Bundle
import androidx.media3.session.SessionCommand
import com.example.audioplay.AudioPlayApp
import kotlinx.coroutines.launch

/**
 * "Play … on Ode Tunes" said to the phone's assistant: Android opens the app
 * with the words (MEDIA_PLAY_FROM_SEARCH). Handed to the playback service as
 * one request (see [SearchProtocol]). Sent from the app's scope, so it still
 * arrives if the screen closes first.
 */
fun playFromSearch(context: Context, query: String) {
    val app = context.applicationContext as AudioPlayApp
    app.appScope.launch {
        sendCommand(app, SearchProtocol.PLAY, Bundle().apply { putString(SearchProtocol.ARG_QUERY, query) })
    }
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

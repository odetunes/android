package com.example.audioplay.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand

/**
 * The widget's previous and next, to the service. Sent as commands, not
 * media-button presses: on Android 8+ Media3's MediaButtonReceiver passes on
 * only play keys (other keys could start the service without it ever
 * playing, which Android punishes). The service applies them once the saved
 * queue has loaded, so they work with the app closed too.
 */
internal object WidgetProtocol {
    val PREVIOUS = SessionCommand("com.example.audioplay.WIDGET_PREVIOUS", Bundle.EMPTY)
    val NEXT = SessionCommand("com.example.audioplay.WIDGET_NEXT", Bundle.EMPTY)

    val commands = listOf(PREVIOUS, NEXT)
}

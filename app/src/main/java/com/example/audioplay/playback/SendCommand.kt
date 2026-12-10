package com.example.audioplay.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Sends one [command] to the playback service from outside the app's
 * screens (the assistant's "play …", the widget's buttons): connects, sends,
 * waits for the service's answer, and lets go. Starts the service if it
 * isn't running. Does nothing if the service refuses the connection.
 */
suspend fun sendCommand(context: Context, command: SessionCommand, args: Bundle = Bundle.EMPTY) {
    val app = context.applicationContext
    // A controller is used on the thread it was built on: the main one here.
    withContext(Dispatchers.Main) {
        val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
        try {
            suspendCancellableCoroutine { done -> future.addListener({ done.resumeWith(Result.success(Unit)) }, Runnable::run) }
            future.connectedOrNull()?.sendCustomCommand(command, args)?.await()
        } finally {
            MediaController.releaseFuture(future)
        }
    }
}

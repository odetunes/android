package com.example.audioplay

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.audioplay.playback.playFromSearch
import com.example.audioplay.ui.AppShell
import com.example.audioplay.ui.theme.AudioPlayTheme
import com.example.audioplay.ui.theme.ThemePreference

class MainActivity : ComponentActivity() {

    /** Before Android 12, the app's light/dark choice is applied here (see ThemePreference). */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ThemePreference.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AudioPlayTheme {
                AppShell()
            }
        }
        // Not again after a rotation: the request was handled when it came.
        if (savedInstanceState == null) handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** "Play … on Ode Tunes" from the phone's assistant (see playFromSearch). */
    private fun handle(intent: Intent?) {
        if (intent?.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            playFromSearch(this, intent.getStringExtra(SearchManager.QUERY).orEmpty())
        }
    }
}

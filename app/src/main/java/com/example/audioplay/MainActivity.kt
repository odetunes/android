package com.example.audioplay

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
    }
}

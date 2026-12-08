package com.example.audioplay

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import com.example.audioplay.data.SongArtFetcher
import com.example.audioplay.ui.library.LibraryScreen
import com.example.audioplay.ui.theme.AudioPlayTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // One app-wide image loader that knows how to load song artwork.
            setSingletonImageLoaderFactory { context ->
                ImageLoader.Builder(context)
                    .components {
                        add(SongArtFetcher.Factory())
                        add(SongArtFetcher.Key())
                    }
                    .build()
            }
            AudioPlayTheme {
                LibraryScreen()
            }
        }
    }
}

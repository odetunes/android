package com.example.audioplay

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.media3.common.C
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import com.example.audioplay.data.SongArtFetcher
import com.example.audioplay.playback.rememberMediaController
import com.example.audioplay.playback.toMediaItem
import com.example.audioplay.ui.library.LibraryScreen
import com.example.audioplay.ui.player.MiniPlayer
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
                val controller = rememberMediaController()

                // App shell: the bottom area will hold the mini player and the tabs.
                Scaffold(
                    bottomBar = { controller?.let { MiniPlayer(it) } },
                ) { padding ->
                    LibraryScreen(
                        onPlay = { songs, index ->
                            controller?.run {
                                setMediaItems(songs.map { it.toMediaItem() }, index, C.TIME_UNSET)
                                prepare()
                                play()
                            }
                        },
                        // consumeWindowInsets: the shell already made room for
                        // the system bars, so the screen inside must not add it again.
                        modifier = Modifier
                            .padding(padding)
                            .consumeWindowInsets(padding),
                    )
                }
            }
        }
    }
}

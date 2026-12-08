package com.example.audioplay.ui.library

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongArt

/** Android 13 split storage access per media type; older versions use one permission. */
private val AUDIO_PERMISSION =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    /** Play [songs] as the queue, starting at [index]. */
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Re-check on every resume: the user may have granted or revoked access in
    // system Settings while the app was in the background.
    LifecycleResumeEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, AUDIO_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
        viewModel.onPermissionChecked(granted)
        onPauseOrDispose { }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    val count = (state as? LibraryState.Ready)?.songs?.size
                    Text(if (count != null) "Library · $count" else "Library")
                },
            )
        },
    ) { innerPadding ->
        when (val s = state) {
            LibraryState.Loading -> Centered(innerPadding) { CircularProgressIndicator() }
            LibraryState.NeedsPermission -> PermissionPrompt(innerPadding, viewModel::onPermissionChecked)
            is LibraryState.Ready ->
                if (s.songs.isEmpty()) {
                    Centered(innerPadding) {
                        Text("No music found on this device.", textAlign = TextAlign.Center)
                    }
                } else {
                    SongList(s.songs, innerPadding, onPlay)
                }
        }
    }
}

@Composable
private fun PermissionPrompt(padding: PaddingValues, onResult: (Boolean) -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    // After a refusal, Android stops showing the dialog once
    // shouldShowRequestPermissionRationale turns false ("don't ask again", or a
    // second refusal). From then on only system Settings can grant access.
    var blocked by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onResult(granted)
        if (!granted && activity != null) {
            blocked = !ActivityCompat.shouldShowRequestPermissionRationale(activity, AUDIO_PERMISSION)
        }
    }

    Centered(padding) {
        Text(
            "AudioPlay needs access to the music on this device to show and play it.",
            textAlign = TextAlign.Center,
        )
        if (blocked) {
            Text(
                "Access was turned off. Allow it under Permissions → Music and audio.",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    ),
                )
            }) { Text("Open settings") }
        } else {
            Button(onClick = { launcher.launch(AUDIO_PERMISSION) }) { Text("Allow access") }
        }
    }
}

@Composable
private fun SongList(
    songs: List<Song>,
    padding: PaddingValues,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
) {
    LazyColumn(contentPadding = padding) {
        // key: lets Compose keep each row's state attached to the right song when
        // the list changes, instead of re-creating every row (like React keys).
        itemsIndexed(songs, key = { _, song -> song.key }) { index, song ->
            SongRow(song, onClick = { onPlay(songs, index) })
        }
    }
}

@Composable
private fun SongRow(song: Song, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                listOfNotNull(song.artist, song.album).joinToString(" · ").ifEmpty { "Unknown artist" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            // The background shows through when a song has no artwork.
            AsyncImage(
                model = SongArt(song),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        },
        trailingContent = { Text(formatDuration(song.durationMs)) },
    )
}

@Composable
private fun Centered(padding: PaddingValues, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

/** 3:07, or 1:02:05 for an hour or more. */
private fun formatDuration(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

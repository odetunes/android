package com.example.audioplay.ui.search

import com.example.audioplay.ui.common.plusMiniPlayer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.data.SearchIndex
import com.example.audioplay.data.SearchResults
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongArt
import com.example.audioplay.ui.common.CenteredMessage
import com.example.audioplay.ui.common.GroupRow
import com.example.audioplay.ui.common.SongRow
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.navigation.AlbumRoute
import com.example.audioplay.ui.navigation.ArtistRoute
import com.example.audioplay.ui.navigation.Route
import com.example.audioplay.ui.songs.SongOptionsRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Search across songs, albums and artists, updating as you type. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    index: SearchIndex?,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onOptions: (SongOptionsRequest) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    // Matching runs off the main thread; typing stays smooth on large libraries.
    val results by produceState(SearchResults.NONE, index, query) {
        value = withContext(Dispatchers.Default) { index?.query(query) ?: SearchResults.NONE }
    }
    val focus = remember { FocusRequester() }
    // Open the keyboard straight away: the user came here to type.
    LaunchedEffect(Unit) { focus.requestFocus() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                title = {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Songs, albums, artists") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focus),
                    )
                },
                actions = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = "Clear search")
                        }
                    }
                },
            )
        },
    ) { padding ->
        when {
            query.isBlank() -> Unit
            results.isEmpty -> CenteredMessage("No results for “$query”.", Modifier.padding(padding))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plusMiniPlayer()) {
                section("Artists", results.artists.isNotEmpty())
                items(results.artists, key = { "artist:${it.name}" }) { artist ->
                    GroupRow(
                        artist.name ?: "Unknown artist",
                        songCount(artist.songCount),
                        art = SongArt(artist.cover),
                        onClick = { onOpen(ArtistRoute(artist.name)) },
                    )
                }
                section("Albums", results.albums.isNotEmpty())
                items(results.albums, key = { "album:${it.albumId}" }) { album ->
                    GroupRow(
                        album.title ?: "Unknown album",
                        album.artist ?: "Various artists",
                        art = SongArt(album.cover),
                        onClick = { onOpen(AlbumRoute(album.albumId, album.title)) },
                    )
                }
                section("Songs", results.songs.isNotEmpty())
                itemsIndexed(results.songs, key = { _, song -> "song:${song.key}" }) { i, song ->
                    SongRow(song, onClick = { onPlay(results.songs, i) }, onOptions = { onOptions(SongOptionsRequest(song)) })
                }
            }
        }
    }
}

private fun LazyListScope.section(title: String, visible: Boolean) {
    if (!visible) return
    item(key = "section:$title") {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        )
    }
}

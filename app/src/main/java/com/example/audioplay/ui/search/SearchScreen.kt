package com.example.audioplay.ui.search

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.data.SearchIndex
import com.example.audioplay.data.SearchResults
import com.example.audioplay.data.Song
import com.example.audioplay.data.SongArt
import com.example.audioplay.ui.common.BelowTopCover
import com.example.audioplay.ui.common.CenteredMessage
import com.example.audioplay.ui.common.GroupMenuItems
import com.example.audioplay.ui.common.GroupRow
import com.example.audioplay.ui.common.RowMenu
import com.example.audioplay.ui.common.SectionHeading
import com.example.audioplay.ui.common.SongRow
import com.example.audioplay.ui.common.plusPageCover
import com.example.audioplay.ui.common.rememberSongReveal
import com.example.audioplay.ui.common.songCount
import com.example.audioplay.ui.common.songFlash
import com.example.audioplay.ui.navigation.AlbumRoute
import com.example.audioplay.ui.navigation.ArtistRoute
import com.example.audioplay.ui.navigation.PlaySource
import com.example.audioplay.ui.navigation.Route
import com.example.audioplay.ui.selection.LocalSelection
import com.example.audioplay.ui.selection.Pick
import com.example.audioplay.ui.selection.SelectionOrTopBar
import com.example.audioplay.ui.selection.rememberSelectable
import com.example.audioplay.ui.songs.SelectIn
import com.example.audioplay.ui.songs.SongOptionsRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Search across songs, albums and artists, updating as you type.
 * [initialQuery]: what it starts with (the player leading back to the search
 * a song was played from; the keyboard then stays down).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    index: SearchIndex?,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
    /** [source]: this search, as it is when the song is tapped. */
    onPlay: (songs: List<Song>, index: Int, source: PlaySource) -> Unit,
    onOptions: (SongOptionsRequest) -> Unit,
    /** An artist's or album's Play all / Shuffle (from its ⋮ menu). */
    onPlayGroup: (Pick, shuffle: Boolean) -> Unit,
    initialQuery: String = "",
) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    val focus = remember { FocusRequester() }
    // Open the keyboard straight away: the user came here to type.
    LaunchedEffect(Unit) { if (initialQuery.isEmpty()) focus.requestFocus() }

    val selection = LocalSelection.current
    Scaffold(
        topBar = {
            SelectionOrTopBar(selection) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                        }
                    },
                    title = {
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text(stringResource(R.string.search_placeholder)) },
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
                                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.search_clear))
                            }
                        }
                    },
                )
            }
        },
    ) { padding -> SearchResultsList(index, query, onOpen, onPlay, onOptions, onPlayGroup, owner = "search", padding) }
}

/**
 * Search as a page in the bottom bar: the field heads the page, under the
 * shared top bar. The keyboard opens only when the field is tapped, not on
 * swiping past, and goes down once the page is left ([visible]).
 */
@Composable
fun SearchPage(
    index: SearchIndex?,
    visible: Boolean,
    onOpen: (Route) -> Unit,
    onPlay: (songs: List<Song>, index: Int, source: PlaySource) -> Unit,
    onOptions: (SongOptionsRequest) -> Unit,
    onPlayGroup: (Pick, shuffle: Boolean) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(visible) { if (!visible) focusManager.clearFocus() }
    // The field stays put: below a see-through top bar, not under it.
    BelowTopCover {
        Column(Modifier.fillMaxSize()) {
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_placeholder)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.search_clear))
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = CircleShape,
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            SearchResultsList(index, query, onOpen, onPlay, onOptions, onPlayGroup, owner = "tab:SEARCH", PaddingValues())
        }
    }
}

/** What [query] finds, as artists, albums and songs, each under its title. */
@Composable
private fun SearchResultsList(
    index: SearchIndex?,
    query: String,
    onOpen: (Route) -> Unit,
    onPlay: (songs: List<Song>, index: Int, source: PlaySource) -> Unit,
    onOptions: (SongOptionsRequest) -> Unit,
    onPlayGroup: (Pick, shuffle: Boolean) -> Unit,
    owner: String,
    padding: PaddingValues,
) {
    // Matching runs off the main thread; typing stays smooth on large libraries.
    // With the query they're for: the last results stay up while the next run.
    val found by produceState<Pair<String, SearchResults>?>(null, index, query) {
        value = query to withContext(Dispatchers.Default) { index?.query(query) ?: SearchResults.NONE }
    }
    val results = found?.second ?: SearchResults.NONE
    val listState = rememberLazyListState()
    // Where the player leads back to this search (see Reveal): the songs
    // come after the artists and albums, each section under its title.
    val flash = rememberSongReveal(
        PlaySource.Search(query),
        listState,
        // null until this query's results are in.
        keys = remember(found, query) { found?.takeIf { it.first == query }?.second?.songs?.map { it.key } },
        firstSongIndex = sectionSize(results.artists.size) + sectionSize(results.albums.size) + 1,
    )
    // Ticked together: artists, albums and songs alike (each stands for its songs).
    val picks = remember(found, query) {
        found?.takeIf { it.first == query }?.second?.let { r ->
            r.artists.map { Pick.Artist(it.name) } + r.albums.map { Pick.Album(it.albumId, it.title) } + r.songs.map { Pick.OneSong(it) }
        }
    }
    val selectable = rememberSelectable(owner, picks)
    when {
        query.isBlank() -> Unit
        results.isEmpty -> CenteredMessage(stringResource(R.string.search_no_results, query), Modifier.padding(padding))
        else -> LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = padding.plusPageCover()) {
            section("artists", R.string.search_artists, results.artists.isNotEmpty())
            items(results.artists, key = { "artist:${it.name}" }) { artist ->
                val name = artist.name ?: stringResource(R.string.unknown_artist)
                val pick = Pick.Artist(artist.name)
                GroupRow(
                    name,
                    LocalResources.current.songCount(artist.songCount),
                    art = SongArt(artist.cover),
                    onClick = { onOpen(ArtistRoute(artist.name)) },
                    select = selectable.row(pick),
                    trailing = {
                        RowMenu(stringResource(R.string.common_options_for, name)) { close ->
                            GroupMenuItems(close, onSelect = { selectable.start(pick) }) { onPlayGroup(pick, it) }
                        }
                    },
                )
            }
            section("albums", R.string.search_albums, results.albums.isNotEmpty())
            items(results.albums, key = { "album:${it.albumId}" }) { album ->
                val title = album.title ?: stringResource(R.string.unknown_album)
                val pick = Pick.Album(album.albumId, album.title)
                GroupRow(
                    title,
                    album.artist ?: stringResource(R.string.various_artists),
                    art = SongArt(album.cover),
                    onClick = { onOpen(AlbumRoute(album.albumId, album.title)) },
                    select = selectable.row(pick),
                    trailing = {
                        RowMenu(stringResource(R.string.common_options_for, title)) { close ->
                            GroupMenuItems(close, onSelect = { selectable.start(pick) }) { onPlayGroup(pick, it) }
                        }
                    },
                )
            }
            section("songs", R.string.search_songs, results.songs.isNotEmpty())
            itemsIndexed(results.songs, key = { _, song -> "song:${song.key}" }) { i, song ->
                val pick = Pick.OneSong(song)
                SongRow(
                    song,
                    onClick = { onPlay(results.songs, i, PlaySource.Search(query)) },
                    onOptions = { onOptions(SongOptionsRequest(song, selectIn = SelectIn(owner, pick.key))) },
                    modifier = Modifier.songFlash(flash, song.key),
                    select = selectable.row(pick),
                )
            }
        }
    }
}

/** How many list items a section of [count] takes: its title and rows, none when empty (see [section]). */
private fun sectionSize(count: Int) = if (count > 0) count + 1 else 0

private fun LazyListScope.section(key: String, @StringRes title: Int, visible: Boolean) {
    if (!visible) return
    item(key = "section:$key") {
        SectionHeading(stringResource(title), Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
    }
}

package com.example.audioplay.ui.navigation

import com.example.audioplay.data.ViewMode
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutesTest {

    @Test fun `a page out of the bottom bar opens as its own screen`() {
        assertEquals(FavoritesRoute, Tab.FAVORITES.pageRoute())
        assertEquals(QueueRoute, Tab.QUEUE.pageRoute())
        assertEquals(SearchRoute(), Tab.SEARCH.pageRoute())
        assertEquals("", (Tab.SEARCH.pageRoute() as SearchRoute).query)
        for (tab in listOf(Tab.LIBRARY, Tab.PLAYLISTS, Tab.ARTISTS, Tab.ALBUMS, Tab.FOLDERS)) {
            assertEquals(PageRoute(tab), tab.pageRoute())
        }
    }

    @Test fun `only artists, albums and genres offer list or grid, each with its own default`() {
        assertEquals(ViewMode.LIST, Tab.ARTISTS.defaultView)
        assertEquals(ViewMode.GRID, Tab.ALBUMS.defaultView)
        assertEquals(ViewMode.LIST, Tab.GENRES.defaultView)
        Tab.entries.filter { it != Tab.ARTISTS && it != Tab.ALBUMS && it != Tab.GENRES }.forEach { assertNull(it.name, it.defaultView) }
    }

    @Test fun `the pages keep their order and names (saved in layouts and backups)`() {
        assertEquals(
            listOf("LIBRARY", "PLAYLISTS", "ARTISTS", "ALBUMS", "FOLDERS", "GENRES", "FAVORITES", "QUEUE", "SEARCH"),
            Tab.entries.map { it.name },
        )
    }

    @Test fun `every screen is saved and rebuilt as it was (the back stack after the app is killed)`() {
        val routes: List<Route> = listOf(
            HomeRoute, PageRoute(Tab.FOLDERS), ArtistRoute(null), ArtistRoute("Sigur Rós"),
            AlbumRoute(42, null), AlbumRoute(7, "Ágætis byrjun"), FolderRoute("Music/Live/"),
            PlaylistRoute(3, "Road trip"), FavoritesRoute, RecentRoute, TopRoute, QueueRoute,
            SearchRoute(), SearchRoute("daft punk"), IncludeExcludeRoute, SettingsRoute, NavigationRoute,
            EqualizerRoute, AboutRoute, LicensesRoute, SupportRoute,
        )
        routes.forEach { route ->
            val text = Json.encodeToString(Route.serializer(), route)
            assertEquals(route, Json.decodeFromString(Route.serializer(), text))
        }
    }

    @Test fun `an artist with no name stays apart from one named null`() {
        val unnamed = Json.encodeToString(Route.serializer(), ArtistRoute(null))
        val named = Json.encodeToString(Route.serializer(), ArtistRoute("null"))
        assertEquals(ArtistRoute(null), Json.decodeFromString(Route.serializer(), unnamed))
        assertEquals(ArtistRoute("null"), Json.decodeFromString(Route.serializer(), named))
    }
}

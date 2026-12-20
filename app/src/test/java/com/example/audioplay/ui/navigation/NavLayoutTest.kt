package com.example.audioplay.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavLayoutTest {

    private val default = NavLayout.DEFAULT

    @Test fun `by default the sidebar has what the bar and header don't`() {
        assertEquals(listOf(Tab.GENRES, Tab.FAVORITES, Tab.QUEUE), default.sidebarPages)
        assertTrue(default.settingsInSidebar)
    }

    @Test fun `the bar holds 3 to 5 pages`() {
        assertEquals(default, default.add(Tab.FAVORITES)) // full
        val three = default.remove(Tab.FOLDERS).remove(Tab.ALBUMS)
        assertEquals(listOf(Tab.LIBRARY, Tab.PLAYLISTS, Tab.ARTISTS), three.bar)
        assertFalse(three.canRemove)
        assertEquals(three, three.remove(Tab.LIBRARY))
    }

    @Test fun `a removed page goes to the sidebar`() {
        val layout = default.remove(Tab.FOLDERS)
        assertEquals(listOf(Tab.FOLDERS, Tab.GENRES, Tab.FAVORITES, Tab.QUEUE), layout.sidebarPages)
    }

    @Test fun `adding the header's page to the bar makes the header Settings`() {
        val layout = default.remove(Tab.FOLDERS).add(Tab.SEARCH)
        assertEquals(Tab.SEARCH, layout.bar.last())
        assertEquals(HeaderButton.Settings, layout.header)
        assertFalse(layout.settingsInSidebar)
        assertEquals(listOf(Tab.FOLDERS, Tab.GENRES, Tab.FAVORITES, Tab.QUEUE), layout.sidebarPages)
    }

    @Test fun `the header can't repeat a page in the bar`() {
        assertEquals(default, default.withHeader(HeaderButton.Page(Tab.LIBRARY)))
        val queue = default.withHeader(HeaderButton.Page(Tab.QUEUE))
        assertEquals(HeaderButton.Page(Tab.QUEUE), queue.header)
        assertEquals(listOf(Tab.GENRES, Tab.FAVORITES, Tab.SEARCH), queue.sidebarPages)
    }

    @Test fun `moving reorders the bar`() {
        assertEquals(listOf(Tab.LIBRARY, Tab.ALBUMS, Tab.PLAYLISTS, Tab.ARTISTS, Tab.FOLDERS), default.move(3, 1).bar)
        assertEquals(default, default.move(0, 9))
    }

    @Test fun `saved and read back as it was`() {
        val layouts = listOf(
            default,
            default.remove(Tab.FOLDERS).add(Tab.SEARCH),
            default.move(4, 0).withHeader(HeaderButton.Page(Tab.QUEUE)),
            default.withCompactBar(true).remove(Tab.FOLDERS),
        )
        layouts.forEach { assertEquals(it, NavLayout.decode(it.encode())) }
    }

    @Test fun `the compact bar is kept through changes, and older saves read as off`() {
        val compact = default.withCompactBar(true)
        assertTrue(compact.remove(Tab.FOLDERS).add(Tab.SEARCH).move(0, 2).withHeader(HeaderButton.Settings).compactBar)
        assertEquals("LIBRARY,PLAYLISTS,ARTISTS,ALBUMS,FOLDERS;SEARCH", default.encode())
        assertFalse(NavLayout.decode(default.encode()).compactBar)
    }

    @Test fun `anything unusable reads as the default`() {
        assertEquals(default, NavLayout.decode(null))
        assertEquals(default, NavLayout.decode(""))
        assertEquals(default, NavLayout.decode("LIBRARY,PLAYLISTS;SEARCH")) // too few
        // A page this version doesn't know is dropped; a header in the bar becomes Settings.
        assertEquals(
            NavLayout(listOf(Tab.LIBRARY, Tab.ALBUMS, Tab.QUEUE), HeaderButton.Settings),
            NavLayout.decode("LIBRARY,PODCASTS,ALBUMS,QUEUE;QUEUE"),
        )
    }
}

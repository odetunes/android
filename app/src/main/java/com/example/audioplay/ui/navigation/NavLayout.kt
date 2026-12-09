package com.example.audioplay.ui.navigation

import androidx.annotation.DrawableRes
import com.example.audioplay.R

/** What the header's button opens: a page that isn't in the bottom bar, or Settings. */
sealed interface HeaderButton {
    val label: String
    @get:DrawableRes val icon: Int

    data class Page(val tab: Tab) : HeaderButton {
        override val label get() = tab.label
        override val icon get() = tab.icon
    }

    data object Settings : HeaderButton {
        override val label = "Settings"
        override val icon = R.drawable.ic_settings
    }
}

/**
 * Which pages the bottom bar holds, in order, and what the header's button
 * opens. A page in neither is in the sidebar, so every page stays reachable.
 * Every change keeps it valid: 3 to 5 pages in the bar, and the header
 * button never repeats one of them.
 */
data class NavLayout(val bar: List<Tab>, val header: HeaderButton) {

    val canAdd: Boolean get() = bar.size < MAX
    val canRemove: Boolean get() = bar.size > MIN

    /**
     * [tab] at the end of the bar. When it was the header button, the header
     * button becomes Settings: the one choice that's always there.
     */
    fun add(tab: Tab): NavLayout {
        if (tab in bar || !canAdd) return this
        return NavLayout(bar + tab, if (header == HeaderButton.Page(tab)) HeaderButton.Settings else header)
    }

    fun remove(tab: Tab): NavLayout = if (tab in bar && canRemove) copy(bar = bar - tab) else this

    fun move(from: Int, to: Int): NavLayout {
        if (from !in bar.indices || to !in bar.indices) return this
        return copy(bar = bar.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** The header button can be any page not in the bar, or Settings. */
    val headerChoices: List<HeaderButton>
        get() = Tab.entries.filter { it !in bar }.map { HeaderButton.Page(it) } + HeaderButton.Settings

    fun withHeader(button: HeaderButton): NavLayout = if (button in headerChoices) copy(header = button) else this

    /** The pages in the sidebar: in neither the bar nor the header. */
    val sidebarPages: List<Tab> get() = Tab.entries.filter { it !in bar && header != HeaderButton.Page(it) }

    /** Settings is in the sidebar unless it's the header button. */
    val settingsInSidebar: Boolean get() = header != HeaderButton.Settings

    /** "LIBRARY,ALBUMS,…;SEARCH" (the header: a page's name, or SETTINGS). */
    fun encode(): String = bar.joinToString(",") { it.name } + ";" + when (header) {
        is HeaderButton.Page -> header.tab.name
        HeaderButton.Settings -> SETTINGS
    }

    companion object {
        const val MIN = 3
        const val MAX = 5
        private const val SETTINGS = "SETTINGS"

        val DEFAULT = NavLayout(
            listOf(Tab.LIBRARY, Tab.PLAYLISTS, Tab.ARTISTS, Tab.ALBUMS, Tab.FOLDERS),
            HeaderButton.Page(Tab.SEARCH),
        )

        /** Back from [encode]; anything it can't use (a page from a newer version, a damaged value) falls back to the default. */
        fun decode(text: String?): NavLayout {
            if (text == null) return DEFAULT
            val barPart = text.substringBefore(';')
            val headerPart = text.substringAfter(';', "")
            val bar = barPart.split(',').mapNotNull { name -> Tab.entries.firstOrNull { it.name == name } }.distinct()
            if (bar.size !in MIN..MAX) return DEFAULT
            val header = if (headerPart == SETTINGS) HeaderButton.Settings
            else Tab.entries.firstOrNull { it.name == headerPart }?.let { HeaderButton.Page(it) }
            val layout = NavLayout(bar, HeaderButton.Settings)
            return if (header != null && header in layout.headerChoices) layout.copy(header = header) else layout
        }
    }
}

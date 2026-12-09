package com.example.audioplay.ui.navigation

import android.content.Context
import androidx.core.content.edit

/**
 * The screen the app opens on: a chosen tab, or the last one used (null).
 * Kept in SharedPreferences, like the theme, because it's read
 * synchronously before the first frame: the app never shows Library first
 * and then jumps.
 */
object StartScreen {

    private const val FILE = "ui"
    private const val KEY = "startScreen"
    private const val LAST_TAB = "lastTab"
    private const val LAST_USED = "LAST_USED"

    /** The chosen tab; null = the last one used. Library unless changed. */
    fun get(context: Context): Tab? = when (val saved = prefs(context).getString(KEY, null)) {
        null -> Tab.LIBRARY
        LAST_USED -> null
        else -> Tab.entries.firstOrNull { it.name == saved } ?: Tab.LIBRARY
    }

    fun set(context: Context, tab: Tab?) = prefs(context).edit { putString(KEY, tab?.name ?: LAST_USED) }

    /** The tab to open now: the chosen one, or the last one used. */
    fun tab(context: Context): Tab = get(context) ?: lastTab(context) ?: Tab.LIBRARY

    /** Remembers [tab] as the last used, always: choosing Last used later then works at once. */
    fun remember(context: Context, tab: Tab) = prefs(context).edit { putString(LAST_TAB, tab.name) }

    private fun lastTab(context: Context): Tab? =
        prefs(context).getString(LAST_TAB, null)?.let { saved -> Tab.entries.firstOrNull { it.name == saved } }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

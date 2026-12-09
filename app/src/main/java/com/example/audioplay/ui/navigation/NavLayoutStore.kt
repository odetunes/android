package com.example.audioplay.ui.navigation

import android.content.Context
import androidx.core.content.edit

/**
 * Where [NavLayout] is kept: SharedPreferences, like the start screen, as
 * it's read before the first frame; the bottom bar never shows the default
 * pages first and then changes.
 */
object NavLayoutStore {

    private const val FILE = "ui"
    private const val KEY = "navLayout"

    fun get(context: Context): NavLayout = NavLayout.decode(prefs(context).getString(KEY, null))

    fun set(context: Context, layout: NavLayout) = prefs(context).edit { putString(KEY, layout.encode()) }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

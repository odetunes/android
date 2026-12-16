package com.example.audioplay.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.runBlocking

/**
 * Empties the app's settings file. It is one DataStore per process (as in
 * the app), so it outlives a test: each test that reads defaults starts here.
 * The store is private to Settings.kt; reached the way the Settings class
 * itself reaches it (its synthetic accessor), so the app's code is unchanged.
 */
fun clearSettings(context: Context) {
    @Suppress("UNCHECKED_CAST")
    val store = Class.forName("com.example.audioplay.data.SettingsKt")
        .getMethod("access\$getSettingsStore", Context::class.java)
        .invoke(null, context) as DataStore<Preferences>
    runBlocking { store.edit { it.clear() } }
}

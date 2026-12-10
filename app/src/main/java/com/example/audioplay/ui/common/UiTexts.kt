package com.example.audioplay.ui.common

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import com.example.audioplay.data.UiText

/** The text in the app's language. */
fun UiText.resolve(res: Resources): String = when (this) {
    is UiText.Plain -> text
    is UiText.Res ->
        if (args.isEmpty()) res.getString(id)
        else res.getString(id, *args.map { if (it is UiText) it.resolve(res) else it }.toTypedArray())
    is UiText.Count -> res.count(id, n)
}

/** The text in the app's language, where it's shown. */
@Composable
fun UiText.resolve(): String = resolve(LocalResources.current)
